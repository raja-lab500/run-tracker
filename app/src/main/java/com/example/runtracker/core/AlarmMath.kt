package com.example.runtracker.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Next time an alarm should ring, as epoch millis.
 * [days] empty means a one-time alarm: the next hh:mm after now (today or tomorrow).
 * Otherwise the earliest matching weekday at or after now, searched over 8 days.
 */
fun nextAlarmTrigger(
    hour: Int,
    minute: Int,
    days: Set<DayOfWeek>,
    nowMs: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): Long? {
    if (hour !in 0..23 || minute !in 0..59) return null
    val now = Instant.ofEpochMilli(nowMs).atZone(zone)
    val time = LocalTime.of(hour, minute)
    val startDate = now.toLocalDate()
    for (offset in 0L..8L) {
        val date: LocalDate = startDate.plusDays(offset)
        if (days.isNotEmpty() && date.dayOfWeek !in days) continue
        val candidate: ZonedDateTime = date.atTime(time).atZone(zone)
        if (candidate.toInstant().toEpochMilli() > nowMs) return candidate.toInstant().toEpochMilli()
    }
    return null
}

/** Snooze is a plain delay from the moment it was tapped. */
fun snoozeTrigger(nowMs: Long, minutes: Int): Long = nowMs + minutes.coerceIn(1, 60) * 60_000L

/** Short label for the repeat pattern shown on the alarm card. */
fun repeatLabel(days: Set<DayOfWeek>): String {
    if (days.isEmpty()) return "Once"
    if (days.size == 7) return "Every day"
    val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    val weekend = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    if (days == weekdays) return "Weekdays"
    if (days == weekend) return "Weekends"
    return days.sortedBy { it.value }.joinToString(" ") { it.name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() } }
}

fun encodeDays(days: Set<DayOfWeek>): Int = days.fold(0) { acc, d -> acc or (1 shl (d.value - 1)) }

fun decodeDays(mask: Int): Set<DayOfWeek> =
    DayOfWeek.values().filter { mask and (1 shl (it.value - 1)) != 0 }.toSet()
