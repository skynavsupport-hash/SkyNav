package com.skynav.core

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Where you can still land in a straight glide: the edge of the area, every 360/[rays]°. Each direction is flown
 * out over the terrain: ground speed from the wind triangle (the wing points a little into the cross-wind so the
 * track stays on the ray), height lost = sink × time, and the ray ends where the glider meets the ground. So the
 * area is short upwind and towards rising ground, long downwind and over valleys. Straight glides only: no turns,
 * no lift or sink, no flare margin.
 *
 * Terrain data is only good to ±5–10 m in flat country (buildings and trees partly in it, ~30 m grid); low down
 * (13 m up, a 120 m glide) that noise alone made a lumpy ring. So differences under [NOISE] m from the ground under
 * you are ignored (real slopes still count, less those [NOISE] m), and a single direction sticking out from both its
 * neighbours is brought in line with them.
 */
object LandingReach {
    /** Below this wind (m/s, 3 km/h) the whole area counts as into wind: above it even a light tailwind adds to the
     *  ground speed you have to run out on landing. */
    const val SPLIT_WIND = 3.0 / 3.6
    /** Terrain differences under this (m) from the ground under you are treated as flat: data noise, buildings. */
    const val NOISE = 8.0
    /** A measured glide above this is lift, not a glide to land on: no touchdown spot, no "now" ring. */
    const val MAX_GLIDE = 30.0

    /**
     * The optimistic (outer) ring: in each direction the farther of [a] (e.g. the wing's glide at trim) and [b] (the
     * glide you're getting now), so the touchdown spot at your measured glide never lies outside it. Same directions
     * in both (as [area] gives them); [b] empty → [a].
     */
    fun farther(a: List<Pair<Double, Double>>, b: List<Pair<Double, Double>>, lat: Double, lon: Double): List<Pair<Double, Double>> {
        if (b.size != a.size) return a
        val cl = cos(KMath.toRadians(lat))
        fun d(p: Pair<Double, Double>) = kotlin.math.hypot(p.first - lat, (p.second - lon) * cl)
        return a.indices.map { if (d(b[it]) > d(a[it])) b[it] else a[it] }
    }

    /**
     * The glide you're getting now as an airspeed and sink rate for [area]: sink = ground speed / measured glide over
     * the ground; airspeed = your ground velocity ([groundSpeed] m/s along [trackDeg]) minus the [wind]. Null while
     * that glide isn't usable (see [MAX_GLIDE]) or you're hardly moving.
     */
    fun nowGlide(groundSpeed: Double, trackDeg: Double, glide: Double?, wind: Wind?): Pair<Double, Double>? {
        if (glide == null || glide !in 1.0..MAX_GLIDE || groundSpeed < 2.0) return null
        val t = KMath.toRadians(trackDeg)
        val air = kotlin.math.hypot(groundSpeed * sin(t) - (wind?.east ?: 0.0), groundSpeed * cos(t) - (wind?.north ?: 0.0))
        if (air < 2.0) return null
        return air to groundSpeed / glide
    }

    /**
     * For each of [rays] directions (as in [area]): true where you'd arrive flying into wind or across it (within 90°
     * of where the wind comes from), false downwind of you, where you'd arrive with the wind behind you.
     */
    fun intoWind(rays: Int, wind: Wind?): BooleanArray {
        if (wind == null || wind.speed < SPLIT_WIND) return BooleanArray(rays) { true }
        val from = wind.fromDeg
        return BooleanArray(rays) { k -> val d = kotlin.math.abs(((360.0 * k / rays - from + 540) % 360) - 180); d <= 90.0 + 1e-9 }
    }

    /**
     * Where you'd touch down if you keep going as you are: along your ground [trackDeg] over the terrain, losing
     * 1 m per [glide] m (your measured glide over the ground, so the wind is already in it), until you meet the
     * ground (differences under [NOISE] m count as flat, as in [area]). Null below the ground, without a sensible
     * glide (1–[MAX_GLIDE]: above that you're in lift, not landing), or beyond 30 km.
     */
    fun spot(lat: Double, lon: Double, altitude: Double, trackDeg: Double, glide: Double,
             ground: GroundElevation?, groundHere: Double): Pair<Double, Double>? {
        if (altitude <= groundHere || glide !in 1.0..MAX_GLIDE) return null
        val mLat = 111_195.0; val mLon = 111_195.0 * cos(KMath.toRadians(lat))
        val b = KMath.toRadians(trackDeg); val ue = sin(b); val un = cos(b)
        val maxD = minOf(30_000.0, (altitude - groundHere + 800) * glide)
        val step = max(10.0, maxD / 300)
        var prevD = 0.0; var prevM = altitude - groundHere; var x = step
        while (x <= maxD) {
            val raw = ground?.at(lat + x * un / mLat, lon + x * ue / mLon) ?: groundHere
            val dg = raw - groundHere
            val g = groundHere + if (kotlin.math.abs(dg) <= NOISE) 0.0 else dg - kotlin.math.sign(dg) * NOISE
            val m = altitude - x / glide - g
            if (m <= 0) { val d = prevD + step * prevM / (prevM - m); return (lat + d * un / mLat) to (lon + d * ue / mLon) }
            prevD = x; prevM = m; x += step
        }
        return null
    }

    fun area(
        lat: Double, lon: Double, altitude: Double,
        /** True airspeed (m/s) and still-air sink (m/s) of the glide. */
        airspeed: Double, sink: Double,
        wind: Wind?,
        ground: GroundElevation?,
        /** Ground under the glider; also used where the terrain has no data. */
        groundHere: Double,
        rays: Int = 36,
    ): List<Pair<Double, Double>> {
        if (altitude <= groundHere || airspeed <= 0 || sink <= 0) return emptyList()
        val we = wind?.east ?: 0.0; val wn = wind?.north ?: 0.0
        val mLat = 111_195.0; val mLon = 111_195.0 * cos(KMath.toRadians(lat))
        val out = ArrayList<Pair<Double, Double>>(rays)
        val dist = DoubleArray(rays); val dirs = Array(rays) { 0.0 to 0.0 }
        for (k in 0 until rays) {
            val b = KMath.toRadians(360.0 * k / rays); val ue = sin(b); val un = cos(b)
            val along = we * ue + wn * un; val cross = we * un - wn * ue
            val disc = airspeed * airspeed - cross * cross
            val gs = if (disc <= 0) 0.0 else along + sqrt(disc)
            var d = 0.0
            if (gs > 0.3) {
                val drop = sink / gs                                    // height lost per metre over the ground
                val maxD = minOf(30_000.0, (altitude - groundHere + 800) / drop)   // valleys up to 800 m lower
                val step = max(15.0, maxD / 200)
                var prevD = 0.0; var prevM = altitude - groundHere
                var x = step
                while (true) {
                    if (x > maxD) { d = maxD; break }
                    val h = altitude - x * drop
                    val raw = ground?.at(lat + x * un / mLat, lon + x * ue / mLon) ?: groundHere
                    val dg = raw - groundHere
                    val g = groundHere + if (kotlin.math.abs(dg) <= NOISE) 0.0 else dg - kotlin.math.sign(dg) * NOISE
                    val m = h - g
                    if (m <= 0) { d = prevD + step * prevM / (prevM - m); break }
                    prevD = x; prevM = m; x += step
                }
            }
            dist[k] = d; dirs[k] = ue to un
        }
        // a lone spike or notch (one direction beyond both neighbours the same way) back to the nearer neighbour
        val sm = DoubleArray(rays) { k ->
            val a = dist[(k + rays - 1) % rays]; val b = dist[(k + 1) % rays]; val d = dist[k]
            when { d > maxOf(a, b) -> maxOf(a, b); d < minOf(a, b) -> minOf(a, b); else -> d }
        }
        for (k in 0 until rays) { val (ue, un) = dirs[k]; out += (lat + sm[k] * un / mLat) to (lon + sm[k] * ue / mLon) }
        return out
    }
}
