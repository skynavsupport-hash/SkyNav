package com.skynav.core

import kotlin.math.abs

data class Waypoint(
    val name: String,
    val lat: Double,
    val lon: Double,
    /** metres MSL */
    val elevation: Double = 0.0,
    val code: String = "",
    val description: String = "",
    /** SeeYou style: 2–5 are landing fields/airfields, 7 mountain top, etc. */
    val style: Int = 1,
) {
    val isLanding: Boolean get() = style in 2..5

    companion object {
        /** A plain point to go to (takeoff, a pilot…); for Swift, which can't use Kotlin's default arguments. */
        fun at(name: String, lat: Double, lon: Double, code: String): Waypoint = Waypoint(name, lat, lon, code = code)
        /** A point to go to, with its ground elevation (metres MSL). */
        fun point(name: String, lat: Double, lon: Double, elevation: Double, code: String): Waypoint = Waypoint(name, lat, lon, elevation, code)
    }
}

/**
 * Reads the waypoint formats pilots actually get from comp organisers and sites:
 * SeeYou .cup, CompeGPS .wpt, OziExplorer .wpt, FormatGEO / FormatUTM .wpt (GpsDump), GPX and XCTrack .xctsk.
 */
object WaypointParser {

    fun parse(fileName: String, text: String): List<Waypoint> {
        val t = text.removePrefix("﻿")
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".xctsk") || t.trimStart().startsWith("{") ->
                Xctsk.parse(t).points.map { it.waypoint }
            lower.endsWith(".gpx") || t.contains("<gpx") -> parseGpx(t)
            lower.endsWith(".cup") || t.lineSequence().firstOrNull()?.lowercase()?.startsWith("name,") == true -> parseCup(t)
            t.contains("OziExplorer") -> parseOzi(t)
            t.contains("\$FormatGEO") -> parseGeo(t)
            t.contains("\$FormatUTM") -> parseUtm(t)
            else -> parseCompeGps(t).ifEmpty { parseCup(t) }
        }
    }

    // ---------------- SeeYou .cup ----------------

    fun parseCup(text: String): List<Waypoint> {
        val out = ArrayList<Waypoint>()
        var header: List<String>? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("-----Related Tasks", ignoreCase = true)) break
            val f = splitCsv(line)
            if (header == null && f.firstOrNull()?.lowercase() == "name") { header = f.map { it.lowercase() }; continue }
            val h = header ?: listOf("name", "code", "country", "lat", "lon", "elev", "style", "rwdir", "rwlen", "freq", "desc")
            fun col(n: String) = h.indexOf(n).takeIf { it >= 0 && it < f.size }?.let { f[it] }
            val lat = col("lat")?.let(::cupLat) ?: continue
            val lon = col("lon")?.let(::cupLon) ?: continue
            out += Waypoint(
                name = col("name").orEmpty(),
                code = col("code").orEmpty(),
                lat = lat, lon = lon,
                elevation = col("elev")?.let(::parseElevation) ?: 0.0,
                style = col("style")?.toIntOrNull() ?: 1,
                description = col("desc").orEmpty(),
            )
        }
        return out
    }

    /** "4553.445N" → 45.890750 */
    fun cupLat(s: String): Double? {
        val m = Regex("""^(\d{2})(\d{2}\.\d+)([NS])$""", RegexOption.IGNORE_CASE).find(s.trim()) ?: return null
        val v = m.groupValues[1].toDouble() + m.groupValues[2].toDouble() / 60
        return if (m.groupValues[3].equals("S", true)) -v else v
    }

    /** "00653.123E" → 6.885383 */
    fun cupLon(s: String): Double? {
        val m = Regex("""^(\d{3})(\d{2}\.\d+)([EW])$""", RegexOption.IGNORE_CASE).find(s.trim()) ?: return null
        val v = m.groupValues[1].toDouble() + m.groupValues[2].toDouble() / 60
        return if (m.groupValues[3].equals("W", true)) -v else v
    }

    /** "504.0m", "1650ft", "1650 ft", "504" → metres */
    fun parseElevation(s: String): Double? {
        val m = Regex("""^\s*(-?[\d.]+)\s*(m|ft)?\s*$""", RegexOption.IGNORE_CASE).find(s) ?: return null
        val v = m.groupValues[1].toDoubleOrNull() ?: return null
        return if (m.groupValues[2].equals("ft", true)) v * 0.3048 else v
    }

    /** CSV split honouring double quotes ("Col de la Forclaz, Ost"). */
    fun splitCsv(line: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var q = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && q && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                c == '"' -> q = !q
                c == ',' && !q -> { out += sb.toString().trim(); sb.clear() }
                else -> sb.append(c)
            }
            i++
        }
        out += sb.toString().trim()
        return out
    }

    // ---------------- CompeGPS .wpt ----------------
    // W  A01 A 46.1234567ºN 6.1234567ºE 27-MAR-62 00:00:00 1234.000000 Description

    fun parseCompeGps(text: String): List<Waypoint> {
        val re = Regex(
            """^W\s+(\S+)\s+A\s+(-?[\d.]+)\D*([NS])\s+(-?[\d.]+)\D*([EW])\s+\S+\s+\S+\s+(-?[\d.]+)\s*(.*)$""",
        )
        return text.lineSequence().mapNotNull { line ->
            val m = re.find(line.trim()) ?: return@mapNotNull null
            val g = m.groupValues
            val lat = g[2].toDouble().let { if (g[3] == "S") -it else it }
            val lon = g[4].toDouble().let { if (g[5] == "W") -it else it }
            Waypoint(name = g[1], code = g[1], lat = lat, lon = lon, elevation = g[6].toDouble(), description = g[7].trim())
        }.toList()
    }

    // ---------------- OziExplorer .wpt ----------------
    // 1,A01   ,  46.123456,   6.123456,..., altitude(ft) in field 15 (-777 = none)

    fun parseOzi(text: String): List<Waypoint> = text.lineSequence().drop(4).mapNotNull { line ->
        val f = line.split(',').map { it.trim() }
        if (f.size < 4) return@mapNotNull null
        val lat = f[2].toDoubleOrNull() ?: return@mapNotNull null
        val lon = f[3].toDoubleOrNull() ?: return@mapNotNull null
        val altFt = f.getOrNull(14)?.toDoubleOrNull()?.takeIf { it > -777 }
        Waypoint(
            name = f[1], code = f[1], lat = lat, lon = lon,
            elevation = (altFt ?: 0.0) * 0.3048,
            description = f.getOrNull(10).orEmpty(),
        )
    }.toList()

    // ---------------- FormatGEO .wpt ----------------
    // A01       N 46 07 24.00    E 006 07 24.00  1234  Description

    fun parseGeo(text: String): List<Waypoint> {
        val re = Regex("""^(\S+)\s+([NS])\s+(\d+)\s+(\d+)\s+([\d.]+)\s+([EW])\s+(\d+)\s+(\d+)\s+([\d.]+)\s+(-?\d+)\s*(.*)$""")
        return text.lineSequence().mapNotNull { line ->
            val g = re.find(line.trim())?.groupValues ?: return@mapNotNull null
            fun dms(d: String, m: String, s: String) = d.toDouble() + m.toDouble() / 60 + s.toDouble() / 3600
            val lat = dms(g[3], g[4], g[5]).let { if (g[2] == "S") -it else it }
            val lon = dms(g[7], g[8], g[9]).let { if (g[6] == "W") -it else it }
            Waypoint(name = g[1], code = g[1], lat = lat, lon = lon, elevation = g[10].toDouble(), description = g[11].trim())
        }.toList()
    }

    // ---------------- FormatUTM .wpt (GpsDump) ----------------
    // L01      43Q   0373728   1987441    740  L01-Boat Club LZ
    //   name   zone+band  easting  northing  altitude(m)  description

    fun parseUtm(text: String): List<Waypoint> {
        val re = Regex("""^(\S+)\s+(\d{1,2})([C-HJ-NP-Xc-hj-np-x])\s+(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)\s+(-?\d+(?:\.\d+)?)\s*(.*)$""")
        return text.lineSequence().mapNotNull { line ->
            val g = re.find(line.trim())?.groupValues ?: return@mapNotNull null
            val north = g[3].uppercase()[0] >= 'N'
            val (lat, lon) = Utm.toLatLon(g[2].toInt(), north, g[4].toDouble(), g[5].toDouble())
            Waypoint(name = g[1], code = g[1], lat = lat, lon = lon, elevation = g[6].toDouble(), description = g[7].trim())
        }.toList()
    }

    // ---------------- GPX ----------------

    fun parseGpx(text: String): List<Waypoint> {
        val wpt = Regex("""<wpt\b([^>]*)>(.*?)</wpt>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        fun attr(a: String, n: String) = Regex("""\b$n\s*=\s*["']([^"']+)["']""").find(a)?.groupValues?.get(1)?.toDoubleOrNull()
        fun tag(b: String, n: String) = Regex("""<$n>(.*?)</$n>""", RegexOption.DOT_MATCHES_ALL).find(b)?.groupValues?.get(1)
            ?.replace("<![CDATA[", "")?.replace("]]>", "")?.trim()
        return wpt.findAll(text).mapNotNull { m ->
            val a = m.groupValues[1]; val b = m.groupValues[2]
            val lat = attr(a, "lat") ?: return@mapNotNull null
            val lon = attr(a, "lon") ?: return@mapNotNull null
            val name = tag(b, "name").orEmpty()
            Waypoint(name = name, code = name, lat = lat, lon = lon,
                elevation = tag(b, "ele")?.toDoubleOrNull() ?: 0.0, description = tag(b, "desc").orEmpty())
        }.toList()
    }

    // ---------------- writing (for sharing a waypoint set) ----------------

    fun toCup(list: List<Waypoint>): String = buildString {
        append("name,code,country,lat,lon,elev,style,rwdir,rwlen,freq,desc\r\n")
        for (w in list) {
            fun fmt(v: Double, degDigits: Int, pos: Char, neg: Char): String {
                val a = abs(v); val d = a.toInt(); val m = (a - d) * 60
                return "%0${degDigits}d%06.3f%c".fmt(d, m, if (v >= 0) pos else neg)
            }
            append("\"${w.name.replace("\"", "\"\"")}\",\"${w.code}\",,")
            append(fmt(w.lat, 2, 'N', 'S')).append(',').append(fmt(w.lon, 3, 'E', 'W')).append(',')
            append("%.1fm".fmt(w.elevation)).append(",${w.style},,,,")
            append("\"${w.description.replace("\"", "\"\"")}\"\r\n")
        }
    }
}


/** UTM (WGS84) to latitude/longitude, Krüger series (accurate to well under a metre). */
object Utm {
    fun toLatLon(zone: Int, north: Boolean, easting: Double, northing: Double): Pair<Double, Double> {
        val a = 6378137.0
        val f = 1 / 298.257223563
        val k0 = 0.9996
        val n = f / (2 - f)
        val bigA = a / (1 + n) * (1 + n * n / 4 + n * n * n * n / 64)
        val beta = doubleArrayOf(
            n / 2 - 2 * n * n / 3 + 37 * n * n * n / 96,
            n * n / 48 + n * n * n / 15,
            17 * n * n * n / 480,
        )
        val delta = doubleArrayOf(
            2 * n - 2 * n * n / 3 - 2 * n * n * n,
            7 * n * n / 3 - 8 * n * n * n / 5,
            56 * n * n * n / 15,
        )
        val xi = (if (north) northing else northing - 10_000_000.0) / (k0 * bigA)
        val eta = (easting - 500_000.0) / (k0 * bigA)
        var xiP = xi
        var etaP = eta
        for (j in 1..3) {
            xiP -= beta[j - 1] * kotlin.math.sin(2 * j * xi) * kotlin.math.cosh(2 * j * eta)
            etaP -= beta[j - 1] * kotlin.math.cos(2 * j * xi) * kotlin.math.sinh(2 * j * eta)
        }
        val chi = kotlin.math.asin(kotlin.math.sin(xiP) / kotlin.math.cosh(etaP))
        var lat = chi
        for (j in 1..3) lat += delta[j - 1] * kotlin.math.sin(2 * j * chi)
        val lon0 = KMath.toRadians(zone * 6.0 - 183.0)
        val lon = lon0 + kotlin.math.atan(kotlin.math.sinh(etaP) / kotlin.math.cos(xiP))
        return KMath.toDegrees(lat) to KMath.toDegrees(lon)
    }
}
