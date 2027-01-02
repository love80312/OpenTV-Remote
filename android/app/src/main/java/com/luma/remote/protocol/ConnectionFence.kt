package com.luma.remote.protocol

/**
 * Serializes connection-generation checks with publication and invalidation.
 * A blocking socket operation may outlive coroutine cancellation; its result must
 * never be published after a newer connection attempt has started.
 */
internal class ConnectionFence {
    private val lock = Any()
    private var generation = 0L

    fun begin(): Long = synchronized(lock) { ++generation }

    /** Advances the generation and performs setup before another attempt can interleave. */
    fun <T> advance(action: (Long) -> T): T = synchronized(lock) {
        ++generation
        action(generation)
    }

    fun current(): Long = synchronized(lock) { generation }

    fun isCurrent(token: Long): Boolean = synchronized(lock) { generation == token }

    fun <T> runIfCurrent(token: Long, action: () -> T): T? = synchronized(lock) {
        if (generation == token) action() else null
    }

    fun <T> invalidate(action: () -> T): T = synchronized(lock) {
        generation++
        action()
    }

    fun <T> invalidateIfCurrent(token: Long, action: () -> T): T? = synchronized(lock) {
        if (generation != token) {
            null
        } else {
            generation++
            action()
        }
    }
}
