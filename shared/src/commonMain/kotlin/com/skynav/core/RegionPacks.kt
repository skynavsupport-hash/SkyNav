package com.skynav.core

/*
 * Region packs (one PMTiles map file, one PMTiles terrain file and optional contours per flying area), in shared
 * code: the pack list format, file names per build, the meta file kept with an installed pack, which pack covers a
 * point, and terrain heights from a pack. The Android app's data/PackStore.kt does the same; each app downloads the
 * files itself (resumable, with HTTP Range requests).
 */

/** A region pack offered on the packs server (from packs.json). */
data class PackInfo(
    val id: String, val name: String, val box: GeoBox, val built: String, val group: String,
    val mapUrl: String, val mapBytes: Long, val demUrl: String?, val demBytes: Long,
    val contoursUrl: String? = null, val contoursBytes: Long = 0,
) {
    val totalBytes: Long get() = mapBytes + demBytes + contoursBytes
}

/** A region pack on this phone ([mapPath] etc.: absolute file paths). */
data class InstalledPack(
    val id: String, val name: String, val box: GeoBox, val built: String, val group: String,
    val mapPath: String, val demPath: String?, val contoursPath: String?,
)

object RegionPacks {
    /** The pack list the apps use (relayed by the live server from GitHub; faster in India). */
    const val DEFAULT_INDEX_URL = "https://skynav.co.in/gh/packs.json"

    fun parseIndex(text: String, indexUrl: String): List<PackInfo> = Json.parse(text).obj()["packs"].arr().mapNotNull { o ->
        val m = o.obj()
        val id = m["id"].str() ?: return@mapNotNull null
        val b = m["bbox"].arr().map { it.dbl() ?: 0.0 }
        if (b.size < 4) return@mapNotNull null
        val map = m["map"].obj(); val dm = m["dem"].obj(); val ct = m["contours"].obj()
        PackInfo(id, m["name"].str() ?: id, GeoBox(b[1], b[0], b[3], b[2]), m["built"].str().orEmpty(), m["group"].str().orEmpty(),
            resolve(indexUrl, map["file"].str() ?: "$id.pmtiles"), (map["bytes"].dbl() ?: 0.0).toLong(),
            dm["file"].str()?.let { resolve(indexUrl, it) }, (dm["bytes"].dbl() ?: 0.0).toLong(),
            ct["file"].str()?.let { resolve(indexUrl, it) }, (ct["bytes"].dbl() ?: 0.0).toLong())
    }

    /** The pack list, or null when it can't be read (never throws: also for Swift). */
    fun parseIndexOrNull(text: String, indexUrl: String): List<PackInfo>? = runCatching { parseIndex(text, indexUrl) }.getOrNull()

    /** A file named in packs.json, relative to the list's address (as java.net.URL(base, file) does for these cases). */
    fun resolve(base: String, file: String): String {
        if (file.startsWith("http://") || file.startsWith("https://")) return file
        val schemeEnd = base.indexOf("://")
        if (file.startsWith("/")) {
            val hostEnd = base.indexOf('/', schemeEnd + 3).let { if (it < 0) base.length else it }
            return base.substring(0, hostEnd) + file
        }
        val noQuery = base.substringBefore('?').substringBefore('#')
        val dir = noQuery.substring(0, noQuery.lastIndexOf('/').coerceAtLeast(schemeEnd + 2) + 1)
        return dir + file
    }

    /**
     * File names for this build of a pack: each build gets its own (id.<tag>.pmtiles), because the map engine
     * remembers a file's layout by its name. (map, dem, contours)
     */
    fun fileNames(p: PackInfo): Triple<String, String, String> {
        val tag = Regex("[?&]v=(\\d+)").find(p.mapUrl)?.groupValues?.get(1) ?: p.built.filter { it.isDigit() }.ifEmpty { "0" }
        return Triple("${p.id}.$tag.pmtiles", "${p.id}-dem.$tag.pmtiles", "${p.id}-contours.$tag.pmtiles")
    }

    fun mapFileName(p: PackInfo): String = fileNames(p).first
    fun demFileName(p: PackInfo): String = fileNames(p).second
    fun contoursFileName(p: PackInfo): String = fileNames(p).third

    /** The meta file written next to an installed pack (<id>.pack.json), as Android writes it. */
    fun metaJson(p: PackInfo, mapName: String, demName: String?, contoursName: String?): String {
        val b = p.box
        return Json.stringify(linkedMapOf(
            "id" to p.id, "name" to p.name, "built" to p.built, "group" to p.group,
            "bbox" to listOf(b.west, b.south, b.east, b.north),
            "files" to linkedMapOf("map" to mapName, "dem" to demName, "contours" to contoursName),
        ))
    }

    /** An installed pack from its meta file in folder [dir]; [exists] checks a file path. Null if broken or incomplete. */
    fun parseMeta(text: String, dir: String, exists: (String) -> Boolean): InstalledPack? = runCatching {
        val m = Json.parse(text).obj()
        val id = m["id"].str() ?: return null
        val f = m["files"].obj()
        fun file(key: String, legacy: String) = (dir.trimEnd('/') + "/" + (f[key].str() ?: legacy)).takeIf(exists)
        val map = file("map", "$id.pmtiles") ?: return null
        val b = m["bbox"].arr().map { it.dbl() ?: 0.0 }
        InstalledPack(id, m["name"].str() ?: id, GeoBox(b[1], b[0], b[3], b[2]), m["built"].str().orEmpty(),
            m["group"].str().orEmpty(), map, file("dem", "$id-dem.pmtiles"), file("contours", "$id-contours.pmtiles"))
    }.getOrNull()

    /** The installed pack covering this point (smallest first, so a detailed local pack wins). */
    fun packAt(list: List<InstalledPack>, lat: Double, lon: Double): InstalledPack? =
        list.filter { it.box.contains(lat, lon) }.minByOrNull { it.box.areaKm2 }

    /** Is this file a PMTiles archive (and not an error page)? */
    fun isPmTiles(path: String): Boolean = runCatching { PmTiles(path).close(); true }.getOrDefault(false)
}

/**
 * Terrain heights for AGL, terrain clearance and AGL airspace, from decoded "terrarium" tiles (zoom 12), as the
 * Android app's TerrainService. Lookups never block: a missing tile gives null and [onMissing] is asked (once) to
 * load it, from a region pack or the network; the app then hands the decoded tile to [put].
 */
class TerrainCache(private val capacity: Int = 24) : GroundElevation {
    /** Called (from any thread) when a tile is needed; the app loads it in the background and calls [put]. */
    var onMissing: ((Int, Int, Int) -> Unit)? = null

    private val lock = SimpleLock()
    private val mem = LinkedHashMap<TerrainMath.TileKey, ShortArray>()
    private val pending = HashSet<TerrainMath.TileKey>()

    override fun at(lat: Double, lon: Double): Double? {
        val p = TerrainMath.locate(lat, lon)
        val tile = lock.withLock { mem.remove(p.key)?.also { mem[p.key] = it } }
        if (tile == null) {
            val ask = lock.withLock { pending.add(p.key) }
            if (ask) onMissing?.invoke(p.key.z, p.key.x, p.key.y)
            return null
        }
        val n = TerrainMath.TILE
        fun px(x: Int, y: Int): Double = tile[y.coerceIn(0, n - 1) * n + x.coerceIn(0, n - 1)].toDouble()
        // bilinear interpolation between the 4 surrounding pixels
        val a = px(p.px, p.py); val b = px(p.px + 1, p.py)
        val c = px(p.px, p.py + 1); val d = px(p.px + 1, p.py + 1)
        val top = a + (b - a) * p.fx
        val bottom = c + (d - c) * p.fx
        return top + (bottom - top) * p.fy
    }

    /** A loaded tile; null heights = couldn't be loaded (asked again on a later lookup). */
    fun put(z: Int, x: Int, y: Int, heights: ShortArray?) {
        val k = TerrainMath.TileKey(z, x, y)
        lock.withLock {
            pending.remove(k)
            if (heights != null && heights.size == TerrainMath.TILE * TerrainMath.TILE) {
                mem.remove(k); mem[k] = heights
                while (mem.size > capacity) mem.remove(mem.keys.first())
            }
        }
    }

    companion object {
        /** Heights from a decoded tile's pixels, RGBA bytes row by row (256 × 256), terrarium encoding. */
        fun heightsFromRgba(rgba: ByteArray, width: Int, height: Int): ShortArray? {
            val n = TerrainMath.TILE
            if (width != n || height != n || rgba.size < n * n * 4) return null
            return ShortArray(n * n) { i ->
                val r = rgba[i * 4].toInt() and 0xff; val g = rgba[i * 4 + 1].toInt() and 0xff; val b = rgba[i * 4 + 2].toInt() and 0xff
                TerrainMath.decode(r, g, b).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }

        /** The terrain tile's address on the free elevation server (AWS Open Data), as the map relief uses. */
        fun url(z: Int, x: Int, y: Int) = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/$z/$x/$y.png"

        /** The tile's centre (to find the pack that covers it). */
        fun center(z: Int, x: Int, y: Int): Pair<Double, Double> = TerrainMath.tileCenter(TerrainMath.TileKey(z, x, y))
    }
}

/** Reads terrain tiles out of installed packs' DEM files, keeping each file open. */
class PackTerrain {
    private val lock = SimpleLock()
    private val open = HashMap<String, PmTiles>()

    /** PNG bytes of terrain tile (z, x, y) from the pack covering it, or null. Blocking. */
    fun tile(packs: List<InstalledPack>, z: Int, x: Int, y: Int): ByteArray? {
        val (lat, lon) = TerrainCache.center(z, x, y)
        val p = packs.filter { it.demPath != null && it.box.contains(lat, lon) }.minByOrNull { it.box.areaKm2 } ?: return null
        val r = lock.withLock { open.getOrPut(p.id) { PmTiles(p.demPath!!) } }
        return runCatching { r.tile(z, x, y) }.getOrNull()
    }

    /** Before a pack's files are replaced or deleted. */
    fun close(id: String) { lock.withLock { open.remove(id) }?.close() }
}
