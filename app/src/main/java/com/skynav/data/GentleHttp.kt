package com.skynav.data

import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import org.maplibre.android.module.http.HttpRequestUtil
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * The map library's own downloads (MapLibre fetches every tile through OkHttp), made gentle on MapTiler.
 *
 * MapTiler answers "429 Too Many Requests" when too many satellite images are asked for at once (an offline satellite
 * download, fast zooming on the satellite map) — not only when a key's monthly allowance is used up. MapLibre would
 * fire up to 20 requests at a time at it and show the 429 as an error. Here:
 *  - at most [MAPTILER_AT_ONCE] requests to MapTiler at a time (other servers: unchanged, 20 as MapLibre does);
 *  - a 429 makes every MapTiler request wait (Retry-After, else 2, 4, 8 … s, at most 30 s) and try again, up to
 *    [TRIES] times, so a passing block never reaches the map or the download as an error.
 * Only if MapTiler keeps refusing does MapLibre get the 429 (then OfflineMaps says what it means, in plain words).
 */
object GentleHttp {
    private const val MAPTILER_AT_ONCE = 6
    private const val TRIES = 4
    private val slots = Semaphore(MAPTILER_AT_ONCE, true)
    @Volatile private var coolUntil = 0L
    @Volatile private var backoffMs = 2_000L

    private fun isMapTiler(host: String) = host == "api.maptiler.com" || host.endsWith(".maptiler.com")

    // kk7 (thermal.kk7.ch) asks clients to name themselves: requests without a user agent that says who it is, and
    // without the site's domain in ?src=, are blocked automatically (Michael von Känel, Dec 2026)
    private val KK7_UA = "SkyNav/" + com.skynav.BuildConfig.VERSION_NAME + " (Android; +https://skynav.co.in)"

    private val gentle = Interceptor { chain ->
        var req = chain.request()
        if (req.url.host == "thermal.kk7.ch") req = req.newBuilder().header("User-Agent", KK7_UA).build()
        if (!isMapTiler(req.url.host)) return@Interceptor chain.proceed(req)
        slots.acquire()
        try {
            var tries = 0
            while (true) {
                val wait = coolUntil - System.currentTimeMillis()
                if (wait > 0) Thread.sleep(wait)
                val res: Response = chain.proceed(req)
                if (res.code != 429) { backoffMs = 2_000L; return@Interceptor res }
                tries++
                if (tries >= TRIES) return@Interceptor res
                // everyone waits: the server asked us to slow down
                val after = res.header("Retry-After")?.trim()?.toLongOrNull()?.times(1000)
                val pause = (after ?: backoffMs).coerceIn(1_000L, 30_000L)
                backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
                coolUntil = maxOf(coolUntil, System.currentTimeMillis() + pause)
                res.close()
            }
            @Suppress("UNREACHABLE_CODE") throw IllegalStateException()
        } finally { slots.release() }
    }

    /** Call once, before the first map (SkyNavApp.onCreate). */
    fun install() {
        val d = Dispatcher().apply { maxRequestsPerHost = 20 }
        HttpRequestUtil.setOkHttpClient(OkHttpClient.Builder().dispatcher(d).addInterceptor(gentle)
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build())
    }
}
