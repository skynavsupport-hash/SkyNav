package com.skynav.core

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Side view: the terrain along a line ahead of the glider (your track, or the line to the next
 * turnpoint / Go-to point), your glide line down that line, and the airspace crossing it.
 *
 * The glide line uses the pilot's "arrival glide" (Settings → Competition / Task, default L/D 7)
 * corrected for the wind along the line: a headwind makes the ground glide flatter, a tailwind
 * longer. Terrain still loading is null and simply not drawn.
 */
object SideProfile {
    /** Typical trim airspeed of a paraglider, m/s (36 km/h), to turn wind into ground glide. */
    const val TRIM_AIRSPEED = 10.0

    data class Band(val fromM: Double, val toM: Double, val floor: Double, val ceiling: Double, val name: String)

    class Result(
        val rangeM: Double,
        /** Distance of each sample from the glider, m. */
        val dist: DoubleArray,
        /** Terrain height MSL at each sample, null while that tile is still loading. */
        val ground: Array<Double?>,
        val startAlt: Double,
        /** Glide ratio over the ground used for the line. */
        val groundGlide: Double,
        /** Where the glide line first meets the terrain, m from the glider (null: clears everything shown). */
        val impactM: Double?,
        /**
         * Smallest height of the glide line above the terrain along the whole line, m
         * (negative = the line goes into the ground by that much), and where it is.
         */
        val clearance: Double?,
        val clearanceAtM: Double?,
        val bands: List<Band>,
        val targetM: Double?,
        val targetName: String?,
        /**
         * Along your track (no target): where the glide line simply meets flat or falling ground after the hills,
         * i.e. where you'd land, m. Then [clearance] is over the hills before it (null: no hill before it), not "short".
         */
        val landsAtM: Double? = null,
    ) {
        fun glideAt(m: Double) = startAlt - m / groundGlide
    }

    /** Ground glide ratio for an air glide ratio [airGlide] flying [bearing] in [wind] (m/s components it blows towards). */
    fun groundGlide(airGlide: Double, bearing: Double, wind: Wind?): Double {
        if (wind == null) return airGlide
        val b = KMath.toRadians(bearing)
        val tail = wind.east * sin(b) + wind.north * cos(b)
        val gs = (TRIM_AIRSPEED + tail).coerceAtLeast(TRIM_AIRSPEED * 0.15)
        return airGlide * gs / TRIM_AIRSPEED
    }

    /** Point [meters] from (lat, lon) towards [bearing]. */
    fun destination(lat: Double, lon: Double, bearing: Double, meters: Double): Pair<Double, Double> {
        val r = 6_371_000.0
        val d = meters / r; val b = KMath.toRadians(bearing)
        val la1 = KMath.toRadians(lat); val lo1 = KMath.toRadians(lon)
        val la2 = asin(sin(la1) * cos(d) + cos(la1) * sin(d) * cos(b))
        val lo2 = lo1 + atan2(sin(b) * sin(d) * cos(la1), cos(d) - sin(la1) * sin(la2))
        return KMath.toDegrees(la2) to ((KMath.toDegrees(lo2) + 540.0) % 360.0 - 180.0)
    }

    fun compute(
        lat: Double, lon: Double, bearing: Double, rangeM: Double, altitude: Double, groundGlide: Double,
        ground: GroundElevation?, airspace: List<Airspace>, samples: Int = 80,
        targetM: Double? = null, targetName: String? = null,
    ): Result {
        val n = samples.coerceAtLeast(2)
        val dist = DoubleArray(n) { rangeM * it / (n - 1) }
        val pts = Array(n) { destination(lat, lon, bearing, dist[it]) }
        val gnd = Array(n) { i -> ground?.at(pts[i].first, pts[i].second) }
        val gg = groundGlide.coerceAtLeast(0.5)
        var impact: Double? = null
        var minClear: Double? = null; var minAt: Double? = null
        // with a target (next turnpoint, Go-to point) only the terrain up to it counts: beyond it the line going into
        // the ground doesn't matter (Dec 2026: "Short by 380 m at 10 km" with the turnpoint at 6.8 km)
        val limit = (targetM ?: rangeM) + 1.0
        fun clear(i: Int): Double? = gnd[i]?.let { altitude - dist[i] / gg - it }
        for (i in 0 until n) {
            val g = gnd[i] ?: continue
            val c = altitude - dist[i] / gg - g
            if (dist[i] <= limit && (minClear == null || c < minClear)) { minClear = c; minAt = dist[i] }
            if (impact == null && c < 0 && i > 0) {
                // interpolate between the last clear sample and this one
                val pg = gnd[i - 1]
                impact = if (pg != null) {
                    val pc = altitude - dist[i - 1] / gg - pg
                    dist[i - 1] + (dist[i] - dist[i - 1]) * (pc / (pc - c)).coerceIn(0.0, 1.0)
                } else dist[i]
            }
        }
        // Along your track: where the line meets the ground, is that a slope you'd fly into (the ground keeps rising
        // beyond it) or flat ground behind the hills where you'd simply land? Landing isn't "short".
        var landsAt: Double? = null
        val imp = impact
        if (targetM == null && imp != null) {
            val i0 = dist.indexOfFirst { it >= imp }.coerceAtLeast(0)
            val g0 = (i0 until n).firstNotNullOfOrNull { gnd[it] }
            if (g0 != null) {
                var crestI = i0; var crestG: Double = g0
                for (j in i0 until n) {
                    // only the ground right where you'd touch down: a hill 1.5 km further on doesn't make it a slope
                    // (Dec 2026 video: "Short by 680 m at 2.0 km" while landing on the flat before it)
                    if (dist[j] > imp + 500) break
                    val g = gnd[j] ?: continue
                    if (g >= crestG) { crestG = g; crestI = j }
                }
                // the lowest ground in the last km before it: up a slope or a face, the line meets ground well above that
                var lowBefore: Double = g0
                for (j in 0 until i0) { val g = gnd[j] ?: continue; if (dist[j] >= imp - 1000) lowBefore = minOf(lowBefore, g) }
                if (crestG - lowBefore < 40.0) {
                    landsAt = imp
                    // how well you clear the hill tops before it (local highs, not the last 300 m before touchdown)
                    minClear = null; minAt = null
                    for (i in 1 until i0) {
                        val g = gnd[i] ?: continue
                        if (dist[i] > imp - 300) break
                        val gp = gnd[i - 1] ?: continue; val gn = gnd.getOrNull(i + 1) ?: continue
                        if (g < gp || g < gn || g < g0 + 30.0) continue    // a hill top, standing above where you land
                        val c = clear(i) ?: continue
                        if (minClear == null || c < minClear) { minClear = c; minAt = dist[i] }
                    }
                } else {
                    // a slope: short by the most the hill stands above the line, up to its crest
                    minClear = null; minAt = null
                    for (i in 0..crestI) {
                        val c = clear(i) ?: continue
                        if (minClear == null || c < minClear) { minClear = c; minAt = dist[i] }
                    }
                }
            }
        }
        // airspace crossing the line: contiguous runs of samples inside each airspace
        val bands = ArrayList<Band>()
        val near = airspace.filter { a ->
            pts.any { (pl, po) -> pl >= a.minLat - 0.01 && pl <= a.maxLat + 0.01 && po >= a.minLon - 0.01 && po <= a.maxLon + 0.01 }
        }
        for (a in near) {
            var start = -1
            for (i in 0..n) {
                val inside = i < n && a.containsHorizontally(pts[i].first, pts[i].second)
                if (inside && start < 0) start = i
                if (!inside && start >= 0) {
                    val gMid = gnd[(start + i - 1) / 2] ?: 0.0
                    bands += Band(dist[start], dist[i - 1], a.floor.meters(gMid), a.ceiling.meters(gMid), a.name)
                    start = -1
                }
            }
        }
        return Result(rangeM, dist, gnd, altitude, gg, impact, minClear, minAt, bands, targetM, targetName, landsAt)
    }

    /** Range to show: 4 km low down, growing with height above ground, up to 20 km. Rounded to a nice number. */
    /**
     * A hill in the way: the first point (m from the glider), no further than [maxDist], where terrain that rises
     * at least [rise] m above the ground under you now comes within [margin] m of your glide line (or above it).
     * Flat ground where you'd simply land at the end of the glide doesn't count. Null: nothing in the way.
     * (It was 200 m and the whole profile, up to 20 km: the side view came up for hills far beyond any decision.)
     */
    fun hillAhead(r: Result, margin: Double = 50.0, rise: Double = 150.0, maxDist: Double = 5000.0): Double? {
        val here = r.ground.firstOrNull { it != null } ?: return null
        for (i in r.dist.indices) {
            val g = r.ground[i] ?: continue
            if (r.dist[i] < 100) continue
            if (r.dist[i] > maxDist) break
            if (g >= here + rise && g >= r.glideAt(r.dist[i]) - margin) return r.dist[i]
        }
        return null
    }

    /**
     * On a hill, not over flat ground: the ground under you stands at least [relief] m above the lowest ground within
     * [radius] m (17 points: here and two rings of 8; 300 m and 60 m since the 500 m / 50 m first try still came on
     * only at 60 m AGL over gently falling ground). The landing zone (fields within glide, the zoom to them, the
     * satellite map) stays off there: low on a slope or a ridge top you're soaring or working a thermal off it, not
     * choosing a field. Over the flat at the foot of a hill the ground under you is about the lowest around, so the
     * landing zone shows (Dec 2026: it used to go by all the relief around, and stayed off down to 17 m near Kamshet's
     * hill). [wasHills] gives it a margin (on at [relief], off again 20 m below) so it doesn't flicker.
     * Null: the terrain isn't loaded yet.
     */
    fun onHills(ground: GroundElevation, lat: Double, lon: Double, wasHills: Boolean = false,
                radius: Double = 300.0, relief: Double = 60.0): Boolean? {
        val here = ground.at(lat, lon) ?: return null
        var lo = Double.MAX_VALUE; var n = 0
        fun add(la: Double, lo2: Double) { ground.at(la, lo2)?.let { lo = minOf(lo, it); n++ } }
        add(lat, lon)
        val mLat = 1.0 / 111_195.0
        val mLon = 1.0 / (111_195.0 * kotlin.math.cos(lat * kotlin.math.PI / 180.0).coerceAtLeast(0.01))
        for (r in doubleArrayOf(radius / 2, radius)) for (k in 0 until 8) {
            val a = k * kotlin.math.PI / 4
            add(lat + kotlin.math.cos(a) * r * mLat, lon + kotlin.math.sin(a) * r * mLon)
        }
        if (n < 9) return null
        return here - lo >= (if (wasHills) relief - 20 else relief)
    }

    fun autoRange(agl: Double?, groundGlide: Double): Double {
        val reach = (agl ?: 800.0).coerceAtLeast(150.0) * groundGlide.coerceIn(2.0, 15.0) * 1.3
        val steps = doubleArrayOf(2000.0, 3000.0, 4000.0, 6000.0, 8000.0, 10000.0, 15000.0, 20000.0)
        return steps.firstOrNull { it >= reach } ?: 20000.0
    }

}
