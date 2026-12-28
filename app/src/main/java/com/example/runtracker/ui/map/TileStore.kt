package com.example.runtracker.ui.map

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.runtracker.core.MapDiagnostics
import com.example.runtracker.core.OFFLINE_DELAY_MS
import com.example.runtracker.core.OFFLINE_PARALLEL_DOWNLOADS
import com.example.runtracker.core.TileSourceSpec
import com.example.runtracker.core.coordFor
import com.example.runtracker.core.tileRange
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/** Bump this when the tile sources change. Older tile caches (for example the watermarked CARTO tiles) are then removed once. */
private const val TILE_CACHE_VERSION = "esri-osm-1"

/** Sets up the tile caches and the saved-area list. Safe to call again. */
object MapStorage {
    @Synchronized
    fun init(context: Context) {
        migrateTileCache(context)
        TileStore.attach(context.cacheDir)
        OfflineAreaStore.attach(context.filesDir)
        MapDiagnostics.init(context.filesDir)
    }

    /** Removes tiles and saved areas from an older tile source set, once per version. */
    private fun migrateTileCache(context: Context) {
        runCatching {
            val marker = File(context.filesDir, "tile-cache-version.txt")
            if (marker.isFile && marker.readText().trim() == TILE_CACHE_VERSION) return
            File(context.cacheDir, "map-tiles").deleteRecursively()
            File(context.filesDir, "map-offline").deleteRecursively()
            File(context.filesDir, "offline-areas.json").delete()
            marker.writeText(TILE_CACHE_VERSION)
        }
    }
}

/** A tile found in memory, with the source it came from, so the drawing can pick the right colour filter. */
class TileHit(val bitmap: ImageBitmap, val source: TileSourceSpec)

/**
 * Memory and disk tile cache for the built-in map. Tiles come from memory first, then saved
 * offline areas, then the disk cache, then the network. Network failures never throw to the UI.
 */
object TileStore {
    private const val RETRY_AFTER_MS = 30_000L
    private const val PARALLEL_FETCHES = 4

    private val memory = object : LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 8 / 1024).toInt(),
    ) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = max(1, value.width * value.height * 4 / 1024)
    }

    private val failedAt = ConcurrentHashMap<String, Long>()
    private val inFlight: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val gate = Semaphore(PARALLEL_FETCHES)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _tick = MutableStateFlow(0)

    /** Goes up each time a tile arrives, so the map redraws. */
    val tick: StateFlow<Int> = _tick.asStateFlow()

    private val _offline = MutableStateFlow(false)

    /** True when the last network request failed because there was no connection. */
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    private lateinit var cacheRoot: File

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", MAP_USER_AGENT).build())
            }
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    @Synchronized
    fun attach(cacheDir: File) {
        if (::cacheRoot.isInitialized) return
        cacheRoot = File(cacheDir, "map-tiles")
    }

    private fun key(sourceId: String, z: Int, x: Int, y: Int): String = "$sourceId/$z/$x/$y"

    /**
     * A tile already in memory for this exact view, from the first source that has it. Sources
     * that stop at a lower zoom are skipped here; the drawing then reuses a parent tile instead.
     * Never does disk or network work.
     */
    fun peek(sources: List<TileSourceSpec>, z: Int, x: Int, y: Int): TileHit? {
        for (s in sources) {
            if (z > s.maxZoom) continue
            val bmp = memory.get(key(s.id, z, x, y))
            if (bmp != null) return TileHit(bmp, s)
        }
        return null
    }

    /** Starts loading the tiles a view needs. Tiles already in memory or in flight are skipped. */
    fun request(sources: List<TileSourceSpec>, window: TileWindow) {
        if (sources.isEmpty()) return
        val n = 1 shl window.zoom
        for (ty in window.ty0..window.ty1) {
            for (tx in window.tx0..window.tx1) {
                val x = ((tx % n) + n) % n
                if (sources.any { s ->
                        val (zz, xx, yy) = coordFor(s, window.zoom, x, ty)
                        memory.get(key(s.id, zz, xx, yy)) != null
                    }
                ) continue
                val k = key(sources.first().id, window.zoom, x, ty)
                val failed = failedAt[k]
                if (failed != null && System.currentTimeMillis() - failed < RETRY_AFTER_MS) continue
                if (!inFlight.add(k)) continue
                scope.launch {
                    try {
                        gate.withPermit { loadTile(sources, window.zoom, x, ty) }
                    } finally {
                        inFlight.remove(k)
                    }
                }
            }
        }
    }

    private fun loadTile(sources: List<TileSourceSpec>, z: Int, x: Int, y: Int) {
        val requestKey = key(sources.first().id, z, x, y)
        for (s in sources) {
            val (zz, xx, yy) = coordFor(s, z, x, y)
            val k = key(s.id, zz, xx, yy)
            if (memory.get(k) != null) {
                failedAt.remove(requestKey)
                return
            }
            val fromDisk = decodeIfPresent(OfflineAreaStore.tileFile(s.id, zz, xx, yy))
                ?: decodeIfPresent(diskFile(s.id, zz, xx, yy))
            if (fromDisk != null) {
                memory.put(k, fromDisk)
                failedAt.remove(requestKey)
                bump()
                return
            }
            val bytes = try {
                fetch(s.url(zz, xx, yy))
            } catch (e: IOException) {
                _offline.value = true
                null
            }
            if (bytes != null) {
                val bmp = decodeBytes(bytes)
                if (bmp != null) {
                    writeQuietly(diskFile(s.id, zz, xx, yy), bytes)
                    memory.put(k, bmp)
                    _offline.value = false
                    failedAt.remove(requestKey)
                    bump()
                    return
                }
            }
        }
        failedAt[requestKey] = System.currentTimeMillis()
    }

    /** Downloads one tile into the offline store. Returns false when it could not be fetched. */
    suspend fun downloadTo(source: TileSourceSpec, z: Int, x: Int, y: Int): Boolean {
        val (zz, xx, yy) = coordFor(source, z, x, y)
        val file = OfflineAreaStore.tileFile(source.id, zz, xx, yy)
        if (file.isFile && file.length() > 0L) return true
        repeat(2) { attempt ->
            val bytes = try {
                fetch(source.url(zz, xx, yy))
            } catch (e: IOException) {
                _offline.value = true
                null
            }
            if (bytes != null && isValidTile(bytes)) {
                val saved = runCatching {
                    file.parentFile?.mkdirs()
                    file.writeBytes(bytes)
                }.isSuccess
                if (saved) {
                    _offline.value = false
                    return true
                }
            }
            if (attempt == 0) delay(800)
        }
        return false
    }

    private fun fetch(url: String): ByteArray? {
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            return response.body?.bytes()?.takeIf { it.isNotEmpty() }
        }
    }

    private fun diskFile(sourceId: String, z: Int, x: Int, y: Int): File =
        File(cacheRoot, "$sourceId/$z/$x/$y.tile")

    private fun decodeIfPresent(file: File): ImageBitmap? {
        if (!file.isFile) return null
        val bmp = BitmapFactory.decodeFile(file.path)
        if (bmp == null) runCatching { file.delete() }
        return bmp?.asImageBitmap()
    }

    private fun decodeBytes(bytes: ByteArray): ImageBitmap? =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()

    /** True when the bytes are a real image. Empty or unreadable replies are rejected. */
    private fun isValidTile(bytes: ByteArray): Boolean {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        return opts.outWidth > 0 && opts.outHeight > 0
    }

    private fun writeQuietly(file: File, bytes: ByteArray) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeBytes(bytes)
        }
    }

    private fun bump() {
        _tick.update { it + 1 }
    }
}

/** One saved offline area: a box of tiles for a range of zoom levels from one tile source. */
data class OfflineArea(
    val id: String,
    val name: String,
    val source: String,
    val north: Double,
    val south: Double,
    val west: Double,
    val east: Double,
    val zMin: Int,
    val zMax: Int,
    val total: Long,
    val done: Long,
    val failed: Long,
    val complete: Boolean,
    val createdAt: Long,
) {
    /** True when this area holds the given tile. */
    fun covers(sourceId: String, z: Int, x: Int, y: Int): Boolean {
        if (source != sourceId || z < zMin || z > zMax) return false
        val r = tileRange(north, south, west, east, z)
        if (y < r.yMin || y > r.yMax) return false
        val n = 1 shl z
        val rel = ((x - r.xStart) % n + n) % n
        return rel < r.columns
    }
}

/** The list of saved offline areas, kept in a small JSON file. Tiles live under filesDir. */
object OfflineAreaStore {
    private var root: File? = null
    private var listFile: File? = null
    private val _areas = MutableStateFlow<List<OfflineArea>>(emptyList())

    /** Saved areas, newest last. */
    val areas: StateFlow<List<OfflineArea>> = _areas.asStateFlow()

    @Synchronized
    fun attach(filesDir: File) {
        if (root != null) return
        root = File(filesDir, "map-offline")
        val list = File(filesDir, "offline-areas.json")
        listFile = list
        _areas.value = readAll(list)
    }

    fun tileFile(sourceId: String, z: Int, x: Int, y: Int): File =
        File(File(checkNotNull(root), sourceId), "$z/$x/$y.tile")

    @Synchronized
    fun put(area: OfflineArea) {
        val list = _areas.value.filterNot { it.id == area.id } + area
        write(list)
        _areas.value = list
    }

    @Synchronized
    fun remove(id: String) {
        val list = _areas.value.filterNot { it.id == id }
        write(list)
        _areas.value = list
    }

    /** Removes an area and the tile files no other saved area still needs. */
    fun delete(area: OfflineArea) {
        remove(area.id)
        val remaining = _areas.value
        for (z in area.zMin..area.zMax) {
            val r = tileRange(area.north, area.south, area.west, area.east, z)
            for (y in r.yMin..r.yMax) {
                for (i in 0 until r.columns) {
                    val x = r.tileColumn(i)
                    if (remaining.none { it.covers(area.source, z, x, y) }) {
                        runCatching { tileFile(area.source, z, x, y).delete() }
                    }
                }
            }
        }
    }

    private fun readAll(file: File): List<OfflineArea> = runCatching {
        if (!file.isFile) return@runCatching emptyList<OfflineArea>()
        val arr = JSONArray(file.readText())
        (0 until arr.length()).map { toArea(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun write(list: List<OfflineArea>) {
        val file = listFile ?: return
        runCatching {
            val arr = JSONArray()
            list.forEach { arr.put(toJson(it)) }
            file.writeText(arr.toString())
        }
    }

    private fun toJson(a: OfflineArea): JSONObject = JSONObject()
        .put("id", a.id)
        .put("name", a.name)
        .put("source", a.source)
        .put("north", a.north)
        .put("south", a.south)
        .put("west", a.west)
        .put("east", a.east)
        .put("zMin", a.zMin)
        .put("zMax", a.zMax)
        .put("total", a.total)
        .put("done", a.done)
        .put("failed", a.failed)
        .put("complete", a.complete)
        .put("createdAt", a.createdAt)

    private fun toArea(o: JSONObject): OfflineArea = OfflineArea(
        id = o.getString("id"),
        name = o.optString("name", "Saved area"),
        source = o.getString("source"),
        north = o.getDouble("north"),
        south = o.getDouble("south"),
        west = o.getDouble("west"),
        east = o.getDouble("east"),
        zMin = o.getInt("zMin"),
        zMax = o.getInt("zMax"),
        total = o.getLong("total"),
        done = o.getLong("done"),
        failed = o.getLong("failed"),
        complete = o.getBoolean("complete"),
        createdAt = o.getLong("createdAt"),
    )
}

/** Progress of the download that is running now. */
data class DownloadProgress(val areaId: String, val done: Long, val total: Long)

/** Downloads one offline area at a time, in the background, so closing the dialog does not stop it. */
object OfflineDownloads {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _progress = MutableStateFlow<DownloadProgress?>(null)

    /** The running download, or null when none is running. */
    val progress: StateFlow<DownloadProgress?> = _progress.asStateFlow()

    @Volatile
    private var job: Job? = null

    fun isBusy(): Boolean = job?.isActive == true

    /** Starts saving [plan] from [source]. Returns false when another download is still running. */
    fun start(plan: OfflinePlan, source: TileSourceSpec, name: String): Boolean {
        if (isBusy()) return false
        val area = OfflineArea(
            id = UUID.randomUUID().toString(),
            name = name,
            source = source.id,
            north = plan.north,
            south = plan.south,
            west = plan.west,
            east = plan.east,
            zMin = plan.zoomMin,
            zMax = plan.zoomMax,
            total = plan.tiles,
            done = 0L,
            failed = 0L,
            complete = false,
            createdAt = System.currentTimeMillis(),
        )
        OfflineAreaStore.put(area)
        job = scope.launch { run(area, source) }
        return true
    }

    /** Stops the running download and waits until it has stopped. */
    suspend fun cancelAndWait() {
        val j = job ?: return
        j.cancelAndJoin()
    }

    private suspend fun run(area: OfflineArea, source: TileSourceSpec) {
        val done = AtomicLong(0)
        val failed = AtomicLong(0)
        _progress.value = DownloadProgress(area.id, 0L, area.total)
        try {
            val gate = Semaphore(OFFLINE_PARALLEL_DOWNLOADS)
            coroutineScope {
                for (z in area.zMin..area.zMax) {
                    val r = tileRange(area.north, area.south, area.west, area.east, z)
                    for (y in r.yMin..r.yMax) {
                        for (i in 0 until r.columns) {
                            val x = r.tileColumn(i)
                            launch {
                                gate.withPermit {
                                    if (TileStore.downloadTo(source, z, x, y)) done.incrementAndGet() else failed.incrementAndGet()
                                    _progress.value = DownloadProgress(area.id, done.get() + failed.get(), area.total)
                                    delay(OFFLINE_DELAY_MS)
                                }
                            }
                        }
                    }
                }
            }
            OfflineAreaStore.put(area.copy(done = done.get(), failed = failed.get(), complete = failed.get() == 0L))
        } catch (e: CancellationException) {
            OfflineAreaStore.put(area.copy(done = done.get(), failed = failed.get(), complete = false))
            throw e
        } catch (e: Exception) {
            OfflineAreaStore.put(area.copy(done = done.get(), failed = failed.get(), complete = false))
        } finally {
            _progress.value = null
        }
    }
}
