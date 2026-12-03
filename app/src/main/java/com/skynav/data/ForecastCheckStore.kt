package com.skynav.data

import android.content.Context
import com.skynav.core.Forecast
import com.skynav.core.ForecastCheck
import com.skynav.core.IgcReader
import com.skynav.core.Json
import com.skynav.core.dbl
import com.skynav.core.obj
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Forecast check (Tracklogs → Forecast check, and each flight's page): for each flight, the Lift top and cloudbase
 * three independent models forecast at the place and hour you were highest — ECMWF IFS (as Windy shows), NOAA's GFS
 * and DWD's ICON — next to your highest point. (The forecast SkyNav uses, Open-Meteo's own choice, is kept too, but
 * over India it is ECMWF itself.) ICON gives no boundary layer, so its top is its cloudbase. Fetched once per flight when online (recent flights from
 * the forecast service, older ones from Open-Meteo's archive of past forecasts) and kept in a small file.
 */
object ForecastCheckStore {
    /** Forecast for one model: Lift top and cloudbase (m above sea level), null if the model doesn't give them. */
    data class Model(val lift: Double?, val base: Double?) {
        /** The top of lift: the Lift top, else (a model without a boundary layer, ICON) the cloudbase. */
        val top: Double? get() = lift ?: base
    }
    data class Entry(val flown: Double, val timeMs: Long, val def: Model?, val ecmwf: Model?,
                     val gfs: Model? = null, val icon: Model? = null,
                     /** GFS and ICON were asked for (they may still be null: not in the archive for that day). */
                     val more: Boolean = false)

    private fun file(ctx: Context) = File(ctx.filesDir, "forecast_check.json")
    private var cache: MutableMap<Long, Entry>? = null

    @Synchronized private fun load(ctx: Context): MutableMap<Long, Entry> {
        cache?.let { return it }
        val m = HashMap<Long, Entry>()
        runCatching {
            val f = file(ctx)
            if (f.exists()) Json.parse(f.readText()).obj().forEach { (k, v) ->
                val o = v.obj()
                fun model(x: Any?) = x?.obj()?.let { if (it.isEmpty()) null else Model(it["l"].dbl(), it["b"].dbl()) }
                m[k.toLong()] = Entry(o["f"].dbl() ?: 0.0, (o["t"].dbl() ?: 0.0).toLong(), model(o["d"]), model(o["e"]),
                    model(o["g"]), model(o["i"]), o["m"] == true)
            }
        }
        cache = m; return m
    }

    @Synchronized private fun save(ctx: Context) {
        val m = cache ?: return
        fun model(x: Model?): Any = x?.let { linkedMapOf("l" to it.lift, "b" to it.base) } ?: linkedMapOf<String, Any?>()
        runCatching { file(ctx).writeText(Json.stringify(m.mapKeys { it.key.toString() }.mapValues { (_, e) ->
            linkedMapOf("f" to e.flown, "t" to e.timeMs, "d" to model(e.def), "e" to model(e.ecmwf),
                "g" to model(e.gfs), "i" to model(e.icon), "m" to e.more) })) }
    }

    /** Already worked out for this flight (no network). */
    fun cached(ctx: Context, id: Long): Entry? = load(ctx)[id]

    /** For this flight: from the file, else fetched now (null when offline or the forecast isn't there). */
    suspend fun get(ctx: Context, f: com.skynav.data.FlightEntity): Entry? = withContext(Dispatchers.IO) {
        load(ctx)[f.id]?.let { e -> if (e.ecmwf != null && e.more) return@withContext e }
        val track = runCatching { IgcReader.parse(File(File(ctx.filesDir, "igc"), f.igcFile).readText()) }.getOrNull()
        val top = track?.let { ForecastCheck.highest(it) } ?: ForecastCheck.Top(f.takeoffTimeMs, f.takeoffLat, f.takeoffLon)
        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
            .format(java.util.Date(top.timeMs))
        val old = System.currentTimeMillis() - top.timeMs > 80L * 86_400_000L
        val host = if (old) "historical-forecast-api.open-meteo.com" else "api.open-meteo.com"
        val url = "https://$host/v1/forecast?latitude=${"%.4f".format(java.util.Locale.US, top.lat)}&longitude=${"%.4f".format(java.util.Locale.US, top.lon)}" +
            "&hourly=${Forecast.HOURLY}&start_date=$day&end_date=$day&timeformat=unixtime&timezone=GMT"
        fun model(u: String): Model? = runCatching {
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 20_000
            val text = try { if (c.responseCode != 200) null else c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
            // the top you can climb to: the boundary layer's top, or the cloudbase if that's lower (as the Lift top tile)
            text?.let { Forecast.parse(it, System.currentTimeMillis()).at(top.timeMs)?.let { n -> Model(n.usableTop, n.cloudBase) } }
        }.getOrNull()
        // flights checked before GFS and ICON were added are worked out again (then also capped at the cloudbase)
        val prev = load(ctx)[f.id]?.takeIf { it.more }
        val def = prev?.def ?: model(url)
        val ecmwf = prev?.ecmwf ?: model("$url&models=ecmwf_ifs") ?: model("$url&models=ecmwf_ifs025")
        if (def == null && ecmwf == null) return@withContext prev
        val gfs = prev?.gfs ?: model("$url&models=gfs_seamless")
        val icon = prev?.icon ?: model("$url&models=icon_seamless")
        val e = Entry(f.maxAltitude, top.timeMs, def, ecmwf, gfs, icon, more = true)
        synchronized(this@ForecastCheckStore) { load(ctx)[f.id] = e }
        save(ctx); e
    }
}
