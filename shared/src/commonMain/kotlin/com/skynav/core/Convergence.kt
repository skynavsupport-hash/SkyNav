package com.skynav.core

import kotlin.math.cos
import kotlin.math.hypot

/**
 * Convergence: where winds blow together, the air has to go up (lift lines, sea-breeze fronts, valley winds meeting).
 *
 * From pilots' measured winds: for each pair of winds 1.5–15 km apart (and within 800 m of height of each other),
 * the part of each wind along the line between them. If both blow towards the other (each at least 0.7 m/s), they
 * meet in between: where the along-line wind passes through zero, nearer the weaker side. The line is drawn across
 * there, at right angles to the pair. Strength = closing speed / distance (1/s).
 *
 * From a forecast grid: horizontal divergence by central differences; negative = converging.
 */
object Convergence {
    data class Obs(val lat: Double, val lon: Double, val alt: Double, val east: Double, val north: Double, val ageS: Long,
                   /** Height above the ground, if known: bands leave out winds near the ground (friction, lee). */
                   val agl: Double? = null)
    /** Wind slowing in the same direction: a zone along the gap between two winds, [corners] round its edge. */
    data class Band(val corners: List<Pair<Double, Double>>, /** 1/s */ val strength: Double, /** m/s */ val closing: Double,
                    val from: Obs, val to: Obs)
    data class Line(val aLat: Double, val aLon: Double, val bLat: Double, val bLon: Double,
                    val lat: Double, val lon: Double, /** 1/s */ val strength: Double, /** m/s */ val closing: Double,
                    /** The two winds that make it. */ val from: Obs, val to: Obs)
    data class Cell(val lat: Double, val lon: Double, val halfLat: Double, val halfLon: Double, /** 1/s, < 0 */ val div: Double)

    const val MIN_ALONG = 0.7
    const val MAX_KM = 15.0
    const val MAX_AGE_S = 1200L
    /** Forecast convergence shaded from this (1/s): 1 m/s closing between neighbours 4 km either side (8 km). Below
     *  it, e.g. on a calm evening, model noise isn't shown. */
    const val GRID_MIN = 1.25e-4
    /** Forecast wind under this (m/s, ~5 km/h) is shown as calm. */
    const val CALM = 1.4
    /** The calm wash covers forecast wind under this (m/s, ~8 km/h), darkest where it's still (as Windy's purple). */
    const val WASH = 2.2

    fun fromWinds(obs: List<Obs>, maxKm: Double = MAX_KM, maxAltDiff: Double = 800.0, maxAgeS: Long = MAX_AGE_S): List<Line> {
        val o = obs.filter { it.ageS <= maxAgeS && hypot(it.east, it.north) >= MIN_ALONG }
        val out = ArrayList<Line>()
        for (i in o.indices) for (j in i + 1 until o.size) {
            val a = o[i]; val b = o[j]
            if (kotlin.math.abs(a.alt - b.alt) > maxAltDiff) continue
            val mLon = 111_195.0 * cos(KMath.toRadians((a.lat + b.lat) / 2))
            val dx = (b.lon - a.lon) * mLon; val dy = (b.lat - a.lat) * 111_195.0
            val d = hypot(dx, dy)
            if (d < 1500 || d > maxKm * 1000) continue
            val ux = dx / d; val uy = dy / d
            val ca = a.east * ux + a.north * uy            // a's wind towards b
            val cb = -(b.east * ux + b.north * uy)         // b's wind towards a
            if (ca < MIN_ALONG || cb < MIN_ALONG) continue
            val s = d * ca / (ca + cb)                     // where the along-line wind is zero
            val pLat = a.lat + uy * s / 111_195.0; val pLon = a.lon + ux * s / mLon
            val h = (d * 0.4).coerceIn(1000.0, 3000.0)    // half length of the line drawn
            out += Line(pLat + ux * h / 111_195.0, pLon - uy * h / mLon, pLat - ux * h / 111_195.0, pLon + uy * h / mLon,
                pLat, pLon, (ca + cb) / d, ca + cb, a, b)
        }
        return out.sortedByDescending { it.strength }.take(12)
    }

    /**
     * Bands: the same wind direction (within 60°), but faster behind than ahead, so the air piles up somewhere in
     * between. Two winds can't say where, so the whole gap is shaded. Only along the wind (the second pilot is
     * downwind of the first, within 60°), within 500 m of height, at least 300 m above the ground where that's known,
     * and slowing by at least 1 m/s. Pairs that meet head-on are lines, not bands.
     */
    fun bandsFromWinds(obs: List<Obs>, maxKm: Double = MAX_KM, maxAltDiff: Double = 500.0, maxAgeS: Long = MAX_AGE_S): List<Band> {
        val o = obs.filter { it.ageS <= maxAgeS && hypot(it.east, it.north) >= 1.0 && (it.agl == null || it.agl >= 300) }
        val out = ArrayList<Band>()
        for (i in o.indices) for (j in o.indices) {
            if (i == j) continue
            val a = o[i]; val b = o[j]                      // a upwind, b downwind
            if (kotlin.math.abs(a.alt - b.alt) > maxAltDiff) continue
            val sa = hypot(a.east, a.north); val sb = hypot(b.east, b.north)
            if ((a.east * b.east + a.north * b.north) / (sa * sb) < 0.5) continue          // directions within 60°
            val mLon = 111_195.0 * cos(KMath.toRadians((a.lat + b.lat) / 2))
            val dx = (b.lon - a.lon) * mLon; val dy = (b.lat - a.lat) * 111_195.0
            val d = hypot(dx, dy)
            if (d < 1500 || d > maxKm * 1000) continue
            val ux = dx / d; val uy = dy / d
            val me = (a.east + b.east) / 2; val mn = (a.north + b.north) / 2
            if ((me * ux + mn * uy) / hypot(me, mn) < 0.5) continue                    // b is downwind of a
            val ca = a.east * ux + a.north * uy; val cb = b.east * ux + b.north * uy
            if (cb <= 0) continue                                                        // head-on: a line
            val closing = ca - cb
            if (closing < 1.0) continue
            val w = (d * 0.25).coerceIn(700.0, 2000.0)
            val px = -uy * w; val py = ux * w
            val c = listOf(a.lat + py / 111_195.0 to a.lon + px / mLon, b.lat + py / 111_195.0 to b.lon + px / mLon,
                           b.lat - py / 111_195.0 to b.lon - px / mLon, a.lat - py / 111_195.0 to a.lon - px / mLon)
            out += Band(c, closing / d, closing, a, b)
        }
        return out.sortedByDescending { it.strength }.take(12)
    }

    /**
     * Meeting lines in a forecast grid: between each pair of neighbouring points (east-west and north-south) where
     * the winds blow towards each other (closing at least 2 × [MIN_ALONG] m/s; a calm point counts only with wind coming
     * back from beyond it), a piece of
     * line across the gap at the point where they cancel. Neighbouring pieces join up along the meeting zone.
     */
    fun gridLines(lats: DoubleArray, lons: DoubleArray, east: Array<DoubleArray>, north: Array<DoubleArray>): List<Line> {
        val out = ArrayList<Line>()
        fun obs(r: Int, c: Int) = Obs(lats[r], lons[c], 0.0, east[r][c], north[r][c], 0)
        for (r in lats.indices) for (c in lons.indices) {
            for ((r2, c2) in listOf(r to c + 1, r + 1 to c)) {
                if (r2 >= lats.size || c2 >= lons.size) continue
                val a = obs(r, c); val b = obs(r2, c2)
                if (a.east.isNaN() || a.north.isNaN() || b.east.isNaN() || b.north.isNaN()) continue
                val mLon = 111_195.0 * cos(KMath.toRadians((a.lat + b.lat) / 2))
                val dx = (b.lon - a.lon) * mLon; val dy = (b.lat - a.lat) * 111_195.0
                val d = hypot(dx, dy); val ux = dx / d; val uy = dy / d
                val ca = a.east * ux + a.north * uy; val cb = -(b.east * ux + b.north * uy)
                // Only winds that really blow towards each other: a must blow towards b and b back towards a, closing
                // at least 1.4 m/s. Wind that just dies out (blows into a calm point with nothing coming the other way)
                // is no meeting line: that's the calm wash. A calm far point still counts when the point beyond it
                // blows back (A → calm ← C): the line then goes through the calm point. A calm near point doesn't (the
                // pair before it has the line already).
                if (ca <= 0 || cb < 0) continue
                var closing = ca + cb
                if (cb < MIN_ALONG / 2) {
                    val r3 = r2 + (r2 - r); val c3 = c2 + (c2 - c)
                    if (r3 >= lats.size || c3 >= lons.size) continue
                    val f = obs(r3, c3)
                    if (f.east.isNaN() || f.north.isNaN()) continue
                    val cf = -(f.east * ux + f.north * uy)       // the point beyond, towards a
                    if (cf < MIN_ALONG / 2) continue                  // nothing comes back: the wind just dies out
                    closing = ca + cf
                }
                if (closing < 2 * MIN_ALONG) continue
                val s = d * ca / (ca + cb)
                val pLat = a.lat + uy * s / 111_195.0; val pLon = a.lon + ux * s / mLon
                val h = d / 2                                  // across the whole cell, so pieces join
                out += Line(pLat + ux * h / 111_195.0, pLon - uy * h / mLon, pLat - ux * h / 111_195.0, pLon + uy * h / mLon,
                    pLat, pLon, closing / d, closing, a, b)
            }
        }
        return out
    }

    data class Seg(val aLat: Double, val aLon: Double, val bLat: Double, val bLon: Double, /** 1/s */ val strength: Double)

    /**
     * The meeting points of [gridLines] joined into continuous lines: two points are joined when they're within
     * 1.5 grid steps and no third point is nearer to both (so a front gives one chain, not a staircase or triangles).
     * Only lines joining at least [minPoints] points are kept (3: about two grid steps long): a lone piece or two is
     * a wiggle in an even wind, not a meeting line.
     */
    fun gridFronts(lats: DoubleArray, lons: DoubleArray, east: Array<DoubleArray>, north: Array<DoubleArray>, minPoints: Int = 3): List<Seg> {
        val pts = gridLines(lats, lons, east, north)
        if (pts.isEmpty()) return emptyList()
        val mLon = 111_195.0 * cos(KMath.toRadians(lats[lats.size / 2]))
        val step = minOf((lats[1] - lats[0]) * 111_195.0, (lons[1] - lons[0]) * mLon)
        fun d(a: Line, b: Line) = hypot((a.lat - b.lat) * 111_195.0, (a.lon - b.lon) * mLon)
        val edges = ArrayList<Pair<Int, Int>>()
        val group = IntArray(pts.size) { it }
        fun root(x: Int): Int { var r = x; while (group[r] != r) r = group[r]; return r }
        for (i in pts.indices) for (j in i + 1 until pts.size) {
            val dij = d(pts[i], pts[j]); if (dij > 1.5 * step) continue
            if (pts.indices.any { k -> k != i && k != j && d(pts[i], pts[k]) < dij && d(pts[j], pts[k]) < dij }) continue
            edges += i to j; group[root(i)] = root(j)
        }
        val size = HashMap<Int, Int>(); pts.indices.forEach { val r = root(it); size[r] = (size[r] ?: 0) + 1 }
        return edges.filter { (i, _) -> (size[root(i)] ?: 0) >= minPoints }.map { (i, j) ->
            Seg(pts[i].lat, pts[i].lon, pts[j].lat, pts[j].lon, (pts[i].strength + pts[j].strength) / 2) }
    }

    /**
     * The calm wash, relative to the wind around: the grid split [k] × [k] per cell, the wind blended between the
     * corners, and each piece much calmer than the area's typical wind — under half its 75th-percentile speed, and
     * under [WASH] — as [lat, lon, half height, half width (degrees), calmness 0–1]. Nothing when that typical wind
     * is under 10 km/h (an even light wind or a calm evening: nothing stands out). A 6th value, 0–1, fades the
     * pieces out over the outer [feather] of the grid, so the wash has no hard square edge on the map.
     */
    fun calmWash(lats: DoubleArray, lons: DoubleArray, east: Array<DoubleArray>, north: Array<DoubleArray>, k: Int = 4,
                 /** false: every piece under [WASH], whatever the wind around (as Windy's purple). */ relative: Boolean = true,
                 feather: Double = 0.18): List<DoubleArray> {
        val sp = ArrayList<Double>()
        for (r in lats.indices) for (c in lons.indices) hypot(east[r][c], north[r][c]).let { if (!it.isNaN()) sp += it }
        if (sp.isEmpty()) return emptyList()
        sp.sort(); val p75 = sp[(sp.size * 0.75).toInt().coerceAtMost(sp.size - 1)]
        if (relative && p75 < 2.8) return emptyList()
        val lim = if (relative) minOf(WASH, p75 / 2) else WASH
        val out = ArrayList<DoubleArray>()
        val hLat = (lats[1] - lats[0]) / k / 2; val hLon = (lons[1] - lons[0]) / k / 2
        for (r in 0 until lats.size - 1) for (c in 0 until lons.size - 1) for (a in 0 until k) for (b in 0 until k) {
            val fy = (a + 0.5) / k; val fx = (b + 0.5) / k
            fun bl(m: Array<DoubleArray>) = m[r][c] * (1 - fx) * (1 - fy) + m[r][c + 1] * fx * (1 - fy) + m[r + 1][c] * (1 - fx) * fy + m[r + 1][c + 1] * fx * fy
            val s = hypot(bl(east), bl(north)); if (s.isNaN() || s >= lim) continue
            // how far in from the grid's edge (0 at the edge, 0.5 in the middle), smoothly faded over the outer band
            val gy = (r + fy) / (lats.size - 1); val gx = (c + fx) / (lons.size - 1)
            val e = (minOf(gx, 1 - gx, gy, 1 - gy) / feather).coerceIn(0.0, 1.0)
            val fade = if (feather <= 0) 1.0 else e * e * (3 - 2 * e)
            if (fade < 0.03) continue
            out += doubleArrayOf(lats[r] + (lats[r + 1] - lats[r]) * fy, lons[c] + (lons[c + 1] - lons[c]) * fx, hLat, hLon, 1 - s / lim, fade)
        }
        return out
    }

    /**
     * Divergence on a regular grid: rows south to north ([lats]), columns west to east ([lons]); [east]/[north] in m/s
     * as [row][col] (NaN = missing). Cells around the inner points where it converges by at least [min] 1/s.
     */
    fun grid(lats: DoubleArray, lons: DoubleArray, east: Array<DoubleArray>, north: Array<DoubleArray>, min: Double = GRID_MIN): List<Cell> {
        val out = ArrayList<Cell>()
        for (r in 1 until lats.size - 1) for (c in 1 until lons.size - 1) {
            val mLon = 111_195.0 * cos(KMath.toRadians(lats[r]))
            val dx = (lons[c + 1] - lons[c - 1]) * mLon; val dy = (lats[r + 1] - lats[r - 1]) * 111_195.0
            val div = (east[r][c + 1] - east[r][c - 1]) / dx + (north[r + 1][c] - north[r - 1][c]) / dy
            if (div.isNaN() || div > -min) continue
            out += Cell(lats[r], lons[c], (lats[r + 1] - lats[r - 1]) / 4, (lons[c + 1] - lons[c - 1]) / 4, div)
        }
        return out
    }
}
