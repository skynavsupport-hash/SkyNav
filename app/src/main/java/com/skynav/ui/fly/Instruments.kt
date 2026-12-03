package com.skynav.ui.fly

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skynav.core.ThermalState
import com.skynav.core.Wind
import com.skynav.ui.Fmt
import com.skynav.ui.Sky
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A single instrument box: small label, big tabular number, unit. */
@Composable
fun DataTile(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Sky.text,
    valueSize: TextUnit = 30.sp,
) {
    Column(
        modifier
            .background(Sky.panel, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(label, color = Sky.dim, fontSize = 11.sp, fontWeight = if (Sky.sun) FontWeight.Bold else FontWeight.Medium, letterSpacing = 1.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                value, color = valueColor, fontSize = valueSize,
                fontWeight = if (Sky.sun) FontWeight.Black else FontWeight.Bold,
                fontFamily = FontFamily.Monospace, maxLines = 1,
            )
            Text(" $unit", color = Sky.dim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp))
        }
    }
}

/**
 * Vertical vario bar (−5…+5 m/s), Flyskyhy-style: filled from zero towards the current value,
 * with a white tick for the 30 s average.
 */
@Composable
fun VarioBar(vario: Double, average: Double, modifier: Modifier = Modifier, width: Dp = 22.dp) {
    Canvas(modifier.width(width).background(Sky.panel, RoundedCornerShape(8.dp))) {
        val range = 5.0
        val mid = size.height / 2
        fun y(v: Double) = (mid - (v.coerceIn(-range, range) / range) * mid).toFloat()
        // scale ticks every 1 m/s
        for (i in -4..4) {
            val yy = y(i.toDouble())
            drawLine(Sky.dim.copy(alpha = 0.5f), Offset(0f, yy), Offset(size.width * (if (i == 0) 1f else 0.35f), yy), 2f)
        }
        val top = min(y(vario), mid)
        val bottom = max(y(vario), mid)
        drawRoundRect(
            Sky.varioColor(vario), topLeft = Offset(size.width * 0.2f, top),
            size = Size(size.width * 0.6f, max(bottom - top, 2f)),
        )
        val ya = y(average)
        drawLine(Color.White, Offset(0f, ya), Offset(size.width, ya), 5f)
    }
}

/** Wind arrow (pointing where the wind blows TO) with speed in km/h. */
@Composable
fun WindIndicator(wind: Wind?, mapBearing: Double, modifier: Modifier = Modifier) {
    Column(
        modifier.background(Sky.panel, RoundedCornerShape(12.dp)).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(54.dp)) {
            drawCircle(Sky.dim.copy(alpha = 0.4f), style = Stroke(2f))
            if (wind != null && wind.speed > 0.5) {
                val toDeg = (wind.fromDeg + 180 - mapBearing).toFloat()
                rotate(toDeg) {
                    val c = center; val r = size.minDimension / 2 * 0.85f
                    val p = Path().apply {
                        moveTo(c.x, c.y - r)
                        lineTo(c.x + r * 0.42f, c.y + r * 0.1f)
                        lineTo(c.x + r * 0.14f, c.y + r * 0.1f)
                        lineTo(c.x + r * 0.14f, c.y + r * 0.8f)
                        lineTo(c.x - r * 0.14f, c.y + r * 0.8f)
                        lineTo(c.x - r * 0.14f, c.y + r * 0.1f)
                        lineTo(c.x - r * 0.42f, c.y + r * 0.1f)
                        close()
                    }
                    drawPath(p, Sky.accent)
                }
            }
        }
        Text(
            wind?.let { Fmt.kmh(it.speed) } ?: "--",
            color = Sky.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
        )
        Text(Fmt.speedU, color = Sky.dim, fontSize = 10.sp)
    }
}

/**
 * Thermal assistant: the glider sits in the centre, heading up (track-up). Recent climb
 * samples are dots coloured and sized by lift; the estimated core is a ring with a line
 * from the glider, so the pilot can see at a glance which way to shift the circle.
 */
@Composable
fun ThermalAssistantView(state: ThermalState, track: Double, modifier: Modifier = Modifier, rangeM: Double = 120.0) {
    Box(modifier.background(Sky.panel, RoundedCornerShape(16.dp))) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val c = center
            val scale = (size.minDimension / 2) / rangeM.toFloat()
            val rot = Math.toRadians(track) // rotate so the glider heading points up
            fun toScreen(e: Double, n: Double): Offset {
                // rotate world (east, north) into track-up screen coordinates
                val x = e * cos(rot) - n * sin(rot)
                val y = e * sin(rot) + n * cos(rot)
                return Offset(c.x + (x * scale).toFloat(), c.y - (y * scale).toFloat())
            }
            drawCircle(Sky.dim.copy(alpha = 0.25f), radius = size.minDimension / 2, style = Stroke(2f))
            drawCircle(Sky.dim.copy(alpha = 0.15f), radius = size.minDimension / 4, style = Stroke(2f))

            for (s in state.samples) {
                val p = toScreen(s.east, s.north)
                val r = (3 + abs(s.vario).coerceAtMost(5.0) * 2.2).toFloat()
                drawCircle(Sky.varioColor(s.vario).copy(alpha = 0.85f), radius = r, center = p)
            }
            val ce = state.coreEast; val cn = state.coreNorth
            if (ce != null && cn != null) {
                val p = toScreen(ce, cn)
                drawLine(Sky.accent, c, p, 4f)
                drawCircle(Sky.accent, radius = 16f, center = p, style = Stroke(5f))
            }
            // glider
            val g = Path().apply {
                moveTo(c.x, c.y - 14f); lineTo(c.x + 12f, c.y + 10f); lineTo(c.x, c.y + 4f); lineTo(c.x - 12f, c.y + 10f); close()
            }
            drawPath(g, Color.White)
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "${Fmt.vario(state.thermalAverage)} ${Fmt.varioU}  ·  +${Fmt.alt(state.thermalGain)} ${Fmt.altU}",
                color = Sky.text, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
fun StatusChip(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.background(Sky.panel, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(Modifier.size(8.dp)) { drawCircle(color) }
        Text(text, color = Sky.text, fontSize = 12.sp)
    }
}
