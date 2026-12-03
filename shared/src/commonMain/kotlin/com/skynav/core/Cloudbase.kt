package com.skynav.core

import kotlin.math.ln

/**
 * Cloud base measured in your climbs, from a vario with air temperature and humidity sensors (Vector Vario).
 *
 * In a thermal the rising air cools about 1 °C per 100 m while its dew point drops only about 0.2 °C per 100 m, so
 * they meet — cloud forms — about 125 m higher for every °C between them: base ≈ height + 125 × (T − dew point).
 * Worked out at every second of the upper half of each climb (the sensors have caught up with the thermal's air by
 * then) and the median taken. Checked on Vector Vario flights at Kamshet: the climbs agreed within ~100–200 m, and
 * with the base pilots saw. A sensor warmed by the sun or the pilot reads the base too high (~60 m per 0.5 °C).
 */
class CloudbaseMeter {
    private class S(val alt: Double, val base: Double)
    private val climb = ArrayList<S>()
    private var startAlt = 0.0
    private var inClimb = false
    private var lastCalcMs = 0L

    /** The latest measured base (m, the same height as [onFix]'s altitude) and when; null until a climb gave one. */
    var base: Double? = null
        private set
    var atMs = 0L
        private set

    fun onFix(timeMs: Long, altitude: Double, tempC: Double?, humidity: Double?, climbing: Boolean) {
        if (!climbing) { if (inClimb) compute(timeMs); inClimb = false; climb.clear(); return }
        if (!inClimb) { inClimb = true; startAlt = altitude; climb.clear() }
        if (tempC == null || humidity == null || humidity !in 5.0..100.0) return
        climb += S(altitude, altitude + 125.0 * (tempC - dewPoint(tempC, humidity)))
        if (timeMs - lastCalcMs >= 10_000) compute(timeMs)
    }

    private fun compute(timeMs: Long) {
        lastCalcMs = timeMs
        if (climb.isEmpty()) return
        val top = climb.maxOf { it.alt }
        if (top - startAlt < 60) return
        val upper = climb.filter { it.alt >= startAlt + (top - startAlt) * 0.5 }.map { it.base }.sorted()
        if (upper.size < 20) return
        val m = upper[upper.size / 2]
        if (m < top) return                     // below where you climbed to: the sensor isn't reading the thermal's air
        base = m; atMs = timeMs
    }

    fun reset() { climb.clear(); inClimb = false; base = null; atMs = 0L }

    companion object {
        /** Dew point (°C) from temperature (°C) and relative humidity (%), Magnus formula. */
        fun dewPoint(t: Double, rh: Double): Double {
            val a = 17.62; val b = 243.12
            val g = ln(rh.coerceIn(1.0, 100.0) / 100.0) + a * t / (b + t)
            return b * g / (a - g)
        }
    }
}
