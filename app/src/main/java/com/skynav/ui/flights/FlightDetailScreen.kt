package com.skynav.ui.flights

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.skynav.SkyNavApp
import com.skynav.core.IgcReader
import com.skynav.core.IgcTrack
import com.skynav.core.FlightInsights
import androidx.compose.ui.graphics.drawscope.rotate
import com.skynav.core.ReplayWind
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.skynav.data.FlightEntity
import com.skynav.ui.Fmt
import com.skynav.ui.Sky
import com.skynav.ui.fly.LIFT_COLORS
import com.skynav.ui.fly.SkyNavStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.color
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.interpolate
import org.maplibre.android.style.expressions.Expression.linear
import org.maplibre.android.style.expressions.Expression.stop
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconRotate
import org.maplibre.android.style.layers.PropertyFactory.iconRotationAlignment
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One saved flight: track on the map coloured by lift (red = strong lift … blue = strong sink) and its stats. */
@Composable
fun FlightDetailScreen(flight: FlightEntity, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as SkyNavApp
    var track by remember { mutableStateOf<IgcTrack?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(flight.id) {
        withContext(Dispatchers.IO) {
            runCatching { IgcReader.parse(File(File(ctx.filesDir, "igc"), flight.igcFile).readText()) }
                .onSuccess { track = it }.onFailure { error = "Couldn't read the track file" }
        }
    }

    Column(Modifier.fillMaxSize().background(Sky.bg).safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Sky.text) }
            Column {
                Text(SimpleDateFormat("EEE d MMM yyyy · HH:mm", Locale.getDefault()).format(Date(flight.takeoffTimeMs)),
                    color = Sky.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("${track?.points?.size ?: 0} points recorded", color = Sky.dim, fontSize = 12.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Stat("Time", Fmt.hms(flight.durationSec))
            Stat("Max alt", "${Fmt.alt(flight.maxAltitude)} ${Fmt.altU}")
            Stat("From TO", "${Fmt.distStr(flight.maxDistanceKm * 1000)}")
            Stat("Track", "${Fmt.distStr(flight.trackLengthKm * 1000)}")
            Stat("Best climb", Fmt.vario(flight.maxClimb))
        }
        // Forecast check: what the forecast gave for the top of lift where and when you were highest
        var fc by remember(flight.id) { mutableStateOf(com.skynav.data.ForecastCheckStore.cached(ctx, flight.id)) }
        LaunchedEffect(flight.id) { com.skynav.data.ForecastCheckStore.get(ctx, flight)?.let { fc = it } }
        fc?.let { e ->
            fun one(name: String, m: com.skynav.data.ForecastCheckStore.Model?) = m?.top?.let { v -> val dv = v - e.flown
                "$name ${Fmt.alt(v)} (${if (dv >= 0) "+" else "−"}${Fmt.alt(kotlin.math.abs(dv))})" }
            val parts = listOfNotNull(one("ECMWF", e.ecmwf), one("GFS", e.gfs), one("ICON", e.icon))
            if (parts.isNotEmpty()) Text("Forecast lift top ${Fmt.altU}: " + parts.joinToString(" · ") + " · you ${Fmt.alt(e.flown)}",
                color = Sky.dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp))
        }
        val t = track
        // Replay: the position shown on the map and the height graph (index into the track points)
        var pos by remember(t) { mutableIntStateOf(0) }
        val r = remember(t) { t?.takeIf { it.points.size >= 2 }?.let { ReplayData(it) } }
        // wind along the flight (the app's own method: circles and turns), ground under the track, insights
        var winds by remember(t) { mutableStateOf<List<ReplayWind.At>>(emptyList()) }
        var ground by remember(t) { mutableStateOf<FloatArray?>(null) }
        var insights by remember(t) { mutableStateOf<FlightInsights.Result?>(null) }
        LaunchedEffect(r) {
            val rr = r ?: return@LaunchedEffect
            withContext(Dispatchers.Default) {
                winds = ReplayWind.along(rr.t)
                insights = FlightInsights.analyse(rr.t)
            }
            groundProfile(app, rr) { ground = it }
        }
        var bearing by remember { mutableStateOf(0f) }
        val screenH = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
        Box(Modifier.fillMaxWidth().height((screenH * 0.44f).dp).padding(8.dp).background(Sky.panelSolid, RoundedCornerShape(12.dp))) {
            if (r != null) {
                TrackMap(r, app.settings.maptilerKey, pos, Modifier.fillMaxSize()) { bearing = it }
                ReplayWind.at(winds, r.times[pos.coerceIn(0, r.times.lastIndex)])?.let { (w, _) ->
                    MovableWindArrow(w, bearing, app.settings)
                }
            } else Text(error ?: if (t == null) "Loading…" else "This flight has too few points to draw.",
                color = Sky.dim, modifier = Modifier.align(Alignment.Center))
        }
        if (r != null) Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            ReplayPanel(r, pos, ground) { pos = it }
            InsightsCard(insights) { ms -> pos = r.indexAt(ms) }
        }
    }
}

/** A flight prepared for the replay: heights, times, climb (±5 s), ground speed (±3 s) and heading per point. */
internal class ReplayData(val t: IgcTrack) {
    val n = t.points.size
    private val usePressure = t.points.any { it.pressureAlt != 0 }
    val alts = IntArray(n) { i -> t.points[i].let { if (usePressure) it.pressureAlt else it.gpsAlt } }
    val times = LongArray(n) { t.points[it].timeMs }
    val climb: DoubleArray = t.climbRates()
    val gs = DoubleArray(n)
    val heading = DoubleArray(n)
    init {
        var j0 = 0; var j1 = 0; var lastH = 0.0
        for (i in 0 until n) {
            while (times[j0] < times[i] - 3000) j0++
            while (j1 + 1 < n && times[j1 + 1] <= times[i] + 3000) j1++
            val a = t.points[j0]; val b = t.points[j1]
            val dt = (times[j1] - times[j0]) / 1000.0
            val d = com.skynav.core.Geo.distance(a.lat, a.lon, b.lat, b.lon)
            gs[i] = if (dt > 0) d / dt else 0.0
            // heading from the fixes 2 either side; standing still keeps the last one
            val p0 = t.points[maxOf(0, i - 2)]; val p1 = t.points[minOf(n - 1, i + 2)]
            if (com.skynav.core.Geo.distance(p0.lat, p0.lon, p1.lat, p1.lon) > 3) lastH = com.skynav.core.Geo.bearing(p0.lat, p0.lon, p1.lat, p1.lon)
            heading[i] = lastH
        }
    }
    fun indexAt(ms: Long): Int {
        var k = java.util.Arrays.binarySearch(times, ms)
        if (k < 0) k = (-k - 2).coerceIn(0, times.lastIndex)
        return k
    }
    /** The points the height chart's terrain is drawn at (about 500 along the flight). */
    val groundIdx: IntArray = run { val step = maxOf(1, n / 500); (0 until n step step).toList().plus(n - 1).distinct().toIntArray() }
}

/**
 * Ground height under the track at [ReplayData.groundIdx], from the app's elevation tiles (region packs and areas
 * flown before are on the phone; others download in the background): reported as it fills, for up to ~20 s.
 */
private suspend fun groundProfile(app: SkyNavApp, r: ReplayData, onUpdate: (FloatArray) -> Unit) = withContext(Dispatchers.Default) {
    val out = FloatArray(r.groundIdx.size) { Float.NaN }
    repeat(80) {
        var missing = 0; var got = false
        for (k in r.groundIdx.indices) if (out[k].isNaN()) {
            val p = r.t.points[r.groundIdx[k]]
            val v = app.terrain.at(p.lat, p.lon)
            if (v != null) { out[k] = v.toFloat(); got = true } else missing++
        }
        if (got) onUpdate(out.copyOf())
        if (missing == 0) return@withContext
        kotlinx.coroutines.delay(250)
    }
}

/** Height, height above the ground (once known), climb and ground speed at this moment, under the replay's time. */
@Composable
private fun PilotNumbers(r: ReplayData, pos: Int, ground: FloatArray?) {
    val i = pos.coerceIn(0, r.n - 1)
    val g = ground?.let { gr ->
        var k = java.util.Arrays.binarySearch(r.groundIdx, i); if (k < 0) k = (-k - 2).coerceIn(0, gr.lastIndex)
        gr[k].takeIf { !it.isNaN() }
    }
    val v = r.climb[i]
    @Composable fun cell(label: String, value: String, color: Color = Sky.text, modifier: Modifier) = Column(modifier) {
        Text(label, color = Sky.dim, fontSize = 11.sp)
        Text(value, color = color, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 4.dp)) {
        cell("Height", "${Fmt.alt(r.alts[i].toDouble())} ${Fmt.altU}", modifier = Modifier.weight(1f))
        cell("AGL", g?.let { "${Fmt.alt(r.alts[i] - it.toDouble())} ${Fmt.altU}" } ?: "–", modifier = Modifier.weight(1f))
        cell("Vario", "${Fmt.vario(v)} ${Fmt.varioU}", if (v >= 0.2) Sky.climb else if (v <= -1.5) Color(0xFF5A8DEE) else Sky.text, Modifier.weight(1f))
        cell("Gnd speed", "${(r.gs[i] * 3.6).toInt()} km/h", modifier = Modifier.weight(1f))
    }
}

/**
 * Wind arrow on the replay map, as in flight: points where the wind blows to, turned with the map, with where it comes
 * from and how strong. The map pans and zooms under the fingers all the time, so the arrow moves only when selected:
 * tap it (orange outline); then dragging and pinching anywhere on the map move it and make arrow and text bigger or
 * smaller (both remembered), and the map stays still; tap it or the map, or leave it 8 s, to let go. Double-tap puts it back. Background 60% see-through.
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.MovableWindArrow(w: com.skynav.core.Wind, mapBearing: Float, settings: com.skynav.data.Settings) {
    var off by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var scale by remember { mutableStateOf(settings.replayWindScale.coerceIn(0.6f, 2.5f)) }
    var box by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }       // the map's size
    var me by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }        // the arrow's size
    var selected by remember { mutableStateOf(false) }
    var touchedAt by remember { mutableStateOf(0L) }
    // let go by itself after 8 s without a touch
    LaunchedEffect(selected, touchedAt) { if (selected) { kotlinx.coroutines.delay(8_000); selected = false } }
    // remembered as a share of the map's size, so it lands in the same place on any screen
    LaunchedEffect(box) { if (box.width > 0) off = androidx.compose.ui.geometry.Offset(settings.moveX("replay_wind") * box.width, settings.moveY("replay_wind") * box.height) }
    fun clamp(o: androidx.compose.ui.geometry.Offset) = androidx.compose.ui.geometry.Offset(
        o.x.coerceIn(-(box.width - me.width).coerceAtLeast(0).toFloat(), 0f), o.y.coerceIn(0f, (box.height - me.height).coerceAtLeast(0).toFloat()))
    fun save() { if (box.width > 0) settings.setMove("replay_wind", off.x / box.width, off.y / box.height); settings.replayWindScale = scale }
    androidx.compose.foundation.layout.Box(Modifier.matchParentSize().onSizeChanged { box = it })
    // selected: the whole map area moves and resizes the arrow (two fingers rarely both land on a small arrow), and
    // the map stays still; a tap on the map lets go
    if (selected) androidx.compose.foundation.layout.Box(Modifier.matchParentSize()
        .pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
                scale = (scale * zoom).coerceIn(0.6f, 2.5f)
                off = clamp(off + pan); touchedAt = System.currentTimeMillis(); save()
            }
        }
        .pointerInput(Unit) { detectTapGestures(onTap = { selected = false }) })
    val dirs = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    val from = dirs[(((w.fromDeg + 22.5) % 360) / 45).toInt()]
    Column(
        Modifier.align(Alignment.TopEnd).padding(8.dp)
            .offset { androidx.compose.ui.unit.IntOffset(off.x.toInt(), off.y.toInt()) }
            .onSizeChanged { me = it }
            .then(if (selected) Modifier.pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(0.6f, 2.5f)
                    off = clamp(off + pan); touchedAt = System.currentTimeMillis(); save()
                }
            } else Modifier)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { selected = !selected; touchedAt = System.currentTimeMillis() },
                    onDoubleTap = { off = androidx.compose.ui.geometry.Offset.Zero; scale = 1f; selected = false; save() },
                )
            }
            .background(Color(0x66101820), RoundedCornerShape((10 * scale).dp))
            .then(if (selected) Modifier.border(2.dp, Color(0xFFFFA000), RoundedCornerShape((10 * scale).dp)) else Modifier)
            .padding((6 * scale).dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size((44 * scale).dp)) {
            rotate((w.fromDeg + 180 - mapBearing).toFloat()) {
                val c = center; val L = size.minDimension * 0.42f
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(c.x, c.y - L); lineTo(c.x + L * 0.5f, c.y - L * 0.05f); lineTo(c.x + L * 0.18f, c.y - L * 0.05f)
                    lineTo(c.x + L * 0.18f, c.y + L); lineTo(c.x - L * 0.18f, c.y + L); lineTo(c.x - L * 0.18f, c.y - L * 0.05f)
                    lineTo(c.x - L * 0.5f, c.y - L * 0.05f); close()
                }
                drawPath(path, Color(0xFF8EE6CF))
                drawPath(path, Color(0xFF00594A), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx() * scale))
            }
        }
        Text("$from · ${(w.speed * 3.6).toInt()} km/h", color = Color.White, fontSize = (13 * scale).sp, fontWeight = FontWeight.Bold,
            style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 4f)))
    }
}

/** Flight insights under the height chart: the numbers, what went well and what to try next (▶ jumps there). */
@Composable
private fun InsightsCard(res: FlightInsights.Result?, onJump: (Long) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 12.dp)
        .background(Sky.panelSolid, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Text("Flight insights", color = Sky.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        if (res == null) { Text("Working it out…", color = Sky.dim, fontSize = 13.sp); return@Column }
        res.stats.forEach { (k, v) ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(k, color = Sky.dim, fontSize = 13.sp, modifier = Modifier.weight(0.45f))
                Text(v, color = Sky.text, fontSize = 13.sp, modifier = Modifier.weight(0.55f))
            }
        }
        @Composable fun list(title: String, items: List<FlightInsights.Finding>) {
            if (items.isEmpty()) return
            Text(title, color = Sky.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
            items.forEach { f ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)
                    .then(if (f.timeMs != null) Modifier.clickable { onJump(f.timeMs!!) } else Modifier)) {
                    Text("•", color = Sky.dim, fontSize = 14.sp, modifier = Modifier.padding(end = 6.dp))
                    Text(f.text + if (f.timeMs != null) "  ▶" else "", color = Sky.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                }
            }
        }
        list("✓ What went well", res.good)
        list("→ What to try next", res.tips)
        Text("▶ = tap to see that moment on the map and the chart.", color = Sky.dim, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

/**
 * Replay under the map: play / pause, speed, a height graph coloured by climb (the ground under you shaded in brown)
 * that you tap or drag to jump to any moment — also while it plays — and the time, height and climb at that moment.
 */
@Composable
private fun ReplayPanel(r: ReplayData, pos: Int, ground: FloatArray?, onPos: (Int) -> Unit) {
    val times = r.times
    var playing by remember(r) { mutableStateOf(false) }
    var speed by remember { mutableIntStateOf(30) }
    val latestPos by rememberUpdatedState(pos)
    LaunchedEffect(playing, speed, r) {
        if (!playing) return@LaunchedEffect
        if (latestPos >= times.lastIndex) onPos(0)
        var simT = times[latestPos.coerceIn(0, times.lastIndex)]
        var lastSet = latestPos
        while (playing) {
            kotlinx.coroutines.delay(100)
            // the chart was tapped or dragged (or an insight opened): carry on from there
            if (latestPos != lastSet) simT = times[latestPos.coerceIn(0, times.lastIndex)]
            simT += 100L * speed
            val i = r.indexAt(simT)
            if (i >= times.lastIndex) { onPos(times.lastIndex); playing = false; break }
            onPos(i); lastSet = i
        }
    }
    val i = pos.coerceIn(0, r.n - 1)
    val roomy = com.skynav.ui.fly.roomy()
    @Composable fun speedChips() = listOf(10, 30, 60, 120).forEach { sp ->
        FilterChip(selected = speed == sp, onClick = { speed = sp }, label = { Text("${sp}×", fontSize = 12.sp, maxLines = 1) },
            modifier = Modifier.padding(start = 4.dp))
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 8.dp)
        .background(Sky.panelSolid, RoundedCornerShape(12.dp)).padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { playing = !playing }) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play",
                    tint = Sky.accent, modifier = Modifier.size(32.dp))
            }
            Text(Fmt.duration((times[i] - times[0]) / 1000), color = Sky.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f))
            if (roomy) speedChips()
        }
        PilotNumbers(r, i, ground)
        // large system font / display size: speeds on their own row, or they squeeze the text to nothing
        if (!roomy) Row(Modifier.fillMaxWidth().padding(start = 8.dp)) { speedChips() }
        HeightGraph(r, ground, i, onPos, Modifier.fillMaxWidth().height(120.dp))
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("━ your height (colour = climb)", color = Sky.dim, fontSize = 10.sp)
            Text(if (ground == null) "terrain loading…" else "▆ ground below you", color = Color(0xFFA1887F), fontSize = 10.sp)
        }
    }
}

@Composable
private fun HeightGraph(r: ReplayData, ground: FloatArray?, pos: Int, onPos: (Int) -> Unit, modifier: Modifier) {
    val alts = r.alts; val times = r.times; val climb = r.climb
    val gMin = ground?.filter { !it.isNaN() }?.minOrNull()
    val lo = minOf(alts.minOrNull() ?: 0, gMin?.toInt() ?: Int.MAX_VALUE) - 20
    val hi = (alts.maxOrNull() ?: 1) + 20
    val t0 = times.first(); val span = (times.last() - t0).coerceAtLeast(1L)
    fun idxAt(x: Float, w: Float) = r.indexAt(t0 + (span * (x / w).coerceIn(0f, 1f)).toLong())
    Canvas(modifier
        .pointerInput(r) { detectTapGestures { o -> onPos(idxAt(o.x, size.width.toFloat())) } }
        .pointerInput(r) { detectHorizontalDragGestures { ch, _ -> ch.consume(); onPos(idxAt(ch.position.x, size.width.toFloat())) } }
    ) {
        val w = size.width; val h = size.height
        fun x(k: Int) = w * (times[k] - t0) / span.toFloat()
        fun y(a: Float) = h - h * (a - lo) / (hi - lo).toFloat()
        // the ground under the track: filled down to the bottom, so you see how close to the terrain you flew
        if (ground != null) {
            val path = androidx.compose.ui.graphics.Path(); var open = false
            for (k in r.groundIdx.indices) {
                val g = ground[k]; if (g.isNaN()) continue
                val px = x(r.groundIdx[k]); val py = y(g)
                if (!open) { path.moveTo(px, h); path.lineTo(px, py); open = true } else path.lineTo(px, py)
                if (k == r.groundIdx.lastIndex || ground[k + 1].isNaN()) { path.lineTo(px, h); path.close(); open = false }
            }
            drawPath(path, Color(0x99A1887F))
        }
        // one coloured segment per ~1 px column, coloured by climb like the track
        val stepK = maxOf(1, alts.size / w.toInt().coerceAtLeast(1))
        var k = stepK
        while (k < alts.size) {
            drawLine(liftColor(climb[k]), androidx.compose.ui.geometry.Offset(x(k - stepK), y(alts[k - stepK].toFloat())),
                androidx.compose.ui.geometry.Offset(x(k), y(alts[k].toFloat())), 2.5.dp.toPx())
            k += stepK
        }
        val cx = x(pos)
        drawLine(Color(0xFF222222), androidx.compose.ui.geometry.Offset(cx, 0f), androidx.compose.ui.geometry.Offset(cx, h), 1.5.dp.toPx())
        drawCircle(Color(0xFFE8231A), 5.dp.toPx(), androidx.compose.ui.geometry.Offset(cx, y(alts[pos].toFloat())))
    }
}

/** Same colours as the track on the map: blue sink … green zero … red strong lift. */
internal fun liftColor(v: Double): Color {
    val stops = doubleArrayOf(-3.0, -1.5, 0.0, 1.0, 2.0, 3.5)
    if (v <= stops[0]) return Color(LIFT_COLORS[0])
    for (j in 1 until stops.size) if (v <= stops[j]) {
        val f = ((v - stops[j - 1]) / (stops[j] - stops[j - 1])).toFloat()
        return androidx.compose.ui.graphics.lerp(Color(LIFT_COLORS[j - 1]), Color(LIFT_COLORS[j]), f)
    }
    return Color(LIFT_COLORS.last())
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(label, color = Sky.dim, fontSize = 11.sp)
        Text(value, color = Sky.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TrackMap(r: ReplayData, maptilerKey: String, pos: Int, modifier: Modifier, onBearing: (Float) -> Unit) {
    val t = r.t
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember { MapView(ctx).apply { onCreate(null) } }
    var style by remember { mutableStateOf<Style?>(null) }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }
    LaunchedEffect(t) {
        mapView.getMapAsync { m ->
            m.uiSettings.isLogoEnabled = false
            m.setStyle(Style.Builder().fromUri(SkyNavStyle.displayUrl(ctx, maptilerKey))) { s ->
                val climb = t.climbRates()
                val sb = StringBuilder("""{"type":"FeatureCollection","features":[""")
                for (i in 1 until t.points.size) {
                    val a = t.points[i - 1]; val b = t.points[i]
                    if (i > 1) sb.append(',')
                    sb.append(String.format(Locale.US,
                        """{"type":"Feature","properties":{"v":%.1f,"i":%d},"geometry":{"type":"LineString","coordinates":[[%.6f,%.6f],[%.6f,%.6f]]}}""",
                        climb[i], i, a.lon, a.lat, b.lon, b.lat))
                }
                sb.append("]}")
                // no simplification: each 1-s segment is its own feature, and when zoomed out MapLibre's default
                // tolerance dropped the short ones, leaving gaps in the track
                s.addSource(GeoJsonSource("trk", sb.toString(), org.maplibre.android.style.sources.GeoJsonOptions().withTolerance(0f)))
                s.addLayer(LineLayer("trk-line", "trk").withProperties(
                    lineWidth(4f), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
                    lineColor(interpolate(linear(), get("v"),
                        stop(-3, color(LIFT_COLORS[0])), stop(-1.5, color(LIFT_COLORS[1])), stop(0, color(LIFT_COLORS[2])),
                        stop(1, color(LIFT_COLORS[3])), stop(2, color(LIFT_COLORS[4])), stop(3.5, color(LIFT_COLORS[5])))),
                ))
                // takeoff (green) and landing (red) markers
                val first = t.points.first(); val last = t.points.last()
                s.addSource(GeoJsonSource("ends", String.format(Locale.US,
                    """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{"c":"#2fcb5c"},"geometry":{"type":"Point","coordinates":[%.6f,%.6f]}},{"type":"Feature","properties":{"c":"#e8231a"},"geometry":{"type":"Point","coordinates":[%.6f,%.6f]}}]}""",
                    first.lon, first.lat, last.lon, last.lat)))
                s.addLayer(CircleLayer("ends", "ends").withProperties(
                    circleRadius(7f), circleColor(get("c")), circleStrokeColor(0xFFFFFFFF.toInt()), circleStrokeWidth(2.5f)))
                // replay position: a paraglider seen from above, turned to where it flies
                s.addImage("glider", gliderBitmap(ctx.resources.displayMetrics.density))
                s.addSource(GeoJsonSource("pos", gliderJson(first.lon, first.lat, r.heading[0])))
                s.addLayer(SymbolLayer("pos", "pos").withProperties(
                    iconImage("glider"), iconRotate(get("h")), iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    iconAllowOverlap(true), iconIgnorePlacement(true)))
                m.addOnCameraMoveListener { onBearing(m.cameraPosition.bearing.toFloat()) }
                style = s

                val b = LatLngBounds.Builder()
                t.points.forEach { b.include(LatLng(it.lat, it.lon)) }
                val bounds = b.build()
                // tiny walks: make sure the box isn't zero-size
                m.moveCamera(if (bounds.latitudeSpan < 1e-4 && bounds.longitudeSpan < 1e-4)
                    CameraUpdateFactory.newLatLngZoom(LatLng(first.lat, first.lon), 16.0)
                else CameraUpdateFactory.newLatLngBounds(bounds, 80))
            }
        }
    }
    LaunchedEffect(pos, style) {
        val s = style ?: return@LaunchedEffect
        val p = t.points[pos.coerceIn(0, t.points.lastIndex)]
        (s.getSource("pos") as? GeoJsonSource)?.setGeoJson(gliderJson(p.lon, p.lat, r.heading[pos.coerceIn(0, r.n - 1)]))
        // Replay draws the track as it is flown; at the start (before playing or scrubbing) the whole flight shows
        (s.getLayer("trk-line") as? LineLayer)?.setFilter(
            if (pos <= 0) org.maplibre.android.style.expressions.Expression.raw("""["literal",true]""")
            else org.maplibre.android.style.expressions.Expression.raw("""["<=",["get","i"],$pos]"""))
    }
    AndroidView(factory = { mapView }, modifier = modifier)
}

private fun gliderJson(lon: Double, lat: Double, heading: Double) = String.format(Locale.US,
    """{"type":"Feature","properties":{"h":%.0f},"geometry":{"type":"Point","coordinates":[%.6f,%.6f]}}""", heading, lon, lat)

/**
 * The pilot on the map: the wing seen from above with its cells, nose up (north) before it's turned to the heading —
 * the same as the web replay's 2D gliders (replay.js gliderCanvas), in SkyNav blue. The pilot hangs under the middle of
 * the wing, so the position is the icon's centre.
 */
private fun gliderBitmap(density: Float): android.graphics.Bitmap {
    val px = (44 * density).toInt()
    val b = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(b)
    c.scale(px / 40f, px / 40f)   // drawn on a 40 × 40 grid, as on the web
    val wing = android.graphics.Path().apply {
        moveTo(3f, 21f); cubicTo(6f, 12f, 34f, 12f, 37f, 21f); cubicTo(34f, 25.5f, 6f, 25.5f, 3f, 21f); close()
    }
    fun stroke(col: Int, w: Float) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = col; style = android.graphics.Paint.Style.STROKE; strokeWidth = w
        strokeJoin = android.graphics.Paint.Join.ROUND; strokeCap = android.graphics.Paint.Cap.ROUND }
    c.drawPath(wing, stroke(0xFFFFFFFF.toInt(), 3.5f))                       // white halo
    c.drawPath(wing, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1F4FD1.toInt() })
    c.save(); c.clipPath(wing)                                                  // the cells
    val cell = stroke(0x73FFFFFF, 0.7f)
    var x = 6f; while (x < 36f) { c.drawLine(x, 10f, x, 28f, cell); x += 3f }
    c.restore()
    c.drawPath(wing, stroke(0x59000000, 0.7f))                                 // fine outline
    return b
}
