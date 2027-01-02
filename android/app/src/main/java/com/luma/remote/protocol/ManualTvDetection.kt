package com.luma.remote.protocol

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Detect native remote services without asking for a brand or model. */
internal object ManualTvDetection {
    private const val ANDROID_TV_REMOTE_PORT = 6466
    private const val ANDROID_TV_PAIRING_PORT = 6467
    private const val LG_REMOTE_PORT = 3000
    private const val SAMSUNG_SECURE_PORT = 8002

    suspend fun detect(
        host: String,
        open: suspend (Int) -> Boolean,
        samsung: suspend () -> SamsungInfo?
    ): TvDevice? = coroutineScope {
        require(LocalAddress.valid(host))
        val metadata = async { samsung() }
        // Android TV Remote v2 has two separate TLS services: pairing on 6467 and
        // authenticated remote control on 6466. Require both so an isolated pairing
        // listener is not mistaken for a fully available remote service.
        val androidRemote = async { open(ANDROID_TV_REMOTE_PORT) }
        val androidPairing = async { open(ANDROID_TV_PAIRING_PORT) }
        val lg = async { open(LG_REMOTE_PORT) }
        val secureSamsung = async { open(SAMSUNG_SECURE_PORT) }
        val info = metadata.await()
        when {
            info != null -> info.device(host)
            androidRemote.await() && androidPairing.await() -> TvDevice("manual:ANDROID_TV:$host", "Android TV", host, Platform.ANDROID_TV)
            lg.await() -> TvDevice("manual:LG:$host", "LG webOS", host, Platform.LG)
            secureSamsung.await() -> TvDevice("samsung:$host", "Samsung TV service", host, Platform.SAMSUNG)
            else -> null
        }
    }
}
