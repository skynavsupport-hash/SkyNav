package com.skynav.core

import kotlin.concurrent.Volatile

import kotlin.math.abs

enum class AltUnit(val label: String, val factor: Double) { M("m", 1.0), FT("ft", 3.28084) }
enum class SpeedUnit(val label: String, val factor: Double) { KMH("km/h", 3.6), MPH("mph", 2.236936), KT("kt", 1.943844) }
enum class VarioUnit(val label: String, val factor: Double) { MS("m/s", 1.0), FPM("ft/min", 196.8504), KT("kt", 1.943844) }
enum class DistUnit(val label: String, val factor: Double) { KM("km", 0.001), MI("mi", 0.000621371), NM("nm", 0.000539957) }

/** Display units chosen in Settings. All internal values stay SI (m, m/s). */
object Units {
    @Volatile var alt = AltUnit.M
    @Volatile var speed = SpeedUnit.KMH
    @Volatile var vario = VarioUnit.MS
    @Volatile var dist = DistUnit.KM

    fun alt(m: Double) = fmt("%.0f", m * alt.factor)
    fun speed(ms: Double) = fmt("%.0f", ms * speed.factor)
    fun vario(v: Double): String {
        val x = if (abs(v) < 0.05) 0.0 else v
        return if (vario == VarioUnit.FPM) fmt("%+.0f", x * vario.factor)
        else fmt("%+.1f", x * vario.factor)
    }
    /**
     * Distance as (number, unit): whole metres under 1 km when km are selected ("95 m", not "0.1 km");
     * otherwise in the chosen unit.
     */
    fun distPair(m: Double): Pair<String, String> =
        if (dist == DistUnit.KM && abs(m) < 995.0) fmt("%.0f", m) to "m"
        else dist(m) to dist.label

    fun dist(m: Double): String {
        val d = m * dist.factor
        return if (d < 10) fmt("%.1f", d) else fmt("%.0f", d)
    }
}
