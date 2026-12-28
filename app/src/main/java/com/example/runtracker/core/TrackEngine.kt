package com.example.runtracker.core

/**
 * Turns raw GPS fixes into a clean route and live stats.
 * Pure Kotlin: no Android types, so it is fully unit-tested on the JVM.
 * Time values are monotonic milliseconds supplied by the caller.
 */
class TrackEngine(
    private val config: TrackConfig = TrackConfig(),
    private val weightKg: Double = 70.0,
) {
    var state: RunState = RunState.IDLE
        private set
    var autoPaused: Boolean = false
        private set
    /** When false, slow or still fixes never auto-pause the clock. */
    var autoPauseEnabled: Boolean = true

    private val points = ArrayList<RoutePoint>()
    private val splits = ArrayList<SplitInfo>()
    private val window = ArrayDeque<Pair<Long, Double>>() // (activeMs, distanceM)

    private var activeMs = 0L
    private var lastTickMs: Long? = null
    private var distanceM = 0.0
    private var maxSpeed = 0.0
    private var elevGain = 0.0
    private var elevAnchor: Double? = null
    private var lastMoveActive = 0L
    private var lastMoveDist = 0.0
    private var lastSplitActive = 0L
    private var nextSplitKm = 1
    private var stillSinceMs: Long? = null
    private var lastSpeed = 0.0
    private var lastAccuracy: Float? = null
    private var livePos: Pair<Double, Double>? = null
    private var anchorLat: Double? = null
    private var anchorLon: Double? = null
    private var anchorTimeMs: Long? = null

    fun start(nowMs: Long) {
        if (state != RunState.IDLE) return
        state = RunState.RUNNING
        lastTickMs = nowMs
    }

    fun pause(nowMs: Long) {
        if (state != RunState.RUNNING) return
        tick(nowMs)
        state = RunState.PAUSED
        lastTickMs = null
        stillSinceMs = null
        lastSpeed = 0.0
    }

    fun resume(nowMs: Long) {
        if (state != RunState.PAUSED) return
        state = RunState.RUNNING
        lastTickMs = nowMs
        stillSinceMs = null
    }

    fun stop(nowMs: Long) {
        if (state != RunState.RUNNING && state != RunState.PAUSED) return
        tick(nowMs)
        state = RunState.FINISHED
        lastTickMs = null
        lastSpeed = 0.0
    }

    /** Adds active time since the last tick. Auto-paused and manually paused time is not counted. */
    fun tick(nowMs: Long) {
        val last = lastTickMs ?: return
        if (state != RunState.RUNNING) return
        if (!autoPaused) activeMs += (nowMs - last).coerceAtLeast(0L)
        lastTickMs = nowMs
    }

    /** Feeds one fix. Returns events such as a finished kilometre or auto-pause changes. */
    fun onSample(s: RawSample): List<EngineEvent> {
        lastAccuracy = s.accuracyM
        if (state != RunState.RUNNING) return emptyList()
        tick(s.timeMs)
        val events = ArrayList<EngineEvent>()
        if (!s.accuracyM.isFinite() || s.accuracyM > config.maxAccuracyM) return events

        val aLat = anchorLat
        val aLon = anchorLon
        val aT = anchorTimeMs
        if (aLat == null || aLon == null || aT == null) {
            setAnchor(s.lat, s.lon, s.timeMs)
            livePos = s.lat to s.lon
            if (!autoPaused) addPoint(s.lat, s.lon, s.altM, s.wallMs, s.accuracyM, 0.0)
            return events
        }

        val dtS = (s.timeMs - aT) / 1000.0
        if (dtS <= 0.0) return events
        val rawD = haversineM(aLat, aLon, s.lat, s.lon)
        if (rawD / dtS > config.maxSpeedMps) return events // GPS jump

        val alpha = when {
            s.accuracyM <= 8f -> 0.7
            s.accuracyM <= 15f -> 0.5
            else -> 0.35
        }
        val nLat = aLat + alpha * (s.lat - aLat)
        val nLon = aLon + alpha * (s.lon - aLon)
        val moved = haversineM(aLat, aLon, nLat, nLon)
        val speed = s.speedMps?.toDouble()?.takeIf { it.isFinite() && it >= 0.0 } ?: (moved / dtS)
        lastSpeed = speed
        livePos = nLat to nLon
        updateAutoPause(speed, s.timeMs, events)

        if (moved < config.minMoveM) return events
        setAnchor(nLat, nLon, s.timeMs)
        if (autoPaused) return events

        val prevDist = lastMoveDist
        val prevActive = lastMoveActive
        distanceM += moved
        if (speed > maxSpeed) maxSpeed = speed
        applyElevation(s.altM)
        checkSplits(prevDist, prevActive, events)
        lastMoveDist = distanceM
        lastMoveActive = activeMs
        addPoint(nLat, nLon, s.altM, s.wallMs, s.accuracyM, speed)
        return events
    }

    private fun setAnchor(lat: Double, lon: Double, t: Long) {
        anchorLat = lat
        anchorLon = lon
        anchorTimeMs = t
    }

    private fun updateAutoPause(speed: Double, timeMs: Long, events: MutableList<EngineEvent>) {
        if (!autoPauseEnabled) {
            if (autoPaused) {
                autoPaused = false
                events.add(EngineEvent.AutoResumed)
            }
            return
        }
        if (speed >= config.resumeSpeedMps) {
            stillSinceMs = null
            if (autoPaused) {
                autoPaused = false
                events.add(EngineEvent.AutoResumed)
            }
        } else if (speed < config.pauseSpeedMps) {
            val since = stillSinceMs ?: timeMs.also { stillSinceMs = it }
            if (!autoPaused && timeMs - since >= config.stillMs) {
                autoPaused = true
                events.add(EngineEvent.AutoPaused)
            }
        }
    }

    private fun applyElevation(alt: Double?) {
        if (alt == null || !alt.isFinite()) return
        val anchor = elevAnchor
        if (anchor == null) {
            elevAnchor = alt
            return
        }
        when {
            alt >= anchor + config.elevationNoiseM -> {
                elevGain += alt - anchor
                elevAnchor = alt
            }
            alt < anchor -> elevAnchor = alt
        }
    }

    private fun checkSplits(prevDist: Double, prevActive: Long, events: MutableList<EngineEvent>) {
        while (distanceM >= nextSplitKm * 1000.0) {
            val target = nextSplitKm * 1000.0
            val span = distanceM - prevDist
            val frac = if (span > 0.0) ((target - prevDist) / span).coerceIn(0.0, 1.0) else 1.0
            val splitAt = prevActive + (frac * (activeMs - prevActive)).toLong()
            val dur = (splitAt - lastSplitActive).coerceAtLeast(0L)
            val info = SplitInfo(nextSplitKm, dur, dur / 1000.0)
            splits.add(info)
            events.add(EngineEvent.SplitReached(info))
            lastSplitActive = splitAt
            nextSplitKm++
        }
    }

    private fun addPoint(lat: Double, lon: Double, alt: Double?, wallMs: Long, acc: Float, speed: Double) {
        points.add(RoutePoint(lat, lon, alt, wallMs, acc, speed, activeMs))
        window.addLast(activeMs to distanceM)
        trimWindow()
    }

    private fun trimWindow() {
        while (window.size > 1 && activeMs - window[1].first >= config.paceWindowMs) window.removeFirst()
    }

    private fun currentPace(): Double? {
        val base = window.firstOrNull() ?: return null
        val dt = activeMs - base.first
        if (dt < 5_000L) return null
        return paceSecPerKm(dt, distanceM - base.second)
    }

    fun routeCount(): Int = points.size

    /** Route points recorded so far (already filtered and smoothed). */
    fun route(): List<RoutePoint> = points.toList()

    fun snapshot(): LiveStats {
        val avgSpeed = if (activeMs > 0L) distanceM / (activeMs / 1000.0) else 0.0
        return LiveStats(
            state = state,
            autoPaused = autoPaused,
            distanceM = distanceM,
            durationMs = activeMs,
            avgPaceSecPerKm = paceSecPerKm(activeMs, distanceM),
            currentPaceSecPerKm = currentPace(),
            currentSpeedMps = if (state == RunState.RUNNING && !autoPaused) lastSpeed else 0.0,
            avgSpeedMps = avgSpeed,
            maxSpeedMps = maxSpeed,
            elevationGainM = elevGain,
            calories = estimateCalories(distanceM, activeMs, weightKg),
            splits = splits.toList(),
            lastAccuracyM = lastAccuracy,
            livePosition = livePos,
        )
    }

    /**
     * Rebuilds totals from a saved route after the service was restarted.
     * The engine comes back paused so the user decides when to resume.
     */
    fun restore(saved: List<RoutePoint>) {
        points.clear(); splits.clear(); window.clear()
        activeMs = 0L; distanceM = 0.0; maxSpeed = 0.0; elevGain = 0.0; elevAnchor = null
        lastMoveActive = 0L; lastMoveDist = 0.0; lastSplitActive = 0L; nextSplitKm = 1
        lastTickMs = null; stillSinceMs = null; autoPaused = false
        var prev: RoutePoint? = null
        val sink = ArrayList<EngineEvent>()
        for (p in saved) {
            activeMs = p.durationMs
            if (prev != null) {
                distanceM += haversineM(prev.lat, prev.lon, p.lat, p.lon)
                if (p.speedMps > maxSpeed) maxSpeed = p.speedMps
            }
            applyElevation(p.altM)
            checkSplits(lastMoveDist, lastMoveActive, sink)
            lastMoveDist = distanceM
            lastMoveActive = activeMs
            points.add(p)
            window.addLast(activeMs to distanceM)
            trimWindow()
            prev = p
        }
        sink.clear()
        anchorLat = null
        anchorLon = null
        anchorTimeMs = null
        livePos = prev?.let { it.lat to it.lon }
        lastSpeed = 0.0
        state = RunState.PAUSED
    }
}
