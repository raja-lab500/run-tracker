package com.example.runtracker.tracking

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import com.example.runtracker.core.EngineEvent
import com.example.runtracker.core.RawSample
import com.example.runtracker.core.RoutePoint
import com.example.runtracker.core.RunState
import com.example.runtracker.core.TrackConfig
import com.example.runtracker.core.TrackEngine
import com.example.runtracker.core.formatDistance
import com.example.runtracker.core.formatDuration
import com.example.runtracker.core.distanceUnit
import com.example.runtracker.data.Repository
import com.example.runtracker.data.totalsFor
import com.example.runtracker.R
import com.example.runtracker.ui.VoiceCoach
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Foreground service that records a run. Keeps running with the screen off.
 * Route points are written to the database as they arrive.
 */
class RunService : Service() {
    companion object {
        const val ACTION_START = "com.example.runtracker.action.START"
        const val ACTION_PAUSE = "com.example.runtracker.action.PAUSE"
        const val ACTION_RESUME = "com.example.runtracker.action.RESUME"
        const val ACTION_STOP = "com.example.runtracker.action.STOP"
        const val ACTION_RECOVER = "com.example.runtracker.action.RECOVER"
        const val ACTION_DISCARD = "com.example.runtracker.action.DISCARD"
        private const val TICK_MS = 1000L
        private const val SAVE_EVERY_MS = 10_000L

        fun send(context: Context, action: String) {
            val intent = Intent(context, RunService::class.java).setAction(action)
            context.startForegroundService(intent)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var repo: Repository
    private var engine: TrackEngine? = null
    private var runId: Long? = null
    private var startWallMs = 0L
    private var persisted = 0
    private val flushMutex = Mutex()
    private var lastSaveMs = 0L
    private var feed: LocationFeed? = null
    private var voice: VoiceCoach? = null
    private var finishing = false

    private val ticker = object : Runnable {
        override fun run() {
            val e = engine ?: return
            e.tick(SystemClock.elapsedRealtime())
            publish()
            val now = SystemClock.elapsedRealtime()
            if (now - lastSaveMs >= SAVE_EVERY_MS) {
                lastSaveMs = now
                val id = runId
                if (id != null) scope.launch { repo.saveProgress(id, e.snapshot()) }
            }
            if (e.state == RunState.RUNNING) handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        repo = Repository(this)
        Channels.ensure(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Channels.ensure(this)
        // Promote to foreground first: Android kills a service started with startForegroundService
        // that stops without calling startForeground.
        try {
            goForeground()
        } catch (e: SecurityException) {
            RunHub.update { it.copy(message = getString(R.string.run_error_permission)) }
            stopSelfNow()
            return START_NOT_STICKY
        } catch (e: IllegalStateException) {
            stopSelfNow()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_START && engine == null && !LocationFeed(this) { }.hasPermission()) {
            RunHub.update { it.copy(message = getString(R.string.run_error_permission)) }
            stopSelfNow()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_START -> startRun()
            ACTION_PAUSE -> pauseRun()
            ACTION_RESUME -> resumeRun()
            ACTION_STOP -> stopRun()
            ACTION_DISCARD -> discardRun()
            ACTION_RECOVER -> recoverRun()
            else -> if (engine == null) stopSelfNow()
        }
        return START_NOT_STICKY
    }

    private fun goForeground() {
        val notif = RunNotifications.build(
            this,
            getString(R.string.app_name),
            getString(R.string.run_starting),
            paused = engine?.state == RunState.PAUSED,
        )
        ServiceCompat.startForeground(this, RunNotifications.RUN_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    }

    private fun startRun() {
        if (engine != null) return
        feed = LocationFeed(this) { onSample(it) }
        if (feed?.hasPermission() != true) {
            RunHub.update { it.copy(message = getString(R.string.run_error_permission)) }
            stopSelfNow()
            return
        }
        val settings = repo.settings.state.value
        startWallMs = System.currentTimeMillis()
        val e = TrackEngine(TrackConfig(), settings.weightKg)
        e.autoPauseEnabled = settings.autoPause
        engine = e
        voice = if (settings.voiceCoaching) VoiceCoach(this) else null
        e.start(SystemClock.elapsedRealtime())
        scope.launch {
            val id = repo.createRun(startWallMs, settings.weightKg)
            runId = id
            RunHub.update { it.copy(runId = id, state = RunState.RUNNING, route = emptyList(), message = null) }
            if (feed?.start() != true) {
                RunHub.update { it.copy(message = getString(R.string.run_error_gps)) }
            }
            lastSaveMs = SystemClock.elapsedRealtime()
            publish()
            handler.removeCallbacks(ticker)
            handler.postDelayed(ticker, TICK_MS)
        }
    }

    private fun recoverRun(autoResume: Boolean = false) {
        if (engine != null) return
        scope.launch {
            val id = repo.activeRunId()
            if (id == null) {
                stopSelfNow()
                return@launch
            }
            val settings = repo.settings.state.value
            val saved = repo.route(id)
            val e = TrackEngine(TrackConfig(), settings.weightKg)
            e.autoPauseEnabled = settings.autoPause
            e.restore(saved)
            engine = e
            runId = id
            persisted = saved.size
            startWallMs = repo.run(id)?.startWallMs ?: System.currentTimeMillis()
            feed = LocationFeed(this@RunService) { onSample(it) }
            voice = if (settings.voiceCoaching) VoiceCoach(this@RunService) else null
            if (autoResume) {
                if (feed?.start() != true) {
                    RunHub.update { it.copy(message = getString(R.string.run_error_gps)) }
                }
                e.resume(SystemClock.elapsedRealtime())
                lastSaveMs = SystemClock.elapsedRealtime()
                handler.removeCallbacks(ticker)
                handler.postDelayed(ticker, TICK_MS)
            }
            publish()
        }
    }

    private fun pauseRun() {
        val e = engine ?: return
        e.pause(SystemClock.elapsedRealtime())
        feed?.stop()
        handler.removeCallbacks(ticker)
        publish()
    }

    private fun resumeRun() {
        val e = engine ?: run {
            recoverRun(autoResume = true)
            return
        }
        if (e.state != RunState.PAUSED) return
        if (feed?.start() != true) {
            RunHub.update { it.copy(message = getString(R.string.run_error_gps)) }
        }
        e.resume(SystemClock.elapsedRealtime())
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, TICK_MS)
        publish()
    }

    private fun stopRun() {
        val e = engine ?: return stopSelfNow()
        if (finishing) return
        finishing = true
        e.stop(SystemClock.elapsedRealtime())
        feed?.stop()
        handler.removeCallbacks(ticker)
        val id = runId
        scope.launch {
            if (id != null) {
                flushPoints(id, e)
                repo.finishRun(id, e.snapshot(), System.currentTimeMillis())
                RunHub.update { it.copy(state = RunState.FINISHED, stats = e.snapshot(), lastFinishedId = id) }
            }
            voice?.shutdown()
            voice = null
            stopSelfNow()
        }
    }

    /** Throws away a very short run: removes it from the history and resets the Run screen. */
    private fun discardRun() {
        val e = engine ?: return stopSelfNow()
        if (finishing) return
        finishing = true
        e.stop(SystemClock.elapsedRealtime())
        feed?.stop()
        handler.removeCallbacks(ticker)
        val id = runId
        scope.launch {
            if (id != null) repo.deleteRun(id)
            voice?.shutdown()
            voice = null
            RunHub.update {
                it.copy(
                    runId = null,
                    state = RunState.IDLE,
                    stats = null,
                    route = emptyList(),
                    lastFinishedId = null,
                    message = getString(R.string.run_discarded),
                )
            }
            stopSelfNow()
        }
    }

    private fun onSample(sample: RawSample) {
        GpsHub.onRaw(sample)
        val e = engine ?: return
        val events = e.onSample(sample)
        val id = runId
        if (id != null) {
            scope.launch { flushPoints(id, e) }
        }
        for (ev in events) {
            when (ev) {
                is EngineEvent.SplitReached -> {
                    val s = ev.split
                    val text = getString(R.string.split_announce, s.km, formatDuration(s.durationMs))
                    voice?.speak(text)
                    RunHub.update {
                        it.copy(splitNotice = text, splitNoticeId = it.splitNoticeId + 1)
                    }
                }
                EngineEvent.AutoPaused, EngineEvent.AutoResumed -> Unit
            }
        }
        publish()
    }

    private suspend fun flushPoints(id: Long, e: TrackEngine) {
        flushMutex.withLock {
            val count = e.routeCount()
            if (count <= persisted) return
            val route = e.route()
            val fresh = route.subList(persisted, count).toList()
            repo.appendPoints(id, fresh)
            persisted = count
        }
    }

    private fun publish() {
        val e = engine ?: return
        val stats = e.snapshot()
        val route: List<RoutePoint> = if (RunHub.state.value.route.size == e.routeCount()) {
            RunHub.state.value.route
        } else {
            e.route()
        }
        RunHub.update { it.copy(runId = runId, state = e.state, stats = stats, route = route) }
        val settings = repo.settings.state.value
        val dist = formatDistance(stats.distanceM, settings.imperial) + " " + distanceUnit(settings.imperial)
        val title = when {
            stats.autoPaused -> getString(R.string.run_auto_paused)
            e.state == RunState.PAUSED -> getString(R.string.run_paused)
            else -> formatDuration(stats.durationMs)
        }
        val text = getString(R.string.run_notif_text, dist, formatDuration(stats.durationMs))
        if (e.state == RunState.RUNNING || e.state == RunState.PAUSED) {
            val notif = RunNotifications.build(this, title, text, paused = e.state == RunState.PAUSED)
            getSystemService(android.app.NotificationManager::class.java)
                ?.notify(RunNotifications.RUN_ID, notif)
        }
    }

    private fun stopSelfNow() {
        handler.removeCallbacks(ticker)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        feed?.stop()
        voice?.shutdown()
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        super.onDestroy()
    }
}
