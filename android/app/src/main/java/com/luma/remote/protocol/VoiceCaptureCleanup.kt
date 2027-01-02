package com.luma.remote.protocol

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Releases the microphone before attempting the best-effort final network packet. */
internal object VoiceCaptureCleanup {
    suspend fun releaseThenFlush(
        release: () -> Unit,
        tail: ByteArray?,
        shouldFlush: Boolean,
        onChunk: suspend (ByteArray) -> Unit
    ) {
        runCatching(release)
        if (shouldFlush && tail != null) {
            withContext(NonCancellable) {
                runCatching { onChunk(tail) }
            }
        }
    }
}
