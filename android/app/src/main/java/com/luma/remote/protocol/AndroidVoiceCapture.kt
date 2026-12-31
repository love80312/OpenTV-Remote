package com.luma.remote.protocol

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Streams microphone PCM directly to Android TV Remote v2; it never performs speech recognition. */
internal class AndroidVoiceCapture {
    suspend fun capture(send: suspend (ByteArray) -> Unit) = withContext(Dispatchers.IO) {
        val sampleRate = 8_000
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        check(minBuffer > 0) { "This device does not support 8 kHz microphone capture" }

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, 32 * 1024)
        )
        val readBuffer = ByteArray(8 * 1024)
        val packetBuffer = ByteArray(AndroidTvProtocol.VOICE_CHUNK_MIN_SIZE)
        var packetSize = 0
        try {
            check(recorder.state == AudioRecord.STATE_INITIALIZED) {
                "Could not initialize the microphone"
            }
            recorder.startRecording()
            check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                "Could not start microphone capture"
            }
            while (currentCoroutineContext().isActive) {
                val count = recorder.read(readBuffer, 0, readBuffer.size, AudioRecord.READ_BLOCKING)
                check(count >= 0) { "Microphone read failed: $count" }
                if (count == 0) continue

                var offset = 0
                while (offset < count) {
                    val copied = minOf(packetBuffer.size - packetSize, count - offset)
                    readBuffer.copyInto(packetBuffer, packetSize, offset, offset + copied)
                    packetSize += copied
                    offset += copied
                    if (packetSize == packetBuffer.size) {
                        send(packetBuffer.copyOf())
                        packetSize = 0
                    }
                }
            }
            if (packetSize > 0) send(packetBuffer.copyOf(packetSize))
        } finally {
            runCatching {
                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
            }
            recorder.release()
        }
    }
}
