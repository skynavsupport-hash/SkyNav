package com.skynav.data

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import com.skynav.core.GroundElevation
import com.skynav.core.TerrainMath
import com.skynav.core.TerrainMath.TileKey
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.concurrent.Executors

/**
 * Ground elevation for AGL, terrain clearance and AGL airspace limits.
 *
 * Uses the same free "terrarium" elevation tiles as the map relief (AWS Open Data), at zoom 12.
 * Tiles are kept on disk (files/dem), so once an area has been flown or downloaded it works
 * offline. Lookups never block: a missing tile returns null and is fetched in the background.
 */
class TerrainService(ctx: Context) : GroundElevation {
    private val dir = File(ctx.filesDir, "dem").apply { mkdirs() }
    private val io = Executors.newFixedThreadPool(2)
    private val pending = Collections.synchronizedSet(HashSet<TileKey>())
    /** Decoded tiles: elevation in metres per pixel. ~128 KB each, keep ~3 MB. */
    private val mem = object : LruCache<TileKey, ShortArray>(24) {}

    override fun at(lat: Double, lon: Double): Double? {
        val p = TerrainMath.locate(lat, lon)
        val tile = mem.get(p.key) ?: run { request(p.key); return null }
        fun px(x: Int, y: Int): Double {
            val cx = x.coerceIn(0, TerrainMath.TILE - 1); val cy = y.coerceIn(0, TerrainMath.TILE - 1)
            return tile[cy * TerrainMath.TILE + cx].toDouble()
        }
        // Bilinear interpolation between the 4 surrounding pixels
        val a = px(p.px, p.py); val b = px(p.px + 1, p.py)
        val c = px(p.px, p.py + 1); val d = px(p.px + 1, p.py + 1)
        val top = a + (b - a) * p.fx
        val bottom = c + (d - c) * p.fx
        return top + (bottom - top) * p.fy
    }

    private fun file(k: TileKey) = File(dir, "${k.z}/${k.x}/${k.y}.png")

    private fun request(k: TileKey) {
        if (!pending.add(k)) return
        io.execute {
            try {
                // 1) region pack on the phone, 2) single downloaded tile, 3) download it now
                val (lat, lon) = TerrainMath.tileCenter(k)
                val packed = PackStore.demTile(k.z, k.x, k.y, lat, lon)
                if (packed != null) {
                    decodeBytes(packed)?.let { mem.put(k, it); return@execute }
                }
                val f = file(k)
                if (!f.exists()) download(k, f)
                if (f.exists()) decode(f)?.let { mem.put(k, it) }
            } catch (_: Exception) {
                // offline or bad tile: try again on a later fix
            } finally {
                pending.remove(k)
            }
        }
    }

    private fun download(k: TileKey, f: File) {
        val conn = URL("https://s3.amazonaws.com/elevation-tiles-prod/terrarium/${k.z}/${k.x}/${k.y}.png")
            .openConnection() as HttpURLConnection
        conn.connectTimeout = 8000; conn.readTimeout = 15000
        try {
            if (conn.responseCode != 200) return
            f.parentFile?.mkdirs()
            val tmp = File(f.path + ".tmp")
            conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            tmp.renameTo(f)
        } finally { conn.disconnect() }
    }

    private fun decode(f: File): ShortArray? =
        toHeights(BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inScaled = false }))

    private fun decodeBytes(b: ByteArray): ShortArray? =
        toHeights(BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inScaled = false }))

    private fun toHeights(bmp: android.graphics.Bitmap?): ShortArray? {
        bmp ?: return null
        val n = TerrainMath.TILE
        if (bmp.width != n || bmp.height != n) { bmp.recycle(); return null }
        val pixels = IntArray(n * n)
        bmp.getPixels(pixels, 0, n, 0, 0, n, n)
        bmp.recycle()
        return ShortArray(n * n) { i ->
            val c = pixels[i]
            TerrainMath.decode((c shr 16) and 0xff, (c shr 8) and 0xff, c and 0xff)
                .toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    /**
     * Downloads all elevation tiles for an area so AGL works without signal.
     * Blocking: call from a background thread. Reports (done, total).
     * @return (tiles now available offline, tiles needed)
     */
    fun downloadArea(minLat: Double, minLon: Double, maxLat: Double, maxLon: Double, progress: (Int, Int) -> Unit): Pair<Int, Int> {
        val tiles = TerrainMath.tilesFor(minLat, minLon, maxLat, maxLon).take(2500) // ≈ 200 × 200 km at z12
        var done = 0
        for (k in tiles) {
            val f = file(k)
            if (!f.exists()) runCatching { download(k, f) }
            done++
            progress(done, tiles.size)
        }
        return tiles.count { file(it).exists() } to tiles.size
    }

    /** Space used by downloaded terrain tiles. Blocking (walks the folder). */
    fun storageBytes(): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
