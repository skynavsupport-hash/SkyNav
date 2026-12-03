package com.skynav.core

/**
 * Best FAI triangle anywhere in the track (XContest-style), recomputed in flight.
 *
 * - The track is thinned to ≤ [maxPoints] points (evenly spaced by distance) so the search stays fast.
 * - A triangle uses three track points in time order (i < j < k); it's FAI when every leg is
 *   ≥ 28 % of the perimeter.
 * - It only counts once "closed": some point before i and some point after k must be within
 *   [closeRatio] (20 %) of the perimeter of each other.
 *
 * Results:
 *  - [Result.best]: the largest FAI triangle that is already closed;
 *  - [Result.ifClosedNow]: the largest FAI triangle using your current position as the third
 *    point, with the distance you'd still need to fly back to close it.
 */
class FaiOptimizer(private val maxPoints: Int = 160, private val closeRatio: Double = 0.2) {
    data class P(val lat: Double, val lon: Double)
    data class Triangle(val a: P, val b: P, val c: P, val perimeter: Double, val start: P, val closingGap: Double)
    /** [flat]: the best closed triangle of any shape (XContest "flat triangle"), by its XContest distance
     *  (perimeter − closing gap). Null when none is closed. */
    data class Result(val best: Triangle?, val ifClosedNow: Triangle?, val pairForSectors: Pair<P, P>?, val flat: Triangle? = null)

    private val pts = ArrayList<P>()
    private var spacing = 150.0

    /** Add a fix (call once per second while flying). */
    fun add(lat: Double, lon: Double) {
        val last = pts.lastOrNull()
        if (last == null || Geo.distance(last.lat, last.lon, lat, lon) >= spacing) pts += P(lat, lon)
        if (pts.size > maxPoints) thin()
    }

    private fun thin() {
        spacing *= 1.6
        val kept = ArrayList<P>()
        for (p in pts) {
            val l = kept.lastOrNull()
            if (l == null || Geo.distance(l.lat, l.lon, p.lat, p.lon) >= spacing) kept += p
        }
        if (kept.last() != pts.last()) kept += pts.last()
        pts.clear(); pts.addAll(kept)
    }

    val size: Int get() = pts.size

    /**
     * XC free distance (XContest/WXC "free flight"): the longest path start → up to 3 turnpoints → end,
     * all taken in order from the track (simplified track + current position). O(n²), n ≤ ~160.
     */
    fun freeDistance(curLat: Double, curLon: Double): Double {
        val p = ArrayList(pts).apply { val l = lastOrNull(); if (l == null || l.lat != curLat || l.lon != curLon) add(P(curLat, curLon)) }
        val n = p.size
        if (n < 2) return 0.0
        // best[j] after k legs = longest path of k legs ending at point j
        var best = DoubleArray(n) // 0 legs: 0 everywhere
        repeat(4) {
            val next = DoubleArray(n)
            for (j in 0 until n) {
                var m = best[j] // fewer legs allowed (a leg of zero length)
                for (i in 0 until j) { val v = best[i] + d(p[i], p[j]); if (v > m) m = v }
                next[j] = m
            }
            best = next
        }
        return best.max()
    }

    private fun d(a: P, b: P) = Geo.distance(a.lat, a.lon, b.lat, b.lon)

    fun compute(curLat: Double, curLon: Double): Result {
        val n = pts.size
        if (n < 3) return Result(null, null, null)
        val dist = Array(n) { i -> DoubleArray(n) { j -> if (j > i) d(pts[i], pts[j]) else 0.0 } }
        fun dd(i: Int, j: Int) = if (i < j) dist[i][j] else dist[j][i]

        // gap[i][k] = smallest distance between any point s ≤ i and any point e ≥ k (closing distance),
        // with the start point that achieves it – dynamic programming, O(n²)
        val gap = Array(n) { DoubleArray(n) }
        val gapStart = Array(n) { IntArray(n) }
        for (i in 0 until n) for (k in n - 1 downTo i) {
            var g = dd(i, k); var st = i
            if (i > 0 && gap[i - 1][k] < g) { g = gap[i - 1][k]; st = gapStart[i - 1][k] }
            if (k < n - 1 && gap[i][k + 1] < g) { g = gap[i][k + 1]; st = gapStart[i][k + 1] }
            gap[i][k] = g; gapStart[i][k] = st
        }

        // ---- best closed FAI triangle in the track, and the best closed flat triangle (any shape, XContest
        //      distance = perimeter − closing gap)
        var best: Triangle? = null
        var flat: Triangle? = null
        for (i in 0 until n - 2) for (j in i + 1 until n - 1) {
            val ab = dd(i, j)
            for (k in j + 1 until n) {
                val bc = dd(j, k); val ca = dd(i, k)
                val per = ab + bc + ca
                val g0 = gap[i][k]
                if (g0 <= closeRatio * per && (flat == null || per - g0 > flat.perimeter - flat.closingGap))
                    flat = Triangle(pts[i], pts[j], pts[k], per, pts[gapStart[i][k]], g0)
                if (best != null && per <= best.perimeter) continue
                if (!FaiAssistant.isFai(ab, bc, ca)) continue
                val g = gap[i][k]
                if (g <= closeRatio * per) best = Triangle(pts[i], pts[j], pts[k], per, pts[gapStart[i][k]], g)
            }
        }

        // ---- best triangle with the current position as the third corner
        val cur = P(curLat, curLon)
        var now: Triangle? = null
        val toCur = DoubleArray(n) { d(pts[it], cur) }
        for (i in 0 until n - 1) for (j in i + 1 until n) {
            val ab = dd(i, j); val bc = toCur[j]; val ca = toCur[i]
            val per = ab + bc + ca
            if (now != null && per <= now.perimeter) continue
            if (!FaiAssistant.isFai(ab, bc, ca)) continue
            // nearest possible start point (any point up to i) to where you are now
            var g = Double.MAX_VALUE; var sBest = 0
            for (s in 0..i) if (toCur[s] < g) { g = toCur[s]; sBest = s }
            now = Triangle(pts[i], pts[j], cur, per, pts[sBest], g)
        }

        // ---- leg to draw the FAI areas from: first point → the farthest from it (the candidate's own leg always has
        // you inside its areas, so they moved with you)
        val pair = run {
            var far = 0; var fd = 0.0
            for (k in 1 until n) if (dd(0, k) > fd) { fd = dd(0, k); far = k }
            if (fd > 0) pts[0] to pts[far] else null
        }
        return Result(best, now, pair, flat)
    }

    fun reset() { pts.clear(); spacing = 150.0 }
}
