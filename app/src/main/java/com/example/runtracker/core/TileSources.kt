package com.example.runtracker.core

/** The order of the column (x) and row (y) numbers in a tile path. */
enum class TileOrder { ZXY, ZYX }

/**
 * One raster tile server. [base] ends with a slash. [order] sets the path: ZXY gives z/x/y
 * (OpenStreetMap), ZYX gives z/y/x (ArcGIS, Esri). [ext] is added after the numbers when it is not empty.
 * [maxZoom] is the highest level the server has; deeper zoom levels reuse a parent tile.
 * [darkFilter] makes the tile drawn darker on screen (for tiles that are not already dark).
 */
data class TileSourceSpec(
    val id: String,
    val label: String,
    val base: String,
    val order: TileOrder,
    val ext: String,
    val maxZoom: Int,
    val darkFilter: Boolean,
) {
    fun url(z: Int, x: Int, y: Int): String {
        val path = when (order) {
            TileOrder.ZXY -> "$z/$x/$y"
            TileOrder.ZYX -> "$z/$y/$x"
        }
        return base + path + if (ext.isEmpty()) "" else ".$ext"
    }
}

/** Tile servers the map uses. Keep CARTO out: its keyless tiles now carry a watermark. */
object TileSources {
    private const val ESRI_CANVAS = "https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/"
    private const val ESRI_SERVICES = "https://server.arcgisonline.com/ArcGIS/rest/services/"

    /** Dark grey basemap from Esri. Primary for the dark map. */
    val ESRI_DARK = TileSourceSpec(
        id = "esri-dark-gray",
        label = "Dark map",
        base = "${ESRI_CANVAS}World_Dark_Gray_Base/MapServer/tile/",
        order = TileOrder.ZYX,
        ext = "",
        maxZoom = 16,
        darkFilter = false,
    )

    /** OpenStreetMap standard tiles, drawn dark. Fallback for the dark map. */
    val OSM_DARK = TileSourceSpec(
        id = "osm-dark",
        label = "Dark map",
        base = "https://tile.openstreetmap.org/",
        order = TileOrder.ZXY,
        ext = "png",
        maxZoom = 19,
        darkFilter = true,
    )

    /** OpenStreetMap standard tiles as they are. Primary for the street map. */
    val OSM_STANDARD = TileSourceSpec(
        id = "osm-standard",
        label = "Street map",
        base = "https://tile.openstreetmap.org/",
        order = TileOrder.ZXY,
        ext = "png",
        maxZoom = 19,
        darkFilter = false,
    )

    /** Esri world imagery (aerial and satellite photos). */
    val ESRI_SATELLITE = TileSourceSpec(
        id = "esri-satellite",
        label = "Satellite",
        base = "${ESRI_SERVICES}World_Imagery/MapServer/tile/",
        order = TileOrder.ZYX,
        ext = "",
        maxZoom = 19,
        darkFilter = false,
    )

    /** Esri world topographic map: contour lines and shaded relief. */
    val ESRI_TOPO = TileSourceSpec(
        id = "esri-topo",
        label = "Terrain",
        base = "${ESRI_SERVICES}World_Topo_Map/MapServer/tile/",
        order = TileOrder.ZYX,
        ext = "",
        maxZoom = 19,
        darkFilter = false,
    )

    /** Sources to try in order for the dark or street look. The first one is the main one; the rest are fallbacks. */
    fun chain(darkMap: Boolean): List<TileSourceSpec> =
        if (darkMap) listOf(ESRI_DARK, OSM_DARK) else listOf(OSM_STANDARD, ESRI_DARK)
}

/** The four map looks a member can pick. [id] is what is saved in settings. */
enum class MapStyle(
    val id: String,
    val label: String,
    /** True for the dark look, which also colours the map for the dark theme. */
    val dark: Boolean,
    /** Sources to try in order. Offline saves use the first one. */
    val chain: List<TileSourceSpec>,
    /** Credit line shown on this look. */
    val attribution: String,
) {
    DARK(
        id = "dark",
        label = "Dark",
        dark = true,
        chain = TileSources.chain(true),
        attribution = TILE_ATTRIBUTION,
    ),
    STREET(
        id = "street",
        label = "Street",
        dark = false,
        chain = TileSources.chain(false),
        attribution = "Map data © OpenStreetMap contributors",
    ),
    SATELLITE(
        id = "satellite",
        label = "Satellite",
        dark = false,
        chain = listOf(TileSources.ESRI_SATELLITE),
        attribution = "Imagery © Esri, Maxar, Earthstar Geographics, and the GIS community",
    ),
    TERRAIN(
        id = "terrain",
        label = "Terrain",
        dark = false,
        chain = listOf(TileSources.ESRI_TOPO),
        attribution = "Tiles © Esri, USGS, NOAA and contributors",
    );

    companion object {
        /** Unknown or missing ids fall back to the dark look. */
        fun fromId(id: String?): MapStyle = entries.firstOrNull { it.id == id } ?: DARK
    }
}

/**
 * The tile a source really serves for a view at zoom [z]. Above the source's top level, the parent
 * tile at that top level is used (its x and y shifted right), so deeper zoom levels still show a map.
 */
fun coordFor(s: TileSourceSpec, z: Int, x: Int, y: Int): Triple<Int, Int, Int> {
    if (z <= s.maxZoom) return Triple(z, x, y)
    val d = z - s.maxZoom
    return Triple(s.maxZoom, x shr d, y shr d)
}

/** Credit line for the dark look and the default. */
const val TILE_ATTRIBUTION = "Tiles © Esri — HERE, Garmin, FAO, NOAA, USGS; © OpenStreetMap contributors"

/** Offline saves download this many tiles at a time, with a short pause after each one, to be polite to the servers. */
const val OFFLINE_PARALLEL_DOWNLOADS = 2
const val OFFLINE_DELAY_MS = 150L

/**
 * A 4 by 5 colour matrix in Android's layout (20 values). It turns a bright map tile into a dark one:
 * slightly desaturated, inverted, dimmed, and lifted so the darkest grey matches the app background.
 */
fun darkTileMatrix(saturation: Float = 0.4f, brightness: Float = 0.9f, lift: Float = 18f): FloatArray {
    val s = saturation
    val rowR = floatArrayOf(0.213f + 0.787f * s, 0.715f - 0.715f * s, 0.072f - 0.072f * s)
    val rowG = floatArrayOf(0.213f - 0.213f * s, 0.715f + 0.285f * s, 0.072f - 0.072f * s)
    val rowB = floatArrayOf(0.213f - 0.213f * s, 0.715f - 0.715f * s, 0.072f + 0.928f * s)
    val offset = 255f * brightness + lift
    fun row(a: FloatArray): FloatArray = floatArrayOf(-brightness * a[0], -brightness * a[1], -brightness * a[2], 0f, offset)
    return row(rowR) + row(rowG) + row(rowB) + floatArrayOf(0f, 0f, 0f, 1f, 0f)
}
