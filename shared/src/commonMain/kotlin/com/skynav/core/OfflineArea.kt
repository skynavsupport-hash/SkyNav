package com.skynav.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/** A lat/lon box for offline downloads. */
data class GeoBox(val south: Double, val west: Double, val north: Double, val east: Double) {
    val centerLat get() = (south + north) / 2
    val centerLon get() = (west + east) / 2
    val widthKm get() = (east - west) * 111.32 * cos(KMath.toRadians(centerLat))
    val heightKm get() = (north - south) * 111.32
    val areaKm2 get() = widthKm * heightKm

    fun contains(lat: Double, lon: Double) = lat in south..north && lon in west..east
}

/** Where to download, sized for pilots: around a point, around a task, or what's on screen. */
object OfflineArea {
    /** Square box reaching [radiusKm] from the point in every direction. */
    fun around(lat: Double, lon: Double, radiusKm: Double): GeoBox {
        val dLat = radiusKm / 111.32
        val dLon = radiusKm / (111.32 * cos(KMath.toRadians(lat)).coerceAtLeast(0.05))
        return GeoBox(lat - dLat, lon - dLon, lat + dLat, lon + dLon)
    }

    /** Every turnpoint and its cylinder, plus [marginKm] all round (room to drift off course). */
    fun forTask(task: Task, marginKm: Double = 20.0): GeoBox? {
        if (task.points.isEmpty()) return null
        var s = 90.0; var w = 180.0; var n = -90.0; var e = -180.0
        for (p in task.points) {
            val b = around(p.waypoint.lat, p.waypoint.lon, p.radius / 1000.0 + marginKm)
            s = minOf(s, b.south); w = minOf(w, b.west); n = maxOf(n, b.north); e = maxOf(e, b.east)
        }
        return GeoBox(s, w, n, e)
    }

    /** Number of map tiles in the box between two zoom levels (what MapLibre will fetch per source). */
    fun tileCount(b: GeoBox, minZoom: Int, maxZoom: Int): Long {
        var total = 0L
        for (z in minZoom..maxZoom) {
            val n = 1 shl z
            fun x(lon: Double) = floor((lon + 180) / 360 * n).toLong().coerceIn(0, n - 1L)
            fun y(lat: Double): Long {
                val r = KMath.toRadians(lat.coerceIn(-85.0, 85.0))
                return floor((1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * n).toLong().coerceIn(0, n - 1L)
            }
            total += (x(b.east) - x(b.west) + 1) * (y(b.south) - y(b.north) + 1)
        }
        return total
    }

    /**
     * Rough download size in MB for the SkyNav map (vector map z6–14 + relief z6–12).
     * Real sizes vary a lot: plains and forests are small, cities and dense mountains bigger.
     */
    fun estimateMb(b: GeoBox): Double =
        (tileCount(b, 6, 14) * 18.0 + tileCount(b, 6, 12) * 70.0) / 1024.0

    /** Satellite (MapTiler hybrid, zoom 6–[OfflineMaps.SAT_MAX]): its 512-pixel photo tiles plus the label tiles
     *  (each a MapTiler request, from the pilot's own key), and about how many MB. */
    fun satTiles(b: GeoBox, maxZoom: Int = 14): Long = 2L * tileCount(b, 6, maxZoom)
    fun satEstimateMb(b: GeoBox, maxZoom: Int = 14): Double = tileCount(b, 6, maxZoom) * 50.0 / 1024.0

    /** A short name: the nearest waypoint within 25 km, else the task name, else coordinates. */
    fun name(b: GeoBox, waypoints: List<Waypoint>, fallback: String? = null): String {
        val near = waypoints.minByOrNull { Geo.distance(b.centerLat, b.centerLon, it.lat, it.lon) }
            ?.takeIf { Geo.distance(b.centerLat, b.centerLon, it.lat, it.lon) < 25_000 }
        val km = maxOf(b.widthKm, b.heightKm).toInt()
        return when {
            fallback != null -> fallback
            near != null -> "${near.name} · ${km} km"
            else -> fmt("%.2f°%s %.2f°%s · %d km",
                kotlin.math.abs(b.centerLat), if (b.centerLat >= 0) "N" else "S",
                kotlin.math.abs(b.centerLon), if (b.centerLon >= 0) "E" else "W", km)
        }
    }
}
