package com.skynav.ui.flights

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.skynav.SkyNavApp
import com.skynav.data.FlightEntity
import com.skynav.ui.Fmt
import com.skynav.ui.Sky
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FlightsScreen(onBack: () -> Unit, onOpen: (FlightEntity) -> Unit = {}) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as SkyNavApp
    val flightsFlow = remember { app.db.flights().all() }
    val flights by flightsFlow.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var toDelete by remember { mutableStateOf<FlightEntity?>(null) }
    val compCode = remember { com.skynav.data.CompClient.clean(app.settings.compCode) }
    var sending by remember { mutableStateOf<String?>(null) }
    var sentTick by remember { mutableStateOf(0) }
    var xcFlight by remember { mutableStateOf<FlightEntity?>(null) }
    var xcClaimed by remember { mutableStateOf<FlightEntity?>(null) }
    var showCheck by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf<String?>(null) }
    if (showCheck) ForecastCheckDialog(flights) { showCheck = false }

    Column(Modifier.fillMaxSize().background(Sky.bg).safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Sky.text) }
            Text("Tracklogs", color = Sky.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("  ${flights.size}", color = Sky.dim, fontSize = 16.sp)
            Spacer(Modifier.weight(1f))
            if (flights.isNotEmpty()) androidx.compose.material3.TextButton({ showCheck = true }) { Text("Forecast check", color = Sky.accent) }
        }
        if (flights.isEmpty()) {
            Text(
                "No flights yet. Recording starts by itself when you take off. To test on the ground: ☰ → Start flight manually, walk for a minute, then ☰ → End flight now.",
                color = Sky.dim, modifier = Modifier.padding(24.dp),
            )
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(flights, key = { it.id }) { f ->
                FlightCard(
                    f,
                    onOpen = { onOpen(f) },
                    onShare = { shareIgc(ctx, f) },
                    onDownload = { downloadIgc(ctx, f) },
                    onUpload = {
                        val claimed = com.skynav.data.XContestClient.claimedUrl(ctx, f.igcFile)
                        when {
                            claimed != null -> xcClaimed = f
                            com.skynav.data.XContestClient.available -> xcFlight = f
                            else -> uploadToXContest(ctx, f)
                        }
                    },
                    xcClaimed = sentTick.let { com.skynav.data.XContestClient.claimedUrl(ctx, f.igcFile) != null },
                    onDelete = { toDelete = f },
                    // the flight on the web with the pilots who took off from the same place that day (sent first if needed)
                    buddiesBusy = opening == f.igcFile,
                    onBuddies = {
                        if (opening == null) {
                            if (app.settings.flightArchive == "off") {
                                Toast.makeText(ctx, "Flight archive is Off: turn it on in Settings → Flight archive to compare with others", Toast.LENGTH_LONG).show()
                            } else {
                                opening = f.igcFile
                                scope.launch(Dispatchers.IO) {
                                    val fid = com.skynav.data.ArchiveClient.fidOf(ctx, f.igcFile)
                                        ?: com.skynav.data.ArchiveClient.upload(ctx, igcFile(ctx, f), f.takeoffTimeMs).getOrNull()
                                    val url = fid?.let { com.skynav.data.ArchiveClient.openUrl(ctx, "/replay?f=$it").getOrNull() }
                                    withContext(Dispatchers.Main) {
                                        opening = null
                                        if (url != null) runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                        else Toast.makeText(ctx, "Couldn't reach the SkyNav server. Try again with a connection.", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        }
                    },
                    // competition: send (or re-send) this flight to the comp in Settings
                    comp = if (compCode.length != 6) null else {
                        sentTick.let { if (sending == f.igcFile) "…" else if (com.skynav.data.CompClient.sentTo(ctx, f.igcFile) == compCode) "✓" else "" }
                    },
                    onComp = {
                        if (sending == null) {
                            sending = f.igcFile
                            scope.launch(Dispatchers.IO) {
                                val r = com.skynav.data.CompClient.send(ctx, compCode, igcFile(ctx, f))
                                withContext(Dispatchers.Main) {
                                    sending = null; sentTick++
                                    Toast.makeText(ctx, r.fold({ it }, { "Not sent: ${it.message}" }), Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    },
                )
            }
        }
    }

    // already claimed: open it, or claim again (e.g. after deleting it on XContest)
    xcClaimed?.let { f ->
        val url = com.skynav.data.XContestClient.claimedUrl(ctx, f.igcFile)
        AlertDialog(
            onDismissRequest = { xcClaimed = null },
            title = { Text("Already on XContest") },
            text = { Text("This flight was claimed on XContest. If you deleted it there, claim it again.") },
            confirmButton = {
                TextButton(onClick = {
                    xcClaimed = null
                    url?.let { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }) { Text("Open flight") }
            },
            dismissButton = {
                TextButton(onClick = {
                    xcClaimed = null
                    com.skynav.data.XContestClient.forgetClaim(ctx, f.igcFile); sentTick++
                    xcFlight = f
                }) { Text("Claim again") }
            },
        )
    }
    xcFlight?.let { f ->
        XContestDialog(igcFile(ctx, f), app.settings.gliderType) { xcFlight = null; sentTick++ }
    }
    toDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete flight?") },
            text = { Text("The flight and its IGC file will be permanently deleted from this phone" +
                (if (com.skynav.data.ArchiveClient.fidOf(ctx, f.igcFile) != null) ", and from My flights on the SkyNav server" else "") + ". This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    scope.launch(Dispatchers.IO) {
                        runCatching { com.skynav.data.ArchiveClient.delete(ctx, f.igcFile) }
                        igcFile(ctx, f).delete()
                        app.db.flights().delete(f)
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlightCard(
    f: FlightEntity, onOpen: () -> Unit, onShare: () -> Unit, onUpload: () -> Unit, onDelete: () -> Unit,
    onDownload: () -> Unit = {},
    comp: String? = null, onComp: () -> Unit = {}, xcClaimed: Boolean = false,
    buddiesBusy: Boolean = false, onBuddies: () -> Unit = {},
) {
    val date = remember(f.takeoffTimeMs) {
        SimpleDateFormat("EEE d MMM yyyy · HH:mm", Locale.getDefault()).format(Date(f.takeoffTimeMs))
    }
    Column(Modifier.fillMaxWidth().background(Sky.panelSolid, RoundedCornerShape(14.dp)).clickable(onClick = onOpen).padding(14.dp)) {
        Text(date, color = Sky.text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Stat("Time", Fmt.hms(f.durationSec))
            Stat("Max alt", "${Fmt.alt(f.maxAltitude)} ${Fmt.altU}")
            Stat("Dist", "${Fmt.distStr(f.maxDistanceKm * 1000)}")
            Stat("Climb", "${Fmt.vario(f.maxClimb)}")
        }
        // the flight's shape, coloured by climb like the replay (tap: open the replay)
        TrackPreview(f, Modifier.fillMaxWidth().height(120.dp).padding(top = 10.dp))
        // symbols only (hold one for its name): comp, Air buddies, XContest, Share, Download, Delete
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (comp != null) Act(if (comp == "✓") "Sent to the competition" else "Send to the competition", onComp) {
                Icon(Icons.Filled.EmojiEvents, null, tint = if (comp == "✓") Sky.climb else Sky.accent)
            }
            Act(if (buddiesBusy) "Opening Air buddies…" else "Air buddies: pilots who flew from the same place that day", onBuddies) {
                if (buddiesBusy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Sky.accent)
                else Icon(Icons.Filled.Groups, null, tint = Sky.accent)
            }
            Act(if (xcClaimed) "On XContest (claimed)" else "Upload to XContest", onUpload) { XcGlyph(xcClaimed) }
            Act("Share the IGC file", onShare) { Icon(Icons.Filled.Share, null, tint = Sky.accent) }
            Act("Save the IGC file to Downloads", onDownload) { Icon(Icons.Filled.Download, null, tint = Sky.accent) }
            Act("Delete", onDelete) { Icon(Icons.Filled.Delete, null, tint = Sky.dim) }
        }
    }
}

/** A round touch target with a symbol; holding it says what it does. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Act(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    Box(
        Modifier.size(46.dp).clip(CircleShape)
            .combinedClickable(onClickLabel = label, onClick = onClick,
                onLongClick = { Toast.makeText(ctx, label, Toast.LENGTH_SHORT).show() })
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** XContest as a small "XC" tag (letters, not their logo); green with a tick once the flight is claimed there. */
@Composable
private fun XcGlyph(claimed: Boolean) {
    val c = if (claimed) Sky.climb else Sky.accent
    Box(contentAlignment = Alignment.Center) {
        Box(Modifier.border(2.dp, c, RoundedCornerShape(5.dp)).padding(horizontal = 4.dp, vertical = 1.dp)) {
            Text("XC", color = c, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)
        }
        if (claimed) Text("✓", color = Sky.bg, fontSize = 9.sp, fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp).background(c, CircleShape).padding(horizontal = 3.dp))
    }
}

/** The track's shape (north up), coloured by climb; read from the IGC once and kept for the list. */
@Composable
private fun TrackPreview(f: FlightEntity, modifier: Modifier) {
    val ctx = LocalContext.current
    var pv by remember(f.igcFile) { mutableStateOf(Previews.cache.get(f.igcFile)) }
    LaunchedEffect(f.igcFile) {
        if (pv == null) pv = withContext(Dispatchers.IO) { Previews.make(File(File(ctx.filesDir, "igc"), f.igcFile)) }
    }
    val p = pv
    Box(modifier.background(Sky.bg.copy(alpha = 0.5f), RoundedCornerShape(10.dp))) {
        if (p == null || p.x.size < 2) return@Box
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val w = size.width; val h = size.height
            val sc = minOf(w / p.spanX, h / p.spanY)
            val ox = (w - p.spanX * sc) / 2; val oy = (h - p.spanY * sc) / 2
            fun o(i: Int) = androidx.compose.ui.geometry.Offset(ox + p.x[i] * sc, oy + (p.spanY - p.y[i]) * sc)
            for (i in 1 until p.x.size) drawLine(liftColor(p.v[i].toDouble()), o(i - 1), o(i), 2.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawCircle(androidx.compose.ui.graphics.Color(0xFF2FCB5C), 4.dp.toPx(), o(0))
            drawCircle(androidx.compose.ui.graphics.Color(0xFFE8231A), 4.dp.toPx(), o(p.x.lastIndex))
        }
    }
}

/** Track previews for the list: at most ~400 points each, in metres east / north of the south-west corner. */
private object Previews {
    class Pv(val x: FloatArray, val y: FloatArray, val v: FloatArray, val spanX: Float, val spanY: Float)
    val cache = android.util.LruCache<String, Pv>(80)
    fun make(file: File): Pv? = runCatching {
        val t = com.skynav.core.IgcReader.parse(file.readText())
        if (t.points.size < 2) return@runCatching null
        val climb = t.climbRates()
        val step = maxOf(1, t.points.size / 400)
        val idx = (t.points.indices step step).toMutableList().apply { if (last() != t.points.lastIndex) add(t.points.lastIndex) }
        val lat0 = t.points.minOf { it.lat }; val lon0 = t.points.minOf { it.lon }
        val kx = 111_320.0 * kotlin.math.cos(Math.toRadians(lat0)); val ky = 110_540.0
        val x = FloatArray(idx.size) { ((t.points[idx[it]].lon - lon0) * kx).toFloat() }
        val y = FloatArray(idx.size) { ((t.points[idx[it]].lat - lat0) * ky).toFloat() }
        val v = FloatArray(idx.size) { climb[idx[it]].toFloat() }
        Pv(x, y, v, (x.maxOrNull() ?: 1f).coerceAtLeast(50f), (y.maxOrNull() ?: 1f).coerceAtLeast(50f))
    }.getOrNull()?.also { cache.put(file.name, it) }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(label, color = Sky.dim, fontSize = 11.sp)
        Text(value, color = Sky.text, fontSize = 15.sp, fontFamily = FontFamily.Monospace)
    }
}

private fun igcFile(ctx: Context, f: FlightEntity) = File(File(ctx.filesDir, "igc"), f.igcFile)

/** Share sheet: send the IGC to any app (email, WhatsApp, Drive, XCTrack, a web browser…). */
private fun shareIgc(ctx: Context, f: FlightEntity) {
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", igcFile(ctx, f))
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/octet-stream"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "Flight ${f.igcFile}")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ctx.startActivity(Intent.createChooser(send, "Share IGC").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Save the IGC into the phone's Downloads folder (Files app → Downloads). */
private fun downloadIgc(ctx: Context, f: FlightEntity) {
    val scope = (ctx.applicationContext as SkyNavApp).appScope
    scope.launch {
        val ok = copyToDownloads(ctx, igcFile(ctx, f))
        withContext(Dispatchers.Main) {
            Toast.makeText(ctx, if (ok) "Saved ${f.igcFile} to Downloads" else "Couldn't save to Downloads on this phone: use Share instead",
                Toast.LENGTH_LONG).show()
        }
    }
}

/**
 * XContest has no public upload API for third-party apps, so for now: copy the IGC into the
 * phone's Downloads folder and open XContest in the browser, where the pilot logs in and picks
 * the file. Replace this with a direct upload once XContest grants API access.
 */
private fun uploadToXContest(ctx: Context, f: FlightEntity) {
    val scope = (ctx.applicationContext as SkyNavApp).appScope
    scope.launch {
        val ok = copyToDownloads(ctx, igcFile(ctx, f))
        withContext(Dispatchers.Main) {
            Toast.makeText(
                ctx,
                if (ok) "Saved ${f.igcFile} to Downloads. Log in to XContest and add the flight from there."
                else "Use Share IGC to send the file to your browser.",
                Toast.LENGTH_LONG,
            ).show()
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.xcontest.org/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

private fun copyToDownloads(ctx: Context, src: File): Boolean {
    if (Build.VERSION.SDK_INT < 29 || !src.exists()) return false
    return runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, src.name)
            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        ctx.contentResolver.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out) } }
        true
    }.getOrDefault(false)
}


/**
 * Forecast check: for each flight, the Lift top the forecast gave (SkyNav's default model and ECMWF) at the place and
 * hour you were highest, next to how high you got; averages over flights of 20 min or more. Worked out once per flight
 * (needs the internet the first time), newest flights first.
 */
@Composable
private fun ForecastCheckDialog(flights: List<FlightEntity>, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val res = remember { androidx.compose.runtime.mutableStateMapOf<Long, com.skynav.data.ForecastCheckStore.Entry>() }
    var busy by remember { mutableStateOf(true) }
    val list = remember(flights) { flights.sortedByDescending { it.takeoffTimeMs }.take(60) }
    LaunchedEffect(list) {
        list.forEach { f -> com.skynav.data.ForecastCheckStore.cached(ctx, f.id)?.let { res[f.id] = it } }
        list.forEach { f -> com.skynav.data.ForecastCheckStore.get(ctx, f)?.let { res[f.id] = it } }
        busy = false
    }
    fun d(x: Double?, flown: Double) = x?.let { val v = it - flown; (if (v >= 0) "+" else "−") + Fmt.alt(kotlin.math.abs(v)) } ?: "–"
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.9f).background(Sky.panelSolid, RoundedCornerShape(16.dp)).padding(16.dp)) {
            Text("Forecast check: Lift top", color = Sky.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("What the forecast gave for the top of lift, at the place and hour you were highest, minus how high you got. " +
                "+ = the forecast was higher. You may not have reached the top (left early, airspace, a low day), so a small + is normal: " +
                "what matters is which model is closer, and steadier, over many flights.", color = Sky.dim, fontSize = 12.sp)
            val long = list.filter { it.durationSec >= com.skynav.core.ForecastCheck.MIN_FLIGHT_S }
            fun st(m: (com.skynav.data.ForecastCheckStore.Entry) -> com.skynav.data.ForecastCheckStore.Model?) =
                com.skynav.core.ForecastCheck.stats(long.map { f -> res[f.id]?.let { e -> m(e)?.top?.let { it - e.flown } } })
            val se = st { it.ecmwf }; val sg = st { it.gfs }; val si = st { it.icon }
            Spacer(Modifier.height(10.dp))
            @Composable fun sum(name: String, s: com.skynav.core.ForecastCheck.Stats?) = Text(
                if (s == null) "$name: no flights yet" else
                    "$name: on average ${if (s.mean >= 0) "+" else "−"}${Fmt.alt(kotlin.math.abs(s.mean))} ${Fmt.altU}, off by ${Fmt.alt(s.meanAbs)} ${Fmt.altU} (${s.n} flights)",
                color = Sky.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            sum("ECMWF", se); sum("GFS", sg); sum("ICON", si)
            Text("ECMWF = SkyNav's forecast over India (and Windy's default); ICON: its cloudbase (it gives no boundary layer).",
                color = Sky.dim, fontSize = 11.sp)
            if (busy) Text("Fetching the forecasts of your flights…", color = Sky.dim, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Row { listOf("Flight" to 1.2f, "You" to 0.7f, "ECMWF" to 1f, "GFS" to 1f, "ICON" to 1f).forEach { (h, w) ->
                Text(h, color = Sky.dim, fontSize = 12.sp, modifier = Modifier.weight(w)) } }
            LazyColumn(Modifier.weight(1f)) {
                items(list, key = { it.id }) { f ->
                    val e = res[f.id]
                    Row(Modifier.padding(vertical = 4.dp)) {
                        Text(java.text.SimpleDateFormat("d MMM yy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(f.takeoffTimeMs)) +
                            if (f.durationSec < com.skynav.core.ForecastCheck.MIN_FLIGHT_S) " (short)" else "",
                            color = Sky.text, fontSize = 12.sp, modifier = Modifier.weight(1.2f))
                        Text(Fmt.alt(f.maxAltitude), color = Sky.text, fontSize = 12.sp, modifier = Modifier.weight(0.7f))
                        // each model: its top, and below it the difference from your highest point
                        for (m in listOf(e?.ecmwf, e?.gfs, e?.icon)) Text(m?.top?.let { "${Fmt.alt(it)}\n${d(it, e!!.flown)}" } ?: "–",
                            color = Sky.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
            androidx.compose.material3.TextButton(onClose, Modifier.align(Alignment.End)) { Text("Close", color = Sky.accent) }
        }
    }
}
