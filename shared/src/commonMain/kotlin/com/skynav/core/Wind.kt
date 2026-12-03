package com.skynav.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Wind as a vector the air moves TOWARDS (east, north) in m/s, plus the conventional "from" direction.
 * [quality] 1 (rough) … 5 (very good); [atMs] time of the newest circle used; [altitude] where it was measured.
 */
data class Wind(val east: Double, val north: Double, val quality: Int, val atMs: Long = 0L, val altitude: Double = 0.0,
                /** Measured continuously by the vario (Vector Vario), not from circles or the forecast. */
                val fromVario: Boolean = false) {
    val speed: Double get() = hypot(east, north)
    /** Meteorological direction: where the wind blows FROM, degrees. */
    val fromDeg: Double get() = (KMath.toDegrees(atan2(-east, -north)) + 360.0) % 360.0
}

/**
 * Circling wind estimator (fed every flying fix; only full circles flown within 60 s count).
 *
 * While circling at a roughly constant airspeed, the GPS ground-velocity vectors lie on a circle whose
 * centre is the wind vector and whose radius is the airspeed. After every full 360° we fit that circle by
 * least squares. Unlike averaging the velocities (the old method), a fit isn't biased when the turn rate
 * varies around the circle (tighter on one side, as in a real thermal), nor by missing or bunched fixes.
 *
 * Each circle is checked (enough fixes, all directions covered, plausible airspeed, small residual) and
 * graded 2–5. The reported wind is a weighted mean of the circles from the last 15 minutes: better circles
 * count more, older ones and ones flown far above or below you count less.
 */
class WindEstimator {
    private class V(val t: Long, val e: Double, val n: Double, val dTurn: Double = 0.0)
    private class Sample(val t: Long, val e: Double, val n: Double, val q: Int, val alt: Double, val pattern: Boolean = false)

    private val buf = ArrayList<V>()
    private val samples = ArrayList<Sample>()
    private var lastTrack: Double? = null
    private var lastT = 0L

    var wind: Wind? = null
        private set

    fun onFix(fix: Fix, circling: Boolean, altitude: Double = 0.0) {
        val gap = lastT != 0L && fix.timeMs - lastT > 4_000
        lastT = fix.timeMs
        patternFix(fix, circling && !gap, altitude)
        if (!circling || fix.groundSpeed < 1.0 || gap) { resetTurn(); if (!circling) refresh(fix.timeMs, altitude); return }
        if (fix.accuracy > 30f) return
        val tr = KMath.toRadians(fix.track)
        val dTurn = lastTrack?.let { Geo.angleDiff(fix.track, it) } ?: 0.0
        lastTrack = fix.track
        buf += V(fix.timeMs, fix.groundSpeed * sin(tr), fix.groundSpeed * cos(tr), dTurn)
        // a circle must be flown within 60 s; older fixes drop out (S-turns cancel each other out)
        while (buf.size > 1 && fix.timeMs - buf.first().t > 60_000) buf.removeAt(0)
        if (abs(buf.drop(1).sumOf { it.dTurn }) >= 360.0) {
            fitCircle(buf)?.let { (e, n, q) -> samples += Sample(fix.timeMs, e, n, q, altitude) }
            // keep the last quarter turn so the next circle starts without a gap
            val tail = buf.takeLast(buf.size / 4)
            buf.clear(); buf.addAll(tail.mapIndexed { i, p -> if (i == 0) V(p.t, p.e, p.n, 0.0) else p })
        }
        refresh(fix.timeMs, altitude)
    }

    private fun resetTurn() { buf.clear(); lastTrack = null }

    /** Forget everything measured (after the simulator: its wind isn't the real one). */
    fun clear() { resetTurn(); samples.clear(); pat.clear(); wind = null }

    // ---- Wind from turns that aren't circles: the landing pattern (downwind, base, final), S-turns, a change of
    // direction on a glide. At a steady airspeed the ground velocities still lie on a circle around the wind, even
    // when only part of it is flown: half a circle of directions is enough for a fit. Each direction (30° sector)
    // counts once, however long it was flown (a long downwind doesn't outweigh a short base leg).
    private class P(val t: Long, val e: Double, val n: Double, val alt: Double)
    private val pat = ArrayList<P>()
    private var patTryMs = 0L

    /** Set by the flight computer: thermalling now (the circle fits give the wind then). */
    var circlingNow = false
    private fun patternFix(fix: Fix, flying: Boolean, altitude: Double) {
        if (!flying || fix.accuracy > 30f) { pat.clear(); return }
        if (fix.groundSpeed >= 2.0) {
            val tr = KMath.toRadians(fix.track)
            pat += P(fix.timeMs, fix.groundSpeed * sin(tr), fix.groundSpeed * cos(tr), altitude)
        }
        while (pat.isNotEmpty() && fix.timeMs - pat.first().t > PATTERN_MS) pat.removeAt(0)
        if (fix.timeMs - patTryMs < 10_000 || pat.size < 30) return
        patTryMs = fix.timeMs
        // while circling, the circles give the wind
        if (circlingNow) return
        val fit = patternFit(pat.map { it.e to it.n }) ?: return
        val (e, n, q) = fit
        samples.removeAll { it.pattern || fix.timeMs - it.t > 120_000L }
        samples += Sample(fix.timeMs, e, n, q, pat.map { it.alt }.average(), pattern = true)
    }

    /** Combine recent circles into one wind (weighted by quality, age and height difference). */
    private fun refresh(now: Long, altitude: Double) {
        samples.removeAll { now - it.t > 15 * 60_000L }
        while (samples.size > 8) samples.removeAt(0)
        if (samples.isEmpty()) return // keep the last estimate until something better arrives
        var we = 0.0; var wn = 0.0; var w = 0.0; var wq = 0.0
        for (s in samples) {
            val age = (now - s.t) / 1000.0
            val weight = s.q * s.q * exp(-age / 600.0) * exp(-abs(altitude - s.alt) / 800.0)
            we += s.e * weight; wn += s.n * weight; w += weight; wq += s.q * weight
        }
        if (w <= 0) return
        val newest = samples.last()
        // one circle = at most quality 3; agreement between several circles earns the rest
        val q = (wq / w).let { if (samples.size == 1) minOf(it, 3.0) else it }.toInt().coerceIn(1, 5)
        wind = Wind(we / w, wn / w, q, newest.t, newest.alt)
    }

    companion object {
        /**
         * Least-squares circle through the velocity points (Kåsa fit). Returns (east, north, quality) of the
         * centre, or null if the circle isn't trustworthy.
         */
        internal fun fitCircle(pts: List<Any>): Triple<Double, Double, Int>? {
            @Suppress("UNCHECKED_CAST")
            val v = pts as List<V>
            if (v.size < 8) return null
            // solve [Σx² Σxy Σx; Σxy Σy² Σy; Σx Σy n] [D E F]ᵀ = -[Σx(x²+y²); Σy(x²+y²); Σ(x²+y²)]
            var sxx = 0.0; var sxy = 0.0; var syy = 0.0; var sx = 0.0; var sy = 0.0
            var sxz = 0.0; var syz = 0.0; var sz = 0.0
            for (p in v) {
                val z = p.e * p.e + p.n * p.n
                sxx += p.e * p.e; sxy += p.e * p.n; syy += p.n * p.n; sx += p.e; sy += p.n
                sxz += p.e * z; syz += p.n * z; sz += z
            }
            val n = v.size.toDouble()
            val sol = solve3(
                arrayOf(doubleArrayOf(sxx, sxy, sx), doubleArrayOf(sxy, syy, sy), doubleArrayOf(sx, sy, n)),
                doubleArrayOf(-sxz, -syz, -sz),
            ) ?: return null
            val cx = -sol[0] / 2; val cy = -sol[1] / 2
            val r2 = cx * cx + cy * cy - sol[2]
            if (r2 <= 0) return null
            val r = sqrt(r2)
            if (r < 4.0 || r > 25.0) return null // airspeed must be plausible for a paraglider/hang glider
            if (hypot(cx, cy) > 25.0) return null
            // every direction must be covered: largest gap between point angles below 90°
            val ang = v.map { atan2(it.n - cy, it.e - cx) }.sorted()
            var maxGap = ang.first() + 2 * KMath.PI - ang.last()
            for (i in 1 until ang.size) maxGap = maxOf(maxGap, ang[i] - ang[i - 1])
            if (maxGap > KMath.PI / 2) return null
            val rms = sqrt(v.sumOf { val d = hypot(it.e - cx, it.n - cy) - r; d * d } / n)
            val q = when { rms < 0.5 -> 5; rms < 0.9 -> 4; rms < 1.4 -> 3; rms < 2.2 -> 2; else -> return null }
            return Triple(cx, cy, q)
        }

        private fun solve3(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
            val m = Array(3) { i -> doubleArrayOf(a[i][0], a[i][1], a[i][2], b[i]) }
            for (c in 0 until 3) {
                val p = (c until 3).maxBy { abs(m[it][c]) }
                if (abs(m[p][c]) < 1e-9) return null
                val tmp = m[c]; m[c] = m[p]; m[p] = tmp
                for (r in 0 until 3) if (r != c) {
                    val f = m[r][c] / m[c][c]
                    for (k in c until 4) m[r][k] -= f * m[c][k]
                }
            }
            return DoubleArray(3) { m[it][3] / m[it][it] }
        }

        /** The landing-pattern window: turns within this long are fitted together. */
        const val PATTERN_MS = 120_000L

        /**
         * Wind from ground velocities ([east, north] m/s) flown in at least half a circle of directions at a steady
         * airspeed: mean velocity per 30° sector of direction, then a circle through those means (its centre is the
         * wind, its radius the airspeed). Null when the directions cover less than half a circle (4 sectors at
         * least), the airspeed isn't plausible or the points don't lie on a circle (speed bar, big ears changing it).
         */
        internal fun patternFit(vel: List<Pair<Double, Double>>): Triple<Double, Double, Int>? {
            val bins = Array(12) { mutableListOf<Pair<Double, Double>>() }
            for ((e, n) in vel) {
                val a = (KMath.toDegrees(atan2(e, n)) + 360.0) % 360.0
                bins[(a / 30.0).toInt() % 12] += e to n
            }
            val means = bins.filter { it.size >= 3 }.map { b -> b.sumOf { it.first } / b.size to b.sumOf { it.second } / b.size }
            if (means.size < 4) return null
            // directions covered: the largest gap between the sectors flown must be at most half a circle
            val ang = means.map { atan2(it.first, it.second) }.sorted()
            var maxGap = ang.first() + 2 * KMath.PI - ang.last()
            for (i in 1 until ang.size) maxGap = maxOf(maxGap, ang[i] - ang[i - 1])
            if (maxGap > KMath.PI + 1e-6) return null
            var sxx = 0.0; var sxy = 0.0; var syy = 0.0; var sx = 0.0; var sy = 0.0
            var sxz = 0.0; var syz = 0.0; var sz = 0.0
            for ((x, y) in means) {
                val z = x * x + y * y
                sxx += x * x; sxy += x * y; syy += y * y; sx += x; sy += y; sxz += x * z; syz += y * z; sz += z
            }
            val sol = solve3(arrayOf(doubleArrayOf(sxx, sxy, sx), doubleArrayOf(sxy, syy, sy), doubleArrayOf(sx, sy, means.size.toDouble())),
                doubleArrayOf(-sxz, -syz, -sz)) ?: return null
            val cx = -sol[0] / 2; val cy = -sol[1] / 2
            val r2 = cx * cx + cy * cy - sol[2]; if (r2 <= 0) return null
            val r = sqrt(r2)
            if (r < 6.0 || r > 16.0) return null                  // a paraglider's airspeed, 22–58 km/h
            if (hypot(cx, cy) > 0.8 * r) return null               // wind stronger than that: you'd be going backwards
            val rms = sqrt(means.sumOf { val d = hypot(it.first - cx, it.second - cy) - r; d * d } / means.size)
            val q = when { rms < 0.6 && maxGap < KMath.PI * 0.75 -> 3; rms < 1.2 -> 2; else -> return null }
            return Triple(cx, cy, q)
        }

        /** Test hook: build points from (east, north) pairs. */
        internal fun points(list: List<Pair<Double, Double>>): List<Any> = list.mapIndexed { i, (e, n) -> V(i * 1000L, e, n) }
    }
}

/**
 * Which wind to show (arrow, WIND tile, lee shading): the one measured from your circles, or the forecast.
 *
 * Measured wind is the real air you're flying in, so it wins while it is still representative:
 *  - newest circle at most [MAX_AGE_MS] old (wind changes during the day, and you move on), and
 *  - measured within [MAX_DALT] m of your current height (wind changes with height: in the valley
 *    vs above the ridge, below vs above an inversion).
 * Otherwise the forecast wind interpolated to your current altitude is used (marked "fcst").
 * With no forecast (no internet yet) an old measured wind is still better than nothing.
 * The two are never averaged: a model wind on a 2–10 km grid can't see valley or ridge effects.
 */
object WindChoice {
    const val MAX_AGE_MS = 20 * 60_000L
    const val MAX_DALT = 500.0

    /** Forecast km/h + "from" direction as a [Wind] (quality 0 = forecast). */
    fun forecastWind(kmh: Double?, fromDeg: Double?, altitude: Double = 0.0): Wind? {
        if (kmh == null || fromDeg == null) return null
        val ms = kmh / 3.6; val r = KMath.toRadians(fromDeg)
        return Wind(-ms * sin(r), -ms * cos(r), 0, 0L, altitude)
    }

    fun isRepresentative(measured: Wind, nowMs: Long, altitude: Double): Boolean =
        (nowMs <= 0L || nowMs - measured.atMs <= MAX_AGE_MS) && abs(altitude - measured.altitude) <= MAX_DALT

    /** The wind to show and whether it is the forecast; null if neither exists. */
    fun pick(measured: Wind?, forecast: Wind?, nowMs: Long, altitude: Double): Pair<Wind, Boolean>? = when {
        measured != null && isRepresentative(measured, nowMs, altitude) -> measured to false
        forecast != null -> forecast to true
        measured != null -> measured to false
        else -> null
    }
}
