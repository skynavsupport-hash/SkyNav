package com.skynav.core


/** One recorded fix read back from an IGC file. */
data class IgcPoint(val timeMs: Long, val lat: Double, val lon: Double, val pressureAlt: Int, val gpsAlt: Int)

data class IgcTrack(val pilot: String, val glider: String, val points: List<IgcPoint>) {
    /** Best altitude source per point: pressure if recorded, else GPS. */
    fun alt(p: IgcPoint): Int = if (points.any { it.pressureAlt != 0 }) p.pressureAlt else p.gpsAlt

    /** Climb rate per point (m/s), smoothed over ±[windowS] seconds – used to colour the track. */
    fun climbRates(windowS: Int = 5): DoubleArray {
        val out = DoubleArray(points.size)
        var j0 = 0; var j1 = 0
        for (i in points.indices) {
            val t = points[i].timeMs
            while (points[j0].timeMs < t - windowS * 1000L) j0++
            while (j1 + 1 < points.size && points[j1 + 1].timeMs <= t + windowS * 1000L) j1++
            val dt = (points[j1].timeMs - points[j0].timeMs) / 1000.0
            out[i] = if (dt > 0) (alt(points[j1]) - alt(points[j0])) / dt else 0.0
        }
        return out
    }
}

/** Reads IGC files written by SkyNav or any other logger (B records + HFDTE date + pilot/glider). */
object IgcReader {
    fun parse(text: String): IgcTrack {
        var dateMs: Long? = null
        var pilot = ""; var glider = ""
        val pts = ArrayList<IgcPoint>()
        var dayOffset = 0L
        var lastSec = -1
        for (raw in text.lineSequence()) {
            val l = raw.trimEnd()
            when {
                l.startsWith("HFDTE") -> {
                    val m = Regex("""(\d{2})(\d{2})(\d{2})""").find(l.substringAfter("HFDTE"))
                    if (m != null) {
                        val (d, mo, y) = m.destructured
                        dateMs = UtcDate.epochDay(2000 + y.toInt(), mo.toInt(), d.toInt()) * 86_400_000L
                    }
                }
                l.startsWith("HFPLT") -> pilot = l.substringAfter(':', "").trim()
                l.startsWith("HFGTY") -> glider = l.substringAfter(':', "").trim()
                l.startsWith("B") && l.length >= 35 -> {
                    val sec = l.substring(1, 3).toInt() * 3600 + l.substring(3, 5).toInt() * 60 + l.substring(5, 7).toInt()
                    if (lastSec >= 0 && sec < lastSec - 3600) dayOffset += 86_400_000L // flight past midnight UTC
                    lastSec = sec
                    val lat = (l.substring(7, 9).toInt() + l.substring(9, 14).toInt() / 60_000.0).let { if (l[14] == 'S') -it else it }
                    val lon = (l.substring(15, 18).toInt() + l.substring(18, 23).toInt() / 60_000.0).let { if (l[23] == 'W') -it else it }
                    val pAlt = l.substring(25, 30).trim().toIntOrNull() ?: 0
                    val gAlt = l.substring(30, 35).trim().toIntOrNull() ?: 0
                    val base = dateMs ?: UtcDate.epochDay(2000, 1, 1) * 86_400_000L
                    val pt = IgcPoint(base + dayOffset + sec * 1000L, lat, lon, pAlt, gAlt)
                    // several fixes in the same second (some phones, before 0.9.58): one per second, the last
                    if (pts.isNotEmpty() && pts.last().timeMs == pt.timeMs) pts[pts.size - 1] = pt else pts += pt
                }
            }
        }
        return IgcTrack(pilot, glider, pts)
    }
}
