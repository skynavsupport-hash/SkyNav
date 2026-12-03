package com.skynav.data

import android.content.Context
import com.skynav.SkyNavApp
import com.skynav.core.Convergence
import com.skynav.core.Json
import com.skynav.core.arr
import com.skynav.core.dbl
import com.skynav.core.obj
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.cos
import kotlin.math.sin

/**
 * The forecast 10 m wind on an 11 × 11 grid (5 km apart, wider when zoomed out: it reaches past the screen) around you in flight, or around the
 * middle of the screen on the ground (Open-Meteo, ECMWF IFS 9 km, the model Windy shows; Open-Meteo's own choice if
 * that's refused; one request for all 121 points), for the forecast convergence on the map, at the current hour.
 * Fetched while that layer is on: when the middle has moved 4 km from the grid's, or it's over 3 hours old; at most
 * one download a minute (Open-Meteo's free limits). Memory only.
 */
object ConvergenceStore {
    class Grid(val lats: DoubleArray, val lons: DoubleArray, val times: LongArray,
               /** [hour][row][col], m/s it blows towards */ val east: Array<Array<DoubleArray>>, val north: Array<Array<DoubleArray>>,
               val fetchedMs: Long,
               /** metres between grid points: 5 km close in, wider when the map is zoomed out (the same 121 points) */
               val stepM: Double = STEP_M) {
        val cLat get() = lats[lats.size / 2]; val cLon get() = lons[lons.size / 2]
        /** The wind at each grid point at [nowMs]: lat, lon, east, north (m/s). */
        fun windsAt(nowMs: Long): List<DoubleArray> {
            if (times.isEmpty()) return emptyList()
            var i = 0; while (i + 1 < times.size && times[i + 1] <= nowMs) i++
            val j = minOf(i + 1, times.size - 1)
            val u = if (times[j] > times[i]) ((nowMs - times[i]).toDouble() / (times[j] - times[i])).coerceIn(0.0, 1.0) else 0.0
            val out = ArrayList<DoubleArray>()
            for (r in lats.indices) for (c in lons.indices) {
                val e = east[i][r][c] * (1 - u) + east[j][r][c] * u; val n = north[i][r][c] * (1 - u) + north[j][r][c] * u
                if (!e.isNaN() && !n.isNaN()) out += doubleArrayOf(lats[r], lons[c], e, n)
            }
            return out
        }
        /** The wind at one hour, [row][col] east and north (m/s). */
        private fun at(nowMs: Long): Pair<Array<DoubleArray>, Array<DoubleArray>>? {
            if (times.isEmpty()) return null
            var i = 0; while (i + 1 < times.size && times[i + 1] <= nowMs) i++
            val j = minOf(i + 1, times.size - 1)
            val u = if (times[j] > times[i]) ((nowMs - times[i]).toDouble() / (times[j] - times[i])).coerceIn(0.0, 1.0) else 0.0
            val mix = { a: Array<Array<DoubleArray>> -> Array(lats.size) { r -> DoubleArray(lons.size) { c -> a[i][r][c] * (1 - u) + a[j][r][c] * u } } }
            return mix(east) to mix(north)
        }

        /** The calm wash at [nowMs] (Convergence.calmWash): calm relative to the wind around. */
        fun calmAt(nowMs: Long, relative: Boolean = true): List<DoubleArray> {
            // pieces about 1.25 km across close in; a wider grid gets more per cell (at most 6 × 6) so it stays smooth
            val k = (4 * stepM / STEP_M).toInt().coerceIn(4, 5)
            val (e, n) = at(nowMs) ?: return emptyList()
            // The wash reaches PAD steps further out on every side than the grid (the edge's wind carried on), and
            // fades out only over that outer band: it fills the screen whatever the grid's middle is, with no hard edge
            val P = PAD; val R = lats.size; val C = lons.size
            val dLat = lats[1] - lats[0]; val dLon = lons[1] - lons[0]
            val la = DoubleArray(R + 2 * P) { lats[0] + (it - P) * dLat }
            val lo = DoubleArray(C + 2 * P) { lons[0] + (it - P) * dLon }
            fun pad(m: Array<DoubleArray>) = Array(R + 2 * P) { r -> DoubleArray(C + 2 * P) { c -> m[(r - P).coerceIn(0, R - 1)][(c - P).coerceIn(0, C - 1)] } }
            return Convergence.calmWash(la, lo, pad(e), pad(n), k = k, relative = relative, feather = P.toDouble() / (R - 1 + 2 * P))
        }

        /** Forecast meeting lines at [nowMs], joined up. */
        fun linesAt(nowMs: Long): List<Convergence.Seg> {
            if (times.isEmpty()) return emptyList()
            var i = 0; while (i + 1 < times.size && times[i + 1] <= nowMs) i++
            val j = minOf(i + 1, times.size - 1)
            val u = if (times[j] > times[i]) ((nowMs - times[i]).toDouble() / (times[j] - times[i])).coerceIn(0.0, 1.0) else 0.0
            val mix = { a: Array<Array<DoubleArray>> -> Array(lats.size) { r -> DoubleArray(lons.size) { c -> a[i][r][c] * (1 - u) + a[j][r][c] * u } } }
            return Convergence.gridFronts(lats, lons, mix(east), mix(north))
        }
        /** Converging cells at [nowMs], the wind blended between the two hours around it. */
        fun cellsAt(nowMs: Long): List<Convergence.Cell> {
            if (times.isEmpty()) return emptyList()
            var i = 0; while (i + 1 < times.size && times[i + 1] <= nowMs) i++
            val j = minOf(i + 1, times.size - 1)
            val u = if (times[j] > times[i]) ((nowMs - times[i]).toDouble() / (times[j] - times[i])).coerceIn(0.0, 1.0) else 0.0
            val mix = { a: Array<Array<DoubleArray>> -> Array(lats.size) { r -> DoubleArray(lons.size) { c -> a[i][r][c] * (1 - u) + a[j][r][c] * u } } }
            return Convergence.grid(lats, lons, mix(east), mix(north))
        }
    }

    private const val N = 11
    const val STEP_M = 5000.0
    /** Grid steps the calm wash reaches past the grid on each side (fading out over them). */
    private const val PAD = 3
    /** Grid spacings to choose from (m): the smallest whose grid reaches past the screen's edges. */
    private val STEPS = doubleArrayOf(5000.0, 7500.0, 10_000.0, 15_000.0, 20_000.0)
    /** A grid is used while the middle is within this many grid steps of its own (it reaches 5 steps each way). */
    private const val REUSE_STEPS = 1.0

    /** The grid spacing for a screen that reaches [halfViewM] from its middle to its corners: the grid (5 steps
     *  each way) reaches them, and the wash, carried 3 steps further and fading there, covers the screen. */
    fun stepFor(halfViewM: Double): Double = STEPS.firstOrNull { 5 * it >= halfViewM } ?: STEPS.last()

    private val _grid = MutableStateFlow<Grid?>(null)
    val grid: StateFlow<Grid?> = _grid.asStateFlow()
    /** The last few grids (panning back costs no download), newest first. */
    private val recent = ArrayList<Grid>()
    @Volatile private var failMs = 0L
    @Volatile private var busy = false

    /** Where the map wants the wind now (the newest call): a download that finishes for somewhere else is followed
     *  straight away by one for here. */
    @Volatile private var want: DoubleArray? = null
    @Volatile private var appCtx: Context? = null

    /**
     * The grid around (lat, lon): one already here if it's under 3 h old, about as wide as wanted and its middle within
     * [REUSE_STEPS] steps, else a download centred on a lattice of half a step (so nearby places share it). Only a
     * failed download waits a minute before the next try (Open-Meteo's free limit). While the new one loads, a grid
     * that still covers the spot is shown (never one left behind somewhere else), and a download that finishes after
     * the map has moved on is followed by one for where it is now.
     */
    fun maybeFetch(ctx: Context, lat: Double, lon: Double, stepM: Double = STEP_M) {
        val now = System.currentTimeMillis()
        want = doubleArrayOf(lat, lon, stepM); appCtx = ctx.applicationContext
        fun fresh(g: Grid) = now - g.fetchedMs < 3 * 3600_000L
        fun dist(g: Grid) = com.skynav.core.Geo.distance(g.cLat, g.cLon, lat, lon)
        // a grid as wide as wanted (or wider, up to twice: it still fills the screen) whose middle is close enough
        val near = synchronized(recent) { recent.firstOrNull { fresh(it) && it.stepM >= stepM && it.stepM <= stepM * 2 &&
            dist(it) < REUSE_STEPS * minOf(it.stepM, stepM) } }
        if (near != null) { if (_grid.value !== near) _grid.value = near; return }
        // meanwhile: the closest recent grid that still covers this spot (its middle within 3 of its steps), or none
        // rather than one far away (panned to Kamshet and back: not Kamshet's wind left on screen)
        val cover = synchronized(recent) { recent.filter { fresh(it) && dist(it) < 3 * it.stepM }.minByOrNull { dist(it) / it.stepM } }
        if (_grid.value !== cover) _grid.value = cover
        if (busy || now - failMs < 60_000L) return
        busy = true
        // centred on a lattice of half a step (nearby places share a grid, and it's never more than that off centre)
        val sLat = stepM / 2 / 111_195.0; val sLon = stepM / 2 / (111_195.0 * cos(Math.toRadians(lat)))
        val cLat = Math.round(lat / sLat) * sLat; val cLon = Math.round(lon / sLon) * sLon
        (ctx.applicationContext as SkyNavApp).appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            var ok = false
            try {
                val g = download(cLat, cLon, stepM)
                if (g == null) failMs = System.currentTimeMillis()
                else { ok = true; synchronized(recent) { recent.add(0, g); while (recent.size > 6) recent.removeAt(recent.size - 1) } }
            } finally { busy = false }
            // show it, or, if the map has moved on meanwhile, whatever suits where it is now (downloading that next)
            if (ok) want?.let { w -> appCtx?.let { c -> maybeFetch(c, w[0], w[1], w[2]) } }
        }
    }

    private fun download(lat: Double, lon: Double, stepM: Double): Grid? = runCatching {
        val mLon = 111_195.0 * cos(Math.toRadians(lat))
        val lats = DoubleArray(N) { lat + (it - N / 2) * stepM / 111_195.0 }
        val lons = DoubleArray(N) { lon + (it - N / 2) * stepM / mLon }
        val f = { x: Double -> String.format(java.util.Locale.US, "%.4f", x) }
        val qLat = ArrayList<String>(); val qLon = ArrayList<String>()
        for (r in 0 until N) for (c in 0 until N) { qLat += f(lats[r]); qLon += f(lons[c]) }
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${qLat.joinToString(",")}&longitude=${qLon.joinToString(",")}" +
            // the hour before now and the next 12: a quarter of the data of two days, so it arrives and is read faster
            "&hourly=wind_speed_10m,wind_direction_10m&wind_speed_unit=ms&past_hours=1&forecast_hours=12&timeformat=unixtime&timezone=GMT"
        fun get(u: String): String? {
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 25_000
            return try { if (c.responseCode == 429) throw IllegalStateException("busy") else if (c.responseCode != 200) null else c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
        }
        // ECMWF IFS at 9 km (as on Windy; it has the 10 m wind); if that fails, Open-Meteo's own best choice, but not
        // when the service said it's busy (a second try would only count against the limit again)
        val first: String? = try { get("$url&models=ecmwf_ifs") } catch (e: IllegalStateException) { return null } catch (e: Exception) { null }
        val text = first ?: runCatching { get(url) }.getOrNull() ?: return null
        val locs = Json.parse(text).arr()
        if (locs.size != N * N) return null
        val times = locs[0].obj()["hourly"].obj()["time"].arr().map { ((it.dbl() ?: 0.0) * 1000).toLong() }.toLongArray()
        val east = Array(times.size) { Array(N) { DoubleArray(N) { Double.NaN } } }
        val north = Array(times.size) { Array(N) { DoubleArray(N) { Double.NaN } } }
        locs.forEachIndexed { k, o ->
            val h = o.obj()["hourly"].obj()
            val sp = h["wind_speed_10m"].arr(); val dr = h["wind_direction_10m"].arr()
            for (t in times.indices) {
                val s = sp.getOrNull(t)?.dbl() ?: continue; val d = dr.getOrNull(t)?.dbl() ?: continue
                val a = Math.toRadians(d)
                east[t][k / N][k % N] = -s * sin(a); north[t][k / N][k % N] = -s * cos(a)
            }
        }
        Grid(lats, lons, times, east, north, System.currentTimeMillis(), stepM)
    }.getOrNull()
}
