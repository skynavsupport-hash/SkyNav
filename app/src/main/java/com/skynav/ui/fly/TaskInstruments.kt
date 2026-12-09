package com.skynav.ui.fly

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skynav.core.AirspaceAlert
import com.skynav.core.AirspaceWarning
import com.skynav.core.FlightData
import com.skynav.core.TpType
import com.skynav.ui.Fmt
import com.skynav.ui.Sky
import java.util.Locale

/**
 * Competition row: next turnpoint with a direction arrow, distance to goal along the optimised
 * route, and the glide ratio needed to reach goal. Before the start it shows the gate countdown.
 */
@Composable
fun TaskRow(d: FlightData, headingRef: Double, modifier: Modifier = Modifier) {
    val t = d.task
    if (!t.active) return
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // NEXT turnpoint: arrow relative to where the glider is heading (or the map when slow)
        Row(
            Modifier.weight(1.4f).background(Sky.panel, RoundedCornerShape(12.dp)).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DirectionArrow((t.bearingToNext - headingRef).toFloat(), if (t.goalReached) Sky.climb else Sky.accent)
            Column(Modifier.padding(start = 8.dp)) {
                val label = when {
                    t.goalReached -> "GOAL ✓"
                    t.nextType == TpType.SSS -> "START"
                    t.nextType == TpType.ESS -> "ESS"
                    t.nextType == TpType.GOAL -> "GOAL"
                    else -> "TP ${t.nextIndex}"
                }
                Text("$label · ${t.nextName}", color = Sky.dim, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (t.goalReached) Fmt.duration(t.speedSectionSeconds ?: 0) else "${Fmt.distStr(t.distanceToNext)}",
                    color = Sky.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                )
            }
        }
        val countdown = t.startCountdown
        if (!t.started && countdown != null) {
            DataTile(
                "START IN",
                if (countdown > 0) String.format(Locale.US, "%d:%02d", countdown / 60, countdown % 60) else "OPEN",
                "", Modifier.weight(1f),
                valueColor = if (countdown in 1..120) Sky.warn else if (countdown <= 0) Sky.climb else Sky.text,
                valueSize = 22.sp,
            )
        } else {
            DataTile("GOAL", Fmt.dist(t.distanceToGoal).first, Fmt.dist(t.distanceToGoal).second, Modifier.weight(1f), valueSize = 22.sp)
        }
        val req = t.requiredGlideGoal
        DataTile(
            "REQ L/D", req?.let { if (it >= 99) "--" else String.format(Locale.US, "%.1f", it) } ?: "--", "",
            Modifier.weight(0.9f),
            // green when current glide is better than required
            valueColor = when {
                req == null -> Sky.text
                d.glideRatio != null && d.glideRatio!! > req -> Sky.climb
                req > 12 -> Sky.strongSink
                else -> Sky.text
            },
            valueSize = 22.sp,
        )
    }
}

@Composable
private fun DirectionArrow(relDeg: Float, color: Color) {
    Canvas(Modifier.size(34.dp)) {
        rotate(relDeg) {
            val w = size.width; val h = size.height
            val p = Path().apply {
                moveTo(w / 2, 0f); lineTo(w * 0.9f, h * 0.55f); lineTo(w * 0.62f, h * 0.55f)
                lineTo(w * 0.62f, h); lineTo(w * 0.38f, h); lineTo(w * 0.38f, h * 0.55f)
                lineTo(w * 0.1f, h * 0.55f); close()
            }
            drawPath(p, color)
        }
    }
}

/**
 * Start gate banner, driven by the phone clock (keeps counting even when GPS fixes pause):
 *  - appears [windowMin] minutes before the gate with a big countdown, the start direction and
 *    the distance to the start cylinder edge; orange in the last minute;
 *  - "START OPEN" (green) after the gate until you start;
 *  - shows "TASK STARTED" for 10 s after your start is detected (blinking the first 3), then disappears.
 */
@Composable
fun StartBanner(d: FlightData, task: com.skynav.core.Task?, windowMin: Int, modifier: Modifier = Modifier) {
    if (task == null || task.sssIndex < 0) return
    var nowMs by remember { mutableLongStateOf(com.skynav.core.TaskClock.nowMs()) }
    LaunchedEffect(Unit) { while (true) { nowMs = com.skynav.core.TaskClock.nowMs(); delay(250) } }
    val t = d.task
    // ✕ closes the countdown / START OPEN for this gate (it comes back for the next gate, and TASK STARTED still shows)
    var closedGate by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Int?>(null) }

    // ---- just started: flash for one minute
    val startedAt = t.startCrossedMs
    if (t.started) {
        // shown 10 s (blinking the first 3), see-through so the map shows under it
        // (a start "in the future": the simulator's clock runs ahead of the phone's; once it stops, gone at once)
        if (startedAt == null || nowMs - startedAt > 10_000 || nowMs < startedAt - 2_000) return
        val blink = nowMs - startedAt < 3_000 && (nowMs / 500) % 2 == 0L
        Column(modifier.fillMaxWidth().background(Sky.climb.copy(alpha = if (blink) 0.7f else 0.5f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("TASK STARTED", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 24.sp, fontFamily = com.skynav.ui.Condensed)
            Text("Start time " + java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(java.util.Date(startedAt)) +
                " · next: ${t.nextName}" + (if (t.distanceToNext > 0) " ${Fmt.distStr(t.distanceToNext)}" else ""), color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, textAlign = TextAlign.Center)
        }
        return
    }

    // ---- countdown from the clock
    val secOfDay = ((nowMs / 1000) % 86_400).toInt()
    if (task.startGates.isEmpty()) return
    val gate = task.startGates.firstOrNull { it > secOfDay } ?: task.startGates.last()
    var countdown = gate - secOfDay
    if (countdown < -43_200) countdown += 86_400 // gate "tomorrow" in UTC terms
    if (countdown > windowMin * 60 || countdown < -30 * 60) return
    if (closedGate == gate) return

    val sss = task.points[task.sssIndex]
    val dist = if (d.hasFix) com.skynav.core.Geo.distance(d.lat, d.lon, sss.waypoint.lat, sss.waypoint.lon) else -1.0
    val inside = dist in 0.0..sss.radius
    val edge = kotlin.math.abs(sss.radius - dist)
    val exit = task.sssDirection == com.skynav.core.SssDirection.EXIT
    val ready = if (exit) inside else !inside
    val (bg, fg) = when {
        // see-through, so the map (and the start cylinder) shows under it
        countdown <= 0 -> Sky.climb.copy(alpha = 0.5f) to Color.Black
        countdown <= 60 -> Sky.warn.copy(alpha = 0.55f) to Color.Black
        else -> Sky.panelSolid.copy(alpha = 0.45f) to Sky.text
    }
    Box(modifier.fillMaxWidth()) {
    Column(Modifier.fillMaxWidth().background(bg, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (countdown > 0) "START IN" else "START OPEN", color = fg, fontWeight = FontWeight.Bold, fontSize = 22.sp)
            if (countdown > 0) Spacer(Modifier.width(16.dp))
            if (countdown > 0) Text(String.format(Locale.US, "%d:%02d", countdown / 60, countdown % 60),
                color = fg, fontWeight = FontWeight.Bold, fontSize = 34.sp, fontFamily = com.skynav.ui.Condensed)
        }
        if (dist >= 0) Text(
            (if (exit) "Exit start · " else "Enter start · ") +
                (if (inside) "inside, " else "outside, ") + "${Fmt.distStr(edge)} to edge" +
                if (!ready) (if (exit) " – fly into the cylinder first" else " – stay outside until the gate opens") else "",
            color = fg, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, maxLines = 2, textAlign = TextAlign.Center,
        )
    }
        Text("✕", color = fg, fontSize = 22.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopEnd).clickable { closedGate = gate }.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

/** Altitude ceiling: orange within the warning band below it, red above it. */
@Composable
fun CeilingBanner(altitude: Double, hasFix: Boolean, ceiling: Double, warnBand: Double, modifier: Modifier = Modifier) {
    if (ceiling <= 0 || !hasFix) return
    val margin = ceiling - altitude
    if (margin > warnBand) return
    val over = margin < 0
    // larger text, the banner half see-through (the map shows through)
    Column(modifier.fillMaxWidth().background((if (over) Sky.strongSink else Sky.warn).copy(alpha = 0.55f), RoundedCornerShape(12.dp))
        .padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (over) "ABOVE CEILING by ${Fmt.alt(-margin)} ${Fmt.altU}" else "CEILING in ${Fmt.alt(margin)} ${Fmt.altU}",
            color = Color.Black, fontWeight = FontWeight.Black, fontSize = 22.sp,
        )
        Text("Ceiling ${Fmt.alt(ceiling)} ${Fmt.altU} · you ${Fmt.alt(altitude)} ${Fmt.altU}", color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

/**
 * During the simulated demo flight: an orange dot to stop it, and fast forward (tap: 1× → 4× → 16× → 1×) to get
 * to the part you want to look at. While it's fast, the map and the thermal drawing run behind; back at 1× they
 * catch up in a few seconds.
 */
@Composable
fun DemoBanner(modifier: Modifier = Modifier, speed: Int, onSpeed: (Int) -> Unit, onPlane: (() -> Unit)? = null, onStop: () -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).background(Sky.accent, androidx.compose.foundation.shape.CircleShape).clickable(onClick = onStop),
            contentAlignment = Alignment.Center) {
            Box(Modifier.size(11.dp).background(Color.Black, RoundedCornerShape(2.dp)))   // ■ stop
        }
        Spacer(Modifier.width(8.dp))
        Text(if (speed > 1) "⏩ $speed×" else "⏩", color = if (speed > 1) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp,
            modifier = Modifier.background(if (speed > 1) Sky.accent else Color(0x99000000), RoundedCornerShape(17.dp))
                .clickable { onSpeed(when (speed) { 1 -> 4; 4 -> 16; else -> 1 }) }.padding(horizontal = 12.dp, vertical = 7.dp))
        // a test aircraft for the conflict warning (each tap the next case)
        if (onPlane != null) {
            Spacer(Modifier.width(8.dp))
            Text("✈ test", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                modifier = Modifier.background(Color(0x99000000), RoundedCornerShape(17.dp)).clickable(onClick = onPlane)
                    .padding(horizontal = 12.dp, vertical = 7.dp))
        }
    }
}

/** Red/orange banner for the most urgent airspace warning. */
@Composable
fun AirspaceBanner(warnings: List<AirspaceWarning>, modifier: Modifier = Modifier) {
    val w = warnings.firstOrNull() ?: return
    val a = w.airspace
    val (bg, text) = when (w.alert) {
        AirspaceAlert.INSIDE -> Sky.strongSink to "INSIDE ${a.cls} · ${a.name}"
        AirspaceAlert.NEAR -> Sky.warn to "${a.cls} ${a.name} · ${Fmt.alt(w.horizontal)} ${Fmt.altU}"
        AirspaceAlert.BELOW -> Sky.warn to "${a.cls} ${a.name} · ${Fmt.alt(w.vertical)} ${Fmt.altU} above you"
        AirspaceAlert.ABOVE -> Sky.warn to "${a.cls} ${a.name} · ${Fmt.alt(w.vertical)} ${Fmt.altU} below you"
    }
    Column(modifier.fillMaxWidth().background(bg, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${a.floor.label()} – ${a.ceiling.label()}" + if (warnings.size > 1) "  ·  +${warnings.size - 1} more" else "",
            color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
    }
}
