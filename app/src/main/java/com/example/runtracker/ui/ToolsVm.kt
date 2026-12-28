package com.example.runtracker.ui

import android.app.Application
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import com.example.runtracker.core.Countdown
import com.example.runtracker.core.ElapsedClock
import com.example.runtracker.core.IntervalPlan
import com.example.runtracker.core.PhaseKind
import com.example.runtracker.timer.TimerScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Stopwatch, countdown and interval timer. Survives rotation because it lives in a ViewModel. */
class ToolsVm(app: Application) : AndroidViewModel(app) {
    private val context = app

    // Stopwatch
    val swClock = ElapsedClock()
    private val _laps = MutableStateFlow<List<Long>>(emptyList())
    val laps: StateFlow<List<Long>> = _laps.asStateFlow()

    // Countdown
    private val _countdown = MutableStateFlow(Countdown(5 * 60_000L))
    val countdown: StateFlow<Countdown> = _countdown.asStateFlow()

    // Interval
    private val _plan = MutableStateFlow(IntervalPlan(workSec = 30, restSec = 30, rounds = 8))
    val plan: StateFlow<IntervalPlan> = _plan.asStateFlow()
    val intervalClock = ElapsedClock()

    private var toneInitialized = false
    private var toneInst: ToneGenerator? = null
    private var voiceInst: VoiceCoach? = null

    private fun getTone(): ToneGenerator? {
        if (!toneInitialized) {
            toneInitialized = true
            toneInst = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 80) }.getOrNull()
        }
        return toneInst
    }

    private fun getVoice(): VoiceCoach = voiceInst ?: VoiceCoach(context).also { voiceInst = it }

    fun now(): Long = SystemClock.elapsedRealtime()

    // ---- stopwatch
    fun swToggle() {
        val t = now()
        if (swClock.isRunning) swClock.pause(t) else swClock.start(t)
    }

    fun swLap() {
        _laps.value = _laps.value + swClock.elapsed(now())
    }

    fun swReset() {
        swClock.reset()
        _laps.value = emptyList()
    }

    // ---- countdown
    fun cdSetMinutes(minutes: Int) {
        if (_countdown.value.isRunning) return
        _countdown.value = Countdown(minutes.coerceIn(1, 180) * 60_000L)
    }

    fun cdToggle() {
        val c = _countdown.value
        val t = now()
        if (c.isRunning) {
            c.pause(t)
            TimerScheduler.cancel(context)
        } else {
            val fresh = if (c.isFinished(t)) Countdown(c.totalMs) else c
            fresh.start(t)
            _countdown.value = fresh
            val remaining = fresh.remaining(t)
            TimerScheduler.schedule(
                context,
                listOf(Triple(System.currentTimeMillis() + remaining, "Countdown", "Time is up")),
            )
        }
    }

    fun cdReset() {
        TimerScheduler.cancel(context)
        _countdown.value = Countdown(_countdown.value.totalMs)
    }

    // ---- interval
    fun ivSet(work: Int? = null, rest: Int? = null, rounds: Int? = null) {
        if (intervalClock.isRunning) return
        val p = _plan.value
        _plan.value = IntervalPlan(
            workSec = (work ?: p.workSec).coerceIn(5, 600),
            restSec = (rest ?: p.restSec).coerceIn(0, 600),
            rounds = (rounds ?: p.rounds).coerceIn(1, 30),
        )
    }

    fun ivToggle() {
        val t = now()
        if (intervalClock.isRunning) {
            intervalClock.pause(t)
            TimerScheduler.cancel(context)
        } else {
            intervalClock.start(t)
            scheduleIntervalAlerts()
        }
    }

    fun ivReset() {
        TimerScheduler.cancel(context)
        intervalClock.reset()
    }

    /** Schedules a wall-clock alert for every phase boundary still ahead, so alerts fire with the screen off. */
    private fun scheduleIntervalAlerts() {
        val t = now()
        val elapsed = intervalClock.elapsed(t)
        val wallNow = System.currentTimeMillis()
        val plan = _plan.value
        val alerts = plan.phases.filter { it.startMs > elapsed }.map { ph ->
            val label = if (ph.kind == PhaseKind.WORK) "Work" else "Rest"
            Triple(wallNow + (ph.startMs - elapsed), label, "Round ${ph.round} of ${plan.rounds}")
        }.toMutableList()
        alerts.add(Triple(wallNow + (plan.totalMs - elapsed), "Intervals done", "Great work"))
        TimerScheduler.schedule(context, alerts)
    }

    /** Short beep, plus spoken cue when voice coaching is on. */
    fun cuePhase(kind: PhaseKind, spoken: Boolean) {
        getTone()?.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 350)
        if (spoken) getVoice().speak(if (kind == PhaseKind.WORK) "Work" else "Rest")
    }

    fun cueDone(spoken: Boolean) {
        getTone()?.startTone(android.media.ToneGenerator.TONE_PROP_ACK, 600)
        if (spoken) getVoice().speak("Intervals done")
    }

    override fun onCleared() {
        toneInst?.release()
        toneInst = null
        voiceInst?.shutdown()
        voiceInst = null
        super.onCleared()
    }
}
