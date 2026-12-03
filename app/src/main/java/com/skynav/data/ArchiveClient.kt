package com.skynav.data

import android.content.Context
import com.skynav.core.Json
import com.skynav.core.obj
import com.skynav.core.str
import java.io.File

/**
 * Flight archive on the SkyNav server (My flights, Air buddies): sends a flight's own IGC file after landing, so the
 * archive has the full flight even without live tracking or with gaps in signal. The server replaces the live-track
 * version of the same flight with it. Which flights were sent, and their id on the server, are kept in preferences.
 * Everything here blocks: call it off the main thread.
 */
object ArchiveClient {
    /** Files bigger than this lose the detailed vario log lines (10 Hz / 100 Hz) before sending; the track stays. */
    private const val BIG = 3_000_000
    private const val KEEP_DAYS = 730

    /** POST to the live server with this phone's id and private key added; the reply, or the server's error message. */
    fun call(s: Settings, path: String, extra: Map<String, Any?> = emptyMap()): Result<Map<String, Any?>> =
        call1(s, path, extra).recoverCatching { e ->
            // skynav.co.in not reachable on this network: once more on the server's other address
            if (e is java.io.IOException && s.liveServer == com.skynav.AppConfig.LIVE_SERVER_OLD) call1(s, path, extra).getOrThrow() else throw e
        }

    private fun call1(s: Settings, path: String, extra: Map<String, Any?>): Result<Map<String, Any?>> = runCatching {
        val base = s.liveServer.trim().trimEnd('/')
        val body = Json.stringify(linkedMapOf<String, Any?>("id" to s.deviceId, "ak" to s.archiveKey, "name" to s.pilotName) + extra)
        val c = java.net.URL(base + path).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 30_000
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("content-type", "application/json")
        try {
            try { c.outputStream.use { it.write(body.toByteArray()) } }
            catch (e: java.io.IOException) { com.skynav.AppConfig.unreachable(base); throw e }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            val m = runCatching { Json.parse(text).obj() }.getOrDefault(emptyMap())
            if (code !in 200..299) error(m["error"].str() ?: "The server said no ($code)")
            m
        } finally { c.disconnect() }
    }

    /** A recording thrown away (not a flight): the server deletes the live track of that time, and won't save it again. */
    fun discard(ctx: Context, fromMs: Long, toMs: Long): Result<Map<String, Any?>> =
        call(Settings(ctx), "/api/arc/discard", mapOf("t0" to fromMs / 1000, "t1" to toMs / 1000))

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("arcSent", Context.MODE_PRIVATE)
    /** The flight's id on the server (for its replay page), if it was sent. */
    fun fidOf(ctx: Context, igcName: String): String? = prefs(ctx).getString(igcName, null)?.takeIf { it != SKIP }
    /** "-": deleted from the server by you, not to be sent again by itself. */
    private const val SKIP = "-"

    /** Sends one flight's IGC file; returns its id on the server. */
    fun upload(ctx: Context, file: File, takeoffMs: Long): Result<String> = runCatching {
        val s = Settings(ctx)
        var text = file.readText()
        if (text.length > BIG) text = text.lineSequence().filterNot { it.startsWith("LSKY10") || it.startsWith("LSKYVV") }.joinToString("\r\n")
        val tz = java.util.TimeZone.getDefault().getOffset(takeoffMs) / 60_000
        val m = call(s, "/api/arc/upload", mapOf("igc" to text, "glider" to s.gliderType, "cls" to s.polarClass, "vis" to s.flightArchive, "tz" to tz,
            "file" to file.name)).getOrThrow()
        val fid = m["fid"].str() ?: error("No flight id in the reply")
        prefs(ctx).edit().putString(file.name, fid).apply()
        fid
    }

    /** Flights not sent yet (archive on, under 2 years old): after landing, and when the app starts (no signal at the
     *  landing). recentDays limits it to the last days, unless 0 (Settings → Flight archive → Upload my tracklogs to server). Returns how many. */
    suspend fun sendPending(ctx: Context, recentDays: Int = 7, onEach: (Int, Int) -> Unit = { _, _ -> }): Int = sendAll(ctx, recentDays, onEach).sent

    /** What a send round did: flights sent, found to send, and the last error (to show the pilot why). */
    class Sent(val sent: Int, val total: Int, val error: String?)
    suspend fun sendAll(ctx: Context, recentDays: Int = 7, onEach: (Int, Int) -> Unit = { _, _ -> }): Sent {
        val s = Settings(ctx)
        if (if (recentDays > 0) !s.archiveUploads else s.flightArchive == "off") return Sent(0, 0, "Flight archive is Off")
        val app = ctx.applicationContext as com.skynav.SkyNavApp
        val now = System.currentTimeMillis()
        val since = now - (if (recentDays > 0) recentDays else KEEP_DAYS) * 86_400_000L
        val todo = app.db.flights().list().filter {
            it.takeoffTimeMs >= since && if (recentDays > 0) !prefs(ctx).contains(it.igcFile) else fidOf(ctx, it.igcFile) == null
        }
        var sent = 0; var err: String? = null
        todo.forEachIndexed { i, f ->
            val file = File(File(ctx.filesDir, "igc"), f.igcFile)
            if (!file.exists()) err = "IGC file missing: ${f.igcFile}"
            else upload(ctx, file, f.takeoffTimeMs).onSuccess { sent++ }.onFailure {
                err = "${f.igcFile}: ${it.message ?: it.javaClass.simpleName}"
                // a flight the server won't keep (too short, too old): not tried again by itself
                if (it.message?.startsWith("Too short") == true || it.message?.startsWith("Older than") == true)
                    prefs(ctx).edit().putString(f.igcFile, SKIP).apply()
            }
            onEach(i + 1, todo.size)
        }
        return Sent(sent, todo.size, err)
    }
    /** How many of your flights the server has (Settings → Flight archive), or null without a connection. */
    fun countOnServer(ctx: Context): Int? = call(Settings(ctx), "/api/arc/me").getOrNull()?.let { (it["flights"] as? List<*>)?.size }

    /** A link that signs the phone's browser in and opens [next] (a flight's replay, or My flights). */
    fun openUrl(ctx: Context, next: String): Result<String> =
        call(Settings(ctx), "/api/link/open", mapOf("next" to next)).mapCatching { it["url"].str() ?: error("No link in the reply") }

    /** Deleted on the phone: also from the server, if it was sent. */
    fun delete(ctx: Context, igcName: String) {
        val fid = fidOf(ctx, igcName) ?: return
        if (call(Settings(ctx), "/api/arc/del", mapOf("fid" to fid)).isSuccess) prefs(ctx).edit().remove(igcName).apply()
    }
    /** All flights deleted from the server (Settings → Flight archive → Delete all): the flights on the phone now aren't
     *  sent again by themselves (Upload my tracklogs to server still sends them, if asked). */
    suspend fun forgetAll(ctx: Context) {
        val app = ctx.applicationContext as com.skynav.SkyNavApp
        val e = prefs(ctx).edit().clear()
        app.db.flights().list().forEach { e.putString(it.igcFile, SKIP) }
        e.apply()
    }
}
