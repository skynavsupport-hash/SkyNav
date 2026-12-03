package com.skynav.core

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Pure-Kotlin geodesy helpers (no Android imports so they can be unit-tested on the JVM). */
object Geo {
    const val EARTH_RADIUS_M = 6_371_000.0

    fun toRad(d: Double) = KMath.toRadians(d)
    fun toDeg(r: Double) = KMath.toDegrees(r)

    /** Great-circle distance in metres. */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = toRad(lat2 - lat1)
        val dLon = toRad(lon2 - lon1)
        val a = sin(dLat / 2).let { it * it } +
            cos(toRad(lat1)) * cos(toRad(lat2)) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_RADIUS_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    /** Initial bearing in degrees 0..360. */
    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = toRad(lat1)
        val p2 = toRad(lat2)
        val dl = toRad(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (toDeg(atan2(y, x)) + 360.0) % 360.0
    }

    /** Local flat-earth offset (east, north) in metres of point 2 relative to point 1. Fine for < 20 km. */
    fun offsetMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Pair<Double, Double> {
        val north = toRad(lat2 - lat1) * EARTH_RADIUS_M
        val east = toRad(lon2 - lon1) * EARTH_RADIUS_M * cos(toRad((lat1 + lat2) / 2))
        return east to north
    }

    /** Smallest signed difference a-b in degrees, range -180..180. */
    fun angleDiff(a: Double, b: Double): Double {
        var d = (a - b) % 360.0
        if (d > 180) d -= 360
        if (d < -180) d += 360
        return d
    }
}
