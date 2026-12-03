package com.skynav.core


/**
 * Minimal reader for PMTiles v3 archives (one file holding a whole tile pyramid).
 * Used for the terrain-height packs (AGL) and to read a pack's bounds; MapLibre itself
 * reads the map packs directly via pmtiles://file://… URLs.
 */
class PmTiles(private val src: RandomAccessSource) : AutoCloseable {
    /** Opens the archive at [path] (a plain file path on Android or iOS). */
    constructor(path: String) : this(openRandomAccess(path))
    val header: Header
    private val root: List<Entry>
    /** Most recently used leaf directories (at most 32), oldest first. */
    private val leafCache = LinkedHashMap<Long, List<Entry>>()
    private val cacheLock = SimpleLock()
    private val readLock = SimpleLock()

    private fun cached(key: Long): List<Entry>? = cacheLock.withLock {
        leafCache.remove(key)?.also { leafCache[key] = it }   // move to the most-recent end
    }
    private fun cache(key: Long, v: List<Entry>) = cacheLock.withLock {
        leafCache.remove(key); leafCache[key] = v
        if (leafCache.size > 32) leafCache.remove(leafCache.keys.first())
    }

    data class Header(
        val rootOffset: Long, val rootLength: Long,
        val leafOffset: Long, val leafLength: Long,
        val tileDataOffset: Long,
        val internalCompression: Int, val tileCompression: Int, val tileType: Int,
        val minZoom: Int, val maxZoom: Int,
        val minLon: Double, val minLat: Double, val maxLon: Double, val maxLat: Double,
    ) {
        val box get() = GeoBox(minLat, minLon, maxLat, maxLon)
    }

    data class Entry(val tileId: Long, val offset: Long, val length: Int, val runLength: Long)

    init {
        val b = read(0, 127)
        require(b.decodeToString(0, 7) == "PMTiles" && b[7].toInt() == 3) { "Not a PMTiles v3 file" }
        header = Header(
            rootOffset = b.leLong(8), rootLength = b.leLong(16),
            leafOffset = b.leLong(40), leafLength = b.leLong(48),
            tileDataOffset = b.leLong(56),
            internalCompression = b[97].toInt(), tileCompression = b[98].toInt(), tileType = b[99].toInt(),
            minZoom = b[100].toInt() and 0xff, maxZoom = b[101].toInt() and 0xff,
            minLon = b.leInt(102) / 1e7, minLat = b.leInt(106) / 1e7,
            maxLon = b.leInt(110) / 1e7, maxLat = b.leInt(114) / 1e7,
        )
        root = directory(header.rootOffset, header.rootLength)
    }

    private fun read(offset: Long, length: Int): ByteArray = readLock.withLock {
        ByteArray(length).also { src.readFully(offset, it) }
    }

    private fun inflate(bytes: ByteArray, compression: Int): ByteArray = when (compression) {
        2 -> Compression.gunzip(bytes)
        0, 1 -> bytes
        else -> throw IllegalStateException("Unsupported PMTiles compression $compression")
    }

    private fun directory(offset: Long, length: Long): List<Entry> {
        val input = ByteReader(inflate(read(offset, length.toInt()), header.internalCompression))
        val n = varint(input).toInt()
        val ids = LongArray(n); var last = 0L
        for (i in 0 until n) { last += varint(input); ids[i] = last }
        val runs = LongArray(n) { varint(input) }
        val lens = IntArray(n) { varint(input).toInt() }
        val offs = LongArray(n)
        for (i in 0 until n) {
            val v = varint(input)
            offs[i] = if (i > 0 && v == 0L) offs[i - 1] + lens[i - 1] else v - 1
        }
        return List(n) { Entry(ids[it], offs[it], lens[it], runs[it]) }
    }

    /** Raw tile bytes (decompressed), or null if the archive doesn't have this tile. */
    fun tile(z: Int, x: Int, y: Int): ByteArray? {
        val id = tileId(z, x, y)
        var dir = root
        repeat(4) { // the spec allows at most 3 levels of leaf directories
            val e = find(dir, id) ?: return null
            if (e.runLength > 0) {
                return inflate(read(header.tileDataOffset + e.offset, e.length), header.tileCompression)
            }
            val leafStart = header.leafOffset + e.offset
            dir = cached(leafStart) ?: directory(leafStart, e.length.toLong()).also { cache(leafStart, it) }
        }
        return null
    }

    override fun close() = src.close()

    companion object {
        /** Sequential reads over a byte array (what ByteArrayInputStream did here). */
        private class ByteReader(private val b: ByteArray) { private var i = 0; fun read(): Int = if (i < b.size) b[i++].toInt() and 0xff else -1 }

        private fun varint(input: ByteReader): Long {
            var shift = 0; var result = 0L
            while (true) {
                val b = input.read()
                require(b >= 0) { "Truncated PMTiles directory" }
                result = result or ((b and 0x7f).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
        }

        private fun find(entries: List<Entry>, id: Long): Entry? {
            var lo = 0; var hi = entries.size - 1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val c = id - entries[mid].tileId
                when {
                    c > 0 -> lo = mid + 1
                    c < 0 -> hi = mid - 1
                    else -> return entries[mid]
                }
            }
            if (hi >= 0) {
                val e = entries[hi]
                if (e.runLength == 0L) return e                      // leaf directory covering this range
                if (id - e.tileId < e.runLength) return e            // run of identical tiles
            }
            return null
        }

        /** Hilbert-curve tile id, as in the PMTiles v3 spec. */
        fun tileId(z: Int, x: Int, y: Int): Long {
            var acc = ((1L shl (z * 2)) - 1) / 3
            var xx = x.toLong(); var yy = y.toLong()
            var a = z - 1
            while (a >= 0) {
                val s = 1L shl a
                val rx = s and xx
                val ry = s and yy
                acc += ((3 * rx) xor ry) shl a
                // rotate
                if (ry == 0L) {
                    if (rx != 0L) { xx = s - 1 - xx; yy = s - 1 - yy }
                    val t = xx; xx = yy; yy = t
                }
                a--
            }
            return acc
        }
    }
}
