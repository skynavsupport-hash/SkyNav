package com.skynav.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * An aircraft with an ADS-B transponder near you (Layers → Air traffic), from the SkyNav server (community
 * ADS-B networks). [kind]: 'A' aircraft, 'H' helicopter, 'G' glider/ultralight. [alt] m (GPS height if sent),
 * [vr] m/s, [gs] km/h, [ageS] how old the position is.
 */
data class Traffic(
    val id: String, val callsign: String, val type: String, val kind: Char,
    val lat: Double, val lon: Double, val alt: Int, val vr: Double?, val gs: Int?, val trk: Int, val ageS: Long,
    /** When the phone got it: [ageS] was the position's age then. */
    val rxMs: Long = currentTimeMillis(),
) {
    /** How old the position is now (s). */
    fun age(nowMs: Long = currentTimeMillis()): Long = ageS + ((nowMs - rxMs) / 1000).coerceAtLeast(0)
}

/** Traffic warnings: an awareness aid, not collision avoidance (many aircraft carry no ADS-B). */
object TrafficAlert {
    /** Close: within [H_M] and [V_M] of you now, or getting there within [AHEAD_S]. */
    const val H_M = 2000.0
    const val V_M = 300.0
    const val AHEAD_S = 60.0
    /** Positions older than this aren't used for warnings. */
    const val MAX_AGE_S = 30L

    data class Alert(val t: Traffic, val distM: Double, val clock: Int, val dz: Int, val inS: Int)

    /** Default distance (any height) within which an aircraft shows as a flight alert (Settings: 5–50 km). */
    const val NEAR_M = 5000.0

    /** Where it is now: its last position moved on by its age along its track at its speed. */
    /** How far the aircraft is from (lat, lon) now, carried on along its track since its position (for lists). */
    fun distanceNow(t: Traffic, lat: Double, lon: Double): Double = movedOn(t).let { (la, lo) -> Geo.distance(lat, lon, la, lo) }

    fun movedOn(t: Traffic): Pair<Double, Double> {
        val v = (t.gs ?: 0) / 3.6 * t.age().coerceAtMost(60)
        val r = KMath.toRadians(t.trk.toDouble())
        return (t.lat + v * cos(r) / 111_320.0) to (t.lon + v * sin(r) / (111_320.0 * cos(KMath.toRadians(t.lat))))
    }

    /** The nearest aircraft within [NEAR_M] (now), skipping [dismissed], as an alert (distance, clock, height
     *  difference); null if none. */
    fun nearest(list: List<Traffic>, lat: Double, lon: Double, alt: Double, track: Double, dismissed: Set<String>,
                withinM: Double = NEAR_M): Alert? {
        var best: Alert? = null
        for (t in list) {
            if (t.id in dismissed || t.age() > 60) continue
            val (la, lo) = movedOn(t)
            val d = com.skynav.core.Geo.distance(lat, lon, la, lo)
            if (d > withinM || (best != null && d >= best.distM)) continue
            val brg = KMath.toDegrees(atan2((lo - lon) * cos(KMath.toRadians(lat)), la - lat))
            val rel = ((brg - track) % 360 + 360) % 360
            val clock = (kotlin.math.round(rel / 30.0).toInt() + 11) % 12 + 1
            best = Alert(t, d, clock, (t.alt + (t.vr ?: 0.0) * t.age().coerceAtMost(60) - alt).toInt(), 0)
        }
        return best
    }

    // ---- Conflict warning: will its path come into the zone around you? ----
    /** Aircraft within this distance are checked. */
    const val CHECK_M = 10_000.0
    /** How far ahead the paths are followed (s). */
    const val LOOK_S = 180.0
    /** Red: its path comes within this of you (3D, height included): the sphere around you. Default; Settings → Air
     *  traffic → Pilot Red Zone sets 200 or 500 m. */
    const val RED_M = 500.0
    /** Amber: within this. Default; Settings → Air traffic → Pilot Amber Zone sets 500 or 1000 m. */
    const val AMBER_M = 1000.0
    /** Sink for "go down" (big ears / speed bar), m/s. */
    const val DOWN_MS = 3.0

    enum class Advice(val say: String, val show: String) { RIGHT("Turn right", "TURN RIGHT"), LEFT("Turn left", "TURN LEFT"), DOWN("Go down", "GO DOWN") }

    /**
     * A conflict: [level] 2 red (its path enters the [RED_M] sphere around you), 1 amber (comes within [AMBER_M]);
     * [missM] the closest it gets (3D), [inS] seconds until it's inside the zone (0: it is), [advice] what keeps it
     * furthest away (null: nothing you can do helps clearly), [path] its predicted path relative to you, placed
     * around where you are now: [lat, lon] from now to [LOOK_S]; [cross] the part of it inside the [RED_M] sphere.
     */
    data class Conflict(val alert: Alert, val level: Int, val missM: Double, val advice: Advice?,
                        val path: List<Pair<Double, Double>>, val cross: List<Pair<Double, Double>> = emptyList(),
                        /** the red zone's radius in use (drawn round you on the map) */
                        val zoneM: Double = RED_M)

    /** Closest approach (3D) of relative position [p] moving at [v] in the next [LOOK_S] s: (time, distance). */
    internal fun cpa(p: DoubleArray, v: DoubleArray): Pair<Double, Double> {
        val vv = v[0] * v[0] + v[1] * v[1] + v[2] * v[2]
        val tc = if (vv > 1e-4) (-(p[0] * v[0] + p[1] * v[1] + p[2] * v[2]) / vv).coerceIn(0.0, LOOK_S) else 0.0
        val x = p[0] + v[0] * tc; val y = p[1] + v[1] * tc; val z = p[2] + v[2] * tc
        return tc to kotlin.math.sqrt(x * x + y * y + z * z)
    }

    /** When it comes within [r] of you (s from now; 0 if it is; null if not within [LOOK_S]). */
    internal fun entry(p: DoubleArray, v: DoubleArray, r: Double): Double? {
        val c = p[0] * p[0] + p[1] * p[1] + p[2] * p[2] - r * r
        if (c <= 0) return 0.0
        val a = v[0] * v[0] + v[1] * v[1] + v[2] * v[2]; if (a < 1e-6) return null
        val b = p[0] * v[0] + p[1] * v[1] + p[2] * v[2]
        val disc = b * b - a * c; if (disc < 0) return null
        val t = (-b - kotlin.math.sqrt(disc)) / a
        return t.takeIf { it in 0.0..LOOK_S }
    }

    /**
     * The most urgent aircraft whose path (straight on at its track, speed and climb/sink, and yours at your track,
     * ground speed and climb) comes within [AMBER_M] of you in the next [LOOK_S] s, among those within [CHECK_M].
     * Recomputed at every fix, so it goes as soon as either of you turns away or climbs/sinks out of it.
     */
    fun conflict(list: List<Traffic>, lat: Double, lon: Double, alt: Double, track: Double, gsMs: Double, vzMs: Double,
                 redM: Double = RED_M, amberM0: Double = AMBER_M): Conflict? {
        val amberM = maxOf(amberM0, redM)   // the amber zone is never smaller than the red one
        var best: Conflict? = null; var bestKey = Double.MAX_VALUE
        val cosLat = cos(KMath.toRadians(lat))
        val tr = KMath.toRadians(track)
        val my = doubleArrayOf(gsMs * sin(tr), gsMs * cos(tr), vzMs)
        for (t in list) {
            val age = t.age()
            if (age > MAX_AGE_S) continue
            val v = (t.gs ?: 0) / 3.6; val tt = KMath.toRadians(t.trk.toDouble()); val vr = t.vr ?: 0.0
            val av = doubleArrayOf(v * sin(tt), v * cos(tt), vr)
            val p = doubleArrayOf((t.lon - lon) * 111_320.0 * cosLat + av[0] * age, (t.lat - lat) * 111_320.0 + av[1] * age,
                t.alt + vr * age - alt)
            val dNow = hypot(p[0], p[1])
            if (dNow > CHECK_M) continue
            val rel = doubleArrayOf(av[0] - my[0], av[1] - my[1], av[2] - my[2])
            val (_, miss) = cpa(p, rel)
            if (miss > amberM) continue
            val red = miss <= redM
            val inS = entry(p, rel, if (red) redM else amberM) ?: 0.0
            // what keeps it furthest away: a turn of 90° either way (same ground speed), or going down
            fun missWith(m: DoubleArray) = cpa(p, doubleArrayOf(av[0] - m[0], av[1] - m[1], av[2] - m[2])).second
            val opts = listOf(
                Advice.RIGHT to missWith(doubleArrayOf(gsMs * sin(tr + KMath.PI / 2), gsMs * cos(tr + KMath.PI / 2), vzMs)),
                Advice.LEFT to missWith(doubleArrayOf(gsMs * sin(tr - KMath.PI / 2), gsMs * cos(tr - KMath.PI / 2), vzMs)),
                Advice.DOWN to missWith(doubleArrayOf(my[0], my[1], vzMs - DOWN_MS)))
            // nearly as good: turn right, as the rules of the air say for head-on
            val top = opts.maxBy { it.second }.let { b -> if (opts[0].second >= b.second - 50) opts[0] else b }
            val advice = top.first.takeIf { top.second >= miss + 150 }
            val brg = KMath.toDegrees(atan2(p[0], p[1]))
            val relB = ((brg - track) % 360 + 360) % 360
            val clock = (kotlin.math.round(relB / 30.0).toInt() + 11) % 12 + 1
            // its path relative to you, around where you are now
            fun at(s: Double) = (lat + (p[1] + rel[1] * s) / 111_320.0) to (lon + (p[0] + rel[0] * s) / (111_320.0 * cosLat))
            val path = (0..6).map { i -> at(LOOK_S * i / 6) }
            val cross = if (!red) emptyList() else (0..180).map { LOOK_S * it / 180 }.filter { s ->
                val x = p[0] + rel[0] * s; val y = p[1] + rel[1] * s; val z = p[2] + rel[2] * s
                x * x + y * y + z * z <= redM * redM }.map { at(it) }
            val c = Conflict(Alert(t, dNow, clock, p[2].toInt(), inS.toInt()), if (red) 2 else 1, miss, advice, path, cross, redM)
            // red before amber, then the soonest
            val key = (if (red) 0.0 else 1e6) + inS
            if (key < bestKey) { best = c; bestKey = key }
        }
        return best
    }
}

/**
 * Air traffic straight from the community ADS-B networks (adsb.fi, adsb.lol), for when the SkyNav server has none:
 * these networks sometimes refuse the server (it shares its internet address with many other sites) but accept a
 * phone. Read the same way as the server does (server/src/traffic.js): aircraft in the air with a position under
 * [MAX_AGE_S] old within [RADIUS_KM]; an aircraft both networks see keeps its freshest position. Data: adsb.fi
 * (https://adsb.fi, personal non-commercial use, at most 1 request a second) and adsb.lol (ODbL).
 */
object DirectTraffic {
    const val RADIUS_KM = 50.0
    const val MAX_AGE_S = 60
    /** A phone asks at most this often (ms). */
    const val EVERY_MS = 15_000L

    fun urls(lat: Double, lon: Double): List<String> {
        val nm = kotlin.math.ceil(RADIUS_KM / 1.852).toInt()
        val la = fmt("%.4f", lat); val lo = fmt("%.4f", lon)
        return listOf("https://opendata.adsb.fi/api/v2/lat/$la/lon/$lo/dist/$nm", "https://api.adsb.lol/v2/lat/$la/lon/$lo/dist/$nm")
    }

    private val HELI = Regex("^(AS50|AS55|AS3B|AS32|AS65|EC20|EC25|EC30|EC35|EC45|EC55|EC75|EC2P|EC4P|H120|H125|H130|H135|H145|H155|H160|H175|H215|H225|BK17|SA31|SA32|SA33|SA34|SA36|ALO2|ALO3|B06|B06T|B105|B205|B206|B212|B222|B230|B407|B412|B427|B429|B430|B47G|B505|UH1|UH1Y|A109|A119|A129|A139|A149|A169|A189|AW09|LYNX|EH10|MRLN|S61|S64|S70|S76|S92|H60|R22|R44|R66|MD52|MD60|MD90|H500|EN28|EN48|S300|S330|MI8|MI17|MI24|MI26|MI35|KA32|ALH|DHRV|LCH|LUH)")

    /** One network's answer → aircraft (null if it isn't an aircraft list). [nowS]: the phone's time. */
    fun parse(text: String, nowS: Long): List<Traffic>? = runCatching {
        val o = Json.parse(text).obj()
        val list = (o["ac"] as? List<*>) ?: (o["aircraft"] as? List<*>) ?: return null
        list.mapNotNull { one(it.obj()) }
    }.getOrNull()

    private fun one(a: Map<String, Any?>): Traffic? {
        val lat = a["lat"].dbl() ?: return null
        val lon = a["lon"].dbl() ?: return null
        if (a["alt_baro"] == "ground" || a["alt_geom"] == "ground") return null
        val age = (a["seen_pos"].dbl() ?: a["seen"].dbl() ?: 0.0)
        if (age < 0 || age > MAX_AGE_S) return null
        val ft = a["alt_geom"].dbl() ?: a["alt_baro"].dbl() ?: return null
        val rate = a["geom_rate"].dbl() ?: a["baro_rate"].dbl()
        val type = a["t"].str().orEmpty().uppercase()
        val cat = a["category"].str().orEmpty()
        val heli = cat == "A7" || HELI.containsMatchIn(type) || Regex("helicopter|rotorcraft", RegexOption.IGNORE_CASE).containsMatchIn(a["desc"].str().orEmpty())
        val cs = (a["flight"].str()?.trim()?.takeIf { it.isNotEmpty() } ?: a["r"].str().orEmpty()).take(10)
        return Traffic(
            a["hex"].str().orEmpty().lowercase(), cs, type.take(6),
            if (heli) 'H' else if (cat == "B1" || cat == "B4") 'G' else 'A',
            lat, lon, kotlin.math.round(ft * 0.3048).toInt(),
            rate?.let { kotlin.math.round(it * 0.00508 * 10) / 10 },
            a["gs"].dbl()?.let { kotlin.math.round(it * 1.852).toInt() },
            kotlin.math.round(a["track"].dbl() ?: a["true_heading"].dbl() ?: a["calc_track"].dbl() ?: 0.0).toInt(),
            kotlin.math.round(age).toLong(),
        )
    }

    /** The networks' lists combined (freshest position of each aircraft), within [RADIUS_KM] of (lat, lon), nearest first. */
    fun merge(lists: List<List<Traffic>>, lat: Double, lon: Double): List<Traffic> {
        val by = LinkedHashMap<String, Traffic>()
        for (l in lists) for (t in l) {
            val k = t.id.ifEmpty { t.callsign + "@" + t.lat + "," + t.lon }
            val had = by[k]
            if (had == null || t.ageS < had.ageS) by[k] = if (had != null && t.type.isEmpty()) t.copy(type = had.type) else t
        }
        return by.values.map { it to Geo.distance(lat, lon, it.lat, it.lon) }.filter { it.second <= RADIUS_KM * 1000 }
            .sortedBy { it.second }.map { it.first }
    }
}
