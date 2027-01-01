package com.luma.remote.protocol

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Captures mono 8 kHz, 16-bit PCM and emits protocol-sized voice packets. */
internal class AndroidVoiceCapture {
    private fun createRecorder(sampleRate: Int, minBuffer: Int, packetSize: Int): AudioRecord {
        fun create(source: Int) = AudioRecord.Builder()
            .setAudioSource(source)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuffer, packetSize * 4))
            .build()

        // VOICE_RECOGNITION is tuned for speech capture. A few device audio HALs
        // reject it for 8 kHz; fall back to MIC rather than disabling voice control.
        val speechRecorder = runCatching {
            create(MediaRecorder.AudioSource.VOICE_RECOGNITION)
        }.getOrNull()
        if (speechRecorder?.state == AudioRecord.STATE_INITIALIZED) return speechRecorder
        speechRecorder?.release()

        return create(MediaRecorder.AudioSource.MIC).also { recorder ->
            check(recorder.state == AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                "Could not initialize microphone recording."
            }
        }
    }

    suspend fun record(onChunk: suspend (ByteArray) -> Unit) = withContext(Dispatchers.IO) {
        val sampleRate = 8_000
        val packetSize = 8 * 1024 // Remote v2 receivers require at least 8 KiB per sample packet.
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        check(minBuffer > 0) { "The microphone does not support 8 kHz mono PCM recording." }

        val recorder = createRecorder(sampleRate, minBuffer, packetSize)
        val packet = ByteArray(packetSize)
        val readBuffer = ByteArray(packetSize / 2)
        var packetFilled = 0
        try {
            recorder.startRecording()
            while (currentCoroutineContext().isActive) {
                val count = recorder.read(readBuffer, 0, readBuffer.size, AudioRecord.READ_NON_BLOCKING)
                when {
                    count > 0 -> {
                        var offset = 0
                        while (offset < count) {
                            val copy = minOf(packet.size - packetFilled, count - offset)
                            readBuffer.copyInto(packet, packetFilled, offset, offset + copy)
                            packetFilled += copy
                            offset += copy
                            if (packetFilled == packet.size) {
                                onChunk(packet.copyOf())
                                packetFilled = 0
                            }
                        }
                    }
                    count == 0 -> delay(10)
                    else -> error("Microphone read failed ($count).")
                }
            }
        } finally {
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                runCatching { recorder.stop() }
            }
            // Flush the final partial packet as silence-padded PCM when the user stops.
            if (packetFilled > 0) {
                val tail = ByteArray(packetSize)
                packet.copyInto(tail, 0, 0, packetFilled)
                withContext(NonCancellable) { runCatching { onChunk(tail) } }
            }
            recorder.release()
        }
    }
}
