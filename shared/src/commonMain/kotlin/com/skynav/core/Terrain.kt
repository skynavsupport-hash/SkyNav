package com.skynav.core

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/**
 * Terrain elevation from "terrarium" PNG tiles (the same free tiles that draw the map relief).
 * Pure maths here; downloading and caching tiles is done by the Android TerrainService.
 */
object TerrainMath {
    const val ZOOM = 12        // ~25–38 m per pixel at 0–45° latitude: plenty for AGL and clearance
    const val TILE = 256

    data class TileKey(val z: Int, val x: Int, val y: Int)
    data class PixelRef(val key: TileKey, val px: Int, val py: Int, val fx: Double, val fy: Double)

    /** Elevation in metres from a terrarium pixel. */
    fun decode(r: Int, g: Int, b: Int): Double = r * 256.0 + g + b / 256.0 - 32768.0

    /** Which tile and pixel (with sub-pixel fraction for bilinear interpolation) cover this point. */
    fun locate(lat: Double, lon: Double, z: Int = ZOOM): PixelRef {
        val n = 1 shl z
        val x = (lon + 180.0) / 360.0 * n
        val latR = KMath.toRadians(lat.coerceIn(-85.0, 85.0))
        val y = (1.0 - ln(tan(latR) + 1.0 / cos(latR)) / PI) / 2.0 * n
        val tx = floor(x).toInt(); val ty = floor(y).toInt()
        val pxF = (x - tx) * TILE - 0.5; val pyF = (y - ty) * TILE - 0.5
        val px = floor(pxF).toInt(); val py = floor(pyF).toInt()
        return PixelRef(TileKey(z, tx, ty), px, py, pxF - px, pyF - py)
    }

    /** Tiles needed to cover a lat/lon box, for offline download. */
    fun tilesFor(minLat: Double, minLon: Double, maxLat: Double, maxLon: Double, z: Int = ZOOM): List<TileKey> {
        val a = locate(maxLat, minLon, z).key
        val b = locate(minLat, maxLon, z).key
        val out = ArrayList<TileKey>()
        for (x in a.x..b.x) for (y in a.y..b.y) out += TileKey(z, x, y)
        return out
    }

    /** Centre of a tile (lat, lon). */
    fun tileCenter(k: TileKey): Pair<Double, Double> {
        val n = (1 shl k.z).toDouble()
        val lat = KMath.toDegrees(atan(kotlin.math.sinh(PI * (1 - 2.0 * (k.y + 0.5) / n))))
        return lat to ((k.x + 0.5) / n * 360.0 - 180.0)
    }

    /** Latitude of a tile's top edge (for tests/debugging). */
    fun tileLat(y: Int, z: Int): Double = KMath.toDegrees(atan(kotlin.math.sinh(PI * (1 - 2.0 * y / (1 shl z)))))
}

/** Where the flight computer gets ground elevation from. Must be non-blocking (cached data only). */
fun interface GroundElevation {
    /** Metres MSL, or null when the terrain for this spot isn't available yet. */
    fun at(lat: Double, lon: Double): Double?
}
