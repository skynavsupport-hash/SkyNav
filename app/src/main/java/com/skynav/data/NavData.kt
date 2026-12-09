package com.skynav.data

import android.content.Context
import com.skynav.core.Airspace
import com.skynav.core.OpenAir
import com.skynav.core.Task
import com.skynav.core.Waypoint
import com.skynav.core.WaypointParser
import com.skynav.core.Xctsk
import com.skynav.core.XctskQr
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Waypoints, the active task and airspace, kept as plain files in the app's private folder
 * (waypoints.cup, task.xctsk, airspace.txt) so they're easy to inspect and share.
 */
class NavData(private val ctx: Context) {
    private val dir = File(ctx.filesDir, "nav").apply { mkdirs() }
    private val wpFile = File(dir, "waypoints.cup")
    private val taskFile = File(dir, "task.xctsk")
    private val airFile = File(dir, "airspace.txt")
    /** Saved tasks library: one .xctsk file per task, named by the pilot. */
    private val libDir = File(dir, "tasks").apply { mkdirs() }

    data class SavedTask(val name: String, val modified: Long, val points: Int, val distanceKm: Double)

    private val _saved = MutableStateFlow<List<SavedTask>>(emptyList())
    val saved: StateFlow<List<SavedTask>> = _saved.asStateFlow()

    private val _waypoints = MutableStateFlow<List<Waypoint>>(emptyList())
    val waypoints: StateFlow<List<Waypoint>> = _waypoints.asStateFlow()

    private val _task = MutableStateFlow<Task?>(null)
    val task: StateFlow<Task?> = _task.asStateFlow()

    /** Name of the task being flown (from the library), or null for an unsaved/edited one. */
    private val _activeName = MutableStateFlow<String?>(null)
    val activeName: StateFlow<String?> = _activeName.asStateFlow()

    private val _airspace = MutableStateFlow<List<Airspace>>(emptyList())
    val airspace: StateFlow<List<Airspace>> = _airspace.asStateFlow()

    /** Load everything from disk (call once at startup, off the main thread). */
    suspend fun load() = withContext(Dispatchers.IO) {
        if (wpFile.exists()) _waypoints.value = runCatching { WaypointParser.parseCup(wpFile.readText()) }.getOrDefault(emptyList())
        if (taskFile.exists()) _task.value = runCatching { Xctsk.parse(taskFile.readText()) }.getOrNull()
        if (airFile.exists()) _airspace.value = runCatching { OpenAir.parse(airFile.readText()) }.getOrDefault(emptyList())
        refreshSaved()
    }

    // ---------------- Task library ----------------

    private fun safe(name: String) = name.trim().replace(Regex("""[\\/:*?"<>|]"""), "_").take(60).ifEmpty { "Task" }

    private fun refreshSaved() {
        _saved.value = libDir.listFiles { f -> f.extension == "xctsk" }.orEmpty().mapNotNull { f ->
            runCatching {
                val t = Xctsk.parse(f.readText())
                SavedTask(f.nameWithoutExtension, f.lastModified(), t.points.size,
                    if (t.points.size >= 2) t.optimizedDistance() / 1000 else 0.0)
            }.getOrNull()
        }.sortedByDescending { it.modified }
    }

    /** Save the current task under a name (overwrites a task with the same name). */
    suspend fun saveTaskAs(name: String) = withContext(Dispatchers.IO) {
        val t = _task.value ?: return@withContext
        File(libDir, safe(name) + ".xctsk").writeText(Xctsk.write(t))
        _activeName.value = safe(name)
        refreshSaved()
    }

    /** Make a saved task the active one. */
    suspend fun loadSaved(name: String) = withContext(Dispatchers.IO) {
        val f = File(libDir, safe(name) + ".xctsk")
        if (f.exists()) { setTask(Xctsk.parse(f.readText())); _activeName.value = safe(name) }
    }

    /** Fly without a task. */
    suspend fun clearActive() { setTask(null); _activeName.value = null }

    suspend fun deleteSaved(name: String) = withContext(Dispatchers.IO) {
        File(libDir, safe(name) + ".xctsk").delete()
        refreshSaved()
    }

    suspend fun renameSaved(old: String, new: String) = withContext(Dispatchers.IO) {
        val from = File(libDir, safe(old) + ".xctsk")
        val to = File(libDir, safe(new) + ".xctsk")
        if (from.exists() && !to.exists()) from.renameTo(to)
        refreshSaved()
    }

    /** Imported/scanned/downloaded tasks are added to the library automatically, so none get lost. */
    private fun autoSave(t: Task, hint: String) {
        val base = safe(hint.substringBeforeLast('.').ifBlank {
            java.text.SimpleDateFormat("d MMM yyyy HH-mm", java.util.Locale.getDefault()).format(java.util.Date())
        })
        var name = base; var n = 2
        while (File(libDir, "$name.xctsk").exists() && File(libDir, "$name.xctsk").readText() != Xctsk.write(t)) name = "$base ($n)".also { n++ }
        File(libDir, "$name.xctsk").writeText(Xctsk.write(t))
        _activeName.value = name
        refreshSaved()
    }

    enum class ImportKind { TASK, WAYPOINTS, AIRSPACE }
    data class ImportResult(val kind: ImportKind, val count: Int)

    /** Detects the file type and imports it. Waypoints are merged (same name replaced). */
    suspend fun import(fileName: String, text: String): ImportResult = withContext(Dispatchers.IO) {
        val lower = fileName.lowercase()
        val body = text.removePrefix("﻿")
        val looksOpenAir = Regex("""(?m)^\s*AC\s+\S+""").containsMatchIn(body) &&
            Regex("""(?m)^\s*(DP|DC)\s""").containsMatchIn(body)
        when {
            lower.endsWith(".xctsk") || body.trimStart().startsWith("{") || body.trimStart().startsWith("XCTSK") -> {
                val t = XctskQr.parseAny(body)
                require(t.points.size >= 2) { "This task file has no turnpoints." }
                setTask(t)
                autoSave(t, fileName)
                mergeWaypoints(t.points.map { it.waypoint })
                ImportResult(ImportKind.TASK, t.points.size)
            }
            looksOpenAir || lower.endsWith(".air") || lower.endsWith(".openair") -> {
                val list = OpenAir.parse(body)
                require(list.isNotEmpty()) { "No airspace found in this file." }
                airFile.writeText(body)
                _airspace.value = list
                (ctx.applicationContext as? com.skynav.SkyNavApp)?.settings?.let {
                    it.showAirspaceLayer()
                    it.airspaceSource = ""   // a file of the pilot's: no automatic India updates over it (the India download sets it back)
                }
                ImportResult(ImportKind.AIRSPACE, list.size)
            }
            else -> {
                val list = WaypointParser.parse(fileName, body)
                require(list.isNotEmpty()) { "No waypoints found. Supported: .cup, .wpt (CompeGPS, Ozi, GpsDump GEO/UTM), .gpx, .xctsk, OpenAIR." }
                mergeWaypoints(list)
                ImportResult(ImportKind.WAYPOINTS, list.size)
            }
        }
    }

    /** Task from a scanned QR code (XCTSK: / XCTSKZ:) or pasted text. */
    suspend fun importTaskText(text: String): Task = withContext(Dispatchers.IO) {
        val t = XctskQr.parseAny(text)
        require(t.points.size >= 2) { "This QR code has no task in it." }
        setTask(t)
        autoSave(t, "")
        mergeWaypoints(t.points.map { it.waypoint })
        t
    }

    /** Download a task by its XContest task code (what organisers announce on the briefing). */
    suspend fun downloadTaskCode(code: String): Task = withContext(Dispatchers.IO) {
        val clean = code.trim().filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        require(clean.isNotEmpty()) { "Enter a task code." }
        val conn = URL("https://tools.xcontest.org/api/xctsk/load/$clean").openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000; conn.readTimeout = 15_000
        try {
            when (conn.responseCode) {
                200 -> {
                    val t = importTaskText(conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
                    // name it after the code, so it's easy to find again
                    _saved.value.firstOrNull()?.let { latest -> renameSaved(latest.name, "XContest $clean") }
                    t
                }
                404 -> throw IllegalArgumentException("No task found for code \"$clean\" (codes expire after a while).")
                else -> throw IllegalStateException("XContest answered ${conn.responseCode}. Try again.")
            }
        } finally { conn.disconnect() }
    }

    suspend fun setTask(t: Task?) = withContext(Dispatchers.IO) {
        if (t == null) taskFile.delete() else taskFile.writeText(Xctsk.write(t))
        _task.value = t
    }

    suspend fun mergeWaypoints(list: List<Waypoint>) = withContext(Dispatchers.IO) {
        val byName = LinkedHashMap<String, Waypoint>()
        for (w in _waypoints.value) byName[w.name] = w
        for (w in list) byName[w.name] = w
        val merged = byName.values.toList()
        wpFile.writeText(WaypointParser.toCup(merged))
        _waypoints.value = merged
    }

    suspend fun clearWaypoints() = withContext(Dispatchers.IO) { wpFile.delete(); _waypoints.value = emptyList() }
    suspend fun clearAirspace() = withContext(Dispatchers.IO) {
        airFile.delete(); _airspace.value = emptyList()
        (ctx.applicationContext as? com.skynav.SkyNavApp)?.settings?.airspaceSource = ""
    }

    /** Current task as a file in the shareable folder, for sending to friends or other apps. */
    suspend fun exportTask(): File? = withContext(Dispatchers.IO) {
        val t = _task.value ?: return@withContext null
        val out = File(File(ctx.filesDir, "igc").apply { mkdirs() }, "task.xctsk")
        out.writeText(Xctsk.write(t))
        out
    }
}
