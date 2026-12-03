package com.skynav.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.skynav.R

/** Condensed instrument font (Barlow Semi Condensed, SIL Open Font Licence), like SeeYou's. */
val Condensed = FontFamily(
    Font(R.font.barlow_bold, FontWeight.Bold),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_medium, FontWeight.Medium),
)

/**
 * Text with a contrasting outline so it reads directly on top of the map:
 * white with a black edge at night/default, black with a white edge in sunlight mode.
 */
@Composable
fun OutlinedText(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Bold,
    color: Color = Sky.text,
    outline: Color = if (Sky.sun) Color.White else Color.Black,
    outlineWidthEm: Float = 0.12f,
    align: TextAlign = TextAlign.Start,
) {
    val strokePx = with(LocalDensity.current) { size.toPx() } * outlineWidthEm
    val base = TextStyle(fontFamily = Condensed, fontWeight = weight, fontSize = size, lineHeight = 1.0.em, textAlign = align)
    Box(modifier) {
        Text(
            text, maxLines = 1, softWrap = false,
            style = base.copy(color = outline, drawStyle = Stroke(width = strokePx, join = StrokeJoin.Round)),
        )
        Text(text, maxLines = 1, softWrap = false, style = base.copy(color = color))
    }
}

/** Units like "km/h" are drawn stacked (km over h) as in SeeYou; others on one line. */
@Composable
fun StackedUnit(unit: String, size: TextUnit, modifier: Modifier = Modifier) {
    if (unit.isEmpty()) return
    val parts = unit.split('/')
    if (parts.size == 2) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            OutlinedText(parts[0], size, weight = FontWeight.SemiBold)
            // fraction bar with its own outline
            Box(Modifier.width(with(LocalDensity.current) { (size.toPx() * 1.4f).toDp() }).height(4.dp)
                .background(if (Sky.sun) Color.White else Color.Black)
                .padding(vertical = 1.dp)) {
                Box(Modifier.fillMaxSize().background(Sky.text))
            }
            OutlinedText(parts[1], size, weight = FontWeight.SemiBold)
        }
    } else OutlinedText(unit, size, modifier, weight = FontWeight.SemiBold)
}

/** Value + unit + label, the SeeYou tile layout. Sizes are given for the value. */
@Composable
fun InstrumentText(value: String, unit: String, label: String, valueSize: TextUnit, valueColor: Color = Sky.text,
                   modifier: Modifier = Modifier, centered: Boolean = false) {
    Column(modifier, horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        Row(verticalAlignment = Alignment.Bottom) {
            OutlinedText(value, valueSize, color = valueColor)
            StackedUnit(unit, (valueSize.value * 0.30f).coerceAtLeast(10f).sp)
        }
        OutlinedText(label, ((valueSize.value * 0.30f).coerceIn(10f, 20f) * Sky.labelScale).sp, weight = FontWeight.Medium)
    }
}
