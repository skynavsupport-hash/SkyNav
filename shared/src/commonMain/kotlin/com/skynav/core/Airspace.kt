package com.skynav.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class AltRef { MSL, AGL, FL, GND, UNL }

/** One vertical limit. [value] is metres (MSL/AGL) or the flight level number (FL). */
data class AltLimit(val value: Double, val ref: AltRef) {
    /** Limit in metres MSL for a given ground elevation. FL uses the standard atmosphere (no QNH). */
    fun meters(ground: Double): Double = when (ref) {
        AltRef.MSL -> value
        AltRef.AGL -> ground + value
        AltRef.FL -> value * 100 * 0.3048
        AltRef.GND -> ground
        AltRef.UNL -> 100_000.0
    }

    fun label(): String = when (ref) {
        AltRef.GND -> "GND"
        AltRef.UNL -> "UNL"
        AltRef.FL -> "FL${value.toInt()}"
        AltRef.MSL -> "${(value / 0.3048).toInt()} ft"
        AltRef.AGL -> "${(value / 0.3048).toInt()} ft AGL"
    }
}

data class Airspace(
    val name: String,
    val cls: String,
    val floor: AltLimit,
    val ceiling: AltLimit,
    /** Closed polygon as (lat, lon) pairs. */
    val polygon: List<Pair<Double, Double>>,
    /** Notes from the source (SkyNav's "AR" lines: what it is, who controls it, when it's active, the radio). */
    val remarks: String = "",
) {
    val minLat = polygon.minOfOrNull { it.first } ?: 0.0
    val maxLat = polygon.maxOfOrNull { it.first } ?: 0.0
    val minLon = polygon.minOfOrNull { it.second } ?: 0.0
    val maxLon = polygon.maxOfOrNull { it.second } ?: 0.0

    fun containsHorizontally(lat: Double, lon: Double): Boolean {
        if (lat < minLat || lat > maxLat || lon < minLon || lon > maxLon) return false
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val (yi, xi) = polygon[i]; val (yj, xj) = polygon[j]
            if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    /** Horizontal distance in metres from the point to the nearest edge. */
    fun distanceToEdge(lat: Double, lon: Double): Double {
        var best = Double.MAX_VALUE
        for (i in polygon.indices) {
            val a = polygon[i]; val b = polygon[(i + 1) % polygon.size]
            val (ax, ay) = Geo.offsetMeters(lat, lon, a.first, a.second)
            val (bx, by) = Geo.offsetMeters(lat, lon, b.first, b.second)
            val dx = bx - ax; val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else ((-ax * dx - ay * dy) / len2).coerceIn(0.0, 1.0)
            val px = ax + t * dx; val py = ay + t * dy
            best = min(best, kotlin.math.sqrt(px * px + py * py))
        }
        return best
    }

    /** Rough bounding-box distance check, so we only do exact maths for nearby airspace. */
    fun isNear(lat: Double, lon: Double, meters: Double): Boolean {
        val dLat = KMath.toDegrees(meters / Geo.EARTH_RADIUS_M)
        val dLon = dLat / max(0.1, cos(KMath.toRadians(lat)))
        return lat >= minLat - dLat && lat <= maxLat + dLat && lon >= minLon - dLon && lon <= maxLon + dLon
    }
}

enum class AirspaceAlert { INSIDE, NEAR, BELOW, ABOVE }

/** Tap on the map's airspace: what's there, as text for a card (Android and iPhone alike). */
object AirspaceInfo {
    /** The airspaces covering this point (only [classes] if given), lowest floor first. */
    fun at(list: List<Airspace>, lat: Double, lon: Double, classes: Set<String>? = null): List<Airspace> =
        list.filter { (classes == null || it.cls in classes) && it.containsHorizontally(lat, lon) }
            .sortedBy { it.floor.meters(0.0) }

    fun kind(cls: String): String = when (cls) {
        "P" -> "Prohibited: no flying at any time"
        "R" -> "Restricted: only with permission or when not active"
        "Q" -> "Danger area: hazardous activity at times"
        "CTR" -> "Control zone around an airport"
        "TMA" -> "Terminal control area"
        "A", "B", "C", "D" -> "Controlled airspace, class $cls: clearance needed"
        "E" -> "Class E: visual flights may enter"
        "F", "G" -> "Class $cls: uncontrolled"
        "TMZ" -> "Transponder mandatory zone"
        "RMZ" -> "Radio mandatory zone"
        else -> "Class $cls"
    }

    /** "GND", "FL80 (≈ 2440 m)", "10500 ft (3200 m)", "UNL". */
    fun limit(l: AltLimit): String = when (l.ref) {
        AltRef.GND -> "Ground"
        AltRef.UNL -> "Unlimited"
        AltRef.FL -> "FL${l.value.toInt()} (≈ ${(l.value * 30.48).toInt()} m)"
        AltRef.MSL -> "${(l.value / 0.3048).toInt()} ft (${l.value.toInt()} m)"
        AltRef.AGL -> "${(l.value / 0.3048).toInt()} ft (${l.value.toInt()} m) above ground"
    }

    /** The spoken warning: "Airspace. Inside Pune, class D." / "Airspace Pune ahead, 400 metres." */
    fun spoken(w: AirspaceWarning): String {
        val n = w.airspace.name.replace(Regex("[\\[\\]()_*]"), " ").replace(Regex("\\s+"), " ").trim()
        val c = when (w.airspace.cls) { "P" -> "prohibited"; "R" -> "restricted"; "Q" -> "danger area"; "CTR" -> "control zone"; else -> "class ${w.airspace.cls}" }
        return when (w.alert) {
            AirspaceAlert.INSIDE -> "Airspace. Inside $n, $c."
            AirspaceAlert.NEAR -> Units.distPair(w.horizontal).let { (v, u) -> "Airspace $n ahead, $v ${word(u)}." }
            AirspaceAlert.BELOW -> "Airspace $n, ${Units.alt(w.vertical)} ${word(Units.alt.label)} above you."
            AirspaceAlert.ABOVE -> "Airspace $n, ${Units.alt(w.vertical)} ${word(Units.alt.label)} below you."
        }
    }

    private fun word(u: String) = when (u) { "m" -> "metres"; "ft" -> "feet"; "km" -> "kilometres"; "mi" -> "miles"; "nm" -> "nautical miles"; else -> u }

    /** One airspace as a few lines: name, what it is, from–to, its notes. */
    fun text(a: Airspace): String = buildString {
        append(kind(a.cls)).append('\n')
        append("From ").append(limit(a.floor)).append(" up to ").append(limit(a.ceiling))
        if (a.remarks.isNotBlank()) append('\n').append(a.remarks)
    }
}

data class AirspaceWarning(
    val airspace: Airspace,
    val alert: AirspaceAlert,
    /** Horizontal distance to the edge (m); 0 when inside. */
    val horizontal: Double,
    /** Vertical clearance (m): positive = below floor / above ceiling by that much. */
    val vertical: Double,
)

object AirspaceChecker {
    /** Classes that pilots normally must stay out of; E/F/G and gliding sectors are ignored by default. */
    val DEFAULT_WARN = setOf("A", "B", "C", "D", "CTR", "R", "P", "Q", "TMZ", "RMZ", "TMA")

    fun check(
        list: List<Airspace>, lat: Double, lon: Double, altitude: Double, ground: Double,
        horizontalMargin: Double = 500.0, verticalMargin: Double = 100.0,
        classes: Set<String> = DEFAULT_WARN,
    ): List<AirspaceWarning> {
        val out = ArrayList<AirspaceWarning>()
        for (a in list) {
            if (a.cls !in classes) continue
            if (!a.isNear(lat, lon, horizontalMargin)) continue
            val floor = a.floor.meters(ground); val ceil = a.ceiling.meters(ground)
            val inH = a.containsHorizontally(lat, lon)
            val vBand = altitude >= floor && altitude <= ceil
            if (inH) {
                when {
                    vBand -> out += AirspaceWarning(a, AirspaceAlert.INSIDE, 0.0, 0.0)
                    altitude < floor && floor - altitude <= verticalMargin ->
                        out += AirspaceWarning(a, AirspaceAlert.BELOW, 0.0, floor - altitude)
                    altitude > ceil && altitude - ceil <= verticalMargin ->
                        out += AirspaceWarning(a, AirspaceAlert.ABOVE, 0.0, altitude - ceil)
                }
            } else if (altitude >= floor - verticalMargin && altitude <= ceil + verticalMargin) {
                val d = a.distanceToEdge(lat, lon)
                if (d <= horizontalMargin) out += AirspaceWarning(a, AirspaceAlert.NEAR, d, 0.0)
            }
        }
        return out.sortedWith(compareBy({ it.alert.ordinal }, { it.horizontal }, { it.vertical }))
    }
}

/**
 * OpenAIR parser (the common airspace format: openaip.net, XContest, national files).
 * Supports AC, AN, AL, AH, DP, V X=, V D=, DA, DB, DC.
 */
object OpenAir {
    fun parse(text: String): List<Airspace> {
        val out = ArrayList<Airspace>()
        var cls: String? = null
        var name = ""
        var low = AltLimit(0.0, AltRef.GND)
        var high = AltLimit(0.0, AltRef.UNL)
        var pts = ArrayList<Pair<Double, Double>>()
        var center: Pair<Double, Double>? = null
        var clockwise = true
        var remarks = StringBuilder()

        fun flush() {
            val c = cls
            if (c != null && pts.size >= 3) out += Airspace(name, c, low, high, pts, remarks.toString().trim())
            cls = null; name = ""; pts = ArrayList(); center = null; clockwise = true; remarks = StringBuilder()
            low = AltLimit(0.0, AltRef.GND); high = AltLimit(0.0, AltRef.UNL)
        }

        for (raw in text.lineSequence()) {
            val line = raw.substringBefore('*').trim()
            if (line.length < 2) continue
            val cmd = line.substringBefore(' ').uppercase()
            val arg = line.substringAfter(' ', "").trim()
            when (cmd) {
                "AC" -> { flush(); cls = arg.uppercase() }
                "AN" -> name = arg
                "AR" -> remarks.append(arg).append('\n')   // SkyNav's own: remarks (other apps skip unknown lines)
                "AL" -> low = parseAlt(arg)
                "AH" -> high = parseAlt(arg)
                "DP" -> parseCoord(arg)?.let { pts += it }
                "V" -> {
                    val k = arg.substringBefore('=').trim().uppercase()
                    val v = arg.substringAfter('=').trim()
                    if (k == "X") center = parseCoord(v)
                    if (k == "D") clockwise = !v.startsWith("-")
                }
                "DC" -> center?.let { c ->
                    val r = (arg.toDoubleOrNull() ?: 0.0) * 1852.0
                    for (deg in 0 until 360 step 5) pts += dest(c, r, deg.toDouble())
                }
                "DA" -> center?.let { c ->
                    val p = arg.split(',').mapNotNull { it.trim().toDoubleOrNull() }
                    if (p.size == 3) arc(c, p[0] * 1852.0, p[1], p[2], clockwise, pts)
                }
                "DB" -> center?.let { c ->
                    val parts = arg.split(',')
                    if (parts.size == 2) {
                        val a = parseCoord(parts[0]); val b = parseCoord(parts[1])
                        if (a != null && b != null) {
                            val r = Geo.distance(c.first, c.second, a.first, a.second)
                            val s = Geo.bearing(c.first, c.second, a.first, a.second)
                            val e = Geo.bearing(c.first, c.second, b.first, b.second)
                            pts += a
                            arc(c, r, s, e, clockwise, pts)
                            pts += b
                        }
                    }
                }
            }
        }
        flush()
        return out
    }

    private fun arc(c: Pair<Double, Double>, r: Double, start: Double, end: Double, cw: Boolean, pts: MutableList<Pair<Double, Double>>) {
        var sweep = if (cw) (end - start + 360) % 360 else -((start - end + 360) % 360)
        if (sweep == 0.0) sweep = if (cw) 360.0 else -360.0
        val steps = max(2, (abs(sweep) / 5).toInt())
        for (k in 0..steps) pts += dest(c, r, start + sweep * k / steps)
    }

    private fun dest(c: Pair<Double, Double>, r: Double, bearingDeg: Double): Pair<Double, Double> {
        val b = KMath.toRadians(bearingDeg)
        val lat = c.first + KMath.toDegrees(r * cos(b) / Geo.EARTH_RADIUS_M)
        val lon = c.second + KMath.toDegrees(r * sin(b) / (Geo.EARTH_RADIUS_M * cos(KMath.toRadians(c.first))))
        return lat to lon
    }

    /** "46:23:12 N 006:12:34 E", "46:23.20N 006:12.57E", "46:23:12.5N 6:12:34E" */
    fun parseCoord(s: String): Pair<Double, Double>? {
        val re = Regex("""(\d+):(\d+(?:\.\d+)?)(?::(\d+(?:\.\d+)?))?\s*([NS])\s*,?\s*(\d+):(\d+(?:\.\d+)?)(?::(\d+(?:\.\d+)?))?\s*([EW])""", RegexOption.IGNORE_CASE)
        val g = re.find(s)?.groupValues ?: return null
        fun v(d: String, m: String, sec: String) = d.toDouble() + m.toDouble() / 60 + (sec.toDoubleOrNull() ?: 0.0) / 3600
        val lat = v(g[1], g[2], g[3]).let { if (g[4].equals("S", true)) -it else it }
        val lon = v(g[5], g[6], g[7]).let { if (g[8].equals("W", true)) -it else it }
        return lat to lon
    }

    /** "FL95", "4500ft", "4500 ft AMSL", "1000ft AGL", "1500m", "GND", "SFC", "UNL", "0" */
    fun parseAlt(s: String): AltLimit {
        val u = s.uppercase().replace(" ", "")
        if (u.isEmpty() || u.startsWith("GND") || u.startsWith("SFC") || u == "0") return AltLimit(0.0, AltRef.GND)
        if (u.startsWith("UNL")) return AltLimit(0.0, AltRef.UNL)
        Regex("""^FL(\d+)""").find(u)?.let { return AltLimit(it.groupValues[1].toDouble(), AltRef.FL) }
        val m = Regex("""^(\d+(?:\.\d+)?)(FT|F|M)?""").find(u) ?: return AltLimit(0.0, AltRef.GND)
        val num = m.groupValues[1].toDouble()
        val meters = if (m.groupValues[2] == "M") num else num * 0.3048
        val agl = u.contains("AGL") || u.contains("GND") || u.contains("SFC") || u.contains("ASFC")
        return AltLimit(meters, if (agl) AltRef.AGL else AltRef.MSL)
    }
}
