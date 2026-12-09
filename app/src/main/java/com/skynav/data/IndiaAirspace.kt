package com.skynav.data

import com.skynav.SkyNavApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * India airspace from the official eAIP (Airports Authority of India), converted every week on skynav.co.in
 * (tools/eaip). Task screen → Download India airspace loads it; after that SkyNav keeps it up to date by itself: on
 * opening, at most once a day, it asks the server which edition it has (a few bytes) and downloads the file only when
 * the edition changed. Airspace the pilot loaded from a file is never replaced (loading one ends the automatic updates).
 */
object IndiaAirspace {
    private const val URL_FILE = "https://skynav.co.in/airspace/india.txt"
    private const val URL_EDITION = "https://skynav.co.in/airspace/india-edition"

    private fun get(url: String, timeoutMs: Int): String {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = timeoutMs
        try { require(c.responseCode == 200) { "server answered ${c.responseCode}" }; return c.inputStream.bufferedReader().readText() }
        finally { c.disconnect() }
    }

    /** Downloads and loads it; the message for the pilot. */
    suspend fun download(app: SkyNavApp): String = runCatching {
        val text = withContext(Dispatchers.IO) { get(URL_FILE, 30000) }
        val r = app.nav.import("india.txt", text)
        val ed = Regex("""effective (\d{4}-\d{2}-\d{2})""").find(text)?.groupValues?.get(1).orEmpty()
        app.settings.airspaceSource = "india"; app.settings.airspaceEdition = ed
        "India airspace loaded: ${r.count} areas" + (if (ed.isNotEmpty()) " (eAIP of $ed)" else "")
    }.getOrElse { "Couldn't download the India airspace: ${it.message ?: "no connection"}" }

    /** On opening SkyNav: a newer edition replaces the India airspace (only if that's what's loaded, not in flight,
     *  once a day). A message when it was updated, else null. */
    suspend fun autoUpdate(app: SkyNavApp, flying: Boolean): String? {
        val s = app.settings
        if (s.airspaceSource != "india" || flying) return null
        val today = java.time.LocalDate.now().toString()
        if (s.airspaceChecked == today) return null
        val ed = runCatching {
            val j = withContext(Dispatchers.IO) { get(URL_EDITION, 10000) }
            Regex(""""effective"\s*:\s*"(\d{4}-\d{2}-\d{2})"""").find(j)?.groupValues?.get(1)
        }.getOrNull() ?: return null                      // offline: try again next time
        s.airspaceChecked = today
        if (ed == s.airspaceEdition) return null
        val msg = download(app)
        return if (msg.startsWith("India airspace loaded")) "India airspace updated to the eAIP of $ed" else null
    }
}
