package com.skynav.core

import kotlin.math.abs

/**
 * Forecast check: how high the forecast said lift would go, against how high you actually got, flight after flight,
 * for two models. Your highest point is a lower bound of the real top (you may have left early, been held under
 * airspace or stayed low), so a model a little above it is expected; the spread over many flights tells which model
 * to trust, and by how much.
 */
object ForecastCheck {
    /** Where and when you were highest: [timeMs], [lat], [lon] from the track (GPS height, else pressure). */
    data class Top(val timeMs: Long, val lat: Double, val lon: Double)

    fun highest(t: IgcTrack): Top? {
        val p = t.points.maxByOrNull { if (it.gpsAlt > 0) it.gpsAlt else it.pressureAlt } ?: return null
        return Top(p.timeMs, p.lat, p.lon)
    }

    /** Flights shorter than this (s) are listed but left out of the averages: a short hop doesn't find the top. */
    const val MIN_FLIGHT_S = 20 * 60L

    /** Average of (model − flown) in m, and the average size of the difference, over the values given (nulls skipped). */
    data class Stats(val n: Int, val mean: Double, val meanAbs: Double)

    fun stats(diffs: List<Double?>): Stats? {
        val d = diffs.filterNotNull()
        if (d.isEmpty()) return null
        return Stats(d.size, d.average(), d.map { abs(it) }.average())
    }
}
