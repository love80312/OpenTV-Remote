package com.luma.remote.protocol

import java.util.ArrayDeque

/**
 * A bounded FIFO for motion commands. Consecutive relative-pointer and scroll deltas
 * are folded together while a previous network write is in flight, so slow Wi-Fi
 * does not silently discard movement or create an unbounded coroutine backlog.
 */
internal class MotionStepQueue(private val capacity: Int = 32) {
    companion object {
        // MotionFilter emits at most 30 pixels per sample; retain a short burst but
        // prevent a long Wi-Fi stall from turning into a huge cursor jump on recovery.
        private const val MAX_MERGED_POINTER_DELTA = 180f
        private const val MAX_MERGED_SCROLL_DELTA = 8f
    }

    private val pending = ArrayDeque<MotionStep>()

    init {
        require(capacity > 0)
    }

    @Synchronized
    fun offer(step: MotionStep): Boolean {
        if (!step.dx.isFinite() || !step.dy.isFinite() || !step.scroll.isFinite()) return false

        val last = pending.peekLast()
        if (last != null && isPointerDelta(last) && isPointerDelta(step)) {
            pending.removeLast()
            pending.addLast(
                MotionStep(
                    dx = (last.dx + step.dx).coerceIn(-MAX_MERGED_POINTER_DELTA, MAX_MERGED_POINTER_DELTA),
                    dy = (last.dy + step.dy).coerceIn(-MAX_MERGED_POINTER_DELTA, MAX_MERGED_POINTER_DELTA)
                )
            )
            return true
        }
        if (last != null && isScrollDelta(last) && isScrollDelta(step)) {
            pending.removeLast()
            pending.addLast(MotionStep(scroll = (last.scroll + step.scroll).coerceIn(-MAX_MERGED_SCROLL_DELTA, MAX_MERGED_SCROLL_DELTA)))
            return true
        }

        // Drop the oldest stale step if a very slow connection is overwhelmed.
        // The queue remains bounded and favors recent user input over delayed motion.
        if (pending.size >= capacity) pending.removeFirst()
        pending.addLast(step)
        return true
    }

    @Synchronized
    fun poll(): MotionStep? = pending.pollFirst()

    @Synchronized
    fun clear() = pending.clear()

    @get:Synchronized
    val isNotEmpty: Boolean
        get() = pending.isNotEmpty()

    @get:Synchronized
    val size: Int
        get() = pending.size

    private fun isPointerDelta(step: MotionStep) = step.key == null && step.scroll == 0f
    private fun isScrollDelta(step: MotionStep) =
        step.key == null && step.scroll != 0f && step.dx == 0f && step.dy == 0f
}
