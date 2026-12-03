package com.skynav.ui.offline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skynav.SkyNavApp
import com.skynav.data.InstalledPack
import com.skynav.data.PackInfo
import com.skynav.data.PackStore
import com.skynav.core.GeoBox
import com.skynav.core.OfflineArea
import com.skynav.service.FlightRepository
import com.skynav.ui.Sky
import com.skynav.ui.fly.OfflineAreaInfo
import com.skynav.ui.fly.OfflineMaps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One line of the Region packs list. */
private data class PackRow(val id: String, val name: String, val group: String, val box: GeoBox)

/** A download the pilot is about to start (shown in the confirm dialog). */
private data class Planned(val box: GeoBox, val name: String)

/**
 * Offline maps in the style of SeeYou: what's saved, how big, whether it covers you,
 * plus one-tap downloads around you, around the active task, or for what's on screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfflineMapsScreen(onBack: () -> Unit, onShowOnMap: (GeoBox) -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as SkyNavApp
    val areas by OfflineMaps.areas.collectAsStateWithLifecycle()
    val jobs by OfflineMaps.jobs.collectAsStateWithLifecycle()
    val data by FlightRepository.data.collectAsStateWithLifecycle()
    val task by app.nav.task.collectAsStateWithLifecycle()
    val taskName by app.nav.activeName.collectAsStateWithLifecycle()
    val waypoints by app.nav.waypoints.collectAsStateWithLifecycle()
    var terrainBytes by remember { mutableLongStateOf(0L) }
    var plan by remember { mutableStateOf<Planned?>(null) }
    val hasKey = app.settings.maptilerKey.isNotBlank()
    val packSats by OfflineMaps.packSats.collectAsStateWithLifecycle()
    var withSat by remember { mutableStateOf(app.settings.offlineSatellite) }
    var toDelete by remember { mutableStateOf<OfflineAreaInfo?>(null) }
    var packToDelete by remember { mutableStateOf<InstalledPack?>(null) }
    val remotePacks by PackStore.remote.collectAsStateWithLifecycle()
    val remoteError by PackStore.remoteError.collectAsStateWithLifecycle()
    val installedPacks by PackStore.installed.collectAsStateWithLifecycle()
    val packProgress by PackStore.progress.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { OfflineMaps.refresh(ctx); PackStore.loadIndex(ctx) }
    LaunchedEffect(jobs.size, areas.size) { terrainBytes = withContext(Dispatchers.IO) { app.terrain.storageBytes() } }

    val here = if (data.hasFix) data.lat to data.lon else null
    val visible = OfflineMaps.lastVisible
    val mapBytes = areas.sumOf { it.sizeBytes } + installedPacks.sumOf { it.bytes }
    val covered = here != null && (areas.any { it.complete && it.box.contains(here.first, here.second) } ||
        installedPacks.any { it.box.contains(here.first, here.second) })

    Column(Modifier.fillMaxSize().background(Sky.bg).safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Sky.text) }
            Text("Offline maps", color = Sky.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // ---- summary
            item {
                Card {
                    Text("${areas.size} saved ${if (areas.size == 1) "area" else "areas"} · ${mb(mapBytes + terrainBytes)}",
                        color = Sky.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Map ${mb(mapBytes)} · terrain ${mb(terrainBytes)}", color = Sky.dim, fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    when {
                        here == null -> Text("Waiting for GPS to check your position…", color = Sky.dim, fontSize = 13.sp)
                        covered -> Text("✓ Your current position is covered offline", color = Sky.climb, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        else -> Text("Your current position is NOT downloaded yet", color = Sky.warn, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            // ---- region packs (one file per area, fast)
            item {
                Card {
                    Text("Region packs", color = Sky.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Whole flying areas in one fast download. Fully offline: map, relief and AGL.",
                        color = Sky.dim, fontSize = 12.sp)
                    // Order: packs on this phone, then packs covering where you are, then by group (Flying areas, States & UTs…)
                    val rows = (remotePacks.map { PackRow(it.id, it.name, it.group, it.box) } +
                        installedPacks.map { PackRow(it.id, it.name, it.group, it.box) }).distinctBy { it.id }
                    val isHere = { r: PackRow -> here != null && r.box.contains(here.first, here.second) }
                    val mine = rows.filter { id -> installedPacks.any { it.id == id.id } || packProgress.containsKey(id.id) }
                    val nearby = rows.filter { it !in mine && isHere(it) }
                    val rest = rows.filter { it !in mine && it !in nearby }
                    val sections = buildList {
                        if (mine.isNotEmpty()) add("On this phone" to mine)
                        if (nearby.isNotEmpty()) add("Where you are" to nearby.sortedBy { it.box.areaKm2 })
                        rest.groupBy { it.group.ifEmpty { "Other" } }.forEach { (g, l) -> add(g to l.sortedBy { it.name }) }
                    }
                    val ids = sections.flatMap { it.second.map { r -> r.id } }
                    val headingBefore = sections.associate { (g, l) -> l.first().id to g }
                    if (ids.isEmpty()) Text(remoteError ?: "Loading the pack list…", color = if (remoteError != null) Sky.warn else Sky.dim,
                        fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    if (remoteError != null) TextButton(onClick = { PackStore.loadIndex(ctx) }) {
                        Icon(Icons.Filled.Refresh, null); Spacer(Modifier.width(4.dp)); Text("Retry")
                    }
                    for (id in ids) {
                        headingBefore[id]?.let { g ->
                            Text(g.uppercase(), color = Sky.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 14.dp))
                        }
                        val r = remotePacks.firstOrNull { it.id == id }
                        val inst = installedPacks.firstOrNull { it.id == id }
                        val prog = packProgress[id]
                        val name = r?.name ?: inst?.name ?: id
                        Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (inst != null && prog == null) Icon(Icons.Filled.CheckCircle, null, tint = Sky.climb, modifier = Modifier.padding(end = 6.dp))
                                Text(name, color = Sky.text, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                                val pbox = inst?.box ?: r?.box
                                if (here != null && pbox != null && pbox.contains(here.first, here.second))
                                    Icon(Icons.Filled.MyLocation, "You are inside", tint = Sky.accent)
                            }
                            val newer = inst != null && r != null && r.built > inst.built
                            Text(
                                when {
                                    prog?.error != null -> prog.error!!
                                    prog != null -> "Downloading ${mb(prog.doneBytes)} of ${mb(prog.totalBytes)} (${prog.percent}%)"
                                    inst != null -> "On this phone · ${mb(inst.bytes)}" + (if (inst.built.isNotEmpty()) " · map of ${inst.built}" else "") +
                                        if (newer) " · update available" else ""
                                    else -> "${mb(r!!.totalBytes)}" + if (r.built.isNotEmpty()) " · map of ${r.built}" else ""
                                },
                                color = if (prog?.error != null || newer) Sky.warn else Sky.dim, fontSize = 13.sp,
                            )
                            if (prog != null && prog.error == null) LinearProgressIndicator(progress = { prog.percent / 100f },
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                            // the pack's satellite map: saved separately from MapTiler (packs have the map only)
                            val ps = packSats.firstOrNull { it.name == OfflineMaps.packSatName(id) }
                            if (inst != null) Text(
                                when {
                                    ps?.complete == true -> "🛰 Satellite map saved · ${mb(ps.bytes)}"
                                    ps != null -> "🛰 Satellite map ${ps.percent}%" + if (jobs.none { it.name == ps.name && it.error == null }) " · incomplete" else ""
                                    !hasKey -> "🛰 Satellite map: needs your MapTiler key (Settings → Map)"
                                    else -> "🛰 No satellite map saved (+${OfflineArea.satEstimateMb(inst.box, OfflineMaps.SAT_MAX.toInt()).toInt()} MB)"
                                }, color = Sky.dim, fontSize = 13.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                val box = inst?.box ?: r?.box
                                if (box != null) TextButton(onClick = { onShowOnMap(box) }) { Icon(Icons.Filled.Map, null); Spacer(Modifier.width(4.dp)); Text("Show") }
                                if (r != null && (prog == null || prog.error != null) && (inst == null || newer || prog?.error != null))
                                    TextButton(onClick = { PackStore.install(ctx, r) }) {
                                        Icon(Icons.Filled.Download, null); Spacer(Modifier.width(4.dp))
                                        Text(if (inst != null) "Update" else if (prog?.error != null) "Continue" else "Download")
                                    }
                                val psRun = ps != null && jobs.any { it.name == ps.name && it.error == null }
                                if (inst != null && hasKey && ps?.complete != true && !psRun)
                                    TextButton(onClick = { OfflineMaps.addPackSatellite(ctx, id, inst.box) }) { Text(if (ps == null) "＋ Satellite" else "Resume satellite") }
                                if (inst != null || prog != null) TextButton(onClick = {
                                    if (inst != null) packToDelete = inst else PackStore.delete(ctx, id)
                                }) { Icon(Icons.Filled.Delete, null); Spacer(Modifier.width(4.dp)); Text(if (inst != null) "Delete" else "Cancel") }
                            }
                        }
                    }
                }
            }
            // ---- running downloads
            items(jobs, key = { "job-" + it.name }) { j ->
                Card {
                    Text(j.text, color = if (j.error != null) Sky.warn else Sky.text, fontSize = 14.sp)
                    if (j.error == null) {
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { j.mapPercent / 100f }, modifier = Modifier.fillMaxWidth())
                    } else TextButton(onClick = { OfflineMaps.dismissJob(j.name) }) { Text("Dismiss") }
                }
            }
            // ---- new download
            item {
                Card {
                    Text("Download", color = Sky.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Around me", color = Sky.dim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    // the distance all round you: 5 km saves a 10 × 10 km square (quick, e.g. a site's satellite map)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (km in listOf(5, 10, 25, 50, 100)) {
                            OutlinedButton(enabled = here != null, onClick = {
                                val b = OfflineArea.around(here!!.first, here.second, km.toDouble())
                                plan = Planned(b, OfflineArea.name(b, waypoints))
                            }) { Text("$km km") }
                        }
                    }
                    if (here == null) Text("Needs a GPS position", color = Sky.dim, fontSize = 12.sp)
                    task?.let { t ->
                        OfflineArea.forTask(t)?.let { b ->
                            OutlinedButton(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), onClick = {
                                plan = Planned(b, "Task ${taskName ?: ""}".trim())
                            }) { Text("Active task + 20 km  (≈ ${OfflineArea.estimateMb(b).toInt()} MB)") }
                        }
                    }
                    visible?.let { b ->
                        OutlinedButton(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), onClick = {
                            plan = Planned(b, OfflineArea.name(b, waypoints))
                        }) { Text("Area shown on the map  (${b.widthKm.toInt()} × ${b.heightKm.toInt()} km)") }
                    }
                    Text("Saves the SkyNav map with relief and terrain heights (for AGL), and the satellite map if you tick it (needs your MapTiler key). Topo and Streets need internet.",
                        color = Sky.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
            // ---- saved areas
            if (areas.isNotEmpty()) item {
                Text("Saved areas", color = Sky.text, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(top = 4.dp))
            }
            items(areas, key = { it.id }) { a ->
                val running = jobs.any { it.regionId == a.id && it.error == null }
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (a.complete) Icon(Icons.Filled.CheckCircle, null, tint = Sky.climb, modifier = Modifier.padding(end = 6.dp))
                        Text(a.name, color = Sky.text, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        if (here != null && a.box.contains(here.first, here.second))
                            Icon(Icons.Filled.MyLocation, "You are inside", tint = Sky.accent)
                    }
                    Text(
                        "${a.box.widthKm.toInt()} × ${a.box.heightKm.toInt()} km · ${mb(a.totalBytes)} · " +
                            (if (a.satId != null) "🛰 satellite" + (if (a.satComplete) "" else " ${a.satPercent}%") + " · " else "") +
                            (if (a.savedMs > 0) date(a.savedMs) else "") +
                            if (a.complete) "" else if (running) " · downloading ${a.percent}%" else " · incomplete (${a.percent}%)",
                        color = if (a.complete || running) Sky.dim else Sky.warn, fontSize = 13.sp,
                    )
                    if (a.satId == null && !hasKey) Text("🛰 Satellite map: needs your MapTiler key (Settings → Map)", color = Sky.dim, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { onShowOnMap(a.box) }) { Icon(Icons.Filled.Map, null); Spacer(Modifier.width(4.dp)); Text("Show") }
                        TextButton(enabled = !running, onClick = { OfflineMaps.resumeOrUpdate(ctx, a) }) {
                            Icon(Icons.Filled.Refresh, null); Spacer(Modifier.width(4.dp)); Text(if (a.complete) "Update" else "Resume")
                        }
                        if (a.satId == null && hasKey) TextButton(enabled = !running, onClick = { OfflineMaps.addSatellite(ctx, a) }) { Text("＋ Satellite") }
                        TextButton(onClick = { toDelete = a }) { Icon(Icons.Filled.Delete, null); Spacer(Modifier.width(4.dp)); Text("Delete") }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    plan?.let { p ->
        val satMb = OfflineArea.satEstimateMb(p.box, OfflineMaps.SAT_MAX.toInt()).toInt()
        val est = OfflineArea.estimateMb(p.box).toInt() + if (withSat && hasKey) satMb else 0
        val big = est > 150
        AlertDialog(
            onDismissRequest = { plan = null },
            title = { Text("Download ${p.name}?") },
            text = {
                Column {
                    Text("${p.box.widthKm.toInt()} × ${p.box.heightKm.toInt()} km · about $est MB" +
                        (if (big) "\n\nLarge download – Wi-Fi recommended." else "") +
                        "\n\nYou can keep using the app while it downloads.")
                    // the satellite map too: from MapTiler with your own key (its tiles count to your free monthly limit)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        androidx.compose.material3.Checkbox(withSat && hasKey, { withSat = it; app.settings.offlineSatellite = it }, enabled = hasKey)
                        Column {
                            Text("Satellite map too  (+$satMb MB)", color = if (hasKey) Sky.text else Sky.dim)
                            Text(if (hasKey) "About ${OfflineArea.satTiles(p.box, OfflineMaps.SAT_MAX.toInt())} MapTiler tiles from your free 100,000 a month"
                                else "Needs a MapTiler key: Settings → Map", color = Sky.dim, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { OfflineMaps.download(ctx, p.box, p.name, withSat && hasKey); plan = null }) { Text("Download") } },
            dismissButton = { TextButton(onClick = { plan = null }) { Text("Cancel") } },
        )
    }
    packToDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { packToDelete = null },
            title = { Text("Delete ${p.name}?") },
            text = { Text("Frees ${mb(p.bytes)}. You can download it again any time.") },
            confirmButton = { TextButton(onClick = { OfflineMaps.deletePackSatellite(ctx, p.id); PackStore.delete(ctx, p.id); packToDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { packToDelete = null }) { Text("Cancel") } },
        )
    }
    toDelete?.let { a ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete ${a.name}?") },
            text = { Text("Frees about ${mb(a.totalBytes)}" + (if (a.satId != null) " (with its satellite map)" else "") + ". Terrain heights are kept (they're shared between areas and small).") },
            confirmButton = { TextButton(onClick = { OfflineMaps.delete(ctx, a); toDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Sky.panelSolid, RoundedCornerShape(14.dp)).padding(14.dp)) { content() }
}

private fun mb(bytes: Long): String = when {
    bytes <= 0 -> "0 MB"
    bytes < 1_048_576 -> "<1 MB"
    bytes < 1_073_741_824 -> "${bytes / 1_048_576} MB"
    else -> String.format(Locale.US, "%.1f GB", bytes / 1_073_741_824.0)
}

private fun date(ms: Long) = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(ms))
