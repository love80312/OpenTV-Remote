package com.luma.remote.protocol

import org.junit.Assert.*
import org.junit.Test

class MotionStepQueueTest {
    @Test fun consecutivePointerDeltasAreMergedWithoutLosingMovement() {
        val queue = MotionStepQueue()
        assertTrue(queue.offer(MotionStep(dx = 1.25f, dy = -2f)))
        assertTrue(queue.offer(MotionStep(dx = 3.75f, dy = 5f)))
        assertEquals(1, queue.size)
        assertEquals(MotionStep(dx = 5f, dy = 3f), queue.poll())
        assertFalse(queue.isNotEmpty)
    }

    @Test fun consecutiveScrollDeltasAreMergedButDirectionsKeepTheirOrder() {
        val queue = MotionStepQueue()
        queue.offer(MotionStep(scroll = 1f))
        queue.offer(MotionStep(scroll = 2f))
        queue.offer(MotionStep(key = Command.LEFT))
        queue.offer(MotionStep(key = Command.RIGHT))

        assertEquals(MotionStep(scroll = 3f), queue.poll())
        assertEquals(MotionStep(key = Command.LEFT), queue.poll())
        assertEquals(MotionStep(key = Command.RIGHT), queue.poll())
        assertNull(queue.poll())
    }

    @Test fun queueIsBoundedAndRetainsTheMostRecentInput() {
        val queue = MotionStepQueue(capacity = 3)
        queue.offer(MotionStep(key = Command.UP))
        queue.offer(MotionStep(key = Command.LEFT))
        queue.offer(MotionStep(key = Command.RIGHT))
        queue.offer(MotionStep(key = Command.DOWN))

        assertEquals(3, queue.size)
        assertEquals(MotionStep(key = Command.LEFT), queue.poll())
        assertEquals(MotionStep(key = Command.RIGHT), queue.poll())
        assertEquals(MotionStep(key = Command.DOWN), queue.poll())
    }

    @Test fun mergedMotionBurstIsCappedToPreventLargeJumpAfterNetworkStall() {
        val queue = MotionStepQueue()
        repeat(10) { queue.offer(MotionStep(dx = 30f, dy = -30f)) }
        assertEquals(MotionStep(dx = 180f, dy = -180f), queue.poll())

        repeat(10) { queue.offer(MotionStep(scroll = 1f)) }
        assertEquals(MotionStep(scroll = 8f), queue.poll())
    }

    @Test fun invalidFloatingPointInputIsRejected() {
        val queue = MotionStepQueue()
        assertFalse(queue.offer(MotionStep(dx = Float.NaN)))
        assertFalse(queue.offer(MotionStep(scroll = Float.POSITIVE_INFINITY)))
        assertEquals(0, queue.size)
    }
}
