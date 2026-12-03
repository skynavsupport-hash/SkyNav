package com.skynav.core

import kotlin.math.cos
import kotlin.math.max

/**
 * A recorded flight for the Tracklogs list and its replay (both apps; Android's ReplayData and Previews): heights,
 * times, climb (±5 s), ground speed (±3 s) and heading per point, the list's numbers, the small track preview and
 * the insights. Lists rather than arrays, so Swift reads them easily.
 */
class FlightReplay(val track: IgcTrack) {
    val n = track.points.size
    private val usePressure = track.points.any { it.pressureAlt != 0 }
    private val altsA = IntArray(n) { i -> track.points[i].let { if (usePressure) it.pressureAlt else it.gpsAlt } }
    private val timesA = LongArray(n) { track.points[it].timeMs }
    private val climbA: DoubleArray = track.climbRates()
    private val gsA = DoubleArray(n)
    private val headingA = DoubleArray(n)
    init {
        var j0 = 0; var j1 = 0; var lastH = 0.0
        for (i in 0 until n) {
            while (timesA[j0] < timesA[i] - 3000) j0++
            while (j1 + 1 < n && timesA[j1 + 1] <= timesA[i] + 3000) j1++
            val a = track.points[j0]; val b = track.points[j1]
            val dt = (timesA[j1] - timesA[j0]) / 1000.0
            gsA[i] = if (dt > 0) Geo.distance(a.lat, a.lon, b.lat, b.lon) / dt else 0.0
            val p0 = track.points[max(0, i - 2)]; val p1 = track.points[minOf(n - 1, i + 2)]
            if (Geo.distance(p0.lat, p0.lon, p1.lat, p1.lon) > 3) lastH = Geo.bearing(p0.lat, p0.lon, p1.lat, p1.lon)
            headingA[i] = lastH
        }
    }

    fun alt(i: Int): Int = altsA[i]
    fun time(i: Int): Long = timesA[i]
    fun climb(i: Int): Double = climbA[i]
    fun groundSpeed(i: Int): Double = gsA[i]
    fun heading(i: Int): Double = headingA[i]
    fun lat(i: Int): Double = track.points[i].lat
    fun lon(i: Int): Double = track.points[i].lon
    fun minAlt(): Int = altsA.minOrNull() ?: 0
    fun maxAlt(): Int = altsA.maxOrNull() ?: 0

    /** The point at (or just before) [ms]. */
    fun indexAt(ms: Long): Int {
        var lo = 0; var hi = n - 1
        if (n == 0) return 0
        if (ms <= timesA[0]) return 0
        if (ms >= timesA[hi]) return hi
        while (lo < hi) { val mid = (lo + hi + 1) / 2; if (timesA[mid] <= ms) lo = mid else hi = mid - 1 }
        return lo
    }

    // ---- the Tracklogs list's numbers
    val takeoffMs: Long get() = if (n > 0) timesA[0] else 0
    val durationSec: Long get() = if (n > 1) (timesA[n - 1] - timesA[0]) / 1000 else 0
    /** Farthest from takeoff (m). */
    val maxDistance: Double by lazy { if (n == 0) 0.0 else track.points.maxOf { Geo.distance(track.points[0].lat, track.points[0].lon, it.lat, it.lon) } }
    val trackLength: Double by lazy { var s = 0.0; for (i in 1 until n) s += Geo.distance(track.points[i - 1].lat, track.points[i - 1].lon, track.points[i].lat, track.points[i].lon); s }
    /** Best climb over 30 s (m/s). */
    val bestClimb: Double by lazy {
        var best = 0.0; var j = 0
        for (i in 0 until n) {
            while (timesA[i] - timesA[j] > 30_000) j++
            val dt = (timesA[i] - timesA[j]) / 1000.0
            if (dt >= 20) best = max(best, (altsA[i] - altsA[j]) / dt)
        }
        best
    }

    // ---- small preview: at most ~400 points, metres east / north of the south-west corner, north up
    private val pIdx: List<Int> by lazy {
        if (n < 2) emptyList() else { val step = max(1, n / 400); (0 until n step step).toMutableList().apply { if (last() != n - 1) add(n - 1) } }
    }
    private val lat0 by lazy { track.points.minOfOrNull { it.lat } ?: 0.0 }
    private val lon0 by lazy { track.points.minOfOrNull { it.lon } ?: 0.0 }
    private val kx by lazy { 111_320.0 * cos(KMath.toRadians(lat0)) }
    fun previewX(): List<Double> = pIdx.map { (track.points[it].lon - lon0) * kx }
    fun previewY(): List<Double> = pIdx.map { (track.points[it].lat - lat0) * 110_540.0 }
    fun previewClimb(): List<Double> = pIdx.map { climbA[it] }
    fun previewSpanX(): Double = max(previewX().maxOrNull() ?: 1.0, 50.0)
    fun previewSpanY(): Double = max(previewY().maxOrNull() ?: 1.0, 50.0)

    /** The track as GeoJSON for the map, coloured by climb ("v"), as the flying screen's track. */
    fun trackJson(): String {
        val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
        val step = max(1, n / 3000)
        var first = true
        var i = step
        while (i < n) {
            val a = i - step
            if (!first) sb.append(','); first = false
            sb.append("""{"type":"Feature","properties":{"v":""").append(fmt("%.1f", climbA[i])).append("""},"geometry":{"type":"LineString","coordinates":[""")
            MapOverlays.coord(sb, lat(a), lon(a)); sb.append(','); MapOverlays.coord(sb, lat(i), lon(i))
            sb.append("]}}")
            i += step
        }
        return sb.append("]}").toString()
    }

    // ---- insights and wind along the flight
    val insights: FlightInsights.Result by lazy { FlightInsights.analyse(track) }
    fun insightStatNames(): List<String> = insights.stats.map { it.first }
    fun insightStatValues(): List<String> = insights.stats.map { it.second }
    fun insightGood(): List<FlightInsights.Finding> = insights.good
    fun insightTips(): List<FlightInsights.Finding> = insights.tips
    /** The finding's moment, or -1. */
    fun findingTime(f: FlightInsights.Finding): Long = f.timeMs ?: -1
    private val winds: List<ReplayWind.At> by lazy { ReplayWind.along(track) }
    fun windAt(i: Int): Wind? = ReplayWind.at(winds, timesA[i])?.first

    companion object {
        fun read(text: String): FlightReplay? = runCatching { FlightReplay(IgcReader.parse(text)) }.getOrNull()?.takeIf { it.n >= 2 }
    }
}
