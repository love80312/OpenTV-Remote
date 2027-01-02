package com.luma.remote.protocol

import com.luma.remote.R
import com.luma.remote.data.Vault
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.security.Principal
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.*

class AndroidTvProvider(private val vault: Vault) : RemoteProvider {
    override val state = MutableStateFlow(RemoteState())
    /** Last session ID ended by the TV; StateFlow prevents a fast end event from being lost. */
    val voiceEnded = MutableStateFlow<Long?>(null)

    @Volatile private var socket: SSLSocket? = null
    @Volatile private var pairingSocket: SSLSocket? = null
    @Volatile private var pendingSocket: SSLSocket? = null
    @Volatile private var heldKey: Command? = null
    @Volatile private var device: TvDevice? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var reader: Job? = null

    companion object {
        private val keyboardIds = java.util.concurrent.atomic.AtomicLong()
        const val VOICE_SESSION_TIMEOUT_MS = 4_000L
        const val VOICE_WRITE_TIMEOUT_MS = 2_000L
        const val DISCONNECT_WRITE_TIMEOUT_MS = 750L
    }

    private val connectionFence = ConnectionFence()
    @Volatile private var features = 0
    private val ime = AndroidImeSession()
    private val imeLock = Any()
    private val imeFence = ImeSessionFence()
    @Volatile private var imeConnection = 0L
    private var imeDeadline: Job? = null
    private val sendLock = Any()
    private val voiceLock = Any()
    private var voiceStart: CompletableDeferred<Long>? = null
    @Volatile private var voiceSession: Long? = null

    private data class DetachedSockets(
        val remote: SSLSocket?,
        val pairing: SSLSocket?,
        val pending: SSLSocket?,
        val reader: Job?,
        val waitingVoice: CompletableDeferred<Long>?,
        val voiceToEnd: Long?,
        val heldKey: Command?,
        val imeDeadline: Job?
    )

    private fun fingerprint(cert: X509Certificate) =
        MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }

    private fun ensureConnection(generation: Long) {
        if (!connectionFence.isCurrent(generation)) {
            throw CancellationException("TV connection attempt was superseded.")
        }
    }

    private fun tls(tv: TvDevice, port: Int, pairing: Boolean, generation: Long): SSLSocket {
        val identity = vault.identity()
        val manager = object : X509ExtendedKeyManager() {
            override fun getClientAliases(k: String?, i: Array<out Principal>?) = arrayOf("luma")
            override fun chooseClientAlias(k: Array<out String>?, i: Array<out Principal>?, s: java.net.Socket?) = "luma"
            override fun getServerAliases(k: String?, i: Array<out Principal>?) : Array<String>? = null
            override fun chooseServerAlias(k: String?, i: Array<out Principal>?, s: java.net.Socket?): String? = null
            override fun getCertificateChain(alias: String?) = arrayOf(identity.certificate as X509Certificate)
            override fun getPrivateKey(alias: String?) = identity.privateKey
        }
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            override fun checkClientTrusted(c: Array<out X509Certificate>?, a: String?) {
                throw java.security.cert.CertificateException("Client-side trust manager only")
            }
            override fun checkServerTrusted(c: Array<out X509Certificate>, a: String?) {
                // A code proves possession during pairing. All subsequent sessions pin the exact TV certificate.
                if (!pairing) check(vault.secret("pin:${tv.id}") == fingerprint(c.first())) {
                    "TV identity changed. Forget and pair again."
                }
            }
        }
        val context = SSLContext.getInstance("TLS")
        context.init(arrayOf(manager), arrayOf(trust), null)
        val candidate = context.socketFactory.createSocket() as SSLSocket
        val registered = connectionFence.runIfCurrent(generation) {
            if (pendingSocket != null) false else {
                pendingSocket = candidate
                true
            }
        } == true
        if (!registered) {
            abortSocket(candidate)
            throw CancellationException("TV connection attempt was superseded.")
        }

        try {
            candidate.connect(InetSocketAddress(tv.host, port), 6_000)
            RemoteSocketPolicy.handshake(candidate)
            candidate.startHandshake()
            ensureConnection(generation)
            // Keep the socket registered as pending until startPairing/startRemote atomically
            // publishes it. A concurrent disconnect can therefore always close in-flight TLS.
            return candidate
        } catch (error: Exception) {
            connectionFence.runIfCurrent(generation) {
                if (pendingSocket === candidate) pendingSocket = null
            }
            scope.launch { abortSocket(candidate) }
            throw error
        }
    }

    private fun publishPendingSocket(generation: Long, candidate: SSLSocket, pairing: Boolean): Boolean =
        connectionFence.runIfCurrent(generation) {
            if (pendingSocket !== candidate) {
                false
            } else {
                pendingSocket = null
                if (pairing) pairingSocket = candidate else socket = candidate
                true
            }
        } == true

    override suspend fun connect(device: TvDevice) = withContext(Dispatchers.IO) {
        val setup = connectionFence.advance { generation ->
            val detached = detachSockets(
                RemoteState(
                    Phase.CONNECTING,
                    "Connecting securely…",
                    messageRes = R.string.status_connecting_securely
                )
            )
            this@AndroidTvProvider.device = device
            detached to generation
        }
        finishDisconnect(setup.first)
        val generation = setup.second

        try {
            currentCoroutineContext().ensureActive()
            if (vault.secret("pin:${device.id}") == null) {
                startPairing(device, generation)
            } else {
                startRemote(device, generation)
            }
            currentCoroutineContext().ensureActive()
            ensureConnection(generation)
        } catch (error: CancellationException) {
            disconnect(generation)
            throw error
        } catch (_: Exception) {
            disconnect(
                generation,
                RemoteState(
                    Phase.ERROR,
                    "Could not connect. Check the same Wi-Fi network and Android TV Remote Service. If the TV was reset, forget it and pair again.",
                    messageRes = R.string.status_could_not_connect_check_the_same_wi_fi_network_and_android_tv_rem
                )
            )
            Unit
        }
    }

    private fun envelope(n: Int, body: ByteArray) =
        Wire.message(Wire.int(1, 2), Wire.int(2, 200), Wire.bytes(n, body))

    private fun exchange(s: SSLSocket, field: Int, body: ByteArray, expected: Int) {
        Wire.write(s.outputStream, envelope(field, body))
        val response = Wire.parse(Wire.frame(s.inputStream))
        check(response.num(2) == 200 && response.any { it.number == expected }) { "Pairing rejected" }
    }

    private fun startPairing(tv: TvDevice, generation: Long) {
        val candidate = tls(tv, 6467, true, generation)
        if (!publishPendingSocket(generation, candidate, pairing = true)) {
            abortSocket(candidate)
            throw CancellationException("TV pairing attempt was superseded.")
        }

        exchange(candidate, 10, Wire.message(Wire.string(1, "atvremote"), Wire.string(2, "OpenTV-Remote")), 11)
        ensureConnection(generation)
        val encoding = Wire.message(Wire.int(1, 3), Wire.int(2, 6))
        exchange(candidate, 20, Wire.message(Wire.bytes(1, encoding), Wire.int(3, 1)), 20)
        ensureConnection(generation)
        exchange(candidate, 30, Wire.message(Wire.bytes(1, encoding), Wire.int(2, 1)), 31)
        val published = connectionFence.runIfCurrent(generation) {
            if (pairingSocket !== candidate) false else {
                state.value = RemoteState(
                    Phase.PAIRING,
                    "Enter the six-character code on your TV",
                    messageRes = R.string.status_enter_the_six_character_code_on_your_tv
                )
                true
            }
        } == true
        if (!published) throw CancellationException("TV pairing attempt was superseded.")
    }

    override suspend fun pair(code: String) = withContext(Dispatchers.IO) {
        require(code.matches(Regex("[0-9a-fA-F]{6}"))) { "Enter all six characters (0–9, A–F)." }
        val generation = connectionFence.current()
        val pairTarget = connectionFence.runIfCurrent(generation) {
            val tv = device ?: error("Pairing expired. Reconnect to get a new code.")
            val activeSocket = pairingSocket ?: error("Pairing expired. Reconnect to get a new code.")
            tv to activeSocket
        } ?: error("Pairing expired. Reconnect to get a new code.")
        val tv = pairTarget.first
        val s = pairTarget.second
        val client = vault.identity().certificate.publicKey as RSAPublicKey
        val server = s.session.peerCertificates.first() as X509Certificate
        val key = server.publicKey as RSAPublicKey
        fun unsigned(b: java.math.BigInteger) = b.toByteArray().let {
            if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(
            unsigned(client.modulus) + unsigned(client.publicExponent) +
                unsigned(key.modulus) + unsigned(key.publicExponent) +
                byteArrayOf(code.substring(2, 4).toInt(16).toByte(), code.substring(4, 6).toInt(16).toByte())
        )
        require((digest[0].toInt() and 255) == code.substring(0, 2).toInt(16)) {
            "Code does not match this TV. Check it and try again."
        }

        try {
            ensureConnection(generation)
            exchange(s, 40, Wire.bytes(1, digest), 41)
            currentCoroutineContext().ensureActive()
            ensureConnection(generation)
            val retired = connectionFence.runIfCurrent(generation) {
                if (pairingSocket === s) {
                    // Persist the certificate pin only while this pairing attempt still owns
                    // the provider. A concurrent network-loss event must not commit stale state.
                    vault.putSecret("pin:${tv.id}", fingerprint(server))
                    pairingSocket = null
                    true
                } else false
            } == true
            if (!retired) throw CancellationException("TV pairing attempt was superseded.")
            abortSocket(s)
            startRemote(tv, generation)
            currentCoroutineContext().ensureActive()
            ensureConnection(generation)
        } catch (error: CancellationException) {
            disconnect(generation)
            throw error
        } catch (error: Exception) {
            disconnect(
                generation,
                RemoteState(
                    Phase.ERROR,
                    "Pairing was rejected or expired. Reconnect and try again.",
                    messageRes = R.string.status_pairing_was_rejected_or_expired_reconnect_and_try_again
                )
            )
            throw error
        }
    }

    private fun startRemote(tv: TvDevice, generation: Long) {
        ensureConnection(generation)
        val imeGeneration = connectionFence.runIfCurrent(generation) {
            val next = imeFence.nextConnection()
            imeConnection = next
            synchronized(imeLock) {
                ime.reset()
                imeFence.noteSession(ime.snapshot.session)
            }
            next
        } ?: throw CancellationException("TV connection attempt was superseded.")

        val candidate = tls(tv, 6466, false, generation)
        if (!publishPendingSocket(generation, candidate, pairing = false)) {
            abortSocket(candidate)
            throw CancellationException("TV connection attempt was superseded.")
        }

        val readerStarted = connectionFence.runIfCurrent(generation) {
            if (socket !== candidate) {
                false
            } else {
                reader = scope.launch {
                    try {
                        while (isActive && connectionFence.isCurrent(generation)) {
                            val msg = Wire.parse(Wire.frame(candidate.inputStream))
                            if (!connectionFence.isCurrent(generation) || imeFence.currentConnection() != imeGeneration) {
                                return@launch
                            }
                            when {
                                msg.any { it.number == 1 } -> {
                                    // Feature 8 is the Android TV Remote v2 voice channel.
                                    val negotiatedFeatures = msg.nested(1).num(1) and (1 or 2 or 4 or 8 or 32 or 64 or 512)
                                    val accepted = connectionFence.runIfCurrent(generation) {
                                        if (socket === candidate) {
                                            features = negotiatedFeatures
                                            true
                                        } else false
                                    } == true
                                    if (!accepted) return@launch
                                    check(negotiatedFeatures and 2 != 0) { "Keys unavailable" }
                                    val info = Wire.message(
                                        Wire.int(3, 1),
                                        Wire.string(4, "1"),
                                        Wire.string(5, com.luma.remote.BuildConfig.APPLICATION_ID),
                                        Wire.string(6, com.luma.remote.BuildConfig.VERSION_NAME)
                                    )
                                    sendForConnection(
                                        generation,
                                        candidate,
                                        Wire.bytes(1, Wire.message(Wire.int(1, features), Wire.bytes(2, info)))
                                    )
                                }
                                msg.any { it.number == 2 } -> {
                                    sendForConnection(generation, candidate, Wire.bytes(2, Wire.int(1, features)))
                                }
                                msg.any { it.number == 8 } -> {
                                    sendForConnection(
                                        generation,
                                        candidate,
                                        Wire.bytes(9, Wire.int(1, msg.nested(8).num(1)))
                                    )
                                }
                                msg.any { it.number in 20..22 } -> {
                                    if (features and 4 != 0) {
                                        // Guard the IME mutation itself: the reader can pass its
                                        // loop check just before a disconnect or a new pairing.
                                        val handled = connectionFence.runIfCurrent(generation) {
                                            if (socket !== candidate) {
                                                false to null
                                            } else {
                                                val outbound = synchronized(imeLock) {
                                                    if (!imeFence.allows(imeGeneration, ime.snapshot.session)) ime.dismiss()
                                                    val before = ime.snapshot
                                                    val showRequest = ime.receive(msg)
                                                    val after = ime.snapshot
                                                    val show = showRequest || after.active && (!before.active || after.session != before.session)
                                                    val next = ime.nextEdit()
                                                    publishIme(
                                                        if (show) TvKeyboardRequest(keyboardIds.incrementAndGet(), 0) else null,
                                                        show,
                                                        imeGeneration
                                                    )
                                                    next
                                                }
                                                true to outbound
                                            }
                                        }
                                        if (handled?.first != true) return@launch
                                        handled.second?.let { writeIme(it, imeGeneration) }
                                    }
                                }
                                msg.any { it.number == 30 } -> {
                                    val session = msg.nested(30).num(1).toLong()
                                    connectionFence.runIfCurrent(generation) {
                                        if (socket === candidate) {
                                            synchronized(voiceLock) {
                                                val waiting = voiceStart
                                                if (session > 0 && waiting?.isActive == true) waiting.complete(session)
                                            }
                                        }
                                    }
                                }
                                msg.any { it.number == 31 } -> {
                                    // The TV signals that it stopped listening by placing a serialized
                                    // RemoteVoiceEnd(session_id) in the raw-payload field.
                                    val payload = msg.firstOrNull { it.number == 31 }?.bytes
                                    val endedSession = payload?.let { raw ->
                                        runCatching { Wire.parse(raw).num(1).toLong() }.getOrNull()
                                    }
                                    if (endedSession != null) {
                                        connectionFence.runIfCurrent(generation) {
                                            if (socket === candidate) {
                                                val ended = synchronized(voiceLock) {
                                                    if (voiceSession == endedSession) {
                                                        voiceSession = null
                                                        true
                                                    } else false
                                                }
                                                if (ended) voiceEnded.value = endedSession
                                            }
                                        }
                                    }
                                }
                                msg.any { it.number == 40 } -> {
                                    connectionFence.runIfCurrent(generation) {
                                        if (socket === candidate) {
                                            RemoteSocketPolicy.ready(candidate)
                                            state.value = RemoteState(
                                                Phase.READY,
                                                "Connected • encrypted Wi-Fi",
                                                AndroidTvProtocol.capabilities(features),
                                                keyboardRequest = state.value.keyboardRequest,
                                                ime = synchronized(imeLock) { ime.snapshot },
                                                messageRes = R.string.status_connected_encrypted_wi_fi
                                            )
                                        }
                                    }
                                }
                                msg.any { it.number == 50 } -> {
                                    connectionFence.runIfCurrent(generation) {
                                        if (socket === candidate) state.value = state.value.copy(volume = msg.nested(50).num(7))
                                    }
                                }
                                msg.any { it.number == 3 } -> {
                                    connectionFence.runIfCurrent(generation) {
                                        if (socket === candidate) state.value = state.value.copy(
                                            message = "TV rejected the last request",
                                            messageRes = R.string.status_tv_rejected_the_last_request
                                        )
                                    }
                                }
                            }
                        }
                    } catch (_: CancellationException) {
                        throw CancellationException("TV reader stopped.")
                    } catch (_: Exception) {
                        if (isActive && connectionFence.isCurrent(generation)) {
                            // Shared state is reset only by the generation-guarded disconnect.
                            disconnect(
                                generation,
                                RemoteState(
                                    Phase.ERROR,
                                    "Connection lost. Tap reconnect; commands are never replayed.",
                                    messageRes = R.string.status_connection_lost_tap_reconnect_commands_are_never_replayed
                                )
                            )
                        }
                    }
                }
                true
            }
        } == true
        if (!readerStarted) throw CancellationException("TV connection attempt was superseded.")
    }

    private fun send(bytes: ByteArray) = synchronized(sendLock) {
        val active = socket ?: error("Reconnect to your TV")
        Wire.write(active.outputStream, bytes)
    }

    private fun sendForConnection(generation: Long, target: SSLSocket, bytes: ByteArray) = synchronized(sendLock) {
        if (!connectionFence.isCurrent(generation) || socket !== target) {
            throw CancellationException("TV connection changed before the response could be sent.")
        }
        Wire.write(target.outputStream, bytes)
    }

    override suspend fun command(command: Command) = withContext(Dispatchers.IO) {
        check(state.value.phase == Phase.READY && command in state.value.capabilities.commands)
        send(AndroidTvProtocol.key(command))
    }

    override fun nativeHold(command: Command) = command in AndroidTvProtocol.heldCommands

    override suspend fun beginHold(command: Command) {
        check(nativeHold(command) && state.value.phase == Phase.READY)
        heldKey = command
        withContext(Dispatchers.IO) { send(AndroidTvProtocol.key(command, KeyDirection.DOWN)) }
    }

    override suspend fun endHold(command: Command) {
        if (heldKey != command) return
        heldKey = null
        val active = socket ?: return
        withContext(Dispatchers.IO) {
            synchronized(sendLock) {
                if (socket === active) Wire.write(active.outputStream, AndroidTvProtocol.key(command, KeyDirection.UP))
            }
        }
    }

    override suspend fun launchApp(shortcut: AppShortcut) = withContext(Dispatchers.IO) {
        check(state.value.phase == Phase.READY && state.value.capabilities.apps)
        send(AndroidTvProtocol.app(shortcut))
    }

    override suspend fun text(value: String) {
        keyboardManual(state.value.ime.session, value)
    }

    override suspend fun startVoice(): Long = withContext(Dispatchers.IO) {
        val pending = CompletableDeferred<Long>()
        val generation = connectionFence.current()
        val target = synchronized(voiceLock) {
            check(state.value.phase == Phase.READY && features and 8 != 0) {
                "This TV did not advertise voice input support."
            }
            check(voiceStart == null && voiceSession == null) { "A voice session is already active." }
            val target = socket ?: error("Reconnect to your TV")
            voiceStart = pending
            target
        }
        try {
            sendForConnection(generation, target, AndroidTvProtocol.voiceSearch())
            // Allow slower Google TV voice services more time to allocate their session.
            val session = withTimeout(VOICE_SESSION_TIMEOUT_MS) { pending.await() }
            val canBegin = connectionFence.isCurrent(generation) && synchronized(voiceLock) {
                voiceStart === pending && socket === target && state.value.phase == Phase.READY
            }
            if (!canBegin) throw CancellationException("TV connection changed")
            val published = connectionFence.runIfCurrent(generation) {
                synchronized(voiceLock) {
                    if (voiceStart !== pending || socket !== target) {
                        false
                    } else {
                        // Publish the session before writing Begin so an immediate TV-side End cannot
                        // race ahead and be discarded by the reader. Keep lock order consistent with
                        // disconnect: connection fence first, then voice lock.
                        voiceEnded.value = null
                        voiceSession = session
                        true
                    }
                }
            } == true
            if (!published) throw CancellationException("TV connection changed")
            try {
                sendForConnection(generation, target, AndroidTvProtocol.voiceBegin(session))
                if (!connectionFence.isCurrent(generation)) throw CancellationException("TV connection changed")
            } catch (error: Throwable) {
                synchronized(voiceLock) { if (voiceSession == session) voiceSession = null }
                throw error
            }
            session
        } finally {
            synchronized(voiceLock) { if (voiceStart === pending) voiceStart = null }
        }
    }

    override suspend fun sendVoiceChunk(session: Long, samples: ByteArray) = withContext(Dispatchers.IO) {
        val generation = connectionFence.current()
        val target = synchronized(voiceLock) {
            check(state.value.phase == Phase.READY && voiceSession == session) {
                "The voice session is no longer active."
            }
            socket ?: error("Reconnect to your TV")
        }
        val completed = CompletableDeferred<Unit>()

        // OutputStream.write() is blocking and is not made cancellable by withTimeout.
        // Run it separately so the caller can time out and close the socket from another IO task.
        scope.launch {
            try {
                synchronized(sendLock) {
                    if (!connectionFence.isCurrent(generation) || socket !== target) {
                        throw CancellationException("TV connection changed")
                    }
                    check(samples.isNotEmpty() && samples.size % 2 == 0) { "PCM audio must contain complete 16-bit samples." }
                    Wire.write(target.outputStream, AndroidTvProtocol.voicePayload(samples))
                }
                completed.complete(Unit)
            } catch (error: Throwable) {
                completed.completeExceptionally(error)
            }
        }

        try {
            withTimeout(VOICE_WRITE_TIMEOUT_MS) { completed.await() }
        } catch (error: CancellationException) {
            // If a write is still blocked when capture stops, tear down that transport.
            // The provider closes it without waiting for sendLock, unblocking the writer.
            if (!completed.isCompleted) {
                disconnect(
                    generation,
                    RemoteState(
                        Phase.ERROR,
                        "Voice connection stalled. Reconnecting…",
                        messageRes = R.string.status_connection_lost_tap_reconnect_commands_are_never_replayed
                    )
                )
            }
            throw error
        } catch (error: Exception) {
            disconnect(
                generation,
                RemoteState(
                    Phase.ERROR,
                    "Voice connection stalled. Reconnecting…",
                    messageRes = R.string.status_connection_lost_tap_reconnect_commands_are_never_replayed
                )
            )
            throw error
        }
    }

    override suspend fun endVoice(session: Long) = withContext(Dispatchers.IO) {
        val generation = connectionFence.current()
        val target = synchronized(voiceLock) {
            if (voiceSession != session) return@withContext
            voiceSession = null
            socket ?: return@withContext
        }
        val completed = CompletableDeferred<Unit>()

        // Keep voice-session ordering deterministic, but cap the wait. The caller runs this
        // after AudioRecord has already been released, so a stalled end packet cannot retain
        // the microphone. On timeout, disconnect aborts the socket without taking sendLock.
        scope.launch {
            try {
                synchronized(sendLock) {
                    if (connectionFence.isCurrent(generation) && socket === target) {
                        Wire.write(target.outputStream, AndroidTvProtocol.voiceEnd(session))
                    }
                }
                completed.complete(Unit)
            } catch (error: Throwable) {
                completed.completeExceptionally(error)
            }
        }

        try {
            withTimeout(VOICE_WRITE_TIMEOUT_MS) { completed.await() }
        } catch (_: TimeoutCancellationException) {
            disconnect(
                generation,
                RemoteState(
                    Phase.ERROR,
                    "Voice connection stalled. Reconnecting…",
                    messageRes = R.string.status_connection_lost_tap_reconnect_commands_are_never_replayed
                )
            )
        } catch (error: CancellationException) {
            if (!completed.isCompleted) disconnect(generation)
            throw error
        } catch (_: Exception) {
            disconnect(
                generation,
                RemoteState(
                    Phase.ERROR,
                    "Voice connection stalled. Reconnecting…",
                    messageRes = R.string.status_connection_lost_tap_reconnect_commands_are_never_replayed
                )
            )
        }
    }

    private fun publishIme(request: TvKeyboardRequest? = null, show: Boolean = false, connection: Long = imeConnection) {
        if (imeFence.currentConnection() != connection) return
        val value = ime.snapshot
        imeFence.noteSession(value.session)
        if (!imeFence.allows(connection, value.session)) return
        state.update { current ->
            if (imeFence.currentConnection() != connection || current.phase !in setOf(Phase.READY, Phase.CONNECTING)) current
            else current.copy(ime = value, keyboardRequest = if (!value.active) null else if (show) request else current.keyboardRequest)
        }
    }

    /** No mutable IME lock is held while waiting for the socket writer. */
    private fun writeIme(edit: ImeEdit, connection: Long): Boolean {
        val sent = try {
            synchronized(sendLock) {
                val allowed = synchronized(imeLock) { imeFence.allows(connection, edit.session) && ime.isPending(edit.session, edit.id) }
                if (!allowed) return@synchronized false
                val active = socket ?: return@synchronized false
                Wire.write(active.outputStream, edit.bytes())
                true
            }
        } catch (error: Exception) {
            synchronized(imeLock) {
                if (imeFence.allows(connection, edit.session) && ime.isPending(edit.session, edit.id)) {
                    ime.fallback()
                    publishIme(connection = connection)
                }
            }
            throw error
        }
        if (!sent) return false
        synchronized(imeLock) {
            if (!imeFence.allows(connection, edit.session) || !ime.isPending(edit.session, edit.id)) return false
            publishIme(connection = connection)
            imeDeadline?.cancel()
            imeDeadline = scope.launch {
                delay(1800)
                synchronized(imeLock) {
                    if (imeFence.allows(connection, edit.session)) {
                        ime.expire(edit.session, edit.id)
                        publishIme(connection = connection)
                    }
                }
            }
        }
        return true
    }

    override suspend fun keyboardEdit(
        session: Long,
        value: TvImeValue,
        composing: Boolean,
        revision: Long,
        baseVersion: Long
    ): Boolean = withContext(Dispatchers.IO) {
        val connection = imeConnection
        var accepted = false
        val outbound = synchronized(imeLock) {
            if (!imeFence.allows(connection, session) || state.value.phase != Phase.READY || !state.value.capabilities.text) {
                return@synchronized null
            }
            accepted = ime.local(session, value, composing, revision, baseVersion)
            val next = if (accepted) ime.nextEdit() else null
            publishIme(connection = connection)
            next
        }
        if (outbound != null) writeIme(outbound, connection)
        accepted
    }

    override suspend fun keyboardManual(session: Long, value: String): Boolean = withContext(Dispatchers.IO) {
        val connection = imeConnection
        val bytes = synchronized(imeLock) {
            if (!imeFence.allows(connection, session) || ime.snapshot.session != session ||
                state.value.phase != Phase.READY || !state.value.capabilities.text
            ) return@synchronized null
            ime.fallback()
            imeDeadline?.cancel()
            publishIme(connection = connection)
            ime.manualInsertion(value)
        } ?: return@withContext false
        synchronized(sendLock) {
            if (!imeFence.allows(connection, session)) return@synchronized false
            val active = socket ?: return@synchronized false
            Wire.write(active.outputStream, bytes)
            true
        }
    }

    override suspend fun keyboardEnter(session: Long, revision: Long): Boolean = withContext(Dispatchers.IO) {
        val connection = imeConnection
        // An explicit submit may arrive before its final phone edit/ACK. Wait without
        // holding either lock, and abandon it on any newer input or field/lifecycle change.
        val confirmed = withTimeoutOrNull(1800) {
            state.first { current ->
                current.phase != Phase.READY || current.ime.session != session || current.ime.mode != TvImeMode.LIVE ||
                    current.ime.clientRevision > revision || current.ime.clientRevision == revision && !current.ime.pending
            }
        } ?: return@withContext false
        if (confirmed.phase != Phase.READY || confirmed.ime.session != session ||
            confirmed.ime.mode != TvImeMode.LIVE || confirmed.ime.clientRevision != revision
        ) return@withContext false
        synchronized(sendLock) {
            val allowed = synchronized(imeLock) {
                imeFence.allows(connection, session) && state.value.phase == Phase.READY &&
                    features and 2 != 0 && ime.canEnter(session, revision)
            }
            if (!allowed) return@synchronized false
            val active = socket ?: return@synchronized false
            Wire.write(active.outputStream, Wire.bytes(10, Wire.message(Wire.int(1, 66), Wire.int(2, KeyDirection.SHORT.wire))))
            true
        }
    }

    override suspend fun keyboardManualEnter(session: Long): Boolean = withContext(Dispatchers.IO) {
        val connection = imeConnection
        if (state.value.phase != Phase.READY || state.value.ime.session != session || features and 2 == 0) {
            return@withContext false
        }
        synchronized(sendLock) {
            val allowed = synchronized(imeLock) {
                imeFence.allows(connection, session) && state.value.phase == Phase.READY &&
                    state.value.ime.session == session && ime.snapshot.mode != TvImeMode.LIVE
            }
            if (!allowed) return@synchronized false
            val active = socket ?: return@synchronized false
            Wire.write(active.outputStream, AndroidTvProtocol.enterKey())
            true
        }
    }

    override fun cancelKeyboard(session: Long) {
        if (state.value.ime.session != session) return
        val connection = imeConnection
        imeFence.invalidate(session)
        state.update { if (it.ime.session == session) it.copy(ime = TvImeState(session = session), keyboardRequest = null) else it }
        scope.launch {
            synchronized(imeLock) {
                if (ime.snapshot.session <= session) {
                    ime.dismiss()
                    publishIme(connection = connection)
                }
            }
        }
    }

    /** Must run while ConnectionFence is held so a new attempt cannot inherit old cleanup. */
    private fun detachSockets(nextState: RemoteState): DetachedSockets {
        val (waitingVoice, voiceToEnd) = synchronized(voiceLock) {
            val waiting = voiceStart
            val active = voiceSession
            voiceStart = null
            voiceSession = null
            waiting to active
        }
        val detached = DetachedSockets(
            remote = socket,
            pairing = pairingSocket,
            pending = pendingSocket,
            reader = reader,
            waitingVoice = waitingVoice,
            voiceToEnd = voiceToEnd,
            heldKey = heldKey,
            imeDeadline = imeDeadline
        )
        socket = null
        pairingSocket = null
        pendingSocket = null
        reader = null
        heldKey = null
        features = 0
        imeDeadline = null

        // Invalidate IME work in the same critical section as the connection generation.
        // Otherwise a late old connect() could advance the IME fence after a new session.
        val cancelledImeConnection = imeFence.nextConnection()
        imeConnection = cancelledImeConnection
        synchronized(imeLock) { ime.reset() }
        state.value = nextState
        return detached
    }

    private fun finishDisconnect(detached: DetachedSockets) {
        detached.imeDeadline?.cancel()
        detached.waitingVoice?.cancel(CancellationException("TV disconnected"))
        detached.reader?.cancel()

        // The lifecycle callback never waits for network I/O. In the background, make a
        // short best-effort attempt to end voice and release a held key. If an earlier SSL
        // write owns sendLock, the deadline expires and the socket is aborted independently.
        scope.launch {
            val remote = detached.remote
            if (remote != null && (detached.voiceToEnd != null || detached.heldKey != null)) {
                val release = scope.launch {
                    synchronized(sendLock) {
                        detached.voiceToEnd?.let { session ->
                            runCatching { Wire.write(remote.outputStream, AndroidTvProtocol.voiceEnd(session)) }
                        }
                        detached.heldKey?.let { command ->
                            runCatching { Wire.write(remote.outputStream, AndroidTvProtocol.key(command, KeyDirection.UP)) }
                        }
                    }
                }
                withTimeoutOrNull(DISCONNECT_WRITE_TIMEOUT_MS) { release.join() }
                if (release.isActive) release.cancel()
            }
            // Closing without waiting for sendLock interrupts any write that exceeded the
            // graceful-release window, and also closes in-flight pairing handshakes.
            abortSocket(remote)
            abortSocket(detached.pairing)
            abortSocket(detached.pending)
        }
    }

    override fun disconnect() {
        val detached = connectionFence.invalidate { detachSockets(RemoteState()) }
        finishDisconnect(detached)
    }

    private fun disconnect(generation: Long, nextState: RemoteState = RemoteState()): Boolean {
        val detached = connectionFence.invalidateIfCurrent(generation) { detachSockets(nextState) } ?: return false
        finishDisconnect(detached)
        return true
    }

    private fun abortSocket(target: SSLSocket?) {
        if (target == null) return
        // Shutdown first to interrupt concurrent blocking reads/writes, then close TLS state.
        runCatching { target.shutdownInput() }
        runCatching { target.shutdownOutput() }
        runCatching { target.close() }
    }
}
