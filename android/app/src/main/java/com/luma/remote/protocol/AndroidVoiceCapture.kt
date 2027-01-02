package com.luma.remote.protocol

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Captures mono 8 kHz, 16-bit PCM and emits complete protocol-sized voice packets. */
internal class AndroidVoiceCapture {
    suspend fun record(context: Context, onChunk: suspend (ByteArray) -> Unit) = withContext(Dispatchers.IO) {
        // Re-check at the point of use. The permission can be revoked after the UI check.
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("RECORD_AUDIO permission is not granted.")
        }

        val sampleRate = AndroidTvProtocol.VOICE_SAMPLE_RATE
        // 100 ms of mono 16-bit PCM at 8 kHz. The TV accepts any even payload up to 20 KiB.
        val packetSize = AndroidTvProtocol.VOICE_CHUNK_BYTES
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        check(minBuffer > 0) { "The microphone does not support 8 kHz mono PCM recording." }

        val audioFormat = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val bufferSize = maxOf(minBuffer, packetSize * 4)

        var recorder: AudioRecord? = null
        val packet = ByteArray(packetSize)
        val readBuffer = ByteArray(packetSize / 2)
        var packetFilled = 0
        var flushTail = true

        try {
            // Prefer the speech-tuned source. Fall back only when the source is unsupported;
            // never swallow a permission failure and retry with a different audio source.
            val speechRecorder = try {
                AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    .setAudioFormat(audioFormat)
                    .setBufferSizeInBytes(bufferSize)
                    .build()
            } catch (error: SecurityException) {
                throw error
            } catch (_: IllegalArgumentException) {
                null
            }

            if (speechRecorder?.state == AudioRecord.STATE_INITIALIZED) {
                recorder = speechRecorder
            } else {
                speechRecorder?.release()
                val fallbackRecorder = AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setAudioFormat(audioFormat)
                    .setBufferSizeInBytes(bufferSize)
                    .build()
                if (fallbackRecorder.state != AudioRecord.STATE_INITIALIZED) {
                    fallbackRecorder.release()
                    error("Could not initialize microphone recording.")
                }
                recorder = fallbackRecorder
            }

            val activeRecorder = checkNotNull(recorder)
            activeRecorder.startRecording()
            while (currentCoroutineContext().isActive) {
                val count = activeRecorder.read(
                    readBuffer,
                    0,
                    readBuffer.size,
                    AudioRecord.READ_NON_BLOCKING
                )
                when {
                    count > 0 -> {
                        var offset = 0
                        while (offset < count) {
                            val copy = minOf(packet.size - packetFilled, count - offset)
                            readBuffer.copyInto(packet, packetFilled, offset, offset + copy)
                            packetFilled += copy
                            offset += copy
                            if (packetFilled == packet.size) {
                                val completePacket = packet.copyOf()
                                packetFilled = 0
                                onChunk(completePacket)
                            }
                        }
                    }
                    count == 0 -> delay(10)
                    else -> error("Microphone read failed ($count).")
                }
            }
        } catch (error: SecurityException) {
            // Do not forward buffered microphone data after a runtime permission revocation.
            flushTail = false
            throw error
        } finally {
            val activeRecorder = recorder
            // Do not zero-pad a partial sample packet. A raw PCM payload may be any positive
            // even byte count; discard only a possible incomplete final 16-bit sample.
            val tailSize = packetFilled and -2
            val tail = if (activeRecorder != null && flushTail && tailSize > 0) {
                packet.copyOf(tailSize)
            } else null

            // The release operation is deliberately completed before the best-effort tail
            // callback. AndroidTvProvider bounds that socket write and aborts a stalled link.
            VoiceCaptureCleanup.releaseThenFlush(
                release = {
                    activeRecorder?.let {
                        if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                            runCatching { it.stop() }
                        }
                        runCatching { it.release() }
                    }
                },
                tail = tail,
                shouldFlush = activeRecorder != null && flushTail,
                onChunk = onChunk
            )
        }
    }
}
