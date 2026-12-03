package com.skynav.data

import android.content.Context
import com.skynav.SkyNavApp
import com.skynav.core.Forecast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Today's and tomorrow's soaring forecast for where you are (Open-Meteo, free, no key).
 * Asked for a point on a fixed ~5 km grid (so every phone at a site gets the same numbers), again once you're 5 km
 * from that point or it's an hour old (the models are re-run during the day), and kept in a file, so a forecast
 * loaded at home or on launch still works in the air without signal.
 */
object ForecastStore {
    private val _current = MutableStateFlow<Forecast?>(null)
    val current: StateFlow<Forecast?> = _current.asStateFlow()

    @Volatile private var lastTryMs = 0L
    @Volatile private var loaded = false

    private fun file(ctx: Context) = File(ctx.filesDir, "forecast.json")
    /** The grid point the saved forecast was asked for ("lat,lon"). */
    private fun keyFile(ctx: Context) = File(ctx.filesDir, "forecast.key")
    @Volatile private var point: Pair<Double, Double>? = null

    /** The fixed grid (0.05°, ~5 km) the forecast is asked on: phones near each other ask the same point. */
    private const val GRID = 0.05
    private fun snap(v: Double) = Math.round(v / GRID) * GRID
    private const val REFRESH_MS = 3600_000L
    private const val MOVE_M = 5_000.0

    /** Called with each GPS fix; does nothing most of the time. */
    fun maybeFetch(ctx: Context, lat: Double, lon: Double) {
        val app = ctx.applicationContext as SkyNavApp
        if (!loaded) {
            loaded = true
            // the saved one first (shown at once), then straight on to a fresh one if it's old or for another place
            app.appScope.launch {
                runCatching {
                    val f = file(ctx)
                    if (f.exists()) _current.value = Forecast.parse(f.readText(), f.lastModified())
                    keyFile(ctx).takeIf { it.exists() }?.readText()?.split(',')?.let { k ->
                        point = k[0].toDouble() to k[1].toDouble() }
                }
                maybeFetch(ctx, lat, lon)
            }
            return
        }
        val now = System.currentTimeMillis()
        val f = _current.value
        // fresh: asked for a grid point within 5 km of here, less than an hour ago
        val pt = point
        val fresh = f != null && pt != null && com.skynav.core.Geo.distance(pt.first, pt.second, lat, lon) < MOVE_M &&
            now - f.fetchedMs < REFRESH_MS
        // only a failed download waits (a minute) before the next try; one at a time
        if (fresh || busy || now - lastTryMs < 60_000L) return
        busy = true
        app.appScope.launch {
            try {
                val sLat = snap(lat); val sLon = snap(lon)
                val got = download(sLat, sLon)
                if (got == null) lastTryMs = System.currentTimeMillis()
                else {
                    runCatching { file(ctx).writeText(got.first); keyFile(ctx).writeText("$sLat,$sLon") }
                    point = sLat to sLon
                    _current.value = got.second; lastTryMs = 0L
                }
            } finally { busy = false }
        }
    }
    @Volatile private var busy = false

    /** The grid point the current forecast was asked for, if known. */
    val askedFor: Pair<Double, Double>? get() = point

    /** Download it again now (tap on a forecast tile → Refresh), whatever its age. [done] gets true when it worked. */
    fun refreshNow(ctx: Context, lat: Double, lon: Double, done: (Boolean) -> Unit) {
        if (busy) { done(false); return }
        busy = true
        (ctx.applicationContext as SkyNavApp).appScope.launch {
            var ok = false
            try {
                val sLat = snap(lat); val sLon = snap(lon)
                val got = download(sLat, sLon)
                if (got != null) {
                    runCatching { file(ctx).writeText(got.first); keyFile(ctx).writeText("$sLat,$sLon") }
                    point = sLat to sLon
                    _current.value = got.second; lastTryMs = 0L; ok = true
                }
            } finally { busy = false }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { done(ok) }
        }
    }

    private fun download(lat: Double, lon: Double): Pair<String, Forecast>? = runCatching {
        val c = URL(Forecast.url(lat, lon)).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        try {
            if (c.responseCode != 200) null
            else c.inputStream.bufferedReader().readText().let { it to Forecast.parse(it, System.currentTimeMillis()) }
        } finally { c.disconnect() }
    }.getOrNull()

    // ---- Forecasts for places you look at on the map (planning another site), in memory only.
    private val viewCache = LinkedHashMap<String, Forecast>()
    private val viewTries = HashMap<String, Long>()
    private val _viewVersion = MutableStateFlow(0)
    /** Changes whenever a map-view forecast arrives (to redraw what depends on it). */
    val viewVersion: StateFlow<Int> = _viewVersion.asStateFlow()

    private fun viewKey(lat: Double, lon: Double) = String.format(java.util.Locale.US, "%.2f,%.2f", snap(lat), snap(lon))

    /** Any forecast we already have within ~15 km (yours or one fetched for the map), nearest first. */
    private fun viewForecast(lat: Double, lon: Double): Forecast? =
        (listOfNotNull(_current.value) + synchronized(viewCache) { viewCache.values.toList() })
            .filter { it.covers(lat, lon) }
            .minByOrNull { com.skynav.core.Geo.distance(it.lat, it.lon, lat, lon) }

    /** Fetch the forecast for a place shown on the map (on the same ~5 km grid, refreshed after an hour). */
    fun requestView(ctx: Context, lat: Double, lon: Double) {
        val now = System.currentTimeMillis()
        val key = viewKey(lat, lon)
        val have = viewForecast(lat, lon)
        // one within ~8 km is close enough (model grids are 2–10 km); refreshed after 3 h
        if (have != null && now - have.fetchedMs < REFRESH_MS &&
            com.skynav.core.Geo.distance(have.lat, have.lon, lat, lon) < MOVE_M) return
        synchronized(viewCache) {
            if (now - (viewTries[key] ?: 0L) < 60_000L) return   // the same place tried again after a minute
            viewTries[key] = now
        }
        (ctx.applicationContext as SkyNavApp).appScope.launch {
            val fc = download(snap(lat), snap(lon))?.second ?: return@launch
            synchronized(viewCache) {
                viewCache.remove(key); viewCache[key] = fc
                while (viewCache.size > 12) viewCache.remove(viewCache.keys.first())
            }
            _viewVersion.value++
        }
    }

    /** Altitude (m MSL) for a lee-wind height setting: AUTO → [auto], GROUND → 10 m above [ground], else the number. */
    private fun heightFor(setting: String, ground: Double, auto: Double): Double = when (setting) {
        "AUTO" -> auto
        "GROUND" -> ground + 10.0
        else -> setting.toDoubleOrNull() ?: auto
    }

    /**
     * Wind for the lee shading around you. AUTO = the same as the arrow (your altitude); a fixed height =
     * the forecast there, unless a recent circling wind was measured within 500 m of that height.
     */
    fun leeWind(d: com.skynav.core.FlightData, setting: String): com.skynav.core.Wind? {
        if (setting == "AUTO" || !d.hasFix) return windToShow(d)?.first
        val f = _current.value?.takeIf { it.covers(d.lat, d.lon) }
        val ground = f?.elevation ?: (d.altitude - (d.agl ?: 0.0))
        val alt = heightFor(setting, ground, d.altitude)
        val n = f?.at(System.currentTimeMillis(), alt)
        return com.skynav.core.WindChoice.pick(d.wind, com.skynav.core.WindChoice.forecastWind(n?.windKmh, n?.windFrom, alt),
            if (d.timeMs > 0) d.timeMs else System.currentTimeMillis(), alt)?.first
    }

    /**
     * Forecast wind for a place you're looking at on the map. AUTO = ~300 m above its ground (about
     * ridge-top level, the flow that makes lee there). Null until [requestView] has fetched it.
     */
    fun viewWind(lat: Double, lon: Double, setting: String = "AUTO", nowMs: Long = System.currentTimeMillis()): com.skynav.core.Wind? {
        val f = viewForecast(lat, lon) ?: return null
        val alt = heightFor(setting, f.elevation, f.elevation + 300.0)
        val n = f.at(nowMs, alt) ?: return null
        return com.skynav.core.WindChoice.forecastWind(n.windKmh, n.windFrom, alt)
    }

    /** Forecast here and now; the wind is for [altitude] (m above sea level), null = ~1500 m. */
    fun now(lat: Double, lon: Double, altitude: Double? = null, nowMs: Long = System.currentTimeMillis()): Forecast.Now? {
        val f = _current.value ?: return null
        if (!f.covers(lat, lon)) return null
        return f.at(nowMs, altitude)
    }

    /** Measured wind if it's recent and from about this height, else the forecast at this altitude. */
    fun windToShow(d: com.skynav.core.FlightData): Pair<com.skynav.core.Wind, Boolean>? {
        val fc = if (d.hasFix) now(d.lat, d.lon, d.altitude) else null
        return com.skynav.core.WindChoice.pick(d.wind,
            com.skynav.core.WindChoice.forecastWind(fc?.windKmh, fc?.windFrom, d.altitude),
            if (d.timeMs > 0) d.timeMs else System.currentTimeMillis(), d.altitude)
    }
}
