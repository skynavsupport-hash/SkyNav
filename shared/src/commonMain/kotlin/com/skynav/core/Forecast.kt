package com.skynav.core

import kotlin.math.sin
import kotlin.math.cos

/**
 * Soaring forecast for one place, hour by hour, from Open-Meteo (free model data, no key).
 *
 *  - Cumulus base (MSL): where a rising thermal reaches its dew point,
 *    ground + 125 m × (temperature − dew point at 2 m) — the standard spread rule.
 *  - Thermal top (MSL): ground + the model's boundary-layer height (how high mixing/thermals reach).
 *  - Usable top: the lower of the two. If the thermal top is below the cumulus base the day is "blue"
 *    (no clouds mark the thermals) and the top is the thermal top.
 *  - Wind at your altitude: interpolated between the model's levels (10 m above ground, 925, 850, 700,
 *    600 and 500 hPa, each at its forecast height). Used for the wind arrow and the lee-side shading
 *    until a circling wind is measured (see [WindChoice]).
 */
class Forecast(
    val lat: Double, val lon: Double,
    /** Height of the forecast point's ground above sea level, m. */
    val elevation: Double,
    val fetchedMs: Long,
    val hours: List<Hour>,
) {
    class Hour(
        val timeSec: Long,
        val temp: Double?, val dew: Double?, val blh: Double?, val lowCloud: Double?, val cape: Double?,
        /** Wind levels this hour, sorted by height above sea level. */
        val winds: List<Level> = emptyList(),
    )

    /** One forecast wind level: height above sea level (m), speed (km/h), direction it blows FROM (°). */
    class Level(val heightMsl: Double, val kmh: Double, val from: Double)

    class Now(
        val cloudBase: Double?,      // MSL, m (null if no humidity data)
        val thermalTop: Double?,     // MSL, m (null if the model gives no boundary layer)
        val usableTop: Double?,      // MSL, m
        val blue: Boolean,           // thermals stop below the cloud base: no cumulus
        val windKmh: Double?, val windFrom: Double?,
        val hourSec: Long,
    )

    /**
     * Values for [nowMs], interpolated between the hours around it; null outside the forecast period.
     * The wind is for [altitude] (m above sea level); null = ~1500 m (850 hPa).
     */
    fun at(nowMs: Long, altitude: Double? = null): Now? {
        val t = nowMs / 1000
        val i = hours.indexOfLast { it.timeSec <= t }
        if (i < 0 || i >= hours.size - 1 && t - hours[i].timeSec > 3600) return null
        val a = hours[i]; val b = hours.getOrNull(i + 1) ?: a
        val f = if (b.timeSec > a.timeSec) ((t - a.timeSec).toDouble() / (b.timeSec - a.timeSec)).coerceIn(0.0, 1.0) else 0.0
        fun lerp(x: Double?, y: Double?) = if (x == null) y else if (y == null) x else x + (y - x) * f
        val temp = lerp(a.temp, b.temp); val dew = lerp(a.dew, b.dew); val blh = lerp(a.blh, b.blh)
        val base = if (temp != null && dew != null) elevation + 125.0 * (temp - dew).coerceAtLeast(0.0) else null
        val top = blh?.let { elevation + it }
        val usable = when { base == null -> top; top == null -> base; else -> minOf(base, top) }
        // wind: interpolate as a vector
        val alt = altitude ?: 1460.0
        val wa = windAt(a, alt); val wb = windAt(b, alt)
        val w = if (wa == null) wb else if (wb == null) wa else Pair(wa.first + (wb.first - wa.first) * f, wa.second + (wb.second - wa.second) * f)
        return Now(
            cloudBase = base, thermalTop = top, usableTop = usable,
            blue = base != null && top != null && top < base - 50,
            windKmh = w?.let { kotlin.math.hypot(it.first, it.second) },
            windFrom = w?.let { (KMath.toDegrees(kotlin.math.atan2(it.first, it.second)) + 360) % 360 },
            hourSec = (if (f < 0.5) a else b).timeSec,
        )
    }

    /** Is this forecast close enough to (lat, lon) to use? (Model grids are 9–25 km.) */
    fun covers(lat: Double, lon: Double) = Geo.distance(this.lat, this.lon, lat, lon) < 15_000

    /** Wind (as a "from" vector, km/h) at [alt] in one hour: linear between the two levels around it. */
    private fun windAt(h: Hour, alt: Double): Pair<Double, Double>? {
        val lv = h.winds
        if (lv.isEmpty()) return null
        val hi = lv.indexOfFirst { it.heightMsl >= alt }
        return when (hi) {
            -1 -> vec(lv.last().kmh, lv.last().from)          // above the top level
            0 -> vec(lv.first().kmh, lv.first().from)         // below the lowest (e.g. on the ground)
            else -> {
                val a = lv[hi - 1]; val b = lv[hi]
                val f = ((alt - a.heightMsl) / (b.heightMsl - a.heightMsl)).coerceIn(0.0, 1.0)
                val va = vec(a.kmh, a.from)!!; val vb = vec(b.kmh, b.from)!!
                Pair(va.first + (vb.first - va.first) * f, va.second + (vb.second - va.second) * f)
            }
        }
    }

    private fun vec(kmh: Double?, from: Double?): Pair<Double, Double>? {
        if (kmh == null || from == null) return null
        val r = KMath.toRadians(from) // vector pointing to where the wind comes FROM (fine for interpolation)
        return Pair(kmh * sin(r), kmh * cos(r))
    }

    companion object {
        /** Pressure levels used for the wind, with standard-atmosphere heights (m) if the model's are missing. */
        val LEVELS = listOf(925 to 760.0, 850 to 1460.0, 700 to 3010.0, 600 to 4200.0, 500 to 5570.0)
        val HOURLY = "temperature_2m,dew_point_2m,boundary_layer_height,cloud_cover_low,cape,wind_speed_10m,wind_direction_10m," +
            LEVELS.joinToString(",") { (p, _) -> "wind_speed_${p}hPa,wind_direction_${p}hPa,geopotential_height_${p}hPa" }

        fun url(lat: Double, lon: Double) =
            "https://api.open-meteo.com/v1/forecast?latitude=${"%.3f".fmt(lat)}" +
                "&longitude=${"%.3f".fmt(lon)}&hourly=$HOURLY&forecast_days=2&timeformat=unixtime&timezone=GMT"

        /** [parse], or null for an answer it can't read (for the iPhone app: a Kotlin exception would stop it). */
        fun parseOrNull(json: String, fetchedMs: Long): Forecast? = runCatching { parse(json, fetchedMs) }.getOrNull()

        /** Parses Open-Meteo's JSON answer. */
        fun parse(json: String, fetchedMs: Long): Forecast {
            val r = Json.parse(json).obj()
            val h = r["hourly"].obj()
            fun col(name: String): List<Double?> = h[name].arr().map { it.dbl() }
            val times = h["time"].arr().map { it.dbl()?.toLong() ?: 0L }
            val temp = col("temperature_2m"); val dew = col("dew_point_2m"); val blh = col("boundary_layer_height")
            val low = col("cloud_cover_low"); val cape = col("cape")
            val elevation = r["elevation"].dbl() ?: 0.0
            fun colOrEmpty(name: String) = if (h.containsKey(name)) col(name) else emptyList()
            val surf = Triple(colOrEmpty("wind_speed_10m"), colOrEmpty("wind_direction_10m"), emptyList<Double?>())
            val levels = LEVELS.map { (p, std) ->
                Triple(colOrEmpty("wind_speed_${p}hPa"), colOrEmpty("wind_direction_${p}hPa"), colOrEmpty("geopotential_height_${p}hPa")) to std
            }
            val hours = times.indices.map { i ->
                val winds = buildList {
                    val (s10, d10) = surf
                    val sp = s10.getOrNull(i); val dr = d10.getOrNull(i)
                    if (sp != null && dr != null) add(Level(elevation + 10.0, sp, dr))
                    for ((cols, std) in levels) {
                        val (sp2, dr2, gh) = cols
                        val k = sp2.getOrNull(i) ?: continue; val d = dr2.getOrNull(i) ?: continue
                        val hgt = gh.getOrNull(i) ?: std
                        // levels below the ground are extrapolated by the model: skip them
                        if (hgt > elevation + 50.0) add(Level(hgt, k, d))
                    }
                }.sortedBy { it.heightMsl }
                Hour(times[i], temp.getOrNull(i), dew.getOrNull(i), blh.getOrNull(i), low.getOrNull(i), cape.getOrNull(i), winds)
            }
            require(hours.isNotEmpty()) { "no forecast hours" }
            return Forecast(r["latitude"].dbl() ?: 0.0, r["longitude"].dbl() ?: 0.0, elevation, fetchedMs, hours)
        }
    }
}

