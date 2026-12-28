package com.example.runtracker.core

enum class PhaseKind { WORK, REST }

data class Phase(val kind: PhaseKind, val round: Int, val durationMs: Long, val startMs: Long)

/** Work and rest blocks for an interval session. No rest after the final round. */
data class IntervalPlan(
    val workSec: Int,
    val restSec: Int,
    val rounds: Int,
) {
    init {
        require(workSec > 0 && restSec >= 0 && rounds > 0) { "invalid plan" }
    }

    val phases: List<Phase> by lazy {
        val out = ArrayList<Phase>()
        var t = 0L
        for (r in 1..rounds) {
            out.add(Phase(PhaseKind.WORK, r, workSec * 1000L, t))
            t += workSec * 1000L
            if (r < rounds && restSec > 0) {
                out.add(Phase(PhaseKind.REST, r, restSec * 1000L, t))
                t += restSec * 1000L
            }
        }
        out
    }

    val totalMs: Long get() = phases.sumOf { it.durationMs }

    /** Index of the phase active at [elapsedMs], or null once the session is over. */
    fun phaseIndexAt(elapsedMs: Long): Int? {
        if (elapsedMs < 0L || elapsedMs >= totalMs) return null
        return phases.indexOfLast { it.startMs <= elapsedMs }
    }
}
