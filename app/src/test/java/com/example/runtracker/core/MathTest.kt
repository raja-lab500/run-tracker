package com.example.runtracker.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathTest {

    private fun pt(i: Int, step: Double = 0.001, stepMs: Long = 10_000L): RoutePoint = RoutePoint(
        lat = 51.5 + i * step, lon = -0.12, altM = null, wallMs = 1_000L * i,
        accuracyM = 5f, speedMps = 3.0, durationMs = i * stepMs,
    )

    @Test
    fun haversine_sameDot_isZero() {
        assertEquals(0.0, haversineM(51.5, -0.12, 51.5, -0.12), 1e-9)
    }

    @Test
    fun haversine_oneDegreeLatitude_isAbout111km() {
        val d = haversineM(0.0, 0.0, 1.0, 0.0)
        assertEquals(111_195.0, d, 150.0)
    }

    @Test
    fun formatDuration_handlesZeroMinutesAndHours() {
        assertEquals("0:00", formatDuration(0L))
        assertEquals("0:00", formatDuration(-5L))
        assertEquals("1:02:03", formatDuration(3_723_000L))
        assertEquals("1:00", formatDuration(59_600L))
    }

    @Test
    fun formatPace_metric_and_imperial() {
        assertEquals("5:00", formatPace(300.0, false))
        assertEquals("8:03", formatPace(300.0, true))
        assertEquals("--:--", formatPace(null, false))
        assertEquals("--:--", formatPace(0.0, false))
        assertEquals("--:--", formatPace(Double.NaN, true))
    }

    @Test
    fun paceSecPerKm_guardsSmallDistanceAndZeroTime() {
        assertNull(paceSecPerKm(0L, 1000.0))
        assertNull(paceSecPerKm(60_000L, 5.0))
        assertEquals(300.0, paceSecPerKm(1_800_000L, 6000.0)!!, 1e-9)
    }

    @Test
    fun calories_followAcsmFormula() {
        assertEquals(0.0, estimateCalories(0.0, 60_000L, 70.0), 1e-9)
        assertEquals(0.0, estimateCalories(5000.0, 0L, 70.0), 1e-9)
        assertEquals(0.0, estimateCalories(5000.0, 60_000L, 0.0), 1e-9)
        assertEquals(386.75, estimateCalories(5000.0, 30 * 60_000L, 70.0), 1e-6)
    }

    @Test
    fun splits_fromSteadyRoute_areAboutNinetySecondsPerKm() {
        val route = (0 until 20).map { pt(it) }
        val splits = splitsFromRoute(route)
        assertEquals(2, splits.size)
        assertEquals(1, splits[0].km)
        assertEquals(2, splits[1].km)
        splits.forEach { assertEquals(90.0, it.paceSecPerKm, 2.0) }
    }

    @Test
    fun splits_emptyOrSinglePoint_isEmpty() {
        assertTrue(splitsFromRoute(emptyList()).isEmpty())
        assertTrue(splitsFromRoute(listOf(pt(0))).isEmpty())
    }

    @Test
    fun bestEffort_findsFastestNineHundredSegment() {
        val route = (0..20).map { pt(it) }
        // 9 segments of about 111 m cover 1 km; each segment is 10 s.
        assertEquals(90_000L, bestEffortMs(route, 1000.0))
    }

    @Test
    fun bestEffort_tooShort_isNull() {
        assertNull(bestEffortMs(listOf(pt(0), pt(1)), 1000.0))
        assertNull(bestEffortMs(emptyList(), 1000.0))
    }

    @Test
    fun goalProgress_clampsAndHandlesZeroGoal() {
        assertEquals(0.5f, goalProgress(5.0, 10.0), 1e-6f)
        assertEquals(1f, goalProgress(20.0, 10.0), 1e-6f)
        assertEquals(0f, goalProgress(-3.0, 10.0), 1e-6f)
        assertEquals(1f, goalProgress(1.0, 0.0), 1e-6f)
    }

    @Test
    fun streak_countsBackFromToday() {
        val d = java.time.LocalDate.of(2026, 12, 27)
        assertEquals(3, currentStreak(setOf(d.minusDays(2), d.minusDays(1), d), d))
        // Today has no run yet, so the streak counts from yesterday: two days.
        assertEquals(2, currentStreak(setOf(d.minusDays(2), d.minusDays(1)), d))
        assertEquals(1, currentStreak(setOf(d.minusDays(2), d), d))
        assertEquals(0, currentStreak(emptySet(), d))
    }

    @Test
    fun weekStart_isMonday() {
        val sunday = java.time.LocalDate.of(2026, 12, 27)
        assertEquals(java.time.LocalDate.of(2026, 12, 21), weekStart(sunday))
        assertEquals(java.time.DayOfWeek.MONDAY, weekStart(sunday).dayOfWeek)
    }

    @Test
    fun xmlEscape_escapesSpecialCharacters() {
        assertEquals("A &amp; B &lt;x&gt; &quot;q&quot; &apos;s&apos;", xmlEscape("A & B <x> \"q\" 's'"))
    }

    @Test
    fun gpx_containsPointsElevationAndTime() {
        val pts = listOf(
            RoutePoint(51.5, -0.12, 10.0, 0L, 5f, 3.0, 0L),
            RoutePoint(51.501, -0.121, null, 1000L, 5f, 3.0, 1000L),
        )
        val xml = buildGpx("Morning & <run>", pts)
        assertTrue(xml.contains("<name>Morning &amp; &lt;run&gt;</name>"))
        assertTrue(xml.contains("<trkpt lat=\"51.500000\" lon=\"-0.120000\">"))
        assertTrue(xml.contains("<ele>10.0</ele>"))
        assertTrue(xml.contains("<time>1970-01-01T00:00:00Z</time>"))
        assertTrue(xml.contains("<time>1970-01-01T00:00:01Z</time>"))
        assertEquals(2, Regex("<trkpt ").findAll(xml).count())
        assertEquals(1, Regex("<ele>").findAll(xml).count())
        assertFalse(xml.contains("NaN"))
    }
}
