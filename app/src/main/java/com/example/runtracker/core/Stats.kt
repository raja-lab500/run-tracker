package com.example.runtracker.core

import java.time.DayOfWeek
import java.time.LocalDate

/** Monday of the week containing [date]. */
fun weekStart(date: LocalDate): LocalDate = date.with(DayOfWeek.MONDAY)

/**
 * Consecutive days with a run, counting back from today.
 * If today has no run yet, the streak still counts from yesterday so it is not broken early.
 */
fun currentStreak(runDays: Set<LocalDate>, today: LocalDate): Int {
    var day = if (today in runDays) today else today.minusDays(1)
    var count = 0
    while (day in runDays) {
        count++
        day = day.minusDays(1)
    }
    return count
}

/** Progress towards a goal in 0..1 (clamped). A goal of zero or less counts as complete. */
fun goalProgress(value: Double, goal: Double): Float {
    if (goal <= 0.0) return 1f
    return (value / goal).coerceIn(0.0, 1.0).toFloat()
}
