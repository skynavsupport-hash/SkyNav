package com.skynav.ui.task

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Image as ImageIcon
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.skynav.core.XctskQr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skynav.SkyNavApp
import com.skynav.core.GoalType
import com.skynav.core.TpShape
import com.skynav.core.SssDirection
import com.skynav.core.Task
import com.skynav.core.TaskPoint
import com.skynav.core.TpType
import com.skynav.core.Waypoint
import com.skynav.data.NavData
import com.skynav.ui.Sky
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.TimeZone

/**
 * Task, waypoint and airspace management. Comp pilots mostly import the organiser's .xctsk;
 * the editor covers quick changes on launch (radius, start time, goal type) and hand-built tasks.
 */
@Composable
fun TaskScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val nav = (ctx.applicationContext as SkyNavApp).nav
    val scope = rememberCoroutineScope()
    val task by nav.task.collectAsStateWithLifecycle()
    val waypoints by nav.waypoints.collectAsStateWithLifecycle()
    val airspace by nav.airspace.collectAsStateWithLifecycle()

    var picking by remember { mutableStateOf(false) }
    var editRadius by remember { mutableStateOf<Int?>(null) }
    var confirmClear by remember { mutableStateOf<String?>(null) }
    var moreMenu by remember { mutableStateOf(false) }
    var askCode by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var library by remember { mutableStateOf(false) }
    val savedTasks by nav.saved.collectAsStateWithLifecycle()
    val activeName by nav.activeName.collectAsStateWithLifecycle()

    // QR scanner (XCTrack task QR codes as shown at briefings)
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents ?: return@rememberLauncherForActivityResult
        scope.launch {
            val msg = runCatching { nav.importTaskText(text).let { "Task loaded: ${it.points.size} points" } }
                .getOrElse { "Not a task QR code: ${it.message}" }
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
        }
    }

    // the same, from a picture (a screenshot or photo of the task QR code)
    val qrPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val text = runCatching { QrImage.decode(ctx, uri) }.getOrNull()
            val msg = if (text == null) "No QR code found in that picture"
                else runCatching { nav.importTaskText(text).let { "Task loaded: ${it.points.size} points" } }
                    .getOrElse { "Not a task QR code: ${it.message}" }
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
        }
    }
    var qrMenu by remember { mutableStateOf(false) }

    val t = task ?: Task(emptyList())
    fun update(newTask: Task) { scope.launch { nav.setTask(newTask) } }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val msg = runCatching {
                val name = displayName(ctx, uri)
                val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                val r = nav.import(name, text)
                when (r.kind) {
                    NavData.ImportKind.TASK -> "Task loaded: ${r.count} points"
                    NavData.ImportKind.WAYPOINTS -> "${r.count} waypoints added"
                    NavData.ImportKind.AIRSPACE -> "${r.count} airspaces loaded"
                }
            }.getOrElse { it.message ?: "Could not read that file" }
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
        }
    }

    Column(Modifier.fillMaxSize().background(Sky.bg).safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Sky.text) }
            Text("Task", color = Sky.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            // QR: scan with the camera, or read it from a picture
            Box {
                IconButton(onClick = { qrMenu = true }) { Icon(Icons.Filled.QrCodeScanner, "Task QR code", tint = Sky.text) }
                DropdownMenu(qrMenu, onDismissRequest = { qrMenu = false }) {
                    DropdownMenuItem(text = { Text("Scan QR code") }, leadingIcon = { Icon(Icons.Filled.QrCodeScanner, null) }, onClick = {
                        qrMenu = false
                        scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            .setPrompt("Scan the task QR code").setBeepEnabled(false).setOrientationLocked(false))
                    })
                    DropdownMenuItem(text = { Text("Upload QR image") }, leadingIcon = { Icon(Icons.Filled.ImageIcon, null) }, onClick = {
                        qrMenu = false
                        qrPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    })
                }
            }
            IconButton(onClick = { importer.launch(arrayOf("*/*")) }) { Icon(Icons.Filled.FileOpen, "Import file", tint = Sky.text) }
            Box {
                IconButton(onClick = { moreMenu = true }) { Icon(Icons.Filled.MoreVert, "More", tint = Sky.text) }
                DropdownMenu(moreMenu, onDismissRequest = { moreMenu = false }) {
                    DropdownMenuItem(text = { Text("Save task…") }, leadingIcon = { Icon(Icons.Filled.Save, null) },
                        enabled = t.points.size >= 2, onClick = { moreMenu = false; saving = true })
                    DropdownMenuItem(text = { Text("Saved tasks (${savedTasks.size})") }, leadingIcon = { Icon(Icons.Filled.FolderOpen, null) },
                        onClick = { moreMenu = false; library = true })
                    DropdownMenuItem(text = { Text("New empty task") }, leadingIcon = { Icon(Icons.Filled.Add, null) },
                        onClick = { moreMenu = false; scope.launch { nav.setTask(Task(emptyList())) } })
                    DropdownMenuItem(text = { Text("Enter XContest task code") }, leadingIcon = { Icon(Icons.Filled.Download, null) },
                        onClick = { moreMenu = false; askCode = true })
                    DropdownMenuItem(text = { Text("Show task QR code") }, leadingIcon = { Icon(Icons.Filled.QrCode, null) },
                        enabled = t.points.size >= 2, onClick = { moreMenu = false; showQr = true })
                    DropdownMenuItem(text = { Text("Share task file (.xctsk)") }, leadingIcon = { Icon(Icons.Filled.Share, null) },
                        enabled = t.points.size >= 2,
                        onClick = { moreMenu = false; scope.launch { nav.exportTask()?.let { shareFile(ctx, it) } } })
                }
            }
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                // Quick access to the library right at the top
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { saving = true }, enabled = t.points.size >= 2) {
                        Icon(Icons.Filled.Save, null); Text(" Save")
                    }
                    OutlinedButton(onClick = { library = true }) {
                        Icon(Icons.Filled.FolderOpen, null); Text(" Saved tasks (${savedTasks.size})")
                    }
                }
                Text(
                    when {
                        t.points.isEmpty() -> "Flying: no task (free flight)"
                        activeName != null -> "Flying: $activeName"
                        else -> "Flying: current task (not saved)"
                    },
                    color = Sky.climb, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp),
                )
            }
            item {
                val dist = if (t.points.size >= 2) t.optimizedDistance() / 1000 else 0.0
                Text(
                    if (t.points.isEmpty()) "No task. Import the organiser's .xctsk file, or add turnpoints from your waypoints."
                    else "${t.points.size} points · ${String.format(Locale.US, "%.1f", dist)} km optimised",
                    color = Sky.dim, fontSize = 14.sp,
                )
                if (t.points.size >= 2) {
                    val offset = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000
                    val gate = t.startGates.firstOrNull()?.let { u ->
                        val l = ((u + offset) % 86_400 + 86_400) % 86_400
                        String.format(Locale.US, "%02d:%02d", l / 3600, (l % 3600) / 60)
                    }
                    Text(
                        when {
                            t.sssIndex < 0 -> "No start set – tap a turnpoint's type and choose SSS, then set the start time below."
                            gate == null -> "Start: ${t.sssDirection.name.lowercase()} – no start time set (see Start below)"
                            else -> "Start gate $gate · ${t.sssDirection.name.lowercase()} cylinder"
                        },
                        color = if (t.sssIndex < 0 || gate == null) Sky.warn else Sky.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            itemsIndexed(t.points) { i, tp ->
                TurnpointRow(
                    index = i, tp = tp, isGoal = i == t.points.lastIndex && t.points.size > 1, goalLine = t.goalType == GoalType.LINE,
                    onType = { type -> update(t.copy(points = t.points.toMutableList().also { it[i] = tp.copy(type = type) })) },
                    onRadius = { editRadius = i },
                    onUp = { if (i > 0) update(t.copy(points = t.points.toMutableList().also { java.util.Collections.swap(it, i, i - 1) })) },
                    onDown = { if (i < t.points.lastIndex) update(t.copy(points = t.points.toMutableList().also { java.util.Collections.swap(it, i, i + 1) })) },
                    onDelete = { update(t.copy(points = t.points.toMutableList().also { it.removeAt(i) })) },
                )
            }

            item {
                OutlinedButton(onClick = { picking = true }, enabled = waypoints.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Add, null); Text(" Add turnpoint")
                }
                if (waypoints.isEmpty()) Text("Import a waypoint file first (.cup, .wpt, .gpx).", color = Sky.dim, fontSize = 12.sp)
            }

            if (t.points.size >= 2) item { StartAndGoal(t, ::update) }

            item { SectionTitle("Waypoints") }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${waypoints.size} turnpoints loaded", color = Sky.text, modifier = Modifier.weight(1f))
                    if (waypoints.isNotEmpty()) TextButton(onClick = { confirmClear = "waypoints" }) { Text("Clear") }
                }
                OutlinedButton(onClick = { importer.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.FileOpen, null); Text("  Import turnpoints file")
                }
                Text("SeeYou .cup, .wpt (CompeGPS / OziExplorer / GpsDump GEO or UTM), .gpx or a task .xctsk. New points are added " +
                    "to the ones you have; a point with the same name is replaced. Also works from WhatsApp / e-mail: " +
                    "open the file and choose SkyNav.", color = Sky.dim, fontSize = 12.sp)
            }
            item { SectionTitle("Airspace") }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${airspace.size} airspaces loaded (OpenAIR)", color = Sky.text, modifier = Modifier.weight(1f))
                    if (airspace.isNotEmpty()) TextButton(onClick = { confirmClear = "airspace" }) { Text("Clear") }
                }
                OutlinedButton(onClick = { importer.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.FileOpen, null); Text("  Import airspace file (OpenAIR)")
                }
                // India: the official eAIP (Airports Authority of India), converted every week on skynav.co.in
                var indiaBusy by remember { mutableStateOf(false) }
                OutlinedButton(enabled = !indiaBusy, onClick = {
                    indiaBusy = true
                    scope.launch {
                        val msg = runCatching {
                            val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                val c = java.net.URL("https://skynav.co.in/airspace/india.txt").openConnection() as java.net.HttpURLConnection
                                c.connectTimeout = 15000; c.readTimeout = 30000
                                try { require(c.responseCode == 200) { "server answered ${c.responseCode}" }; c.inputStream.bufferedReader().readText() }
                                finally { c.disconnect() }
                            }
                            val r = nav.import("india.txt", text)
                            val ed = Regex("""effective (\d{4}-\d{2}-\d{2})""").find(text)?.groupValues?.get(1)
                            "India airspace loaded: ${r.count} areas" + (ed?.let { " (eAIP of $it)" } ?: "")
                        }.getOrElse { "Couldn't download the India airspace: ${it.message ?: "no connection"}" }
                        indiaBusy = false
                        Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                    }
                }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (indiaBusy) "Downloading…" else "Download India airspace (official AAI eAIP)")
                }
                Text("India airspace: control zones and areas, ATZs, prohibited, restricted and danger areas and TRA/TSA from " +
                    "the AIP of the Airports Authority of India, updated every 28 days (it replaces the airspace loaded now). " +
                    "TRA/TSA count only when activated (AUP/UUP), and NOTAMs and AIP supplements aren't included: check them before you fly.",
                    color = Sky.dim, fontSize = 12.sp)
                Text(
                    "Warnings: restricted, danger, prohibited and controlled airspace (A–D, CTR, TMA, TMZ/RMZ). " +
                        "Alert 500 m sideways or 100 m vertically. Flight levels use standard pressure, so they're approximate.",
                    color = Sky.dim, fontSize = 12.sp,
                )
            }
            if (t.points.isNotEmpty()) item {
                TextButton(onClick = { confirmClear = "task" }) { Text("Delete task", color = Sky.strongSink) }
            }
        }
    }

    if (saving) {
        var name by remember {
            mutableStateOf(java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(java.util.Date()) +
                (t.points.firstOrNull { it.type == TpType.SSS }?.waypoint?.name?.let { " – $it" } ?: ""))
        }
        AlertDialog(
            onDismissRequest = { saving = false },
            title = { Text("Save task") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (savedTasks.any { it.name.equals(name.trim(), ignoreCase = true) })
                        Text("A task with this name exists and will be replaced.", color = Sky.warn, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    scope.launch { nav.saveTaskAs(name) }
                    saving = false
                    Toast.makeText(ctx, "Task saved", Toast.LENGTH_SHORT).show()
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { saving = false }) { Text("Cancel") } },
        )
    }

    if (library) {
        var toDelete by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { library = false },
            title = { Text("Saved tasks") },
            text = {
                if (savedTasks.isEmpty()) Text("No saved tasks yet. Tasks you import, scan or download are saved here automatically, and you can save your own with Save.", color = Sky.dim)
                else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(savedTasks, key = { it.name }) { st ->
                        Row(Modifier.fillMaxWidth().clickable {
                            scope.launch { nav.loadSaved(st.name) }
                            library = false
                            Toast.makeText(ctx, "Loaded \"${st.name}\"", Toast.LENGTH_SHORT).show()
                        }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(st.name, color = Sky.text, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${st.points} points · ${String.format(Locale.US, "%.1f", st.distanceKm)} km · " +
                                        java.text.SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(java.util.Date(st.modified)),
                                    color = Sky.dim, fontSize = 12.sp,
                                )
                            }
                            IconButton(onClick = { toDelete = st.name }) { Icon(Icons.Filled.Close, "Delete", tint = Sky.dim) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { library = false }) { Text("Close") } },
        )
        toDelete?.let { n ->
            AlertDialog(
                onDismissRequest = { toDelete = null },
                title = { Text("Delete \"$n\"?") },
                text = { Text("This removes the saved task from this phone. It can't be undone.") },
                confirmButton = { TextButton(onClick = { scope.launch { nav.deleteSaved(n) }; toDelete = null }) { Text("Delete") } },
                dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
            )
        }
    }

    if (askCode) {
        var code by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!busy) askCode = false },
            title = { Text("XContest task code") },
            text = {
                Column {
                    Text("The short code the organiser gives at the briefing.", color = Sky.dim, fontSize = 13.sp)
                    OutlinedTextField(code, { code = it }, singleLine = true, label = { Text("Code") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && code.isNotBlank(), onClick = {
                    busy = true
                    scope.launch {
                        val msg = runCatching { nav.downloadTaskCode(code).let { "Task loaded: ${it.points.size} points" } }
                            .getOrElse { it.message ?: "Download failed" }
                        busy = false; askCode = false
                        Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                    }
                }) { Text(if (busy) "Loading…" else "Load") }
            },
            dismissButton = { TextButton(onClick = { askCode = false }, enabled = !busy) { Text("Cancel") } },
        )
    }

    if (showQr && t.points.size >= 2) {
        val bmp = remember(t) {
            runCatching { BarcodeEncoder().encodeBitmap(XctskQr.toQr(t), BarcodeFormat.QR_CODE, 900, 900) }.getOrNull()
        }
        AlertDialog(
            onDismissRequest = { showQr = false },
            title = { Text("Task QR code") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (bmp != null) Image(bmp.asImageBitmap(), "Task QR code",
                        Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White).padding(8.dp))
                    else Text("Task too large for a QR code. Share the .xctsk file instead.", color = Sky.dim)
                    Text("Other pilots can scan this with SkyNav or XCTrack.", color = Sky.dim, fontSize = 13.sp,
                        modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = { TextButton(onClick = { showQr = false }) { Text("Close") } },
        )
    }

    if (picking) WaypointPicker(waypoints, onDismiss = { picking = false }) { w ->
        picking = false
        val type = if (t.points.isEmpty()) TpType.TAKEOFF else TpType.TURNPOINT
        update(t.copy(points = t.points + TaskPoint(w, type, if (type == TpType.TAKEOFF) 400.0 else 1000.0)))
    }

    editRadius?.let { i ->
        var text by remember(i) { mutableStateOf(t.points.getOrNull(i)?.radius?.toInt()?.toString() ?: "") }
        val isGoal = i == t.goalIndex && i > 0
        val p0 = t.points.getOrNull(i)
        // Cylinder for any point; FAI sector for turnpoints/ESS; line for the goal
        var shape by remember(i) { mutableStateOf(
            when { isGoal && t.goalType == GoalType.LINE -> "LINE"; p0?.shape == TpShape.SECTOR -> "SECTOR"; else -> "CYLINDER" }) }
        val canSector = !isGoal && p0 != null && p0.type in setOf(TpType.TURNPOINT, TpType.ESS) && i > 0
        AlertDialog(
            onDismissRequest = { editRadius = null },
            title = { Text("Turnpoint shape") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(shape == "CYLINDER", { shape = "CYLINDER" }, { Text("Cylinder") })
                        if (canSector) FilterChip(shape == "SECTOR", { shape = "SECTOR" }, { Text("Sector 90°") })
                        if (isGoal) FilterChip(shape == "LINE", { shape = "LINE" }, { Text("Line") })
                    }
                    Text(when (shape) {
                        "SECTOR" -> "FAI quadrant opening away from the course. Tagged when you fly into it."
                        "LINE" -> "Finish line across the last leg, 2 × radius long. Tagged when you cross it."
                        else -> "Tagged when you cross the edge."
                    }, color = Sky.dim, fontSize = 12.sp)
                    OutlinedTextField(text, { text = it.filter(Char::isDigit) },
                        label = { Text(if (shape == "LINE") "Half line length (m)" else "Radius (m)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val r = text.toDoubleOrNull()
                    if (r != null && i in t.points.indices) {
                        val pts = t.points.toMutableList().also {
                            it[i] = it[i].copy(radius = r, shape = if (shape == "SECTOR") TpShape.SECTOR else TpShape.CYLINDER)
                        }
                        update(t.copy(points = pts, goalType = if (isGoal) (if (shape == "LINE") GoalType.LINE else GoalType.CYLINDER) else t.goalType))
                    }
                    editRadius = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { editRadius = null }) { Text("Cancel") } },
        )
    }

    confirmClear?.let { what ->
        AlertDialog(
            onDismissRequest = { confirmClear = null },
            title = { Text("Delete $what?") },
            text = { Text("This removes the $what from this phone. You can import the file again later.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = null
                    scope.launch {
                        when (what) {
                            "task" -> nav.setTask(null)
                            "waypoints" -> nav.clearWaypoints()
                            "airspace" -> nav.clearAirspace()
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun TurnpointRow(
    index: Int, tp: TaskPoint, isGoal: Boolean, goalLine: Boolean = false,
    onType: (TpType) -> Unit, onRadius: () -> Unit, onUp: () -> Unit, onDown: () -> Unit, onDelete: () -> Unit,
) {
    var typeMenu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(Sky.panelSolid, RoundedCornerShape(12.dp)).padding(start = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${index + 1}", color = Sky.dim, fontFamily = FontFamily.Monospace, modifier = Modifier.width(22.dp))
        Box {
            val label = if (isGoal) "GOAL" else tp.type.name.replace("TURNPOINT", "TP")
            Text(
                label, color = Sky.accent, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                modifier = Modifier.background(Sky.accent.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                    .clickable(enabled = !isGoal) { typeMenu = true }.padding(horizontal = 6.dp, vertical = 3.dp),
            )
            DropdownMenu(typeMenu, onDismissRequest = { typeMenu = false }) {
                listOf(TpType.TAKEOFF, TpType.TURNPOINT, TpType.SSS, TpType.ESS).forEach { ty ->
                    DropdownMenuItem(text = { Text(ty.name) }, onClick = { typeMenu = false; onType(ty) })
                }
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(tp.waypoint.name, color = Sky.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    isGoal && goalLine -> "Line ${(tp.radius * 2).toInt()} m"
                    tp.shape == TpShape.SECTOR -> "Sector 90° · r ${tp.radius.toInt()} m"
                    else -> "Cylinder · r ${tp.radius.toInt()} m"
                } + " · ${tp.waypoint.elevation.toInt()} m  ✎",
                color = Sky.dim, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onRadius),
            )
        }
        IconButton(onClick = onUp) { Icon(Icons.Filled.ArrowUpward, "Move up", tint = Sky.dim) }
        IconButton(onClick = onDown) { Icon(Icons.Filled.ArrowDownward, "Move down", tint = Sky.dim) }
        IconButton(onClick = onDelete) { Icon(Icons.Filled.Close, "Remove", tint = Sky.dim) }
    }
}

@Composable
private fun StartAndGoal(t: Task, update: (Task) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Start")
        if (t.sssIndex < 0) Text("Mark one turnpoint as SSS to set a start.", color = Sky.dim, fontSize = 13.sp)
        else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(t.sssDirection == SssDirection.EXIT, { update(t.copy(sssDirection = SssDirection.EXIT)) }, { Text("Exit") })
                FilterChip(t.sssDirection == SssDirection.ENTER, { update(t.copy(sssDirection = SssDirection.ENTER)) }, { Text("Enter") })
            }
            TimeField("Start gate", t.startGates.firstOrNull()) { sec ->
                update(t.copy(startGates = listOfNotNull(sec)))
            }
        }
        SectionTitle("Goal")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(t.goalType == GoalType.CYLINDER, { update(t.copy(goalType = GoalType.CYLINDER)) }, { Text("Cylinder") })
            FilterChip(t.goalType == GoalType.LINE, { update(t.copy(goalType = GoalType.LINE)) }, { Text("Line") })
        }
        TimeField("Task deadline", t.deadline) { sec -> update(t.copy(deadline = sec)) }
    }
}

/**
 * Start / deadline time: shown in the phone's local time, picked with the clock dialog
 * (no typing, so no missing ":" key and no invalid times). Stored as UTC seconds-of-day.
 */
@Composable
private fun TimeField(label: String, utcSec: Int?, onChange: (Int?) -> Unit) {
    val ctx = LocalContext.current
    val offset = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000
    val local = utcSec?.let { ((it + offset) % 86_400 + 86_400) % 86_400 }
    fun pick() {
        val now = java.util.Calendar.getInstance()
        val h = local?.div(3600) ?: now.get(java.util.Calendar.HOUR_OF_DAY)
        val m = local?.let { (it % 3600) / 60 } ?: 0
        android.app.TimePickerDialog(ctx, { _, hh, mm ->
            onChange((((hh * 3600 + mm * 60) - offset) % 86_400 + 86_400) % 86_400)
        }, h, m, true).show()
    }
    Row(
        Modifier.fillMaxWidth().background(Sky.panelSolid, RoundedCornerShape(12.dp)).clickable { pick() }.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = Sky.dim, fontSize = 13.sp)
            if (local != null) {
                Text(String.format(Locale.US, "%02d:%02d", local / 3600, (local % 3600) / 60),
                    color = Sky.climb, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = com.skynav.ui.Condensed)
                Text("✓ set (your local time)", color = Sky.climb, fontSize = 12.sp)
            } else {
                Text("Not set – tap to choose", color = Sky.warn, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (local != null) TextButton(onClick = { onChange(null) }) { Text("Clear") }
        TextButton(onClick = { pick() }) { Text(if (local == null) "Set" else "Change") }
    }
}

@Composable
internal fun WaypointPicker(
    all: List<Waypoint>, onDismiss: () -> Unit, title: String = "Add turnpoint",
    subtitle: (Waypoint) -> String? = { null }, onPick: (Waypoint) -> Unit,
) {
    var q by remember { mutableStateOf("") }
    val list = remember(q, all) {
        val s = q.trim().lowercase()
        if (s.isEmpty()) all else all.filter { s in it.name.lowercase() || s in it.code.lowercase() || s in it.description.lowercase() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
                    items(list.take(300)) { w ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(w) }.padding(vertical = 8.dp)) {
                            Text(w.name, color = Sky.text)
                            Text(subtitle(w) ?: "${w.code} · ${w.elevation.toInt()} m ${w.description}", color = Sky.dim, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SectionTitle(t: String) =
    Text(t.uppercase(), color = Sky.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        modifier = Modifier.padding(top = 10.dp))

private fun displayName(ctx: Context, uri: Uri): String =
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: uri.lastPathSegment.orEmpty()

private fun shareFile(ctx: Context, file: java.io.File) {
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/json"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ctx.startActivity(Intent.createChooser(send, "Share task").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
