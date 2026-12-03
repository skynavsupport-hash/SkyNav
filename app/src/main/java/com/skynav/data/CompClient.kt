package com.skynav.data

import android.content.Context
import com.skynav.AppConfig
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Sends flights to a competition on the SkyNav server (/comp). The organiser gives the pilots a
 * 6-character comp code; the server picks the task flown on the track's date and matches the pilot
 * by this phone's comp id, else by name (new names are added to the comp's pilot list).
 */
object CompClient {
    /** Comp codes are 6 letters or digits. */
    fun clean(code: String) = code.uppercase().filter { it.isLetterOrDigit() }.take(6)

    /** Stable id for this phone in comps: a hash, so the live-tracking device id itself isn't shared. */
    fun appId(s: Settings): String =
        MessageDigest.getInstance("SHA-256").digest(("comp:" + s.deviceId).toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }

    /** The comp's name, or an error message. Blocking: call off the main thread. */
    fun check(code: String): Result<String> = runCatching {
        val (status, body) = http("GET", "${AppConfig.LIVE_SERVER}/api/comp/${clean(code)}", null)
        val j = JSONObject(body)
        if (status !in 200..299) error(j.optString("error", "No such competition"))
        listOf(j.optString("name"), j.optString("place")).filter { it.isNotBlank() }.joinToString(" · ")
    }

    /** Uploads one IGC file. Returns a line for the pilot ("Task 2: sent for Asha Rao"). Blocking. */
    fun send(ctx: Context, code: String, igc: File): Result<String> = runCatching {
        val s = Settings(ctx)
        val body = JSONObject()
            .put("igc", igc.readText())
            .put("name", s.pilotName)
            .put("glider", s.gliderType)
            .put("appId", appId(s))
            .put("file", igc.name)
            .put("src", "app")
            .toString()
        val (status, resp) = http("POST", "${AppConfig.LIVE_SERVER}/api/comp/${clean(code)}/track", body)
        val j = runCatching { JSONObject(resp) }.getOrElse { JSONObject() }
        if (status !in 200..299) error(j.optString("error", "Server error $status"))
        markSent(ctx, igc.name, clean(code))
        "${j.optString("taskName", "Task")}: ${if (j.optBoolean("replaced")) "track replaced" else "track sent"} for ${j.optString("pilot")}"
    }

    // which flights went to which comp (kept in preferences, no database change)
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("compSent", Context.MODE_PRIVATE)
    fun sentTo(ctx: Context, igcName: String): String? = prefs(ctx).getString(igcName, null)
    private fun markSent(ctx: Context, igcName: String, code: String) = prefs(ctx).edit().putString(igcName, code).apply()

    private fun http(method: String, url: String, json: String?): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10000; c.readTimeout = 30000; c.requestMethod = method
            if (json != null) {
                c.doOutput = true
                c.setRequestProperty("content-type", "application/json")
                c.outputStream.use { it.write(json.toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            return code to text
        } finally { c.disconnect() }
    }
}
