package com.skynav.data

import android.content.Context
import com.skynav.SkyNavApp
import com.skynav.core.GeoBox
import com.skynav.core.Json
import com.skynav.core.PmTiles
import com.skynav.core.arr
import com.skynav.core.dbl
import com.skynav.core.obj
import com.skynav.core.str
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** A region pack offered on the packs server (from packs.json). */
data class PackInfo(
    val id: String, val name: String, val box: GeoBox, val built: String, val group: String,
    val mapUrl: String, val mapBytes: Long, val demUrl: String?, val demBytes: Long,
    val contoursUrl: String? = null, val contoursBytes: Long = 0,
) {
    val totalBytes get() = mapBytes + demBytes + contoursBytes
}

/** A region pack on this phone. */
data class InstalledPack(
    val id: String, val name: String, val box: GeoBox, val built: String, val group: String,
    val mapFile: File, val demFile: File?, val contoursFile: File? = null,
) {
    val bytes get() = mapFile.length() + (demFile?.length() ?: 0L) + (contoursFile?.length() ?: 0L)
}

data class PackProgress(val doneBytes: Long, val totalBytes: Long, val error: String? = null) {
    val percent get() = if (totalBytes > 0) (100 * doneBytes / totalBytes).toInt() else 0
}

/**
 * Region packs: one PMTiles map file + one PMTiles terrain file per flying area, downloaded in one
 * go (resumable) from the packs server – your SkyNav live server (R2) or any URL, e.g. GitHub.
 * MapLibre reads the map file directly; terrain lookups for AGL read the terrain file.
 */
object PackStore {
    private val _remote = MutableStateFlow<List<PackInfo>>(emptyList())
    val remote: StateFlow<List<PackInfo>> = _remote.asStateFlow()
    private val _remoteError = MutableStateFlow<String?>(null)
    val remoteError: StateFlow<String?> = _remoteError.asStateFlow()

    private val _installed = MutableStateFlow<List<InstalledPack>>(emptyList())
    val installed: StateFlow<List<InstalledPack>> = _installed.asStateFlow()

    private val _progress = MutableStateFlow<Map<String, PackProgress>>(emptyMap())
    val progress: StateFlow<Map<String, PackProgress>> = _progress.asStateFlow()

    /** Name of the region pack the map is drawing from right now (null = online map). */
    private val _activeOnMap = MutableStateFlow<String?>(null)
    val activeOnMap: StateFlow<String?> = _activeOnMap.asStateFlow()
    fun setActiveOnMap(name: String?) { _activeOnMap.value = name }

    private val jobs = HashMap<String, Job>()
    private val dem = HashMap<String, PmTiles>()

    private fun dir(ctx: Context) = File(ctx.filesDir, "packs").apply { mkdirs() }

    /** Where packs.json lives: the address built into the app (AppConfig), else <live server>/packs/. */
    fun indexUrl(s: Settings): String? {
        if (s.packsUrl.isNotEmpty()) s.packsUrl = "" // address typed into an earlier version's setting: no longer used
        if (com.skynav.AppConfig.packsConfigured) return com.skynav.AppConfig.PACKS_URL
        val live = s.liveServer.trim().trimEnd('/')
        return if (live.isNotEmpty()) "$live/packs/packs.json" else null
    }

    // ---------------------------------------------------------------- installed packs

    fun loadInstalled(ctx: Context) {
        val d = dir(ctx)
        _installed.value = d.listFiles { f -> f.name.endsWith(".pack.json") }.orEmpty().mapNotNull { meta ->
            runCatching {
                val m = Json.parse(meta.readText()).obj()
                val id = m["id"].str() ?: return@mapNotNull null
                // file names per build (written by install); packs from older versions use the plain names
                val f = m["files"].obj()
                fun file(key: String, legacy: String) = File(d, f[key].str() ?: legacy).takeIf { it.exists() }
                val map = file("map", "$id.pmtiles") ?: return@mapNotNull null
                val b = m["bbox"].arr().map { it.dbl() ?: 0.0 }
                InstalledPack(id, m["name"].str() ?: id, GeoBox(b[1], b[0], b[3], b[2]), m["built"].str().orEmpty(),
                    m["group"].str().orEmpty(), map, file("dem", "$id-dem.pmtiles"), file("contours", "$id-contours.pmtiles"))
            }.getOrNull()
        }.sortedBy { it.name }
    }

    /** The installed pack covering this point (smallest first, so a detailed local pack wins). */
    fun packAt(lat: Double, lon: Double): InstalledPack? =
        _installed.value.filter { it.box.contains(lat, lon) }.minByOrNull { it.box.areaKm2 }

    /** Terrain tile (PNG bytes) from an installed pack, or null. Blocking – call off the main thread. */
    fun demTile(z: Int, x: Int, y: Int, lat: Double, lon: Double): ByteArray? {
        val p = _installed.value.filter { it.demFile != null && it.box.contains(lat, lon) }.minByOrNull { it.box.areaKm2 } ?: return null
        val reader = synchronized(dem) {
            dem.getOrPut(p.id) { PmTiles(p.demFile!!) }
        }
        return runCatching { reader.tile(z, x, y) }.getOrNull()
    }

    /** All of a pack's data files, any build: id.pmtiles, id-dem.<tag>.pmtiles, … and their .part/.src. */
    private fun ownFiles(d: File, id: String): List<File> {
        val re = Regex("^" + Regex.escape(id) + "(-dem|-contours)?(\\.\\d+)?\\.pmtiles(\\.part(\\.src)?)?$")
        return d.listFiles { f -> re.matches(f.name) }.orEmpty().toList()
    }

    fun delete(ctx: Context, id: String) {
        jobs.remove(id)?.cancel()
        synchronized(dem) { dem.remove(id)?.close() }
        val d = dir(ctx)
        ownFiles(d, id).forEach { it.delete() }
        File(d, "$id.pack.json").delete()
        _progress.value = _progress.value - id
        loadInstalled(ctx)
    }

    // ---------------------------------------------------------------- remote index

    fun loadIndex(ctx: Context) {
        val app = ctx.applicationContext as SkyNavApp
        val url = indexUrl(app.settings) ?: run {
            _remote.value = emptyList(); _remoteError.value = "Region packs aren't set up in this version of the app"; return
        }
        app.appScope.launch {
            runCatching {
                val text = get(url)
                val root = Json.parse(text).obj()
                root["packs"].arr().mapNotNull { o ->
                    val m = o.obj()
                    val id = m["id"].str() ?: return@mapNotNull null
                    val b = m["bbox"].arr().map { it.dbl() ?: 0.0 }
                    val map = m["map"].obj(); val dm = m["dem"].obj(); val ct = m["contours"].obj()
                    PackInfo(
                        id, m["name"].str() ?: id, GeoBox(b[1], b[0], b[3], b[2]), m["built"].str().orEmpty(),
                        m["group"].str().orEmpty(),
                        resolve(url, map["file"].str() ?: "$id.pmtiles"), (map["bytes"].dbl() ?: 0.0).toLong(),
                        dm["file"].str()?.let { resolve(url, it) }, (dm["bytes"].dbl() ?: 0.0).toLong(),
                        ct["file"].str()?.let { resolve(url, it) }, (ct["bytes"].dbl() ?: 0.0).toLong(),
                    )
                }
            }.onSuccess { _remote.value = it; _remoteError.value = null }
                .onFailure { e ->
                    android.util.Log.w("SkyNav", "Pack list from $url failed", e)
                    val why = "${e.javaClass.simpleName}: ${e.message ?: ""}".take(160)
                    _remoteError.value = when {
                        e is java.io.FileNotFoundException || e.message?.contains("404") == true ->
                            "No packs found at $url"
                        e is java.net.UnknownHostException -> "Can't reach ${java.net.URL(url).host} – no internet, or blocked by Private DNS / an ad blocker? ($why)"
                        else -> "Couldn't load the pack list ($why)"
                    }
                }
        }
    }

    private fun resolve(base: String, file: String) = if (file.startsWith("http")) file else URL(URL(base), file).toString()

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 20_000
        try {
            if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode} from ${c.url.host}")
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    // ---------------------------------------------------------------- download

    fun install(ctx: Context, p: PackInfo) {
        val app = ctx.applicationContext as SkyNavApp
        if (jobs[p.id]?.isActive == true) return
        _progress.value = _progress.value + (p.id to PackProgress(0, p.totalBytes))
        jobs[p.id] = app.appScope.launch {
            val d = dir(ctx)
            try {
                synchronized(dem) { dem.remove(p.id)?.close() }
                // Each build gets its own file names (id.<tag>.pmtiles): the map engine remembers a file's
                // layout by its name, so an update under the old name would show nothing until a restart.
                val tag = Regex("[?&]v=(\\d+)").find(p.mapUrl)?.groupValues?.get(1) ?: p.built.filter(Char::isDigit).ifEmpty { "0" }
                val mapF = File(d, "${p.id}.$tag.pmtiles")
                val demF = File(d, "${p.id}-dem.$tag.pmtiles")
                val conF = File(d, "${p.id}-contours.$tag.pmtiles")
                fetch(p.mapUrl, mapF) { n -> setProgress(p, n) }
                val before = p.mapBytes
                if (p.demUrl != null) fetch(p.demUrl, demF) { n -> setProgress(p, before + n) }
                if (p.contoursUrl != null) fetch(p.contoursUrl, conF) { n -> setProgress(p, before + p.demBytes + n) }
                val b = p.box
                File(d, "${p.id}.pack.json").writeText(Json.stringify(linkedMapOf(
                    "id" to p.id, "name" to p.name, "built" to p.built, "group" to p.group,
                    "bbox" to listOf(b.west, b.south, b.east, b.north),
                    "files" to linkedMapOf("map" to mapF.name, "dem" to demF.takeIf { p.demUrl != null }?.name,
                        "contours" to conF.takeIf { p.contoursUrl != null }?.name),
                )))
                // the previous build's files are no longer used
                val keep = setOf(mapF.name, demF.name, conF.name)
                ownFiles(d, p.id).filter { it.name !in keep && !it.name.endsWith(".part") && !it.name.endsWith(".src") }.forEach { it.delete() }
                _progress.value = _progress.value - p.id
                loadInstalled(ctx)
                // labels need the map fonts offline too (one small, hidden download)
                android.os.Handler(android.os.Looper.getMainLooper()).post { com.skynav.ui.fly.OfflineMaps.ensureFonts(ctx) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = when {
                    e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.SocketTimeoutException ->
                        "No internet – tap Download again to continue"
                    e.message?.contains("ENOSPC") == true || e.message?.contains("space", true) == true -> "Phone storage is full"
                    else -> "Download stopped (${e.message ?: "error"}) – tap Download again to continue"
                }
                _progress.value = _progress.value + (p.id to (_progress.value[p.id] ?: PackProgress(0, p.totalBytes)).copy(error = msg))
            }
        }
    }

    private fun setProgress(p: PackInfo, done: Long) {
        _progress.value = _progress.value + (p.id to PackProgress(done, p.totalBytes))
    }

    /** Resumable download: continues a .part file with an HTTP Range request. */
    private suspend fun fetch(url: String, dest: File, onBytes: (Long) -> Unit) {
        val part = File(dest.path + ".part")
        // (an update downloads fresh into .part; the old file keeps working until the new one is complete)
        // A .part left from a different build (its address has another ?v=) must not be continued:
        // the bytes would come from two different files.
        val src = File(dest.path + ".part.src")
        if (part.exists() && (!src.exists() || src.readText() != url)) part.delete()
        src.writeText(url)
        var have = part.takeIf { it.exists() }?.length() ?: 0L
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
        try {
            val code = c.responseCode
            if (code == 416) { part.renameTo(dest); src.delete(); onBytes(have); return } // already complete
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            if (code == 200) have = 0L // server ignored the range: start over
            FileOutputStream(part, have > 0).use { out ->
                c.inputStream.use { input ->
                    val buf = ByteArray(256 * 1024)
                    var n = have; var last = 0L
                    while (kotlin.coroutines.coroutineContext.isActive) {
                        val r = input.read(buf)
                        if (r < 0) break
                        out.write(buf, 0, r)
                        n += r
                        val now = System.currentTimeMillis()
                        if (now - last > 300) { onBytes(n); last = now }
                    }
                    onBytes(n)
                }
            }
            if (!kotlin.coroutines.coroutineContext.isActive) return
            // sanity check: it must be a PMTiles file (not an error page)
            PmTiles(part).close()
            if (dest.exists()) dest.delete()
            part.renameTo(dest)
            src.delete()
        } finally { c.disconnect() }
    }
}
