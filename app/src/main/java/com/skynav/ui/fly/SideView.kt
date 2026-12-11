package com.skynav.ui.fly

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skynav.core.Airspace
import com.skynav.core.FlightData
import com.skynav.core.GroundElevation
import com.skynav.core.SideProfile
import com.skynav.ui.Fmt
import com.skynav.ui.Sky
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Side view panel (Layers → Side view): the terrain ahead along your track – or along the line to
 * the Go-to point / next turnpoint – with your glide line at the arrival glide ratio corrected
 * for the wind, the airspace crossing that line, and a badge saying whether you clear the terrain.
 * Recomputed every 2 s in the background; terrain tiles still loading are left out.
 */
/** The profile ahead and what it's along ("along your track", "to TP2"), recomputed every 2 s. */
class SideCalc(val result: SideProfile.Result?, val mode: String)

@Composable
fun rememberSideProfile(data: FlightData, airspace: List<Airspace>, ground: GroundElevation, airGlide: Double): SideCalc {
    var result by remember { mutableStateOf<SideProfile.Result?>(null) }
    var mode by remember { mutableStateOf("") }
    val latest by rememberUpdatedState(data)
    LaunchedEffect(airspace, airGlide) {
        while (true) {
            val d = latest
            if (d.hasFix) {
                // what to look along: Go-to point, else next turnpoint, else your track
                val goTo = d.goTo
                val task = d.task
                val (brg, targetM, name) = when {
                    goTo != null && !goTo.arrived -> Triple(goTo.bearing, goTo.distance, goTo.name)
                    task.active && !task.goalReached && task.distanceToNext > 0 ->
                        Triple(task.bearingToNext, task.distanceToNext, task.nextName)
                    else -> Triple(d.track, null, null)
                }
                val gg = SideProfile.groundGlide(airGlide, brg, d.wind)
                val auto = SideProfile.autoRange(d.agl, gg)
                // show the target when it is within reach of the panel, with a little terrain beyond it
                val range = if (targetM != null) minOf(maxOf(auto, minOf(targetM * 1.15, 20_000.0)), 20_000.0) else auto
                result = withContext(Dispatchers.Default) {
                    SideProfile.compute(d.lat, d.lon, brg, range, d.altitude, gg, ground, airspace,
                        samples = 90, targetM = targetM?.takeIf { it <= range }, targetName = name)
                }
                mode = if (name != null) "to $name" else "along your track"
            }
            delay(2000)
        }
    }
    return SideCalc(result, mode)
}

@Composable
fun SideView(calc: SideCalc, modifier: Modifier = Modifier, bgAlpha: Float = 1f, onClose: (() -> Unit)? = null) {
    val result = calc.result; val mode = calc.mode
    val measurer = rememberTextMeasurer()
    val panel = Sky.panel; val textC = Sky.text; val dimC = Sky.dim
    Box(modifier.background(panel.copy(alpha = panel.alpha * bgAlpha), RoundedCornerShape(14.dp))) {
        Canvas(Modifier.matchParentSize()) {
            val r = result
            label(measurer, "Side view · $mode", Offset(10.dp.toPx(), 3.dp.toPx()), dimC, 8)   // ~13 sp: the title matters least
            if (r == null) return@Canvas
            // the badge keeps clear of the ✕ (it hid the end of "Short by … at 10 km")
            drawProfile(r, measurer, textC, dimC, badgeRight = if (onClose != null) 46.dp.toPx() else 8.dp.toPx())
        }
        // ✕: close it until the next hill (or, when it's set to always show, until you land)
        if (onClose != null) Box(
            Modifier.align(Alignment.TopEnd).size(44.dp).clickable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) {
            // see-through, so nothing under it is hidden
            Box(Modifier.size(30.dp).background(panel.copy(alpha = 0.25f), CircleShape), contentAlignment = Alignment.Center) {
                Text("\u2715", color = textC.copy(alpha = 0.8f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** The side view's ✕: closed until the next hill (auto) or until landing (always shown). */
object SideViewClose { val closed = androidx.compose.runtime.mutableStateOf(false) }

private val TERRAIN = Color(0xFFD9AE62)
private val TERRAIN_EDGE = Color(0xFF8A6A46)
private val CLEAR = Color(0xFF2E9E4F)
private val SHORT = Color(0xFFE24B4A)
private val AIR = Color(0xFFE24B4A)

/** Text in the side view: 1.6× its first size (2× was too big), to read it in flight. */
private const val TXT = 1.6f
private fun DrawScope.label(m: TextMeasurer, s: String, at: Offset, c: Color, sp: Int, bold: Boolean = true) {
    drawText(m, s, at, TextStyle(color = c, fontSize = (sp * TXT).sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal))
}
/** Text drawn ending at [right] (x), for the right-hand labels. */
private fun DrawScope.labelEnd(m: TextMeasurer, s: String, right: Float, y: Float, c: Color, sp: Int) {
    val lay = m.measure(s, TextStyle(color = c, fontSize = (sp * TXT).sp, fontWeight = FontWeight.SemiBold))
    drawText(lay, topLeft = Offset(right - lay.size.width, y))
}

private fun DrawScope.drawProfile(r: SideProfile.Result, m: TextMeasurer, textC: Color, dimC: Color, badgeRight: Float) {
    val left = 14.dp.toPx(); val right = size.width - 10.dp.toPx()
    // title row and distance labels, room for the large text
    val top = 32.dp.toPx(); val bottom = size.height - 26.dp.toPx()
    if (right - left < 50 || bottom - top < 30) return

    // vertical scale: terrain, the glide line and your height, plus a little room
    val known = r.ground.filterNotNull()
    var lo = minOf(known.minOrNull() ?: (r.startAlt - 600), r.glideAt(r.rangeM))
    var hi = maxOf(r.startAlt, known.maxOrNull() ?: r.startAlt)
    // airspace floors just above you are worth showing
    r.bands.forEach { if (it.floor > hi && it.floor < r.startAlt + 1000) hi = it.floor }
    val pad = maxOf(60.0, (hi - lo) * 0.12)
    lo -= pad; hi += pad
    fun x(mm: Double) = (left + (right - left) * mm / r.rangeM).toFloat()
    fun y(a: Double) = (bottom - (bottom - top) * (a - lo) / (hi - lo)).toFloat()

    // airspace crossing the line (floor to ceiling, clipped to the view)
    for (b in r.bands) {
        val yTop = y(minOf(b.ceiling, hi)); val yBot = y(maxOf(b.floor, lo))
        if (yBot <= yTop) continue
        drawRect(AIR.copy(alpha = 0.18f), Offset(x(b.fromM), yTop), Size(maxOf(2f, x(b.toM) - x(b.fromM)), yBot - yTop))
        drawLine(AIR, Offset(x(b.fromM), yBot), Offset(x(b.toM), yBot), 1.5.dp.toPx())
    }
    // their names and floors (e.g. "VAR38 Pune 742": restricted area VAR38, floor 742 m), one under the other where
    // they'd overlap, and left out when there's no room
    val placed = ArrayList<androidx.compose.ui.geometry.Rect>()
    for (b in r.bands.sortedBy { it.fromM }) {
        if (b.floor !in lo..hi) continue
        val lay = m.measure("${b.name} ${Fmt.alt(b.floor)}", TextStyle(color = AIR, fontSize = (10 * TXT).sp, fontWeight = FontWeight.SemiBold))
        val lx = minOf(x(b.fromM) + 3.dp.toPx(), right - lay.size.width)
        var ly = y(b.floor) - 28.dp.toPx()
        var rect = androidx.compose.ui.geometry.Rect(Offset(lx, ly), Size(lay.size.width.toFloat(), lay.size.height.toFloat()))
        var tries = 0
        while (placed.any { it.overlaps(rect) } && tries < 3) {
            ly += lay.size.height; tries++
            rect = androidx.compose.ui.geometry.Rect(Offset(lx, ly), rect.size)
        }
        if (placed.any { it.overlaps(rect) } || ly + lay.size.height > bottom) continue
        placed += rect
        drawText(lay, topLeft = Offset(lx, ly))
    }

    // terrain: filled, broken where tiles are still loading
    var path: Path? = null; var lastX = 0f; var firstX = 0f
    val edge = Path()
    fun close() { path?.let { p -> p.lineTo(lastX, bottom); p.lineTo(firstX, bottom); p.close(); drawPath(p, TERRAIN.copy(alpha = 0.9f)) }; path = null }
    for (i in r.dist.indices) {
        val g = r.ground[i]
        if (g == null) { close(); continue }
        val px = x(r.dist[i]); val py = y(g)
        if (path == null) { path = Path().apply { moveTo(px, py) }; firstX = px; edge.moveTo(px, py) }
        else { path!!.lineTo(px, py); edge.lineTo(px, py) }
        lastX = px
    }
    close()
    drawPath(edge, TERRAIN_EDGE, style = Stroke(1.3.dp.toPx()))

    // target (Go-to point / next turnpoint)
    r.targetM?.let { t ->
        drawLine(Color(0xFF534AB7), Offset(x(t), top), Offset(x(t), bottom), 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
        r.targetName?.let { labelEnd(m, it, x(t) - 4.dp.toPx(), top, Color(0xFF534AB7), 10) }
    }

    // glide line
    val clears = (r.clearance ?: 1.0) >= 0
    val lineC = if (clears) CLEAR else SHORT
    drawLine(lineC, Offset(x(0.0), y(r.startAlt)), Offset(x(r.rangeM), y(r.glideAt(r.rangeM))), 2.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx())))
    r.impactM?.let { im ->
        val p = Offset(x(im), y(r.glideAt(im)))
        drawCircle(if (r.landsAtM != null) CLEAR else SHORT, 4.5.dp.toPx(), p)
        drawCircle(Color.White, 4.5.dp.toPx(), p, style = Stroke(1.2.dp.toPx()))
    }

    // you
    val gx = x(0.0); val gy = y(r.startAlt); val s = 7.dp.toPx()
    drawPath(Path().apply { moveTo(gx, gy - s); lineTo(gx + s * 0.8f, gy + s * 0.6f); lineTo(gx - s * 0.8f, gy + s * 0.6f); close() }, SHORT)

    // badge: clear by / short by
    val badge = when {
        known.isEmpty() -> "Terrain loading…"
        // along your track: over the hills and down to flat ground, where you'd land
        r.landsAtM != null -> (if (r.clearance != null) "Clears by ${Fmt.alt(r.clearance!!)} ${Fmt.altU}, " else "") +
            "lands at ${Fmt.distStr(r.landsAtM!!)}"
        r.clearance == null -> ""
        clears -> "Clears by ${Fmt.alt(r.clearance!!)} ${Fmt.altU}"
        else -> "Short by ${Fmt.alt(abs(r.clearance!!))} ${Fmt.altU} at ${Fmt.distStr(r.clearanceAtM ?: 0.0)}"
    }
    if (badge.isNotEmpty()) {
        val lay = m.measure(badge, TextStyle(fontSize = (11 * TXT).sp, fontWeight = FontWeight.Bold,
            color = if (known.isEmpty()) dimC else if (clears) Color(0xFF1B6B33) else Color(0xFF8F1D1D)))
        val bw = lay.size.width + 12.dp.toPx(); val bh = lay.size.height + 4.dp.toPx()
        val bx = size.width - bw - badgeRight; val by = 2.dp.toPx()
        if (known.isNotEmpty()) drawRoundRect(if (clears) Color(0xFFDDF3E2) else Color(0xFFFCE3E3), Offset(bx, by), Size(bw, bh), CornerRadius(6.dp.toPx()))
        drawText(lay, topLeft = Offset(bx + 6.dp.toPx(), by + 2.dp.toPx()))
    }

    // distance axis and glide used
    val half = r.rangeM / 2
    label(m, "0", Offset(left - 4.dp.toPx(), bottom + 2.dp.toPx()), dimC, 10)
    label(m, Fmt.distStr(half), Offset(x(half) - 24.dp.toPx(), bottom + 2.dp.toPx()), dimC, 10)
    labelEnd(m, Fmt.distStr(r.rangeM), right, bottom + 2.dp.toPx(), dimC, 10)
    label(m, "L/D ${"%.1f".format(r.groundGlide)} over ground", Offset(left + 10.dp.toPx(), bottom - 30.dp.toPx()), textC, 10)
    // nice height marks at the left
    val step = niceStep((hi - lo) / 3)
    var h = ceil(lo / step) * step
    while (h < hi) {
        if (h > lo + step * 0.3) {
            drawLine(dimC.copy(alpha = 0.25f), Offset(left, y(h)), Offset(right, y(h)), 0.6.dp.toPx())
        }
        h += step
    }
}

private fun niceStep(raw: Double): Double {
    val steps = doubleArrayOf(50.0, 100.0, 200.0, 250.0, 500.0, 1000.0)
    return steps.firstOrNull { it >= raw } ?: 1000.0
}
