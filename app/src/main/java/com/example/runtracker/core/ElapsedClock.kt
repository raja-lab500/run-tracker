package com.example.runtracker.core

/**
 * Stopwatch-style clock that keeps running time across pauses.
 * Times are monotonic milliseconds from the caller, so wall clock changes do not affect it.
 */
class ElapsedClock(initialMs: Long = 0L) {
    private var accumulatedMs: Long = initialMs.coerceAtLeast(0L)
    private var runningSinceMs: Long? = null

    val isRunning: Boolean get() = runningSinceMs != null

    fun elapsed(nowMs: Long): Long {
        val since = runningSinceMs ?: return accumulatedMs
        return accumulatedMs + (nowMs - since).coerceAtLeast(0L)
    }

    fun start(nowMs: Long) {
        if (runningSinceMs == null) runningSinceMs = nowMs
    }

    fun pause(nowMs: Long) {
        val since = runningSinceMs ?: return
        accumulatedMs += (nowMs - since).coerceAtLeast(0L)
        runningSinceMs = null
    }

    fun reset() {
        accumulatedMs = 0L
        runningSinceMs = null
    }
}

/** Countdown built on [ElapsedClock]. Finished once the total has elapsed. */
class Countdown(val totalMs: Long) {
    private val clock = ElapsedClock()
    val isRunning: Boolean get() = clock.isRunning

    fun remaining(nowMs: Long): Long = (totalMs - clock.elapsed(nowMs)).coerceAtLeast(0L)
    fun isFinished(nowMs: Long): Boolean = remaining(nowMs) <= 0L
    fun start(nowMs: Long) = clock.start(nowMs)
    fun pause(nowMs: Long) = clock.pause(nowMs)
    fun reset() = clock.reset()
}
