package com.luma.remote.protocol

/**
 * Tracks the identity of Android's current default network.
 * A late onLost(oldNetwork) must not invalidate a newer onAvailable(newNetwork).
 */
internal class DefaultNetworkFence<N : Any> {
    data class Update(val generation: Long, val changed: Boolean, val isNew: Boolean = true)

    private val lock = Any()
    private var current: N? = null
    private var generation = 0L
    private var lossPending = false

    fun available(network: N): Update = synchronized(lock) {
        // Connectivity callbacks can repeat for the same default network. Keep the
        // existing generation so a duplicate notification cannot cancel the real
        // handoff/recovery callback already queued for this network.
        if (current == network && !lossPending) {
            return@synchronized Update(generation, changed = false, isNew = false)
        }
        val changed = lossPending || (current != null && current != network)
        current = network
        lossPending = false
        Update(++generation, changed)
    }

    /** Returns a generation only when the lost network is still the current default. */
    fun lost(network: N): Long? = synchronized(lock) {
        if (current != network) return@synchronized null
        current = null
        lossPending = true
        ++generation
    }

    fun isCurrent(network: N, token: Long): Boolean = synchronized(lock) {
        current == network && generation == token
    }

    fun isLost(token: Long): Boolean = synchronized(lock) {
        current == null && generation == token
    }
}
