package com.luma.remote.protocol

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCaptureCleanupTest {
    @Test fun microphoneIsReleasedBeforeTheFinalPacketIsSent() = runBlocking {
        val events = mutableListOf<String>()
        VoiceCaptureCleanup.releaseThenFlush(
            release = { events += "released" },
            tail = ByteArray(8 * 1024),
            shouldFlush = true,
            onChunk = { events += "sent" }
        )
        assertEquals(listOf("released", "sent"), events)
    }

    @Test fun microphoneIsReleasedEvenWhenTheFinalPacketCannotBeSent() = runBlocking {
        val events = mutableListOf<String>()
        VoiceCaptureCleanup.releaseThenFlush(
            release = { events += "released" },
            tail = ByteArray(8 * 1024),
            shouldFlush = true,
            onChunk = {
                events += "send-failed"
                error("simulated transport failure")
            }
        )
        assertEquals(listOf("released", "send-failed"), events)
    }

    @Test fun permissionRevocationCanSuppressTheBufferedTail() = runBlocking {
        val events = mutableListOf<String>()
        VoiceCaptureCleanup.releaseThenFlush(
            release = { events += "released" },
            tail = ByteArray(8 * 1024),
            shouldFlush = false,
            onChunk = { events += "sent" }
        )
        assertEquals(listOf("released"), events)
        assertTrue(events.none { it == "sent" })
    }
}
