package com.example.runtracker.net

import com.example.runtracker.core.MAX_STOPS
import com.example.runtracker.core.MapPoint
import com.example.runtracker.core.Place
import com.example.runtracker.core.RoutedLine
import com.example.runtracker.core.YOUR_LOCATION
import com.example.runtracker.core.footRouteUrl
import com.example.runtracker.core.loopAccepted
import com.example.runtracker.core.loopWaypoints
import com.example.runtracker.core.nominatimUrl
import com.example.runtracker.core.parseFootRoutes
import com.example.runtracker.core.parseNominatim
import com.example.runtracker.core.parsePhoton
import com.example.runtracker.core.photonUrl
import com.example.runtracker.core.polylineM
import com.example.runtracker.core.rescaleLoopTarget
import com.example.runtracker.core.swapEndpoints
import com.example.runtracker.ui.map.MAP_USER_AGENT
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The route the member is planning. [from] null means the current GPS fix. [to] null with
 * [loopKm] set means a loop back to the start. [routes] holds up to three options from the router,
 * and [selected] is the one drawn in strong cyan. [routed] is false when only a straight line
 * could be drawn.
 */
data class PlannedRoute(
    val from: Place?,
    val to: Place?,
    val stops: List<Place>,
    val routes: List<RoutedLine>,
    val selected: Int = 0,
    val routed: Boolean = true,
    val loopKm: Double? = null,
) {
    val line: RoutedLine? get() = routes.getOrNull(selected)
    val points: List<MapPoint> get() = line?.points ?: emptyList()
    val distanceM: Double get() = line?.distanceM ?: 0.0
    val destination: MapPoint? get() = to?.point
}

data class RoutePlanState(
    val planned: PlannedRoute? = null,
    val busy: Boolean = false,
    val message: String? = null,
    val results: List<Place> = emptyList(),
    val searching: Boolean = false,
    val walk: Boolean = false,
    val paceOverrideSecPerKm: Double? = null,
    val addingStops: Boolean = false,
    val pickingOnMap: Boolean = false,
)

/**
 * Plans routes and runs place search. Every network or reply problem becomes a short message
 * in [state]; nothing here throws to the screen.
 */
object RoutePlanner {
    private val _state = MutableStateFlow(RoutePlanState())
    val state: StateFlow<RoutePlanState> = _state.asStateFlow()

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    /** Search services are asked at most once per second. This lock keeps every search within that. */
    private val searchLock = Mutex()
    private var lastSearchMs = 0L

    val WAIT_FIX = "Waiting for a GPS fix. Stand still outside for a moment, then try again."
    val STRAIGHT_NOTE =
        "No walking route came back, so this is a straight line. Check your internet. Routes can be wrong on small lanes."
    val ROUTE_OFFLINE = "Could not reach the route service. Check your internet connection and try again."
    val SEARCH_OFFLINE = "Search needs an internet connection. Check your signal and try again."
    val NO_PLACES = "No places found for that. Try a street name or a town."
    val NEED_DESTINATION = "Pick a destination first."
    val STOPS_FULL = "You can add up to $MAX_STOPS stops."
    val NO_SAVE = "Pick a destination first, then save the route."

    /**
     * Plans a walk through the start, any stops and the end. Asks the router for up to three
     * alternatives. Falls back to a straight line through the same points, with a note.
     */
    suspend fun planRoute(fix: MapPoint?, from: Place?, to: Place?, stops: List<Place>) {
        if (to == null) {
            _state.update { it.copy(planned = null, busy = false, message = null) }
            return
        }
        val start = from?.point ?: fix
        if (start == null) {
            _state.update {
                it.copy(
                    planned = PlannedRoute(from, to, stops, emptyList(), routed = false),
                    busy = false,
                    message = WAIT_FIX,
                    results = emptyList(),
                )
            }
            return
        }
        _state.update { it.copy(busy = true, message = null, results = emptyList()) }
        val waypoints = listOf(start) + stops.map { it.point } + to.point
        val body = fetch(footRouteUrl(waypoints, alternatives = true))
        val routes = body?.let { parseFootRoutes(it) }.orEmpty()
        val planned = if (routes.isNotEmpty()) {
            PlannedRoute(from, to, stops, routes, selected = 0, routed = true)
        } else {
            PlannedRoute(
                from, to, stops,
                listOf(RoutedLine(waypoints, polylineM(waypoints), 0.0)),
                selected = 0, routed = false,
            )
        }
        _state.update {
            it.copy(
                planned = planned,
                busy = false,
                message = if (routes.isNotEmpty()) null else STRAIGHT_NOTE,
            )
        }
    }

    /** Keeps the start and stops, and sets a new end. Used by search picks and map presses. */
    suspend fun setDestination(fix: MapPoint?, place: Place) {
        val p = _state.value.planned
        _state.update { it.copy(pickingOnMap = false, addingStops = false) }
        planRoute(fix, p?.from, place, p?.stops.orEmpty())
    }

    /**
     * A press on the map. A tap only does something while "Choose on map" or "Add stops" is on;
     * a long press sets the destination (or adds a stop while adding stops).
     */
    suspend fun mapPress(fix: MapPoint?, p: MapPoint, tap: Boolean) {
        val s = _state.value
        val planned = s.planned
        when {
            s.addingStops && planned?.to != null -> addStop(fix, Place("Dropped pin", p))
            tap && !s.pickingOnMap -> return
            else -> setDestination(fix, Place("Dropped pin", p))
        }
    }

    /** Sets the start to a searched place. Needs a destination; the stops and end are kept. */
    suspend fun setStart(fix: MapPoint?, place: Place) {
        val p = _state.value.planned ?: run {
            _state.update { it.copy(message = NEED_DESTINATION) }
            return
        }
        val end = p.to ?: run {
            _state.update { it.copy(message = NEED_DESTINATION) }
            return
        }
        planRoute(fix, place, end, p.stops)
    }

    /** Goes back to the current location as the start. */
    suspend fun useCurrentStart(fix: MapPoint?) {
        val p = _state.value.planned ?: return
        val end = p.to ?: return
        planRoute(fix, null, end, p.stops)
    }

    /** Adds a stop before the end, up to [MAX_STOPS]. */
    suspend fun addStop(fix: MapPoint?, place: Place) {
        val p = _state.value.planned
        val end = p?.to
        if (p == null || end == null) {
            _state.update { it.copy(message = NEED_DESTINATION) }
            return
        }
        if (p.stops.size >= MAX_STOPS) {
            _state.update { it.copy(message = STOPS_FULL) }
            return
        }
        planRoute(fix, p.from, end, p.stops + place)
    }

    suspend fun removeStop(fix: MapPoint?, index: Int) {
        val p = _state.value.planned ?: return
        val end = p.to ?: return
        if (index !in p.stops.indices) return
        planRoute(fix, p.from, end, p.stops.filterIndexed { i, _ -> i != index })
    }

    /** Swaps start and end. Stops run in the opposite order. */
    suspend fun swap(fix: MapPoint?) {
        val p = _state.value.planned ?: return
        val pair = swapEndpoints(p.from, p.to, fix) ?: return
        planRoute(fix, pair.first, pair.second, p.stops.reversed())
    }

    /** Picks one of the router's routes to draw in strong cyan. */
    fun selectRoute(index: Int) {
        _state.update { st ->
            val p = st.planned ?: return@update st
            if (p.routes.isEmpty()) return@update st
            st.copy(planned = p.copy(selected = index.coerceIn(0, p.routes.lastIndex)))
        }
    }

    /** Plans a loop of about [km] that starts and ends at [from]. Accepts a result within the
     * tolerance; otherwise rescales the circle once and tries again. */
    suspend fun planLoop(from: MapPoint?, km: Double) {
        if (from == null) {
            _state.update { it.copy(message = WAIT_FIX) }
            return
        }
        _state.update { it.copy(busy = true, message = null, results = emptyList()) }
        val target = km * 1000.0
        var ask = target
        var found: RoutedLine? = null
        var reachable = true
        for (attempt in 0..1) {
            val waypoints = loopWaypoints(from, ask, count = if (km <= 2.0) 2 else 3)
            val body = fetch(footRouteUrl(listOf(from) + waypoints + listOf(from)))
            if (body == null) {
                reachable = false
                break
            }
            val line = parseFootRoutes(body).firstOrNull() ?: break
            if (loopAccepted(line.distanceM, target)) {
                found = line
                break
            }
            ask = rescaleLoopTarget(ask, target, line.distanceM)
        }
        val done = found
        if (done == null) {
            val msg = if (!reachable) ROUTE_OFFLINE
            else "Could not make a loop of about ${km.toInt()} km from here. Try another distance, or try again in a moment."
            _state.update { it.copy(busy = false, message = msg) }
            return
        }
        _state.update {
            it.copy(
                planned = PlannedRoute(null, null, emptyList(), listOf(done), 0, true, loopKm = km),
                busy = false,
                message = null,
            )
        }
    }

    /**
     * Looks up a place name. Nominatim first; Photon when Nominatim does not answer with a success
     * code. At most one lookup per second.
     */
    suspend fun search(query: String) {
        val q = query.trim()
        if (q.length < 3) {
            _state.update { it.copy(results = emptyList(), searching = false, message = null) }
            return
        }
        _state.update { it.copy(searching = true, message = null) }
        val places: List<Place>? = searchLock.withLock {
            val wait = 1000L - (System.currentTimeMillis() - lastSearchMs)
            if (wait > 0) delay(wait)
            val nominatim = fetch(nominatimUrl(q))
            val result = if (nominatim != null) {
                parseNominatim(nominatim)
            } else {
                fetch(photonUrl(q))?.let { parsePhoton(it) }
            }
            lastSearchMs = System.currentTimeMillis()
            result
        }
        if (places == null) {
            _state.update { it.copy(searching = false, results = emptyList(), message = SEARCH_OFFLINE) }
            return
        }
        _state.update {
            it.copy(
                searching = false,
                results = places,
                message = if (places.isEmpty()) NO_PLACES else null,
            )
        }
    }

    /** Places the member can save: start, stops and end. Null when there is no end yet. */
    fun savedPlaces(fix: MapPoint?): List<Place>? {
        val p = _state.value.planned ?: return null
        val end = p.to ?: return null
        val start = p.from ?: fix?.let { Place(YOUR_LOCATION, it) } ?: return null
        return listOf(start) + p.stops + end
    }

    /** Loads a saved route. A first place named "Your location" means the current fix. */
    suspend fun planSaved(fix: MapPoint?, places: List<Place>) {
        if (places.size < 2) {
            _state.update { it.copy(message = NO_SAVE) }
            return
        }
        val first = places.first()
        val from = if (first.name == YOUR_LOCATION) null else first
        planRoute(fix, from, places.last(), places.subList(1, places.size - 1))
    }

    fun setWalk(walk: Boolean) = _state.update { it.copy(walk = walk) }

    fun setPaceOverride(secPerKm: Double?) = _state.update { it.copy(paceOverrideSecPerKm = secPerKm) }

    fun setAddingStops(on: Boolean) = _state.update { it.copy(addingStops = on, pickingOnMap = false) }

    fun setPickingOnMap(on: Boolean) = _state.update { it.copy(pickingOnMap = on, addingStops = false) }

    fun clearResults() {
        _state.update { it.copy(results = emptyList(), searching = false) }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    /** Removes the route, stops, pins and messages. Keeps the walk and pace settings. */
    fun clear() {
        _state.update {
            RoutePlanState(walk = it.walk, paceOverrideSecPerKm = it.paceOverrideSecPerKm)
        }
    }

    /** GET request with the app's identifying User-Agent. Returns null on any failure. */
    private suspend fun fetch(url: String): String? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", MAP_USER_AGENT)
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
        } catch (e: Exception) {
            null
        }
    }
}
