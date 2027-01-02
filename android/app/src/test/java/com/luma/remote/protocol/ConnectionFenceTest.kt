package com.luma.remote.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionFenceTest {
    @Test fun invalidatedAttemptCannotPublishAfterANewerAttemptStarts() {
        val fence = ConnectionFence()
        val first = fence.begin()
        assertTrue(fence.isCurrent(first))

        fence.invalidate { Unit }
        val second = fence.begin()

        assertNotEquals(first, second)
        assertFalse(fence.isCurrent(first))
        assertNull(fence.runIfCurrent(first) { "stale socket" })
        assertEquals("current socket", fence.runIfCurrent(second) { "current socket" })
    }

    @Test fun staleAttemptCannotInvalidateTheCurrentConnection() {
        val fence = ConnectionFence()
        val first = fence.begin()
        val second = fence.begin()

        assertNull(fence.invalidateIfCurrent(first) { "stale close" })
        assertTrue(fence.isCurrent(second))
        assertEquals("closed", fence.invalidateIfCurrent(second) { "closed" })
        assertFalse(fence.isCurrent(second))
    }

    @Test fun advanceClaimsANewGenerationBeforeRunningItsSetup() {
        val fence = ConnectionFence()
        val first = fence.begin()
        val second = fence.advance { generation ->
            assertEquals(generation, fence.current())
            assertTrue(fence.isCurrent(generation))
            generation
        }

        assertNotEquals(first, second)
        assertFalse(fence.isCurrent(first))
        assertTrue(fence.isCurrent(second))
    }

    @Test fun invalidationAndPublicationUseTheSameFence() {
        val fence = ConnectionFence()
        val token = fence.begin()
        var published = false

        fence.invalidate { Unit }
        val result = fence.runIfCurrent(token) {
            published = true
            true
        }

        assertNull(result)
        assertFalse(published)
    }
}
