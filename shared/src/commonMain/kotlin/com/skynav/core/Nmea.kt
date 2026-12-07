package com.skynav.core

/** What an external vario told us. Any field may be missing depending on the sentence type. */
data class ExternalReading(
    val pressureHpa: Double? = null,
    val vario: Double? = null,
    val altitude: Double? = null,
    val batteryPercent: Int? = null,
    val sentence: String = "",
    /** Air sensors some varios have (Vector Vario: Bluetooth environmental service). */
    val tempC: Double? = null,
    val humidity: Double? = null,
    /** Wind measured by the vario itself (Vector Vario): speed m/s and where it blows FROM, degrees. */
    val windMs: Double? = null,
    val windFromDeg: Double? = null,
    /** True airspeed, m/s. */
    val tasMs: Double? = null,
    /** Vector Vario's own values: netto (air mass vertical speed, m/s), indicated airspeed (m/s), its compensated
     *  ground glide ratio (+ = descending glide, − = climbing), heading (° true) and load factor (G). */
    val nettoMs: Double? = null,
    val iasMs: Double? = null,
    val vvGlide: Double? = null,
    val headingDeg: Double? = null,
    val gLoad: Double? = null,
) {
    /** A value from the vario's air or flight sensors (not pressure / vario / battery). */
    val isAir: Boolean get() = tempC != null || humidity != null || windMs != null || tasMs != null ||
        nettoMs != null || iasMs != null || vvGlide != null || headingDeg != null || gLoad != null
}

/**
 * Parses the sentences that Bluetooth varios send:
 *  - $LK8EX1  (XCTracer, SkyDrop, FlyBeeper, GoFly, most DIY BLE varios)
 *  - PRS      (BlueFly: hex pressure in Pa)
 *  - $POV     (OpenVario: P = pressure hPa, E = TE vario m/s)
 *  - $PTAS1   (Tasman: vario in knots)
 *  - $LXWP0   (LX protocol: baro altitude, vario)
 *  - $XCTRC   (XCTracer native: includes pressure in hPa and climb)
 * Checksums (*hh) are verified when present.
 */
object Nmea {
    fun parse(line: String): ExternalReading? {
        val raw = line.trim()
        if (raw.isEmpty()) return null
        if (raw.startsWith("PRS ") || raw.startsWith("PRS\t")) {
            val pa = raw.substring(4).trim().toLongOrNull(16) ?: return null
            return ExternalReading(pressureHpa = pa / 100.0, sentence = "PRS")
        }
        if (!raw.startsWith("$")) return null
        val star = raw.lastIndexOf('*')
        val body = if (star > 0) raw.substring(1, star) else raw.substring(1)
        if (star > 0 && star + 3 <= raw.length) {
            val want = raw.substring(star + 1, star + 3).toIntOrNull(16)
            val got = body.fold(0) { acc, c -> acc xor c.code }
            if (want != null && want != got) return null
        }
        val f = body.split(',')
        return when (f[0]) {
            "LK8EX1" -> {
                // $LK8EX1,pressure(Pa),altitude(m),vario(cm/s),temperature,battery
                val p = f.getOrNull(1)?.toDoubleOrNull()?.takeIf { it < 999_999 && it > 10_000 }
                val alt = f.getOrNull(2)?.toDoubleOrNull()?.takeIf { it < 99_999 }
                val v = f.getOrNull(3)?.toDoubleOrNull()?.takeIf { it < 9_999 }
                val bat = f.getOrNull(5)?.toDoubleOrNull()?.let { if (it > 1000) (it - 1000).toInt() else null }
                ExternalReading(p?.div(100.0), v?.div(100.0), alt, bat, "LK8EX1")
            }
            "POV" -> {
                var p: Double? = null; var e: Double? = null
                var i = 1
                while (i + 1 < f.size) {
                    when (f[i]) { "P" -> p = f[i + 1].toDoubleOrNull(); "E" -> e = f[i + 1].toDoubleOrNull() }
                    i += 2
                }
                if (p == null && e == null) null else ExternalReading(pressureHpa = p, vario = e, sentence = "POV")
            }
            "PTAS1" -> {
                // $PTAS1,vario(kt*10+200),avg,altitude(ft+2000),tas
                val v = f.getOrNull(1)?.toDoubleOrNull()?.let { (it - 200) / 10.0 * 0.514444 }
                val alt = f.getOrNull(3)?.toDoubleOrNull()?.let { (it - 2000) * 0.3048 }
                ExternalReading(vario = v, altitude = alt, sentence = "PTAS1")
            }
            "LXWP0" -> {
                // $LXWP0,logger,IAS,baroalt,vario1..vario6,heading,winddir,windspeed
                ExternalReading(altitude = f.getOrNull(3)?.toDoubleOrNull(), vario = f.getOrNull(4)?.toDoubleOrNull(), sentence = "LXWP0")
            }
            "XCTRC" -> {
                // $XCTRC,y,m,d,h,min,s,cs,lat,lon,alt,speed,course,climb,,,,pressure(hPa),battery
                ExternalReading(
                    pressureHpa = f.getOrNull(17)?.toDoubleOrNull()?.takeIf { it > 100 },
                    vario = f.getOrNull(13)?.toDoubleOrNull(),
                    altitude = f.getOrNull(10)?.toDoubleOrNull(),
                    batteryPercent = f.getOrNull(18)?.toDoubleOrNull()?.toInt(),
                    sentence = "XCTRC",
                )
            }
            else -> null
        }
    }
}

/** Joins byte chunks (BLE packets are ~20 bytes) into complete lines. */
class LineAssembler(private val onLine: (String) -> Unit) {
    private val sb = StringBuilder()
    fun feed(bytes: ByteArray) {
        for (b in bytes) {
            val c = (b.toInt() and 0xff).toChar()
            when (c) {
                '\n', '\r' -> if (sb.isNotEmpty()) { onLine(sb.toString()); sb.clear() }
                else -> {
                    if (c == '$' && sb.isNotEmpty()) { onLine(sb.toString()); sb.clear() } // missing newline
                    if (sb.length < 200) sb.append(c) else sb.clear()
                }
            }
        }
    }
}

/**
 * Position from a vario with its own GPS (XC Tracer, Skytraxx, Flytec, BlueFly-GPS …): standard
 * $GxRMC + $GxGGA sentences, or XC Tracer's own $XCTRC. Feed every line; [onFix] gets a [Fix] for
 * each valid RMC (with the height from the latest GGA) or XCTRC. RMC "V" (no fix) gives nothing, so
 * the phone's GPS takes over again.
 */
class NmeaGps(private val onFix: (Fix) -> Unit) {
    private var ggaMsl: Double? = null; private var ggaSep = 0.0; private var ggaHdop = 2.0; private var ggaMs = 0L
    private var ggaTod = -1L
    /** The last position given (lat, lon, ms) and course, for varios that send no course or speed. */
    private var lastPos: Triple<Double, Double, Long>? = null
    private var lastCourse: Double? = null
    /** The time of the last position given: varios that send RMC once per satellite system ($GPRMC, $GNRMC,
     *  $GLRMC… for the same second) would otherwise give the same fix two or three times a second. */
    private var lastRmcTod = -1L

    private fun body(raw: String): List<String>? {
        if (!raw.startsWith("$")) return null
        val star = raw.lastIndexOf('*')
        val b = if (star > 0) raw.substring(1, star) else raw.substring(1)
        if (star > 0 && star + 3 <= raw.length) {
            val want = raw.substring(star + 1, star + 3).toIntOrNull(16)
            if (want != null && want != b.fold(0) { a, c -> a xor c.code }) return null
        }
        return b.split(',')
    }

    /** ddmm.mmmm + N/S → degrees. */
    private fun coord(v: String?, hemi: String?, degDigits: Int): Double? {
        if (v.isNullOrEmpty() || v.length < degDigits + 2) return null
        val d = v.substring(0, degDigits).toIntOrNull() ?: return null
        val m = v.substring(degDigits).toDoubleOrNull() ?: return null
        val x = d + m / 60.0
        return if (hemi == "S" || hemi == "W") -x else x
    }

    /** hhmmss(.ss) → ms of the day. */
    private fun tod(v: String?): Long? {
        if (v.isNullOrEmpty() || v.length < 6) return null
        val h = v.substring(0, 2).toIntOrNull() ?: return null; val mi = v.substring(2, 4).toIntOrNull() ?: return null
        val s = v.substring(4).toDoubleOrNull() ?: return null
        return ((h * 3600 + mi * 60) * 1000L + (s * 1000).toLong())
    }

    fun feed(line: String) {
        val f = body(line.trim()) ?: return
        val type = f[0]
        when {
            type.length == 5 && type.endsWith("GGA") -> {
                // $GPGGA,hhmmss,lat,N,lon,E,quality,sats,hdop,alt,M,geoidSep,M,…
                val q = f.getOrNull(6)?.toIntOrNull() ?: 0
                if (q == 0) { ggaMsl = null; return }
                ggaMsl = f.getOrNull(9)?.toDoubleOrNull()
                ggaSep = f.getOrNull(11)?.toDoubleOrNull() ?: 0.0
                ggaHdop = f.getOrNull(8)?.toDoubleOrNull() ?: 2.0
                ggaTod = tod(f.getOrNull(1)) ?: -1
                ggaMs = currentTimeMillis()
            }
            type.length == 5 && type.endsWith("RMC") -> {
                // $GPRMC,hhmmss,A,lat,N,lon,E,knots,course,ddmmyy,…
                if (f.getOrNull(2) != "A") return
                val t = tod(f.getOrNull(1)) ?: return
                if (t == lastRmcTod) return                       // the same moment again, from another talker
                val lat = coord(f.getOrNull(3), f.getOrNull(4), 2) ?: return
                val lon = coord(f.getOrNull(5), f.getOrNull(6), 3) ?: return
                val date = f.getOrNull(9)
                val day = if (date != null && date.length == 6) runCatching {
                    UtcDate.epochDay(date.substring(4, 6).toInt().let { if (it < 80) 2000 + it else 1900 + it }, date.substring(2, 4).toInt(), date.substring(0, 2).toInt()) * 86_400_000L }.getOrNull() else null
                val ms = (day ?: (currentTimeMillis() / 86_400_000L * 86_400_000L)) + t
                // height from the GGA of the same second (or a recent one)
                val msl = ggaMsl?.takeIf { currentTimeMillis() - ggaMs < 3000 || ggaTod == t } ?: return
                // some varios leave course (and speed) empty: then from the last position, as the phone's own GPS does
                // (with course read as 0° every second, turns and so circling, wind and netto were never found)
                val prev = lastPos
                val dt = if (prev != null) (ms - prev.third) / 1000.0 else 0.0
                val moved = if (prev != null) Geo.distance(prev.first, prev.second, lat, lon) else 0.0
                val spd = f.getOrNull(7)?.toDoubleOrNull()?.let { it * 0.514444 }
                    ?: if (prev != null && dt in 0.2..5.0) moved / dt else 0.0
                val crs = f.getOrNull(8)?.toDoubleOrNull()
                    ?: if (prev != null && moved >= 1.0) Geo.bearing(prev.first, prev.second, lat, lon) else (lastCourse ?: 0.0)
                lastPos = Triple(lat, lon, ms); lastCourse = crs
                lastRmcTod = t
                onFix(Fix(ms, lat, lon, msl + ggaSep, msl, null, spd, crs, (ggaHdop * 4.0).toFloat().coerceIn(2f, 50f)))
            }
            type == "XCTRC" -> {
                // $XCTRC,year,month,day,hour,min,sec,cs,lat,lon,alt,speed(km/h),course,climb,…
                val y = f.getOrNull(1)?.toIntOrNull() ?: return
                val lat = f.getOrNull(8)?.toDoubleOrNull() ?: return; val lon = f.getOrNull(9)?.toDoubleOrNull() ?: return
                val alt = f.getOrNull(10)?.toDoubleOrNull() ?: return
                if (y < 2000 || (lat == 0.0 && lon == 0.0)) return   // no GPS fix yet
                val ms = runCatching {
                    UtcDate.epochMs(y, f[2].toInt(), f[3].toInt(), f[4].toInt(), f[5].toInt(), f[6].toInt()) + (f.getOrNull(7)?.toLongOrNull() ?: 0L) * 10
                }.getOrNull() ?: return
                val spd = (f.getOrNull(11)?.toDoubleOrNull() ?: 0.0) / 3.6
                onFix(Fix(ms, lat, lon, alt, alt, null, spd, f.getOrNull(12)?.toDoubleOrNull() ?: 0.0, 5f))
            }
        }
    }
}
