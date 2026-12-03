package com.skynav.core

import kotlin.math.abs

/**
 * The wind along a recorded flight, worked out the way the app does it in flight (WindEstimator: full circles, and
 * turns such as the landing pattern), for the in-app replay's wind arrow. Ground speed and track come from the fixes
 * themselves; "circling" is a turn of 300° or more within the last 30 s.
 */
object ReplayWind {
    class At(val timeMs: Long, val wind: Wind)

    /** The wind every ~5 s once there is one (empty if the flight never turned enough to measure it). */
    fun along(t: IgcTrack): List<At> {
        val pts = t.points
        if (pts.size < 10) return emptyList()
        val est = WindEstimator()
        val out = ArrayList<At>()
        val turns = ArrayDeque<Pair<Long, Double>>()   // (time, turn since the previous fix, °)
        var lastTrack: Double? = null
        var lastOut = 0L
        for (i in 1 until pts.size) {
            val a = pts[i - 1]; val b = pts[i]
            val dt = (b.timeMs - a.timeMs) / 1000.0
            if (dt <= 0) continue
            val d = Geo.distance(a.lat, a.lon, b.lat, b.lon)
            val gs = d / dt
            val tr = if (d > 0.5) Geo.bearing(a.lat, a.lon, b.lat, b.lon) else (lastTrack ?: 0.0)
            val turn = lastTrack?.let { Geo.angleDiff(tr, it) } ?: 0.0
            lastTrack = tr
            turns.addLast(b.timeMs to turn)
            while (turns.isNotEmpty() && b.timeMs - turns.first().first > 30_000) turns.removeFirst()
            val circling = abs(turns.sumOf { it.second }) >= 300.0
            val alt = t.alt(b).toDouble()
            est.circlingNow = circling
            est.onFix(Fix(b.timeMs, b.lat, b.lon, b.gpsAlt.toDouble(), b.gpsAlt.toDouble(), b.pressureAlt.toDouble(), gs, tr, 5f),
                circling, alt)
            val w = est.wind ?: continue
            if (b.timeMs - lastOut >= 5_000) { out += At(b.timeMs, w); lastOut = b.timeMs }
        }
        return out
    }

    /** The wind at [timeMs]: the latest one measured by then, else the first one measured later (and that it's later). */
    fun at(list: List<At>, timeMs: Long): Pair<Wind, Boolean>? {
        if (list.isEmpty()) return null
        var lo = 0; var hi = list.lastIndex; var k = -1
        while (lo <= hi) { val m = (lo + hi) / 2; if (list[m].timeMs <= timeMs) { k = m; lo = m + 1 } else hi = m - 1 }
        return if (k >= 0) list[k].wind to false else list[0].wind to true
    }
}
