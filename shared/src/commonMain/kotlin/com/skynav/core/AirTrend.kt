package com.skynav.core

/**
 * Temperature trend for the takeoff thermal cue. A thermal leaving the slope usually reaches launch as a
 * short rise in air temperature (often with the wind first dropping, then picking up up the slope).
 */
object AirTrend {
    /** Least-squares slope of (time ms, value) in units per minute; null with less than 30 s or 5 samples. */
    fun slopePerMinute(s: List<Pair<Long, Double>>): Double? {
        if (s.size < 5 || s.last().first - s.first().first < 30_000) return null
        val t0 = s.first().first
        val n = s.size.toDouble()
        val mx = s.sumOf { (it.first - t0) / 60_000.0 } / n
        val my = s.sumOf { it.second } / n
        var num = 0.0; var den = 0.0
        for ((t, v) in s) { val x = (t - t0) / 60_000.0 - mx; num += x * (v - my); den += x * x }
        return if (den > 0) num / den else null
    }

    /** Default rise that counts as warm air arriving, °C per minute. */
    const val CUE_DEFAULT = 0.3

    /**
     * Takeoff cue: on the ground, temperature rising at least [threshold] °C/min. When the vario also measures
     * wind, a wind picking up at the same time (from [windNow] vs [windBefore], m/s) makes it a strong cue.
     * Returns null (no cue), or 1 (warm air) / 2 (warm air and the wind picking up).
     */
    fun cue(trend: Double?, threshold: Double, windNow: Double?, windBefore: Double?): Int? {
        if (trend == null || trend < threshold) return null
        return if (windNow != null && windBefore != null && windNow - windBefore >= 1.0) 2 else 1
    }
}
