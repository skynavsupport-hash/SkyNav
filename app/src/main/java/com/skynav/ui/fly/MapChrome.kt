package com.skynav.ui.fly

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Brightness5
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.FlightLand
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.outlined.Groups as GroupsOutlined
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skynav.data.Settings
import com.skynav.ui.Condensed
import com.skynav.ui.Sky
import kotlin.math.cos
import com.skynav.ui.Fmt
import kotlin.math.sin

/** Which overlays are visible (Map layers panel). */
data class LayerVisibility(
    val airspace: Boolean = true,
    val waypoints: Boolean = true,
    val task: Boolean = true,
    val track: Boolean = true,
    val compass: Boolean = true,
    val fai: Boolean = true,
    val buddies: Boolean = true,
    /** Outlines of the areas saved for offline use. */
    val offline: Boolean = true,
    /** thermal.kk7.ch thermal hotspots / skyways. */
    val kk7Thermals: Boolean = false,
    val kk7Skyways: Boolean = false,
    /** Distance rings around the glider (1, 2, 5 … 100 km, whichever fit the zoom). */
    val rings: Boolean = true,
    /** Lee side shading: slopes facing away from the wind tinted red. */
    val lee: Boolean = true,
    /** Side view panel at the bottom: terrain ahead and your glide line. */
    val sideView: Boolean = false,
    /** Golden dots where SkyNav pilots nearby found thermals in the last 30 min. */
    val liveThermals: Boolean = true,
    /** Where each live thermal starts on the ground (from the reporting pilot's wind), with a line up to its dot. */
    val triggers: Boolean = false,
    /** The same worked out height by height (forecast wind profile + the measured wind), to compare. */
    val triggersByHeight: Boolean = false,
    /** Where winds meet: lines from pilots' measured winds, shading from the forecast. */
    val convergence: Boolean = false,
    /** Landing zone rings when you're low (the height is set in Settings → Map). */
    val landing: Boolean = true,
    /** Paragliders and hang gliders flying with other apps or trackers (OGN), within 60 km. */
    val others: Boolean = false,
    /** Aircraft with ADS-B (airliners, many helicopters) within 50 km, with warnings when one comes close. */
    val traffic: Boolean = false,
)

var Settings.layerVisibility: LayerVisibility
    get() {
        val on = layersOn.split(',').map { it.trim() }.toSet()
        return LayerVisibility("airspace" in on, "waypoints" in on, "task" in on, "track" in on, "compass" in on,
            "fai" in on || "nofai" !in on, "nobuddies" !in on, "nooffline" !in on,
            "kk7th" in on, "kk7sky" in on, "norings" !in on, "nolee" !in on, "side" in on, "nolth" !in on, "lthtrig" in on, "lthtrig2" in on, "conv" in on, "noland" !in on, "othp" in on, "airtr" in on)
    }
    set(v) {
        layersOn = listOfNotNull(
            "airspace".takeIf { v.airspace }, "waypoints".takeIf { v.waypoints }, "task".takeIf { v.task },
            "track".takeIf { v.track }, "compass".takeIf { v.compass },
            if (v.fai) "fai" else "nofai", if (v.buddies) "buddies" else "nobuddies",
            if (v.offline) "offline" else "nooffline",
            "kk7th".takeIf { v.kk7Thermals }, "kk7sky".takeIf { v.kk7Skyways },
            if (v.rings) "rings" else "norings", if (v.lee) "lee" else "nolee",
            "side".takeIf { v.sideView }, if (v.liveThermals) "lth" else "nolth", "lthtrig".takeIf { v.triggers }, "lthtrig2".takeIf { v.triggersByHeight }, "conv".takeIf { v.convergence }, "noland".takeIf { !v.landing }, "othp".takeIf { v.others }, "airtr".takeIf { v.traffic },
        ).joinToString(",")
    }

/**
 * Compass rose around the glider (SeeYou style): grey band with ticks every 30°, red N badge,
 * black E/S/W badges, and a heading line through the glider. Rotates with the map.
 */
@Composable
fun CompassRing(
    cx: Float, cy: Float, mapBearing: Double, track: Double, moving: Boolean,
    wind: com.skynav.core.Wind? = null, modifier: Modifier = Modifier,
    /** The wind is the forecast, not measured: dark navy arrow, "fcst" in the label (measured: bright blue). */
    windIsForecast: Boolean = false,
    /** Wind arrow stays above the ring (only turns to show the direction) instead of moving around it. */
    windFixed: Boolean = false,
    /** Draw only the wind (arrow, speed, "calm"), not the ring: used to put the wind on top of pilot names. */
    windOnly: Boolean = false,
    /** The arrow (and its speed) moved out so its point stays outside the ring: the landing dot near the glider shows. */
    windOut: Boolean = false,
) {
    val measurer = rememberTextMeasurer()
    val k = mapButtonScale()   // bigger on tablets, like the map buttons
    Canvas(modifier) {
        val r = 103.4.dp.toPx() * k     // 94 dp (75 % of the original 125 dp) + 10 %; band, badges and letters unchanged
        val band = 20.dp.toPx() * k
        val c = Offset(cx, cy)
        // heading line (where we're going), from the glider out past the ring
        if (!windOnly) {
        if (moving) {
            val a = Math.toRadians(track - mapBearing)
            val end = Offset(cx + (sin(a) * r * 2.4).toFloat(), cy - (cos(a) * r * 2.4).toFloat())
            drawLine(Color(0xFF222222), c, end, 2.dp.toPx())
        }
        drawCircle(Color.Black.copy(alpha = 0.14f), radius = r, center = c, style = Stroke(band))
        drawCircle(Color.Black.copy(alpha = 0.4f), radius = r - band / 2, center = c, style = Stroke(1.5.dp.toPx()))
        for (deg in 0 until 360 step 30) {
            if (deg % 90 == 0) continue
            val a = Math.toRadians(deg - mapBearing)
            val p1 = Offset(cx + (sin(a) * (r - band * 0.35)).toFloat(), cy - (cos(a) * (r - band * 0.35)).toFloat())
            val p2 = Offset(cx + (sin(a) * (r + band * 0.35)).toFloat(), cy - (cos(a) * (r + band * 0.35)).toFloat())
            drawLine(Color.White, p1, p2, 3.dp.toPx() * k)
        }
        val style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 20.sp * k, color = Color.White)
        listOf("N" to 0, "E" to 90, "S" to 180, "W" to 270).forEach { (label, deg) ->
            val a = Math.toRadians(deg - mapBearing)
            val p = Offset(cx + (sin(a) * r).toFloat(), cy - (cos(a) * r).toFloat())
            val box = 26.dp.toPx() * k
            rotate((deg - mapBearing).toFloat(), p) {
                drawRoundRect(
                    if (label == "N") Color(0xFFE0161E) else Color(0xFF151515),
                    topLeft = Offset(p.x - box / 2, p.y - box / 2), size = Size(box, box),
                    cornerRadius = CornerRadius(5.dp.toPx()),
                )
                val t = measurer.measure(label, style)
                drawText(t, topLeft = Offset(p.x - t.size.width / 2f, p.y - t.size.height / 2f))
            }
        }
        }   // !windOnly
        // Wind (SeeYou style): blue arrow on the ring on the upwind side, pointing the way the air moves,
        // with the speed next to it. Shown as soon as the wind is known (after the first circles).
        if (wind != null && wind.speed > 0.5 && windFixed) {
            // Fixed place, just above the ring: the arrow turns on the spot, pointing the way the air moves
            val from = wind.fromDeg - mapBearing
            val len = (30 + wind.speed.coerceAtMost(12.0) * 2).dp.toPx()
            val w = 12.dp.toPx()
            val p = Offset(cx, cy - r - band / 2 - len / 2 - 8.dp.toPx())
            drawCircle(Color.Black.copy(alpha = 0.25f), radius = len / 2 + 6.dp.toPx(), center = p)
            rotate((from + 180).toFloat(), p) {
                val tail = p.y + len / 2; val tip = p.y - len / 2; val head = tip + w * 1.6f
                val arrow = Path().apply {
                    moveTo(p.x - w * 0.45f, tail); lineTo(p.x + w * 0.45f, tail)
                    lineTo(p.x + w * 0.45f, head); lineTo(p.x + w, head)
                    lineTo(p.x, tip); lineTo(p.x - w, head); lineTo(p.x - w * 0.45f, head); close()
                }
                drawPath(arrow, Color.White, style = Stroke(5.dp.toPx(), join = androidx.compose.ui.graphics.StrokeJoin.Round))
                drawPath(arrow, if (windIsForecast) Color(0xFF1B3E9E) else Color(0xFF1F4FD1))
            }
            val t = measurer.measure((if (windIsForecast) "fcst " else "") + "${Fmt.kmh(wind.speed)} ${Fmt.speedU}",
                TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = Color.White))
            val pad = 4.dp.toPx()
            val lx = p.x + len / 2 + 14.dp.toPx()
            drawRoundRect((if (windIsForecast) Color(0xFF16337F) else Color(0xFF1F4FD1)).copy(alpha = 0.75f), topLeft = Offset(lx - pad, p.y - t.size.height / 2f - pad / 2),
                size = Size(t.size.width + pad * 2, t.size.height + pad), cornerRadius = CornerRadius(6.dp.toPx()))
            drawText(t, topLeft = Offset(lx, p.y - t.size.height / 2f))
        } else if (wind != null && wind.speed > 0.5) {
            val from = wind.fromDeg - mapBearing
            val len = (26 + wind.speed.coerceAtMost(12.0) * 3).dp.toPx() // longer arrow for stronger wind
            val w = 13.dp.toPx()
            val out = if (windOut) len * 0.45f + 8.dp.toPx() else 0f
            rotate(from.toFloat(), c) {
                val top = cy - r - out - len * 0.55f    // tail, outside the ring
                val tip = cy - r - out + len * 0.45f    // point, inside the ring (towards the glider); just outside it with windOut
                val head = tip - w * 1.6f
                val arrow = Path().apply {
                    moveTo(cx - w * 0.45f, top); lineTo(cx + w * 0.45f, top)
                    lineTo(cx + w * 0.45f, head); lineTo(cx + w, head)
                    lineTo(cx, tip); lineTo(cx - w, head); lineTo(cx - w * 0.45f, head); close()
                }
                drawPath(arrow, Color.White, style = Stroke(5.dp.toPx(), join = androidx.compose.ui.graphics.StrokeJoin.Round))
                drawPath(arrow, if (windIsForecast) Color(0xFF1B3E9E) else Color(0xFF1F4FD1))
            }
            val a = Math.toRadians(from)
            val lr = r + out + len * 0.55f + 22.dp.toPx()
            val lp = Offset(cx + (sin(a) * lr).toFloat(), cy - (cos(a) * lr).toFloat())
            val t = measurer.measure((if (windIsForecast) "fcst " else "") + "${Fmt.kmh(wind.speed)} ${Fmt.speedU}",
                TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = Color.White))
            val pad = 4.dp.toPx()
            drawRoundRect((if (windIsForecast) Color(0xFF16337F) else Color(0xFF1F4FD1)).copy(alpha = 0.75f), topLeft = Offset(lp.x - t.size.width / 2f - pad, lp.y - t.size.height / 2f - pad / 2),
                size = Size(t.size.width + pad * 2, t.size.height + pad), cornerRadius = CornerRadius(6.dp.toPx()))
            drawText(t, topLeft = Offset(lp.x - t.size.width / 2f, lp.y - t.size.height / 2f))
        }
        // Measured but almost no wind (or driving in circles, where the car can't drift): say so
        // instead of hiding the arrow, so it's clear the wind is known.
        if (wind != null && wind.speed <= 0.5) {
            val t = measurer.measure(if (windIsForecast) "fcst calm" else "Wind calm",
                androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold))
            val p = Offset(cx, cy - r - 18.dp.toPx())
            val pad = 4.dp.toPx()
            drawRoundRect(Color(0xFF1F4FD1).copy(alpha = if (windIsForecast) 0.6f else 0.75f),
                topLeft = Offset(p.x - t.size.width / 2f - pad, p.y - t.size.height / 2f - pad / 2),
                size = androidx.compose.ui.geometry.Size(t.size.width + 2 * pad, t.size.height + pad),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
            drawText(t, topLeft = Offset(p.x - t.size.width / 2f, p.y - t.size.height / 2f))
        }
    }
}

/**
 * Wind indicator that stays where you put it (Settings → Wind arrow → Fixed; drag it in edit mode):
 * the arrow turns on the spot to point where the air moves on screen, with the speed next to it.
 */
@Composable
fun WindBadge(wind: com.skynav.core.Wind?, mapBearing: Double, isForecast: Boolean, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier.size(170.dp, 60.dp)) {
        val p = Offset(30.dp.toPx(), size.height / 2)
        drawCircle(Color.Black.copy(alpha = 0.3f), radius = 27.dp.toPx(), center = p)
        val blue = if (isForecast) Color(0xFF1B3E9E) else Color(0xFF1F4FD1)
        val label = when {
            wind == null -> "wind --"
            wind.speed <= 0.5 -> if (isForecast) "fcst calm" else "calm"
            else -> (if (isForecast) "fcst " else "") + "${Fmt.kmh(wind.speed)} ${Fmt.speedU}"
        }
        if (wind != null && wind.speed > 0.5) {
            val len = 40.dp.toPx(); val w = 11.dp.toPx()
            rotate((wind.fromDeg - mapBearing + 180).toFloat(), p) {
                val tail = p.y + len / 2; val tip = p.y - len / 2; val head = tip + w * 1.6f
                val arrow = Path().apply {
                    moveTo(p.x - w * 0.45f, tail); lineTo(p.x + w * 0.45f, tail)
                    lineTo(p.x + w * 0.45f, head); lineTo(p.x + w, head)
                    lineTo(p.x, tip); lineTo(p.x - w, head); lineTo(p.x - w * 0.45f, head); close()
                }
                drawPath(arrow, Color.White, style = Stroke(4.dp.toPx(), join = androidx.compose.ui.graphics.StrokeJoin.Round))
                drawPath(arrow, blue)
            }
        }
        val t = measurer.measure(label, TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Color.White))
        val pad = 4.dp.toPx(); val lx = 62.dp.toPx()
        drawRoundRect((if (wind == null) Color(0xFF555555) else if (isForecast) Color(0xFF16337F) else Color(0xFF1F4FD1)).copy(alpha = 0.75f),
            topLeft = Offset(lx - pad, p.y - t.size.height / 2f - pad / 2),
            size = Size(t.size.width + pad * 2, t.size.height + pad), cornerRadius = CornerRadius(6.dp.toPx()))
        drawText(t, topLeft = Offset(lx, p.y - t.size.height / 2f))
    }
}

/**
 * Size factor for the round map buttons: phones 1×, small tablets (≥ 600 dp) 1.3×, large tablets and
 * big screens (≥ 840 dp) 1.5×, so they stay in proportion and easy to hit.
 */
@Composable
fun mapButtonScale(): Float {
    val sw = androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp
    return when { sw >= 840 -> 1.5f; sw >= 600 -> 1.3f; else -> 1f }
}

/**
 * Round see-through map button background: light glass (white, dark symbols) in sunlight mode,
 * dark glass (black, white symbols) otherwise – the map shows through either way.
 */
@Composable
fun Modifier.mapGlass(): Modifier = this
    .background(if (Sky.sun) Color(0x8CFFFFFF) else Color(0x59000000), CircleShape)
    .border(1.dp, if (Sky.sun) Color.Black.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.35f), CircleShape)
    .clip(CircleShape)

/** 🔊 spoken readout button: the same round see-through button as the compass needle. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun SpeakerButton(onLongClick: () -> Unit = {}, onClick: () -> Unit) {
    val k = mapButtonScale()
    Box(
        Modifier.padding(4.dp).size(35.dp * k).mapGlass().combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Icon(Icons.AutoMirrored.Filled.VolumeUp, "Read out",
            tint = if (Sky.sun) Color(0xFF202020) else Color.White, modifier = Modifier.size(21.dp * k))
    }
}

/** Red/white compass needle button: shows north, tap toggles north-up / heading-up. */
@Composable
fun CompassNeedle(mapBearing: Double, northUp: Boolean, onClick: () -> Unit) {
    // Same round see-through button as the other map buttons, with the needle inside
    val k = mapButtonScale()
    Box(
        Modifier.padding(4.dp).size(35.dp * k).mapGlass().clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(11.dp * k, 27.dp * k)) {
            rotate((-mapBearing).toFloat()) {
                val w = size.width; val h = size.height
                // slim diamond needle like SeeYou's
                val north = Path().apply { moveTo(w / 2, 0f); lineTo(w * 0.92f, h / 2); lineTo(w * 0.08f, h / 2); close() }
                val south = Path().apply { moveTo(w / 2, h); lineTo(w * 0.92f, h / 2); lineTo(w * 0.08f, h / 2); close() }
                // white outline first so the needle stands out on any map, then red north / white south
                drawPath(north, Color.White, style = Stroke(3.dp.toPx())); drawPath(south, Color.White, style = Stroke(3.dp.toPx()))
                drawPath(north, Color(0xFFE0161E)); drawPath(south, Color(0xFFF2F2F2))
                drawPath(south, Color(0xFF6E6E6E), style = Stroke(1.dp.toPx()))
                drawCircle(Color.White, 3.dp.toPx(), Offset(w / 2, h / 2))
                drawCircle(Color(0xFF6E6E6E), 3.dp.toPx(), Offset(w / 2, h / 2), style = Stroke(1.dp.toPx()))
                // heading-up mode: small dark bar across the needle, as a hint the map turns with you
                if (!northUp) drawLine(Color(0xFF1F4FD1), Offset(w * 0.1f, h / 2), Offset(w * 0.9f, h / 2), 2.dp.toPx())
            }
        }
    }
}

/** Bottom sheet with base maps (round previews) and layer switches, like SeeYou Navigator. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MapLayersSheet(
    current: MapType, hasMaptilerKey: Boolean, layers: LayerVisibility,
    onPick: (MapType) -> Unit, onLayers: (LayerVisibility) -> Unit, onDismiss: () -> Unit,
    kk7Season: String = "all", kk7Time: String = "all", onKk7: (season: String, time: String) -> Unit = { _, _ -> },
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Sky.panelSolid) {
        // Scrolls on short screens; the round buttons size themselves so 4 fit across any phone (5 on wide screens)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val cols = if (maxWidth > 520.dp) 5 else 4
        val gap = 10.dp
        // 2 dp spare per cell: the widths are rounded to whole pixels, and an exact fit made the 4th wrap
        val cell = (maxWidth - gap * (cols - 1)) / cols - 2.dp
        val circle = (cell * 0.7f).coerceIn(42.dp, 58.dp)
        Column(Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(bottom = 24.dp).navigationBarsPadding()) {
            Text("BASE MAP", color = Sky.dim, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 1.sp)
            FlowRow(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MapType.entries.sortedBy { it.label.lowercase() }.forEach { t ->
                    val enabled = !t.needsMaptilerKey || hasMaptilerKey
                    RoundChoice(t.label, preview(t), selected = t == current, enabled = enabled, cell, circle) { if (enabled) onPick(t) }
                }
            }
            if (!hasMaptilerKey) Text("Satellite needs a free MapTiler key: Settings → Map.", color = Sky.dim, fontSize = 12.sp)
            // Layers in small groups, A–Z inside each
            @Composable fun Group(title: String, content: @Composable () -> Unit) {
                Text(title, color = Sky.dim, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 1.sp,
                    modifier = Modifier.padding(top = 10.dp))
                FlowRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
            }
            Group("FLIGHT") {
                LayerToggleSized("Compass ring", Icons.Filled.Explore, layers.compass, cell, circle) { onLayers(layers.copy(compass = it)) }
                LayerToggleSized("Distance rings", Icons.Filled.TrackChanges, layers.rings, cell, circle) { onLayers(layers.copy(rings = it)) }
                LayerToggleSized("My track", Icons.Filled.Timeline, layers.track, cell, circle) { onLayers(layers.copy(track = it)) }
                LayerToggleSized("Side view", Icons.Filled.Landscape, layers.sideView, cell, circle) { onLayers(layers.copy(sideView = it)) }
            }
            Group("NAVIGATION") {
                LayerToggleSized("Airspace", Icons.Filled.Warning, layers.airspace, cell, circle) { onLayers(layers.copy(airspace = it)) }
                LayerToggleSized("Offline areas", Icons.Filled.DownloadForOffline, layers.offline, cell, circle) { onLayers(layers.copy(offline = it)) }
                LayerToggleSized("Task", Icons.Filled.Flag, layers.task, cell, circle) { onLayers(layers.copy(task = it)) }
                LayerToggleSized("Waypoints", Icons.Filled.Place, layers.waypoints, cell, circle) { onLayers(layers.copy(waypoints = it)) }
            }
            Group("PILOTS & AIRCRAFT") {
                LayerToggleSized("Air traffic", Icons.Filled.Flight, layers.traffic, cell, circle) { onLayers(layers.copy(traffic = it)) }
                LayerToggleSized("Other pilots (OGN)", Icons.Outlined.GroupsOutlined, layers.others, cell, circle) { onLayers(layers.copy(others = it)) }
                LayerToggleSized("SkyNav Buddies", Icons.Filled.Groups, layers.buddies, cell, circle) { onLayers(layers.copy(buddies = it)) }
            }
            // thermal triggers: one layer, drawn simply (the reporting pilot's wind), height by height, or both to compare
            val trigOn = layers.triggers || layers.triggersByHeight
            Group("THERMALS") {
                LayerToggleSized("kk7 hotspots", Icons.Filled.Whatshot, layers.kk7Thermals, cell, circle) { onLayers(layers.copy(kk7Thermals = it)) }
                LayerToggleSized("kk7 skyways", Icons.Filled.Route, layers.kk7Skyways, cell, circle) { onLayers(layers.copy(kk7Skyways = it)) }
                LayerToggleSized("Live thermals", Icons.Filled.Brightness5, layers.liveThermals, cell, circle) { onLayers(layers.copy(liveThermals = it)) }
                LayerToggleSized("Thermal triggers", Icons.Filled.LocalFireDepartment, trigOn, cell, circle) {
                    onLayers(if (it) layers.copy(triggers = true, triggersByHeight = false) else layers.copy(triggers = false, triggersByHeight = false)) }
            }
            if (trigOn) FlowRow(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val mode = when { layers.triggers && layers.triggersByHeight -> "both"; layers.triggersByHeight -> "height"; else -> "simple" }
                listOf("simple" to "Simple", "height" to "By height", "both" to "Both").forEach { (k, label) ->
                    FilterChip(selected = mode == k, onClick = {
                        onLayers(layers.copy(triggers = k != "height", triggersByHeight = k != "simple"))
                    }, label = { Text(label) })
                }
            }
            Group("WEATHER & TERRAIN") {
                LayerToggleSized("Convergence", Icons.Filled.CallMerge, layers.convergence, cell, circle) { onLayers(layers.copy(convergence = it)) }
                LayerToggleSized("Lee side", Icons.Filled.Air, layers.lee, cell, circle) { onLayers(layers.copy(lee = it)) }
            }
            Group("XC & LANDING") {
                LayerToggleSized("FAI areas", Icons.Filled.ChangeHistory, layers.fai, cell, circle) { onLayers(layers.copy(fai = it)) }
                LayerToggleSized("Landing zone", Icons.Filled.FlightLand, layers.landing, cell, circle) { onLayers(layers.copy(landing = it)) }
            }
            if (layers.kk7Thermals || layers.kk7Skyways) {
                Text("KK7 – SEASON", color = Sky.dim, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 1.sp,
                    modifier = Modifier.padding(top = 4.dp))
                FlowRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.skynav.core.Kk7.seasons.forEach { (k, label) ->
                        FilterChip(selected = kk7Season == k, onClick = { onKk7(k, kk7Time) }, label = { Text(label) })
                    }
                }
                Text("TIME OF DAY", color = Sky.dim, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 1.sp)
                FlowRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.skynav.core.Kk7.times.forEach { (k, label) ->
                        FilterChip(selected = kk7Time == k, onClick = { onKk7(kk7Season, k) }, label = { Text(label) })
                    }
                }
                Text("All year + All day show the most flights. Auto = today's season and the hours since sunrise " +
                    "where you are (whole day in the evening). " +
                    "Data: thermal.kk7.ch (Michael von Känel), from thousands of flights. Needs internet.",
                    color = Sky.dim, fontSize = 12.sp)
            }
        }
        }
    }
}

/** Simple painted previews (no image assets) that suggest each map's look. */
private fun preview(t: MapType): Brush = when (t) {
    MapType.SKYNAV -> Brush.linearGradient(listOf(Color(0xFF9CCB68), Color(0xFFF2E88A), Color(0xFFD9AE62)))
    MapType.SKYNAV_DARK -> Brush.linearGradient(listOf(Color(0xFF141A20), Color(0xFF263723), Color(0xFF55432F)))
    MapType.SATELLITE -> Brush.linearGradient(listOf(Color(0xFF2E4A2A), Color(0xFF5E6F3E), Color(0xFF2F5C73)))
    MapType.TOPO -> Brush.linearGradient(listOf(Color(0xFFF2EAD3), Color(0xFFC9B48A), Color(0xFF9CC3E6)))
    MapType.STREETS -> Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF2D27A), Color(0xFFBFD9F2)))
}

@Composable
private fun RoundChoice(label: String, brush: Brush, selected: Boolean, enabled: Boolean,
                        cell: androidx.compose.ui.unit.Dp, circle: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(cell).clickable(enabled = enabled, onClick = onClick)) {
        Box(
            Modifier.size(circle).border(3.dp, if (selected) Color(0xFF1F4FD1) else Sky.dim.copy(alpha = 0.4f), CircleShape)
                .padding(3.dp).background(brush, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(circle * 0.5f)
                .background(Color(0x551F4FD1), CircleShape))
            if (!enabled) Box(Modifier.size(circle - 6.dp).background(Color.White.copy(alpha = 0.55f), CircleShape))
        }
        Text(label, color = if (enabled) Sky.text else Sky.dim, fontSize = 12.sp, maxLines = 2, lineHeight = 15.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun LayerToggleSized(label: String, icon: ImageVector, on: Boolean,
                             cell: androidx.compose.ui.unit.Dp, circle: androidx.compose.ui.unit.Dp, onChange: (Boolean) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(cell).clickable { onChange(!on) }) {
        Box(
            Modifier.size(circle).background(if (on) Color(0xFF0D5C8F) else Color.Transparent, CircleShape)
                .border(3.dp, Color(0xFF0D5C8F), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = if (on) Color.White else Color(0xFF0D5C8F), modifier = Modifier.size(circle * 0.47f)) }
        Text(label, color = Sky.text, fontSize = 12.sp, maxLines = 2, lineHeight = 15.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}


/** A pilot on the map: screen position, label ("RK 1450 +1.2"), colour (#rrggbb), faded when the position is old. */
data class BuddyMark(val x: Float, val y: Float, val label: String, val color: String, val old: Boolean)

/**
 * Pilots' dots and names drawn above the compass ring (the map's own labels sit under it and got hidden
 * near the N/E/S/W badges). The map still has the dots underneath, which is what a tap finds.
 */
@Composable
fun BuddyOverlay(marks: List<BuddyMark>, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF111111))
    Canvas(modifier) {
        val r = 8.dp.toPx()
        marks.forEach { b ->
            if (b.x < -100 || b.y < -100 || b.x > size.width + 100 || b.y > size.height + 100) return@forEach
            val c = Color(android.graphics.Color.parseColor(b.color))
            val a = if (b.old) 0.5f else 1f
            val p = Offset(b.x, b.y)
            drawCircle(Color.White.copy(alpha = a), radius = r + 2.5.dp.toPx(), center = p)
            drawCircle(c.copy(alpha = a), radius = r, center = p)
            // Label on a white tag with a stripe in the pilot's colour: dark text, readable on any map
            val t = measurer.measure(b.label, style)
            val padX = 5.dp.toPx(); val padY = 1.5.dp.toPx(); val stripe = 4.dp.toPx()
            val w = t.size.width + padX * 2 + stripe; val h = t.size.height + padY * 2
            val tl = Offset(b.x - w / 2f, b.y + r + 4.dp.toPx())
            val corner = CornerRadius(5.dp.toPx())
            drawRoundRect(Color.Black.copy(alpha = 0.25f * a), topLeft = tl + Offset(0f, 1.5.dp.toPx()), size = Size(w, h), cornerRadius = corner)
            drawRoundRect(Color.White.copy(alpha = 0.95f * a), topLeft = tl, size = Size(w, h), cornerRadius = corner)
            drawRoundRect(c.copy(alpha = a), topLeft = tl, size = Size(stripe + corner.x, h), cornerRadius = corner)
            drawRect(Color.White.copy(alpha = 0.95f * a), topLeft = tl + Offset(stripe, 0f), size = Size(corner.x, h))
            drawText(t, topLeft = tl + Offset(stripe + padX, padY), alpha = a)
        }
    }
}
