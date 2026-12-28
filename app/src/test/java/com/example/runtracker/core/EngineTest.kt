package com.example.runtracker.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineTest {

    private val baseLat = 51.5
    private val baseLon = -0.12
    private val degPerM = 1.0 / 111_195.0

    /** Fix at [meters] north of the start, taken at [t] ms. */
    private fun fix(
        meters: Double,
        t: Long,
        acc: Float = 5f,
        speed: Float? = 3f,
        alt: Double? = null,
    ) = RawSample(
        lat = baseLat + meters * degPerM,
        lon = baseLon,
        altM = alt,
        timeMs = t,
        wallMs = 1_700_000_000_000L + t,
        accuracyM = acc,
        speedMps = speed,
    )

    @Test
    fun freshEngine_hasNoStatsAndNoPace() {
        val e = TrackEngine()
        val s = e.snapshot()
        assertEquals(RunState.IDLE, s.state)
        assertEquals(0.0, s.distanceM, 1e-9)
        assertNull(s.avgPaceSecPerKm)
        assertNull(s.currentPaceSecPerKm)
        assertTrue(e.route().isEmpty())
    }

    @Test
    fun steadyRun_accumulatesDistanceAndTime() {
        val e = TrackEngine()
        e.start(0L)
        // One fix every 2 s, 6 m apart: 3 m/s.
        for (k in 1..60) e.onSample(fix(6.0 * k, 2_000L * k))
        val s = e.snapshot()
        assertEquals(RunState.RUNNING, s.state)
        assertEquals(120_000L, s.durationMs)
        // Smoothing lags a little behind the raw 354 m, so allow a margin.
        assertTrue("distance ${s.distanceM}", s.distanceM in 335.0..355.0)
        // 120 s over about 0.35 km is roughly 340 s/km; the engine times from start, so the first 2 s count too.
        assertTrue(s.avgPaceSecPerKm != null && s.avgPaceSecPerKm!! in 330.0..360.0)
    }

    @Test
    fun badAccuracy_isIgnored() {
        val e = TrackEngine()
        e.start(0L)
        e.onSample(fix(0.0, 1_000L))
        val before = e.routeCount()
        e.onSample(fix(50.0, 2_000L, acc = 60f))
        assertEquals(before, e.routeCount())
    }

    @Test
    fun gpsJump_isIgnored() {
        val e = TrackEngine()
        e.start(0L)
        e.onSample(fix(0.0, 1_000L))
        e.onSample(fix(0.0, 2_000L))
        val distBefore = e.snapshot().distanceM
        // 10 km in 1 s is impossible for a runner.
        e.onSample(fix(10_000.0, 3_000L))
        assertEquals(distBefore, e.snapshot().distanceM, 1e-9)
    }

    @Test
    fun manualPause_doesNotCountTime() {
        val e = TrackEngine()
        e.start(0L)
        e.pause(10_000L)
        e.resume(20_000L)
        e.stop(30_000L)
        val s = e.snapshot()
        assertEquals(RunState.FINISHED, s.state)
        assertEquals(20_000L, s.durationMs)
    }

    @Test
    fun stillForTenSeconds_autoPauses_andClockStops() {
        val e = TrackEngine()
        e.start(0L)
        e.onSample(fix(0.0, 1_000L, speed = 0f))
        var paused = false
        var t = 2_000L
        while (t <= 13_000L) {
            val events = e.onSample(fix(0.0, t, speed = 0f))
            if (events.any { it is EngineEvent.AutoPaused }) paused = true
            t += 1_000L
        }
        assertTrue(paused)
        assertTrue(e.autoPaused)
        val at13 = e.snapshot().durationMs
        for (u in 14_000L..30_000L step 1_000L) e.onSample(fix(0.0, u, speed = 0f))
        assertEquals(at13, e.snapshot().durationMs)
    }

    @Test
    fun movingAgain_autoResumes() {
        val e = TrackEngine()
        e.start(0L)
        e.onSample(fix(0.0, 1_000L, speed = 0f))
        for (u in 2_000L..13_000L step 1_000L) e.onSample(fix(0.0, u, speed = 0f))
        assertTrue(e.autoPaused)
        val events = e.onSample(fix(6.0, 14_000L, speed = 3f))
        assertFalse(e.autoPaused)
        assertTrue(events.any { it is EngineEvent.AutoResumed })
    }

    @Test
    fun autoPauseDisabled_neverPauses() {
        val e = TrackEngine()
        e.autoPauseEnabled = false
        e.start(0L)
        e.onSample(fix(0.0, 1_000L, speed = 0f))
        for (u in 2_000L..30_000L step 1_000L) e.onSample(fix(0.0, u, speed = 0f))
        assertFalse(e.autoPaused)
    }

    @Test
    fun elevation_countsOnlyClimbsAboveNoise() {
        val e = TrackEngine()
        e.start(0L)
        val alts = listOf(100.0, 100.0, 105.0, 103.0, 108.0)
        alts.forEachIndexed { i, a -> e.onSample(fix(6.0 * (i + 1), 2_000L * (i + 1), alt = a)) }
        // 100 -> 105 is a 5 m climb; 105 -> 103 is a dip; 103 -> 108 is a 5 m climb.
        assertEquals(10.0, e.snapshot().elevationGainM, 0.01)
    }

    @Test
    fun restore_rebuildsTotalsAndComesBackPaused() {
        val e = TrackEngine()
        e.start(0L)
        for (k in 1..10) e.onSample(fix(6.0 * k, 2_000L * k))
        val saved = e.route()
        val f = TrackEngine()
        f.restore(saved)
        assertEquals(RunState.PAUSED, f.state)
        assertEquals(e.routeCount(), f.routeCount())
        assertEquals(saved.last().durationMs, f.snapshot().durationMs)
    }

    @Test
    fun invalidSpeedFromProvider_fallsBackToComputedSpeed() {
        val e = TrackEngine()
        e.start(0L)
        e.onSample(fix(0.0, 1_000L, speed = Float.NaN))
        e.onSample(fix(6.0, 2_000L, speed = Float.NaN))
        assertTrue(e.snapshot().distanceM.isFinite())
        assertFalse(e.snapshot().currentSpeedMps.isNaN())
    }
}
