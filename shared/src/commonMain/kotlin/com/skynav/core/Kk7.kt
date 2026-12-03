package com.skynav.core

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * thermal.kk7.ch thermal hotspots and skyways (by Michael von Känel, used with permission).
 * Every tile request must carry ?src=<app id>.
 *
 * Maps exist per season (all year, or Jan/Apr/Jul/Oct ±1.5 months) and time of day counted from
 * sunrise (all day, +4 h, +7 h, +10 h), so the same map fits any site in the world.
 */
object Kk7 {
    const val SRC = "skynav.co.in"   // kk7 wants the site's domain here (with a user agent naming SkyNav: GentleHttp)
    const val ATTRIBUTION = "Thermals & skyways © thermal.kk7.ch"

    enum class Layer(val id: String, val maxZoom: Float) { THERMALS("thermals", 12f), SKYWAYS("skyways", 13f) }

    /** Season choices; "auto" picks from today's date. */
    val seasons = listOf("auto" to "Auto", "all" to "All year", "jan" to "Jan", "apr" to "Apr", "jul" to "Jul", "oct" to "Oct")
    /** Time-of-day choices; "auto" picks from the hours since sunrise. */
    val times = listOf("auto" to "Auto", "all" to "All day", "04" to "Morning", "07" to "Midday", "10" to "Evening")

    /** Nearest kk7 season for a calendar month (1–12): each season covers ±1.5 months. */
    fun seasonFor(month: Int): String = when (month) {
        12, 1, 2 -> "jan"
        3, 4, 5 -> "apr"
        6, 7, 8 -> "jul"
        else -> "oct"
    }

    /** kk7 time slot for the hours since sunrise: +4 h (morning), +7 h (midday), +10 h (afternoon/evening). */
    fun timeFor(hoursSinceSunrise: Double): String = when {
        hoursSinceSunrise < 5.5 -> "04"
        hoursSinceSunrise < 8.5 -> "07"
        else -> "10"
    }

    fun tileUrl(layer: Layer, season: String, time: String): String =
        "https://thermal.kk7.ch/tiles/${layer.id}_${season}_${time}/{z}/{x}/{y}.png?src=$SRC"

    /** Resolve "auto" choices for a place and moment. */
    fun resolve(season: String, time: String, lat: Double, lon: Double, nowMs: Long): Pair<String, String> {
        val cal = UtcDate.parts(nowMs)
        val s = if (season == "auto") seasonFor(cal.month) else season
        val t = if (time == "auto") {
            val rise = sunriseUtcHours(lat, lon, cal.dayOfYear)
            if (rise == null) "all" else {
                val nowH = cal.hour + cal.minute / 60.0
                val since = ((nowH - rise) % 24 + 24) % 24
                // Outside flying hours (evening, night, before sunrise) a time slice makes no sense:
                // show the whole day, which also has the most flights behind it
                if (since > 12.5) "all" else timeFor(since)
            }
        } else time
        return s to t
    }

    /** Sunrise in UTC hours (NOAA approximation, ±2 min), null in polar day/night. */
    fun sunriseUtcHours(lat: Double, lon: Double, dayOfYear: Int): Double? {
        val g = 2 * PI / 365 * (dayOfYear - 1)
        val eqTime = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) +
            0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val la = KMath.toRadians(lat)
        val c = cos(KMath.toRadians(90.833)) / (cos(la) * cos(decl)) - tan(la) * tan(decl)
        if (c < -1 || c > 1) return null
        val ha = KMath.toDegrees(acos(c))
        val minutes = 720 - 4 * (lon + ha) - eqTime
        return ((minutes / 60) % 24 + 24) % 24
    }
}
