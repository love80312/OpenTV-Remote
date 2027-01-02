package com.luma.remote.protocol

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultNetworkFenceTest {
    @Test fun lateLossFromPreviousDefaultNetworkDoesNotInvalidateTheNewNetwork() {
        val fence=DefaultNetworkFence<Any>()
        val wifi=Any()
        val cellular=Any()
        val initial=fence.available(wifi)
        assertFalse(initial.changed)
        val replacement=fence.available(cellular)
        assertTrue(replacement.changed)

        assertNull(fence.lost(wifi))
        assertTrue(fence.isCurrent(cellular,replacement.generation))
    }

    @Test fun onlyTheCurrentDefaultNetworkCanReportLoss() {
        val fence=DefaultNetworkFence<Any>()
        val wifi=Any()
        val cellular=Any()
        fence.available(wifi)
        fence.available(cellular)

        val lost=fence.lost(cellular)
        assertNotNull(lost)
        assertTrue(fence.isLost(lost!!))
        assertNull(fence.lost(wifi))
    }

    @Test fun aNewNetworkInvalidatesAnEarlierDelayedRecovery() {
        val fence=DefaultNetworkFence<Any>()
        val wifi=Any()
        val cellular=Any()
        val old=fence.available(wifi)
        fence.lost(wifi)
        val current=fence.available(cellular)

        assertFalse(fence.isCurrent(wifi,old.generation))
        assertFalse(fence.isLost(old.generation))
        assertTrue(fence.isCurrent(cellular,current.generation))
    }

    @Test fun replacementAfterLossIsRecognizedEvenWhenLossCallbackArrivesFirst() {
        val fence=DefaultNetworkFence<Any>()
        val wifi=Any()
        val cellular=Any()
        fence.available(wifi)
        val loss=fence.lost(wifi)
        assertNotNull(loss)
        val replacement=fence.available(cellular)

        assertTrue(replacement.changed)
        assertTrue(fence.isCurrent(cellular,replacement.generation))
    }

    @Test fun duplicateAvailabilityDoesNotInvalidateThePendingRecovery() {
        val fence=DefaultNetworkFence<Any>()
        val wifi=Any()
        val first=fence.available(wifi)
        val duplicate=fence.available(wifi)

        assertFalse(duplicate.changed)
        assertFalse(duplicate.isNew)
        assertTrue(fence.isCurrent(wifi,first.generation))
        assertTrue(fence.isCurrent(wifi,duplicate.generation))
    }
}
