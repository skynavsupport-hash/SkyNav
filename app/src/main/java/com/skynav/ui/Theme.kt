package com.skynav.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.skynav.core.FlightPhase
import com.skynav.core.Units
import java.util.Locale
import kotlin.math.abs

/**
 * Two palettes:
 *  - night/default: dark panels, easy on battery and eyes in normal light;
 *  - sun: white panels with black, heavier text and darker signal colours, readable in direct
 *    sunlight through sunglasses (like SeeYou's day mode).
 * [sun] is Compose state, so switching repaints every screen instantly.
 */
object Sky {
    var sun by mutableStateOf(false)
    /** Settings → Display & units → Text size: tile names and map labels (rings, waypoints, pilots …). */
    var labelScale by mutableStateOf(1f)

    val bg get() = if (sun) Color(0xFFF4F4F2) else Color(0xFF0E1116)
    /** translucent instrument panels over the map */
    val panel get() = if (sun) Color(0xF2FFFFFF) else Color(0xCC12161D)
    val panelSolid get() = if (sun) Color(0xFFFFFFFF) else Color(0xFF181D25)
    val text get() = if (sun) Color(0xFF000000) else Color(0xFFF4F6F8)
    val dim get() = if (sun) Color(0xFF3C3C3C) else Color(0xFF9AA4B2)
    /** amber: glider, highlights */
    val accent get() = if (sun) Color(0xFFB85C00) else Color(0xFFFFB020)
    val climb get() = if (sun) Color(0xFF00802B) else Color(0xFF3DDC84)
    val strongClimb get() = if (sun) Color(0xFFB000B0) else Color(0xFFFFD43B)
    val sink get() = if (sun) Color(0xFF0047B3) else Color(0xFF4DA3FF)
    val strongSink get() = if (sun) Color(0xFFC40000) else Color(0xFFFF5A5F)
    val warn get() = if (sun) Color(0xFFD14900) else Color(0xFFFF8A3D)

    fun varioColor(v: Double): Color = when {
        v >= 2.5 -> strongClimb
        v >= 0.2 -> climb
        v <= -2.5 -> strongSink
        v <= -0.5 -> sink
        else -> text
    }
}

@Composable
fun SkyNavTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (Sky.sun) lightColorScheme(
            primary = Sky.accent, onPrimary = Color.White,
            secondary = Sky.climb, background = Sky.bg, surface = Sky.panelSolid,
            onSurface = Sky.text, onBackground = Sky.text,
        ) else darkColorScheme(
            primary = Sky.accent, onPrimary = Color.Black,
            secondary = Sky.climb, background = Sky.bg, surface = Sky.panelSolid,
            onSurface = Sky.text, onBackground = Sky.text,
        ),
        content = content,
    )
}

object Fmt {
    // Unit-aware formatting (units chosen in Settings, see core.Units)
    fun alt(m: Double) = Units.alt(m)
    fun vario(v: Double) = Units.vario(v)
    fun kmh(ms: Double) = Units.speed(ms)
    fun km(m: Double) = Units.dist(m)
    /** Distance as (number, unit), metres under 1 km. */
    fun dist(m: Double) = Units.distPair(m)
    /** "100 m" / "5.2 km". */
    fun distStr(m: Double) = Units.distPair(m).let { "${it.first} ${it.second}" }
    val altU get() = Units.alt.label
    val varioU get() = Units.vario.label
    val speedU get() = Units.speed.label
    val distU get() = Units.dist.label
    fun glide(g: Double?) = g?.let { String.format(Locale.US, "%.0f", it) } ?: "--"
    fun duration(sec: Long): String {
        val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d", h, m) else String.format(Locale.US, "%d:%02d", m, s)
    }
    /** Always H:MM:SS (tracklogs: "1:41" could be read as minutes). */
    fun hms(sec: Long): String = String.format(Locale.US, "%d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60)
    fun phase(p: FlightPhase) = when (p) {
        FlightPhase.ON_GROUND -> "Ready"
        FlightPhase.FLYING -> "Flying"
        FlightPhase.LANDED -> "Landed"
    }
}

/** Settings → Display & units → Text size as a factor: Small 0.85, Medium 1, Large 1.4, Extra large 2 (twice the normal size). */
fun textScale(setting: Int): Float = when (setting) { 0 -> 0.85f; 2 -> 1.4f; 3 -> 2f; else -> 1f }
