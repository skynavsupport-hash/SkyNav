package com.skynav.core

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

data class FaiState(
    val active: Boolean = false,
    /** First and second triangle points (takeoff and the farthest point reached so far). */
    val aLat: Double = 0.0, val aLon: Double = 0.0,
    val bLat: Double = 0.0, val bLon: Double = 0.0,
    /** FAI areas for the third point, one on each side of the A–B leg, as closed polygons (lat, lon). */
    val sectors: List<List<Pair<Double, Double>>> = emptyList(),
    /** Inside the areas: lines of equal triangle size (km, as in the Task Builder), each side. */
    val rings: List<Pair<Int, List<Pair<Double, Double>>>> = emptyList(),
    /** True when turning back from here would give a valid FAI triangle. */
    val inSector: Boolean = false,
    /** Triangle distance (m) if you close from here; meaningful when [inSector]. */
    val triangleIfClosed: Double = 0.0,
    /** Distance back to the start point (m) to close the triangle. */
    val closingDistance: Double = 0.0,
    /** Distance (m) to the nearest FAI area when not yet inside one. */
    val distanceToSector: Double = 0.0,
    /** Best FAI triangle already closed in this flight (3 corners) and its size (m). */
    val best: List<Pair<Double, Double>> = emptyList(),
    val bestDistance: Double = 0.0,
    /** XContest distances (m, perimeter − closing gap) of the best closed FAI triangle and the best closed flat
     *  triangle (any shape); 0 when none. */
    val faiScored: Double = 0.0,
    val flatScored: Double = 0.0,
    /** Candidate triangle if you turn back now (2 track corners + you), and where to close it. */
    val candidate: List<Pair<Double, Double>> = emptyList(),
    val closeLat: Double = 0.0, val closeLon: Double = 0.0,
    /** True when you're already within 20 % of the candidate's size from its start: it counts as closed. */
    val closedNow: Boolean = false,
)

/**
 * FAI triangle assistant (XCTrack/SeeYou style).
 *
 * A = takeoff, B = farthest point reached from A. A triangle A–B–C is "FAI" when every leg is at
 * least 28 % of the total. For the current A–B leg we compute where C may be (two areas, one on
 * each side of the leg), draw them, and tell the pilot when the current position is inside one
 * (turn back now = valid FAI) and how far it is back to A to close the triangle.
 */
object FaiAssistant {
    const val MIN_LEG = 0.28

    fun isFai(a: Double, b: Double, c: Double): Boolean {
        val p = a + b + c
        return p > 0 && min(a, min(b, c)) >= MIN_LEG * p
    }

    /**
     * FAI areas for the third point given leg A–B, in local metres with A=(0,0), B=(c,0).
     * Returns the convex outline of the valid region on each side (upper y>0, lower y<0).
     */
    fun sectorsLocal(c: Double, steps: Int = 60): List<List<Pair<Double, Double>>> {
        val upper = ArrayList<Pair<Double, Double>>()
        val lower = ArrayList<Pair<Double, Double>>()
        val minX = -1.4 * c; val maxX = 2.4 * c; val maxY = 2.6 * c
        for (i in 0..steps) for (j in 1..steps) {
            val x = minX + (maxX - minX) * i / steps
            val y = maxY * j / steps
            val a = hypot(x - c, y); val b = hypot(x, y)
            if (isFai(a, b, c)) { upper += x to y; lower += x to -y }
        }
        return listOf(hull(upper), hull(lower)).filter { it.size >= 3 }
    }

    /**
     * The exact FAI areas on both sides of the leg A→B (as the Task Builder draws them): with d = |AB| the perimeter
     * P goes from d/0.44 to d/0.28, and for each P the third corner C lies on the ellipse |CA| + |CB| = P − d,
     * between |CB| = 0.28 P and |CA| = 0.28 P. Returns the two outlines and lines of equal perimeter (round km).
     */
    fun areas(aLat: Double, aLon: Double, bLat: Double, bLon: Double):
            Pair<List<List<Pair<Double, Double>>>, List<Pair<Int, List<Pair<Double, Double>>>>> {
        val d = Geo.distance(aLat, aLon, bLat, bLon)
        if (d < 200) return emptyList<List<Pair<Double, Double>>>() to emptyList()
        val (be, bn) = Geo.offsetMeters(aLat, aLon, bLat, bLon)
        val len = hypot(be, bn).coerceAtLeast(1.0)
        val ux = be / len; val uy = bn / len         // along A→B (east, north)
        val vx = -uy; val vy = ux                     // left of it
        val cosA = cos(KMath.toRadians(aLat))
        val pMin = d / 0.44; val pMax = d / 0.28
        fun at(p: Double, t: Double, side: Double): Pair<Double, Double> {
            val s = p - d; val a = 0.28 * p + t * (s - 0.56 * p); val b = s - a     // a = |CB|, b = |CA|
            val x = (b * b - a * a + d * d) / (2 * d); val y = kotlin.math.sqrt(kotlin.math.max(0.0, b * b - x * x)) * side
            val e = x * ux + y * vx; val n = x * uy + y * vy
            return (aLat + KMath.toDegrees(n / Geo.EARTH_RADIUS_M)) to (aLon + KMath.toDegrees(e / (Geo.EARTH_RADIUS_M * cosA)))
        }
        val np = 40; val nt = 30
        val outlines = ArrayList<List<Pair<Double, Double>>>(); val rings = ArrayList<Pair<Int, List<Pair<Double, Double>>>>()
        val spanKm = (pMax - pMin) / 1000
        val step = intArrayOf(1, 2, 5, 10, 20, 25, 50, 100, 200).firstOrNull { spanKm / it <= 4 } ?: 500
        for (side in doubleArrayOf(1.0, -1.0)) {
            val o = ArrayList<Pair<Double, Double>>()
            for (k in 0..np) o += at(pMin + (pMax - pMin) * k / np, 0.0, side)
            for (k in 1..nt) o += at(pMax, k.toDouble() / nt, side)
            for (k in np - 1 downTo 0) o += at(pMin + (pMax - pMin) * k / np, 1.0, side)
            outlines += o
            var km = kotlin.math.ceil(pMin / 1000 / step).toInt() * step
            while (km * 1000.0 <= pMax) {
                rings += km to (0..nt).map { at(km * 1000.0, it.toDouble() / nt, side) }
                km += step
            }
        }
        return outlines to rings
    }

    fun compute(aLat: Double, aLon: Double, bLat: Double, bLon: Double, pLat: Double, pLon: Double,
                cachedSectors: List<List<Pair<Double, Double>>>? = null,
                cachedRings: List<Pair<Int, List<Pair<Double, Double>>>>? = null): FaiState {
        val c = Geo.distance(aLat, aLon, bLat, bLon)
        val exact = if (cachedSectors == null) areas(aLat, aLon, bLat, bLon) else null
        val rings = cachedRings ?: exact?.second.orEmpty()
        val sectors = cachedSectors ?: exact?.first ?: run {
            val ang = atan2(Geo.offsetMeters(aLat, aLon, bLat, bLon).second, Geo.offsetMeters(aLat, aLon, bLat, bLon).first)
            sectorsLocal(c).map { poly ->
                poly.map { (x, y) ->
                    // rotate local (x along A→B) into east/north, then to lat/lon
                    val e = x * cos(ang) - y * sin(ang)
                    val n = x * sin(ang) + y * cos(ang)
                    (aLat + KMath.toDegrees(n / Geo.EARTH_RADIUS_M)) to
                        (aLon + KMath.toDegrees(e / (Geo.EARTH_RADIUS_M * cos(KMath.toRadians(aLat)))))
                }
            }
        }
        val pa = Geo.distance(pLat, pLon, aLat, aLon)
        val pb = Geo.distance(pLat, pLon, bLat, bLon)
        val inside = isFai(pa, pb, c)
        val toSector = if (inside) 0.0 else sectors.minOfOrNull { poly ->
            Airspace("fai", "FAI", AltLimit(0.0, AltRef.GND), AltLimit(0.0, AltRef.UNL), poly).let { asp ->
                if (asp.containsHorizontally(pLat, pLon)) 0.0 else asp.distanceToEdge(pLat, pLon)
            }
        } ?: 0.0
        return FaiState(
            active = true, aLat = aLat, aLon = aLon, bLat = bLat, bLon = bLon,
            sectors = sectors, rings = rings, inSector = inside, triangleIfClosed = pa + pb + c,
            closingDistance = pa, distanceToSector = toSector,
        )
    }

    /** Andrew's monotone chain convex hull. */
    fun hull(pts: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        if (pts.size < 3) return pts
        val s = pts.distinct().sortedWith(compareBy({ it.first }, { it.second }))
        fun cross(o: Pair<Double, Double>, a: Pair<Double, Double>, b: Pair<Double, Double>) =
            (a.first - o.first) * (b.second - o.second) - (a.second - o.second) * (b.first - o.first)
        val lowerH = ArrayList<Pair<Double, Double>>()
        for (p in s) { while (lowerH.size >= 2 && cross(lowerH[lowerH.size - 2], lowerH.last(), p) <= 0) lowerH.removeAt(lowerH.lastIndex); lowerH += p }
        val upperH = ArrayList<Pair<Double, Double>>()
        for (p in s.asReversed()) { while (upperH.size >= 2 && cross(upperH[upperH.size - 2], upperH.last(), p) <= 0) upperH.removeAt(upperH.lastIndex); upperH += p }
        return lowerH.dropLast(1) + upperH.dropLast(1)
    }
}
