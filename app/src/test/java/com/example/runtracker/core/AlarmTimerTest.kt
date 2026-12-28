package com.example.runtracker.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlarmTimerTest {

    private fun ms(iso: String) = Instant.parse(iso).toEpochMilli()

    @Test
    fun oneTimeAlarm_passedTimeGoesToTomorrow() {
        val now = ms("2026-12-27T08:00:00Z")
        val t = nextAlarmTrigger(7, 30, emptySet(), now, ZoneOffset.UTC)
        assertEquals(ms("2026-12-28T07:30:00Z"), t)
    }

    @Test
    fun oneTimeAlarm_laterTodayStaysToday() {
        val now = ms("2026-12-27T08:00:00Z")
        val t = nextAlarmTrigger(9, 15, emptySet(), now, ZoneOffset.UTC)
        assertEquals(ms("2026-12-27T09:15:00Z"), t)
    }

    @Test
    fun repeatingAlarm_picksNextMatchingWeekday() {
        // 27 Dec 2026 is a Sunday. Next Monday is 28 Dec.
        val now = ms("2026-12-27T08:00:00Z")
        val t = nextAlarmTrigger(7, 30, setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), now, ZoneOffset.UTC)
        assertEquals(ms("2026-12-28T07:30:00Z"), t)
    }

    @Test
    fun repeatingAlarm_sameDayLaterTime() {
        val now = ms("2026-12-27T08:00:00Z")
        val t = nextAlarmTrigger(10, 0, setOf(DayOfWeek.SUNDAY), now, ZoneOffset.UTC)
        assertEquals(ms("2026-12-27T10:00:00Z"), t)
    }

    @Test
    fun invalidTime_isNull() {
        assertNull(nextAlarmTrigger(25, 0, emptySet(), 0L, ZoneOffset.UTC))
        assertNull(nextAlarmTrigger(7, 60, emptySet(), 0L, ZoneOffset.UTC))
    }

    @Test
    fun snooze_isPlainDelayClampedToOneHour() {
        assertEquals(1_000L + 5 * 60_000L, snoozeTrigger(1_000L, 5))
        assertEquals(60_000L, snoozeTrigger(0L, 0))
        assertEquals(3_600_000L, snoozeTrigger(0L, 500))
    }

    @Test
    fun repeatLabels() {
        assertEquals("Once", repeatLabel(emptySet()))
        assertEquals("Every day", repeatLabel(DayOfWeek.values().toSet()))
        assertEquals("Weekdays", repeatLabel(setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)))
        assertEquals("Weekends", repeatLabel(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)))
        assertEquals("Mon Wed", repeatLabel(setOf(DayOfWeek.WEDNESDAY, DayOfWeek.MONDAY)))
    }

    @Test
    fun dayMask_roundTrips() {
        assertEquals(1, encodeDays(setOf(DayOfWeek.MONDAY)))
        assertEquals(64, encodeDays(setOf(DayOfWeek.SUNDAY)))
        val days = setOf(DayOfWeek.TUESDAY, DayOfWeek.FRIDAY, DayOfWeek.SUNDAY)
        assertEquals(days, decodeDays(encodeDays(days)))
        assertEquals(emptySet<DayOfWeek>(), decodeDays(0))
    }

    @Test
    fun elapsedClock_keepsTimeAcrossPauses() {
        val c = ElapsedClock()
        c.start(1_000L)
        assertEquals(2_000L, c.elapsed(3_000L))
        c.pause(3_000L)
        assertEquals(2_000L, c.elapsed(10_000L))
        c.start(10_000L)
        assertEquals(3_000L, c.elapsed(11_000L))
        c.reset()
        assertEquals(0L, c.elapsed(20_000L))
    }

    @Test
    fun countdown_finishesAndIgnoresPausedTime() {
        val cd = Countdown(5_000L)
        cd.start(0L)
        assertEquals(3_000L, cd.remaining(2_000L))
        cd.pause(2_000L)
        assertEquals(3_000L, cd.remaining(9_000L))
        cd.start(9_000L)
        assertEquals(1_000L, cd.remaining(11_000L))
        assertEquals(true, cd.isFinished(12_000L))
    }

    @Test
    fun intervalPlan_phasesAndTotal() {
        val plan = IntervalPlan(workSec = 30, restSec = 10, rounds = 3)
        assertEquals(5, plan.phases.size)
        assertEquals(110_000L, plan.totalMs)
        assertEquals(0, plan.phaseIndexAt(0L))
        assertEquals(1, plan.phaseIndexAt(30_000L))
        assertEquals(2, plan.phaseIndexAt(40_000L))
        assertNull(plan.phaseIndexAt(110_000L))
        assertNull(plan.phaseIndexAt(-1L))
    }

    @Test
    fun intervalPlan_noRestAfterLastRound() {
        val plan = IntervalPlan(workSec = 30, restSec = 0, rounds = 2)
        assertEquals(2, plan.phases.size)
        assertEquals(60_000L, plan.totalMs)
    }

    @Test(expected = IllegalArgumentException::class)
    fun intervalPlan_rejectsZeroWork() {
        IntervalPlan(workSec = 0, restSec = 10, rounds = 1)
    }
}
