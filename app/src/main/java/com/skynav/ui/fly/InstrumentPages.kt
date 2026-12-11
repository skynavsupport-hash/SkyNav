package com.skynav.ui.fly

import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import com.skynav.ui.InstrumentText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skynav.core.FlightData
import com.skynav.ui.Fmt
import com.skynav.ui.Sky
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Groups for the tile picker, in the order they're listed. */
enum class InstGroup(val title: String) {
    HEIGHT("Height"), CLIMB("Climb and thermals"), SPEED("Speed, glide and wind"), TASK("Task"),
    NAV("Takeoff and Go to"), XC("XC and FAI triangle"), FORECAST("Forecast (Open-Meteo)"), TIME("Time"),
    AIR("Air sensors (vario with sensors, e.g. Vector Vario)"),
    VECTOR("Vector Vario (netto, airspeed, glide, heading, G)"),
}

/**
 * Everything that can go in a tile. [label] is the short name on the tile; [title] and [desc] explain
 * it in the picker. (Saved layouts store the enum name, so labels can change freely.)
 */
enum class Inst(val label: String, val group: InstGroup, val title: String, val desc: String) {
    VARIO("VARIO", InstGroup.CLIMB, "Vario", "Climb rate now"),
    ALT("ALT", InstGroup.HEIGHT, "Altitude", "Height above sea level"),
    AGL("AGL", InstGroup.HEIGHT, "Height above ground", "Height above the ground"),
    GPS_ALT("GPS ALT", InstGroup.HEIGHT, "GPS altitude", "From GPS only"),
    GROUND("TERRAIN", InstGroup.HEIGHT, "Terrain height", "Ground height below you"),
    SPEED("GND SPEED", InstGroup.SPEED, "Ground speed", "Speed over the ground"),
    LD("L/D", InstGroup.SPEED, "Glide ratio", "Glide ratio over ground, averaged as set in Settings → Display & units (5–60 s)"),
    AVG("AVG VARIO", InstGroup.CLIMB, "Average vario", "Climb averaged over the time set in Settings → Display & units (30 s to start)"),
    AVG_NETTO_EST("AVG NETTO EST", InstGroup.CLIMB, "Average netto (estimated)", "SkyNav's netto estimate for any vario, averaged over the same time as Average vario"),
    WIND("WIND", InstGroup.SPEED, "Wind speed", "From the vario (VV) or circles, else forecast (dim)"),
    WIND_DIR("WIND FROM", InstGroup.SPEED, "Wind direction", "Where it blows from (dim = forecast)"),
    TRACK("TRACK", InstGroup.SPEED, "Track", "Direction of travel, °"),
    HEADING_DEG("HEADING °", InstGroup.SPEED, "Heading (°)", "The heading line on the map, in ° and N/NE…: the phone's compass when you're slow, the last direction you moved in when standing still, your track when flying"),
    THERMAL_AVG("THERMAL AVG", InstGroup.CLIMB, "Thermal average", "Average climb in this thermal"),
    THERMAL_GAIN("THERMAL GAIN", InstGroup.CLIMB, "Thermal gain", "Height gained in this thermal"),
    THERMAL_TIME("THERMAL TIME", InstGroup.CLIMB, "Time in thermal", "Time circling"),
    CORE("TO CORE", InstGroup.CLIMB, "To thermal core", "Arrow and distance to the core"),
    FLIGHT_TIME("FLIGHT TIME", InstGroup.TIME, "Flight time", "Since takeoff"),
    DIST_TAKEOFF("FROM TAKEOFF", InstGroup.NAV, "Distance from takeoff", "Straight line to takeoff"),
    TRACK_LEN("TRACK LENGTH", InstGroup.XC, "Track length", "Distance flown along the track"),
    MAX_ALT("MAX ALT", InstGroup.HEIGHT, "Highest altitude", "This flight"),
    MAX_CLIMB("BEST CLIMB", InstGroup.CLIMB, "Best climb", "Best 30 s climb this flight"),
    CLOCK("TIME", InstGroup.TIME, "Clock", "Time of day"),
    NEXT_DIST("NEXT TP", InstGroup.TASK, "Next turnpoint", "Distance to next turnpoint"),
    GOAL_DIST("TO GOAL", InstGroup.TASK, "Distance to goal", "Along the optimised route"),
    REQ_LD("REQ L/D", InstGroup.TASK, "Required glide", "Glide needed to reach goal"),
    ARR_GOAL("ARR GOAL", InstGroup.TASK, "Arrival at goal", "Height left at goal"),
    SPEED_SECTION("SPEED SECTION", InstGroup.TASK, "Speed section time", "Time since the start"),
    START_IN("START IN", InstGroup.TASK, "Start countdown", "Time to start gate"),
    GOTO_DIST("GO TO", InstGroup.NAV, "Go-to distance", "Arrow and distance"),
    GOTO_ARR("ARR GO TO", InstGroup.NAV, "Arrival at Go-to point", "Height left at Go-to point"),
    ARR_TAKEOFF("ARR TAKEOFF", InstGroup.NAV, "Arrival at takeoff", "Height left at takeoff"),
    TASK_DONE("TASK DONE", InstGroup.TASK, "Task distance done", "Task distance completed"),
    XC_DIST("XC DISTANCE", InstGroup.XC, "XC distance", "As XContest scores it"),
    FAI_TRI("TRIANGLE", InstGroup.XC, "Triangle if closed now", "Size if you head back now"),
    FAI_CLOSE("FAI CLOSING", InstGroup.XC, "Distance to close", "Distance to close it"),
    FAI_TO_AREA("TO FAI AREA", InstGroup.XC, "To FAI area", "Distance to the FAI area"),
    FAI_BEST("FAI BEST", InstGroup.XC, "Best FAI triangle", "Largest so far"),
    FLAT_BEST("FLAT TRIANGLE", InstGroup.XC, "Best flat triangle", "Largest closed triangle of any shape (XContest)"),
    FC_BASE("CLOUDBASE", InstGroup.FORECAST, "Forecast cloudbase", "Cumulus base here, this hour"),
    FC_TOP("LIFT TOP", InstGroup.FORECAST, "Forecast usable top", "Highest usable lift here, this hour"),
    FC_TO_TOP("TO TOP", InstGroup.FORECAST, "Height to top", "Forecast top minus your altitude"),
    AIR_TEMP("AIR TEMP", InstGroup.AIR, "Air temperature", "From the vario's sensor"),
    TEMP_TREND("TEMP TREND", InstGroup.AIR, "Temperature trend", "Change over the last minute; rising = warm air"),
    HUMIDITY("HUMIDITY", InstGroup.AIR, "Humidity", "Relative humidity from the vario"),
    CB_MEAS("BASE MEASURED", InstGroup.AIR, "Cloudbase measured", "Where cumulus form, worked out in your climbs from the vario's temperature and humidity (dew point): updated in each climb, dim after an hour"),
    CB_TO("TO BASE", InstGroup.AIR, "To cloudbase (measured)", "How far below the measured cloudbase you are"),
    AIRSPEED("AIRSPEED", InstGroup.AIR, "Airspeed", "True airspeed from the vario"),
    NETTO_EST("NETTO EST", InstGroup.CLIMB, "Netto (estimated)", "How fast the air rises or sinks, estimated for any vario: airspeed from the wind found in circles, your wing's sink from Settings → Pilot & wing → wing class. Shows once a wind is known"),
    NETTO("NETTO", InstGroup.VECTOR, "Netto vario", "How fast the air itself rises or sinks: your climb with the wing's own sink taken out (Vector Vario)"),
    AVG_NETTO("AVG NETTO", InstGroup.VECTOR, "Average netto", "The Vector Vario's netto averaged over the same time as Average vario"),
    IAS("IAS", InstGroup.VECTOR, "Indicated airspeed", "Airspeed as the wing feels it: trim, bar and stall speeds stay the same at any height (Vector Vario)"),
    VV_LD("L/D VV", InstGroup.VECTOR, "Glide ratio (vario)", "The Vector Vario's compensated glide over ground, averaged like L/D (Settings → Display & units, 5–60 s)"),
    VV_HEADING("HEADING", InstGroup.VECTOR, "Heading", "Where the wing points, ° true, from the vario's compass (not the direction of travel)"),
    G_LOAD("G", InstGroup.VECTOR, "G-force", "Load factor from the vario: 1.0 in straight flight, more in turns and spirals");

    data class Shown(val value: String, val unit: String, val color: Color = Sky.text)
    /** A distance tile value: metres under 1 km. */
    private fun dShown(m: Double, color: Color = Sky.text) = Fmt.dist(m).let { Shown(it.first, it.second, color) }

    fun show(d: FlightData): Shown = when (this) {
        VARIO -> Shown(Fmt.vario(d.varioShown), Fmt.varioU, Sky.varioColor(d.varioShown))
        ALT -> Shown(Fmt.alt(d.altitude), Fmt.altU)
        AGL -> d.agl?.let { Shown(Fmt.alt(it), Fmt.altU, if (it < 150) Sky.warn else Sky.text) } ?: Shown("--", Fmt.altU)
        GPS_ALT -> Shown(Fmt.alt(d.gpsAltitude), Fmt.altU)
        GROUND -> d.groundElevation?.let { Shown(Fmt.alt(it), Fmt.altU) } ?: Shown("--", Fmt.altU)
        SPEED -> Shown(Fmt.kmh(d.groundSpeed), Fmt.speedU)
        LD -> Shown(Fmt.glide(d.glideRatio), "")
        AVG -> Shown(Fmt.vario(d.avgVario), "", Sky.varioColor(d.avgVario))
        // same wind as the arrow; dimmed when it's the forecast or a rough/old measurement
        WIND -> com.skynav.data.ForecastStore.windToShow(d).let { w ->
            Shown(w?.let { Fmt.kmh(it.first.speed) } ?: "--", Fmt.speedU + if (w?.first?.fromVario == true) " VV" else "",
                if (w != null && (w.second || w.first.quality < 3 ||
                        !com.skynav.core.WindChoice.isRepresentative(w.first, d.timeMs, d.altitude))) Sky.dim else Sky.text)
        }
        FC_BASE, FC_TOP, FC_TO_TOP -> {
            val f = if (d.hasFix) com.skynav.data.ForecastStore.now(d.lat, d.lon) else null
            when (this) {
                FC_BASE -> when {
                    f?.cloudBase == null -> Shown("--", Fmt.altU)
                    f.blue -> Shown("BLUE", "")
                    else -> Shown(Fmt.alt(f.cloudBase!!), Fmt.altU)
                }
                FC_TOP -> f?.usableTop?.let { Shown(Fmt.alt(it), Fmt.altU) } ?: Shown("--", Fmt.altU)
                else -> f?.usableTop?.let { val h = it - d.altitude
                    Shown((if (h >= 0) "+" else "") + Fmt.alt(h), Fmt.altU, if (h < 100) Sky.warn else Sky.text) } ?: Shown("--", Fmt.altU)
            }
        }
        WIND_DIR -> com.skynav.data.ForecastStore.windToShow(d).let { w ->
            Shown(w?.let { compass(it.first.fromDeg) } ?: "--", if (w?.first?.fromVario == true) "VV" else "",
                if (w != null && (w.second || w.first.quality < 3 ||
                        !com.skynav.core.WindChoice.isRepresentative(w.first, d.timeMs, d.altitude))) Sky.dim else Sky.text)
        }
        TRACK -> Shown(String.format(Locale.US, "%03.0f", d.track), "°")
        HEADING_DEG -> com.skynav.core.instruments.HeadingLine.deg?.let { h -> ((h % 360 + 360) % 360).let {
            Shown(String.format(Locale.US, "%03.0f", it), "° " + compass(it)) } } ?: Shown("--", "°")
        THERMAL_AVG -> if (d.thermal.thermalling) Shown(Fmt.vario(d.thermal.thermalAverage), "", Sky.varioColor(d.thermal.thermalAverage)) else Shown("--", "")
        THERMAL_GAIN -> if (d.thermal.thermalling) Shown(Fmt.alt(d.thermal.thermalGain), Fmt.altU) else Shown("--", "")
        CORE -> {
            val dist = d.thermal.coreDistance; val brg = d.thermal.coreBearing
            if (d.thermal.thermalling && dist != null && brg != null) {
                // arrow relative to where you're flying: ↑ = straight ahead, → = to your right
                val rel = ((brg - d.track) % 360 + 360) % 360
                val arrow = "↑↗→↘↓↙←↖"[(((rel + 22.5) / 45).toInt()) % 8]
                Shown("$arrow ${Fmt.alt(dist)}", Fmt.altU, Sky.accent)
            } else Shown("--", Fmt.altU)
        }
        THERMAL_TIME -> if (d.thermal.thermalling) Shown(Fmt.duration(d.thermal.thermalSeconds.toLong()), "") else Shown("--", "")
        FLIGHT_TIME -> Shown(Fmt.duration(d.flightSeconds), "")
        DIST_TAKEOFF -> dShown(d.distanceFromTakeoff)
        TRACK_LEN -> dShown(d.trackLength)
        MAX_ALT -> Shown(Fmt.alt(d.maxAltitude), Fmt.altU)
        MAX_CLIMB -> Shown(Fmt.vario(d.maxClimb), "")
        CLOCK -> Shown(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(if (d.timeMs > 0) d.timeMs else System.currentTimeMillis())), "")
        // While a "Go to" is set it takes over the NEXT TP tile (like SeeYou's goto)
        NEXT_DIST -> d.goTo?.let { dShown(it.distance, Sky.accent) }
            // after goal there's no next turnpoint (it showed the distance back to the goal line, Dec 2026)
            ?: if (d.task.active && !d.task.goalReached) dShown(d.task.distanceToNext) else Shown("--", "")
        GOTO_DIST -> d.goTo?.let {
            val rel = ((it.bearing - d.track) % 360 + 360) % 360
            Fmt.dist(it.distance).let { (v, u) -> Shown("${"↑↗→↘↓↙←↖"[(((rel + 22.5) / 45).toInt()) % 8]} $v", u, Sky.accent) }
        } ?: Shown("--", Fmt.distU)
        ARR_TAKEOFF -> d.takeoffArrival?.let {
            Shown((if (it >= 0) "+" else "") + Fmt.alt(it), Fmt.altU, if (it >= 0) Sky.climb else Sky.strongSink)
        } ?: Shown("--", Fmt.altU)
        GOTO_ARR -> d.goTo?.arrival?.let {
            Shown((if (it >= 0) "+" else "") + Fmt.alt(it), Fmt.altU, if (it < 100) Sky.warn else Sky.climb)
        } ?: Shown("--", Fmt.altU)
        GOAL_DIST -> if (d.task.active) dShown(d.task.distanceToGoal) else Shown("--", "")
        REQ_LD -> Shown((d.goTo?.requiredGlide ?: d.task.requiredGlideGoal)?.let { if (it >= 99) "--" else String.format(Locale.US, "%.1f", it) } ?: "--", "")
        ARR_GOAL -> d.arrivalGoal?.let {
            Shown((if (it >= 0) "+" else "") + Fmt.alt(it), Fmt.altU, if (it >= 0) Sky.climb else Sky.strongSink)
        } ?: Shown("--", "")
        SPEED_SECTION -> Shown(d.task.speedSectionSeconds?.let { Fmt.duration(it) } ?: "--", "")
        // Triangle you'd have if you headed back now; green once it's a valid FAI triangle
        FAI_TRI -> if (d.fai.active) dShown(d.fai.triangleIfClosed, if (d.fai.inSector) Sky.climb else Sky.text) else Shown("--", Fmt.distU)
        TASK_DONE -> when {
            // from the start; a task without a start (SSS) counts from takeoff
            !d.task.active || (d.task.hasStart && !d.task.started) -> Shown("--", Fmt.distU)
            d.task.goalReached -> dShown(d.task.taskDistance, Sky.climb)
            else -> dShown((d.task.taskDistance - d.task.distanceToGoal).coerceIn(0.0, d.task.taskDistance))
        }
        XC_DIST -> dShown(d.xcDistance)
        FAI_CLOSE -> if (d.fai.active) Shown(if (d.fai.closedNow) "✓" else Fmt.dist(d.fai.closingDistance).first,
            if (d.fai.closedNow) "" else Fmt.dist(d.fai.closingDistance).second, if (d.fai.closedNow) Sky.climb else Sky.text) else Shown("--", Fmt.distU)
        FAI_BEST -> if (d.fai.bestDistance > 0) dShown(d.fai.bestDistance, Sky.climb) else Shown("--", Fmt.distU)
        FLAT_BEST -> if (d.fai.flatScored > 0) dShown(d.fai.flatScored, Sky.text) else Shown("--", Fmt.distU)
        FAI_TO_AREA -> if (d.fai.active) Shown(if (d.fai.inSector) "IN" else Fmt.dist(d.fai.distanceToSector).first,
            if (d.fai.inSector) "" else Fmt.dist(d.fai.distanceToSector).second, if (d.fai.inSector) Sky.climb else Sky.text) else Shown("--", "")
        CB_MEAS -> d.cloudbaseMeasured?.let { Shown(Fmt.alt(it), Fmt.altU, if (d.timeMs - d.cloudbaseAtMs > 3_600_000) Sky.dim else Sky.text) } ?: Shown("--", Fmt.altU)
        CB_TO -> d.cloudbaseMeasured?.let { val h = it - d.altitude
            Shown((if (h >= 0) "" else "+") + Fmt.alt(kotlin.math.abs(h)), Fmt.altU, if (h < 200) Sky.warn else Sky.text) } ?: Shown("--", Fmt.altU)
        AIR_TEMP -> d.airTemp?.let { Shown(String.format(Locale.US, "%.1f", it), "°C") } ?: Shown("--", "°C")
        TEMP_TREND -> d.tempTrend?.let {
            Shown(String.format(Locale.US, "%+.1f", it), "°C/min", when { it >= 0.3 -> Sky.climb; it <= -0.3 -> Sky.accent; else -> Sky.text })
        } ?: Shown("--", "°C/min")
        HUMIDITY -> d.humidity?.let { Shown(String.format(Locale.US, "%.0f", it), "%") } ?: Shown("--", "%")
        AIRSPEED -> d.airspeed?.let { Shown(Fmt.kmh(it), Fmt.speedU) } ?: Shown("--", Fmt.speedU)
        NETTO_EST -> d.nettoEst?.let { Shown(Fmt.vario(it), Fmt.varioU, Sky.varioColor(it)) } ?: Shown("--", Fmt.varioU)
        NETTO -> d.netto?.let { Shown(Fmt.vario(it), Fmt.varioU, Sky.varioColor(it)) } ?: Shown("--", Fmt.varioU)
        AVG_NETTO -> d.avgNetto?.let { Shown(Fmt.vario(it), Fmt.varioU, Sky.varioColor(it)) } ?: Shown("--", Fmt.varioU)
        AVG_NETTO_EST -> d.avgNettoEst?.let { Shown(Fmt.vario(it), Fmt.varioU, Sky.varioColor(it)) } ?: Shown("--", Fmt.varioU)
        IAS -> d.ias?.let { Shown(Fmt.kmh(it), Fmt.speedU) } ?: Shown("--", Fmt.speedU)
        VV_LD -> Shown(Fmt.glide(d.vvGlide), "")
        VV_HEADING -> d.vvHeading?.let { Shown(String.format(Locale.US, "%03.0f", it), "° " + compass(it)) } ?: Shown("--", "°")
        G_LOAD -> d.gLoad?.let { Shown(String.format(Locale.US, "%.1f", it), "G", when { it >= 3.0 -> Sky.strongSink; it >= 2.0 -> Sky.warn; else -> Sky.text }) } ?: Shown("--", "G")
        START_IN -> Shown(d.task.startCountdown?.let { c -> if (c > 0) String.format(Locale.US, "%d:%02d", c / 60, c % 60) else "OPEN" } ?: "--", "")
    }

    companion object {
        fun parse(s: String) = runCatching { valueOf(s.trim()) }.getOrNull()
        private fun compass(deg: Double): String {
            val names = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
            return names[(((deg + 22.5) % 360) / 45).toInt()]
        }
    }
}


/** One instrument tile, positioned as fractions of the instrument area. [bg] = panel opacity 0..1. */
data class TileSpec(val inst: Inst, val x: Float, val y: Float, val w: Float, val h: Float, val bg: Float = 0f)

typealias PageLayout = List<List<TileSpec>>

/**
 * Tile pages arranged for one screen shape, for another (portrait ↔ landscape), keeping the tiles' look: each page's
 * tiles keep their sizes on the screen and their places relative to each other (so the same text size and spacing),
 * shrunk together only if they don't fit. The block goes to the same side it was on: a block along the bottom stays
 * at the bottom, one in a corner stays in that corner, one across the whole width is centred. Sizes in any unit (dp).
 */
fun adaptPages(p: PageLayout, srcW: Float, srcH: Float, dstW: Float, dstH: Float): PageLayout = p.map { page ->
    if (page.isEmpty() || srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0) return@map page
    val l = page.minOf { it.x } * srcW; val t = page.minOf { it.y } * srcH
    val r = page.maxOf { it.x + it.w } * srcW; val b = page.maxOf { it.y + it.h } * srcH
    val bw = (r - l).coerceAtLeast(1f); val bh = (b - t).coerceAtLeast(1f)
    val k = minOf(1f, dstW / bw, dstH / bh)
    val nw = bw * k; val nh = bh * k
    val edge = 0.06f
    val nl = when {
        l <= srcW * edge && r >= srcW * (1 - edge) -> (dstW - nw) / 2
        l <= srcW * edge -> 0f
        r >= srcW * (1 - edge) -> dstW - nw
        else -> (l + bw / 2) / srcW * dstW - nw / 2
    }.coerceIn(0f, (dstW - nw).coerceAtLeast(0f))
    val nt = when {
        t <= srcH * edge && b >= srcH * (1 - edge) -> (dstH - nh) / 2
        b >= srcH * (1 - edge) -> dstH - nh
        t <= srcH * edge -> 0f
        else -> (t + bh / 2) / srcH * dstH - nh / 2
    }.coerceIn(0f, (dstH - nh).coerceAtLeast(0f))
    page.map { s -> s.copy(x = (nl + (s.x * srcW - l) * k) / dstW, y = (nt + (s.y * srcH - t) * k) / dstH,
        w = s.w * srcW * k / dstW, h = s.h * srcH * k / dstH) }
}

/**
 * The pages fitted to a panel of their own (landscape split screen): the tiles spread over the whole width, and the
 * empty rows between them (where the map shows in portrait) taken out, so they fill the panel top to bottom.
 */
fun fitPanel(p: PageLayout): PageLayout = p.map { page ->
    if (page.isEmpty()) return@map page
    val l = page.minOf { it.x }; val r = page.maxOf { it.x + it.w }
    val bw = (r - l).coerceAtLeast(0.01f)
    // the heights the tiles cover, merged; the gaps between them removed
    val spans = page.map { it.y to it.y + it.h }.sortedBy { it.first }
    val merged = ArrayList<Pair<Float, Float>>()
    for (sp in spans) {
        val last = merged.lastOrNull()
        if (last != null && sp.first <= last.second + 0.001f) merged[merged.size - 1] = last.first to maxOf(last.second, sp.second)
        else merged += sp
    }
    val total = merged.sumOf { (it.second - it.first).toDouble() }.toFloat().coerceAtLeast(0.01f)
    fun mapY(y: Float): Float {
        var acc = 0f
        for ((a, b) in merged) {
            if (y <= a) return acc
            if (y <= b) return acc + (y - a)
            acc += b - a
        }
        return acc
    }
    page.map { t ->
        val y0 = mapY(t.y); val y1 = mapY(t.y + t.h)
        t.copy(x = (t.x - l) / bw, w = t.w / bw, y = y0 / total, h = ((y1 - y0) / total).coerceAtLeast(0.02f))
    }
}

private fun f(v: Float) = String.format(Locale.US, "%.3f", v)

fun writePages(p: PageLayout): String = p.joinToString("|") { page ->
    page.joinToString(";") { t -> "${t.inst.name}@${f(t.x)},${f(t.y)},${f(t.w)},${f(t.h)},${f(t.bg)}" }
}

/** Reads the saved layout. Older row-based layouts (no positions) are replaced by the new default. */
fun parsePages(s: String): PageLayout {
    if (!s.contains('@')) return standardPages()
    return s.split('|').map { page ->
        page.split(';').mapNotNull { t ->
            val inst = Inst.parse(t.substringBefore('@')) ?: return@mapNotNull null
            val n = t.substringAfter('@').split(',').mapNotNull { it.toFloatOrNull() }
            if (n.size < 4) null else TileSpec(inst, n[0], n[1], n[2], n[3], n.getOrElse(4) { 0f })
        }
    }.filter { it.isNotEmpty() }.ifEmpty { standardPages() }
}

private const val SNAP_X = 0.025f
private const val SNAP_Y = 0.018f
private const val GAP = 0.008f

private fun snapTo(v: Float, cands: List<Float>, thr: Float): Float? =
    cands.minByOrNull { kotlin.math.abs(it - v) }?.takeIf { kotlin.math.abs(it - v) < thr }

// ---- Edit grid: 48 columns × 40 rows. A tile covers whole cells, drawn with a small margin so neighbours
// keep an even gap; sizes therefore come in steps and equal sizes are easy to reach.
const val GRID_COLS = 48
/** Narrowest tile: 6 of the 48 columns, so 8 fit side by side; 7 columns gives 7 across (six of 7 and one of 6) and
 *  8 columns 6 across: sizes go up in half the earlier steps. Old layouts (12 or 24 columns) keep their places and sizes
 *  exactly, as every old column is a whole number of new ones. */
const val MIN_COLS = 6
/** The narrowest tile allowed now: [MIN_COLS] in portrait; in landscape the same width on the screen, so fewer
 *  columns (a tile laid out in portrait keeps its size there instead of growing to 6 columns). Set by the tile view. */
var gridMinCols = MIN_COLS
const val GRID_ROWS = 40
private const val GM_X = 0.004f
private const val GM_Y = 0.003f
private const val GW = 1f / GRID_COLS
private const val GH = 1f / GRID_ROWS
/** Grid rows above row 0: the strip of the top bar (☰, clock, buttons), where tiles may go too, under the buttons.
 *  Tile positions stay fractions of the area below that strip, so layouts made before keep their places; a tile
 *  up there simply has a negative y. Set by [FreeTiles] from the screen's size. */
var gridTopRows = 0

/** Cells of a tile: column, row, width in columns, height in rows (see core/TileGrid for the layout helpers). */
typealias Cells = com.skynav.core.GridBlock

fun cellsOf(t: TileSpec): Cells {
    val cols = kotlin.math.round((t.w + 2 * GM_X) / GW).toInt().coerceIn(gridMinCols, GRID_COLS)
    val rows = kotlin.math.round((t.h + 2 * GM_Y) / GH).toInt().coerceIn(2, GRID_ROWS + gridTopRows)
    val col = kotlin.math.round((t.x - GM_X) / GW).toInt().coerceIn(0, GRID_COLS - cols)
    val row = kotlin.math.round((t.y - GM_Y) / GH).toInt().coerceIn(-gridTopRows, GRID_ROWS - rows)
    return Cells(col, row, cols, rows)
}

fun TileSpec.onCells(c: Cells) = copy(x = c.col * GW + GM_X, y = c.row * GH + GM_Y, w = c.cols * GW - 2 * GM_X, h = c.rows * GH - 2 * GM_Y)

/** Move on the grid: the top-left corner goes to the nearest grid point; the size keeps its cells. */
fun gridMove(raw: TileSpec): TileSpec { val c = cellsOf(raw); return raw.onCells(c) }

/** Resize on the grid from the bottom-right corner: the top-left corner stays where it is. */
fun gridResize(start: Cells, raw: TileSpec, base: TileSpec): TileSpec {
    val cols = kotlin.math.round((raw.w + 2 * GM_X) / GW).toInt().coerceIn(gridMinCols, GRID_COLS - start.col)
    val rows = kotlin.math.round((raw.h + 2 * GM_Y) / GH).toInt().coerceIn(2, GRID_ROWS - start.row)
    return base.onCells(start.copy(cols = cols, rows = rows))
}

/** Move: snap left/right edges (and top/bottom) to other tiles' edges, with a small gap, or to the screen edge. */
fun snapMove(t: TileSpec, others: List<TileSpec>): TileSpec {
    val xL = listOf(0f) + others.flatMap { listOf(it.x, it.x + it.w + GAP) }
    val xR = listOf(1f) + others.flatMap { listOf(it.x + it.w, it.x - GAP) }
    val yT = listOf(0f) + others.flatMap { listOf(it.y, it.y + it.h + GAP) }
    val yB = listOf(1f) + others.flatMap { listOf(it.y + it.h, it.y - GAP) }
    val left = snapTo(t.x, xL, SNAP_X); val right = snapTo(t.x + t.w, xR, SNAP_X)
    val x = when {
        left != null && (right == null || kotlin.math.abs(left - t.x) <= kotlin.math.abs(right - (t.x + t.w))) -> left
        right != null -> right - t.w
        else -> t.x
    }
    val top = snapTo(t.y, yT, SNAP_Y); val bottom = snapTo(t.y + t.h, yB, SNAP_Y)
    val y = when {
        top != null && (bottom == null || kotlin.math.abs(top - t.y) <= kotlin.math.abs(bottom - (t.y + t.h))) -> top
        bottom != null -> bottom - t.h
        else -> t.y
    }
    return t.copy(x = x.coerceIn(0f, 1f - t.w), y = y.coerceIn(0f, 1f - t.h))
}

/** Resize: snap the right and bottom edges to other tiles' edges or the screen edge. */
fun snapResize(t: TileSpec, others: List<TileSpec>): TileSpec {
    val xR = listOf(1f) + others.flatMap { listOf(it.x + it.w, it.x - GAP) }
    val yB = listOf(1f) + others.flatMap { listOf(it.y + it.h, it.y - GAP) }
    val right = snapTo(t.x + t.w, xR, SNAP_X) ?: (t.x + t.w)
    val bottom = snapTo(t.y + t.h, yB, SNAP_Y) ?: (t.y + t.h)
    return t.copy(w = (right - t.x).coerceIn(0.12f, 1f - t.x), h = (bottom - t.y).coerceIn(0.05f, 1f - t.y))
}

/**
 * Standard layouts, as arranged by the pilot on the phone, on a see-through dark panel (75 % transparent).
 * Task: three rows of three over the bottom third (the top-middle cell left free to see the map).
 * XC: two rows of four at the very bottom. Page 2 = climbing, same grid.
 */
const val TILE_BG = 0.25f

private fun t(inst: Inst, x: Float, y: Float, w: Float, h: Float) = TileSpec(inst, x, y, w, h, TILE_BG)

// Task grid: 3 columns × 3 rows
private val TX = floatArrayOf(0.010f, 0.340f, 0.670f); private const val TW = 0.320f
private val TY = floatArrayOf(0.672f, 0.780f, 0.898f); private val TH = floatArrayOf(0.100f, 0.110f, 0.100f)
private fun task(c: Int, r: Int, inst: Inst) = t(inst, TX[c], TY[r], TW, TH[r])

// XC grid: 4 columns × 2 rows
private val XX = floatArrayOf(0.010f, 0.257f, 0.504f, 0.751f); private const val XW = 0.239f
private val XY = floatArrayOf(0.792f, 0.900f); private const val XH = 0.098f
private fun xc(c: Int, r: Int, inst: Inst) = t(inst, XX[c], XY[r], XW, XH)

private val TASK_PAGE = listOf(
    task(0, 0, Inst.SPEED), task(2, 0, Inst.VARIO),
    task(0, 1, Inst.NEXT_DIST), task(1, 1, Inst.AGL), task(2, 1, Inst.ALT),
    task(0, 2, Inst.DIST_TAKEOFF), task(1, 2, Inst.TASK_DONE), task(2, 2, Inst.GOAL_DIST),
)
private val XC_PAGE = listOf(
    xc(0, 0, Inst.VARIO), xc(1, 0, Inst.SPEED), xc(2, 0, Inst.FLIGHT_TIME), xc(3, 0, Inst.DIST_TAKEOFF),
    xc(0, 1, Inst.XC_DIST), xc(1, 1, Inst.FAI_TRI), xc(2, 1, Inst.ALT), xc(3, 1, Inst.AGL),
)

/** The standard two pages: 1 = Task, 2 = XC. */
fun standardPages(): PageLayout = listOf(TASK_PAGE, XC_PAGE)

/** The standard layouts. [startPage]: the page a first start opens on (after that, the one the pilot last chose). */
enum class LayoutProfile(val label: String, val startPage: Int) {
    TASK("Task", 0), XC("XC", 1);
    fun defaults(): PageLayout = standardPages()
}

/** Kept for old callers: the XC layout. */
val DEFAULT_FREE_PAGES: String get() = writePages(LayoutProfile.XC.defaults())

/**
 * Free-floating instrument tiles over the map (SeeYou Navigator style).
 *
 * Normal mode: tiles show outlined condensed numbers; ◀ ▶ switch pages; hold a tile 1.5 s (on the ground) to edit.
 * Edit mode: drag a tile to move it, drag its corner handle to resize, tap it to select (then change
 * what it shows, its background opacity, or delete it), "+" adds a tile. Saved on "Done".
 */
/**
 * Page arrows (like SeeYou): left/right edges, middle of the screen. With a task being flown, holding them (half a
 * second) skips the target turnpoint (▶) or goes back one (◀); a tap changes the page ([onPage] gets -1 or +1).
 */
@Composable
fun androidx.compose.foundation.layout.BoxScope.PageArrows(d: FlightData, count: Int, editing: Boolean, onPage: (Int) -> Unit) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val recording by com.skynav.service.FlightRepository.running.collectAsState()
    val tk = d.task
    val canSkip = !editing && recording && tk.active && !tk.goalReached && tk.nextType != com.skynav.core.TpType.GOAL
    val canBack = !editing && recording && tk.active && tk.backTo != null
    // not while editing: a tile's move or resize corner under an arrow couldn't be grabbed (Dec 2026);
    // the edit bar has its own ‹ Page 2/3 › then
    if (editing) return
    if (count > 1 || canSkip || canBack) {
        PageArrow(Icons.Rounded.ChevronLeft, Modifier.align(Alignment.CenterStart),
            onLongClick = if (canBack) ({ haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); TaskSkip.back(ctx) }) else null,
        ) { if (count > 1) onPage(-1) }
        PageArrow(Icons.Rounded.ChevronRight, Modifier.align(Alignment.CenterEnd),
            onLongClick = if (canSkip) ({ haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); TaskSkip.skip(ctx, tk.nextName, tk.nextIndex) }) else null,
        ) { if (count > 1) onPage(+1) }
    }
}

@Composable
fun FreeTiles(
    d: FlightData,
    layout: PageLayout,
    profile: LayoutProfile,
    editing: Boolean,
    onEditingChange: (Boolean) -> Unit,
    onLayoutChange: (PageLayout) -> Unit,
    modifier: Modifier = Modifier,
    /** A tap on a forecast tile: when and where the forecast was downloaded, and refresh it. */
    onForecastTap: () -> Unit = {},
    /** The page shown, when it's kept outside (the split screen puts the page arrows on the map). */
    pageState: androidx.compose.runtime.MutableIntState? = null,
    /** Draw the page arrows here (false: they're drawn elsewhere, with [PageArrows]). */
    showArrows: Boolean = true,
    /** At least this background behind each tile (the split screen's panel: tiles as cards). */
    minBg: Float = 0f,
    /** Tiles as cards with an edge (split screen): black on the light theme, white on the dark one. */
    cardEdge: Boolean = false,
    /** The top bar's height: tiles may go up there too (under its buttons); positions count from below it. */
    topRoom: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val ctx0 = androidx.compose.ui.platform.LocalContext.current
    // The page the pilot last chose, kept (also over a restart), task or not: the Task and XC pages are only the starting
    // layout, pilots have their own pages for their own reasons (Dec 2026). A first start opens on the profile's page.
    val uiPrefs = remember { ctx0.getSharedPreferences("skynav_ui", android.content.Context.MODE_PRIVATE) }
    val pageKey = if (pageState != null) "lastPageSplit" else "lastPage"
    val ownPage = remember { mutableIntStateOf(uiPrefs.getInt("lastPage", profile.startPage)) }
    // new tiles: 8×10 in landscape (not the split screen's panel), 16×4 in portrait
    val wideNow = !cardEdge && androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    var page by (pageState ?: ownPage)
    LaunchedEffect(page) { uiPrefs.edit().putInt(pageKey, page).apply() }
    var work by remember(layout, editing) { mutableStateOf(layout) }
    val pagesNow = if (editing) work else layout
    if (page >= pagesNow.size) page = (pagesNow.size - 1).coerceAtLeast(0)
    // voice: "show page 2", "next page"
    val voicePage by VoiceBus.page.collectAsState()
    LaunchedEffect(voicePage) {
        val v = voicePage ?: return@LaunchedEffect
        val count = pagesNow.size.coerceAtLeast(1)
        page = if (v.n != null) (v.n - 1).coerceIn(0, count - 1) else (page + v.delta + count) % count
        VoiceBus.page.value = null
    }
    var selected by remember(editing) { mutableStateOf<Int?>(null) }
    // more tiles selected with it (tap each): dragging any of them moves them all together
    var extra by remember(editing) { mutableStateOf(setOf<Int>()) }
    fun group(): Set<Int> = setOfNotNull(selected) + extra
    fun clearSel() { selected = null; extra = emptySet() }
    var picking by remember { mutableStateOf<Int?>(null) } // tile index, -1 = add new
    val chosen = remember { androidx.compose.runtime.mutableStateListOf<Inst>() }   // tiles ticked in "Add tile"
    val unticked = remember { androidx.compose.runtime.mutableStateListOf<Inst>() } // on the page, unticked there: to take off
    var dragging by remember { mutableStateOf<Int?>(null) }
    // Undo: every change (move, resize, add, delete, change, pages, Reset) first saves the layout as it was
    var history by remember(editing) { mutableStateOf(listOf<PageLayout>()) }
    fun remember0() { history = (history + listOf(work)).takeLast(50) }
    // Share pages with other pilots (a small text file) and bring theirs in: added as new pages or replacing yours
    var imported by remember { mutableStateOf<PageLayout?>(null) }
    val importer = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching { ctx0.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
        val p = text?.takeIf { it.length < 200_000 }?.let { com.skynav.core.instruments.Pages.fromShare(it) }
            ?.let { parsePages(com.skynav.core.instruments.Pages.write(it)) }   // the same text format on both apps
        if (p == null) android.widget.Toast.makeText(ctx0, "No SkyNav pages in that file", android.widget.Toast.LENGTH_LONG).show()
        imported = p
    }
    imported?.let { p ->
        AlertDialog(
            onDismissRequest = { imported = null },
            title = { Text("Import ${p.size} page${if (p.size == 1) "" else "s"}") },
            text = { Text("Add them after your pages, or replace all your pages with them? (Until you tap Done, ↶ Undo brings yours back.)") },
            confirmButton = { TextButton(onClick = {
                remember0(); work = work + p; page = work.size - p.size; clearSel(); imported = null }) { Text("Add") } },
            dismissButton = { Row {
                TextButton(onClick = { remember0(); work = p; page = 0; clearSel(); imported = null }) { Text("Replace all", color = Sky.strongSink) }
                TextButton(onClick = { imported = null }) { Text("Cancel") }
            } },
        )
    }
    var resizing by remember { mutableStateOf(false) }

    val flying = d.phase == com.skynav.core.FlightPhase.FLYING
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    // the page arrows: hold to skip / go back a task turnpoint, only while a flight is being recorded
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val recording by com.skynav.service.FlightRepository.running.collectAsState()

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val W = constraints.maxWidth.toFloat()
        val top = with(density) { topRoom.toPx() }.coerceAtMost(constraints.maxHeight * 0.3f)
        val H = constraints.maxHeight - top          // the area tile positions are fractions of
        val topRows = if (H > 0f) kotlin.math.floor(top / (H / GRID_ROWS)).toInt() else 0
        gridTopRows = topRows
        // landscape: the narrowest tile as wide on the screen as in portrait (fewer columns), so a portrait layout keeps
        // its sizes when edited here (it grew to 6 columns as soon as editing began)
        gridMinCols = if (W > constraints.maxHeight) kotlin.math.floor(MIN_COLS * constraints.maxHeight / W).toInt().coerceIn(3, MIN_COLS) else MIN_COLS
        val tiles = (if (editing) work else layout).getOrElse(page) { emptyList() }

        fun update(i: Int, t: TileSpec) {
            work = work.mapIndexed { pi, p -> if (pi != page) p else p.mapIndexed { ti, old -> if (ti == i) t else old } }
        }

        if (editing) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val faint = Sky.text.copy(alpha = 0.10f); val mid = Sky.text.copy(alpha = 0.22f)
                for (k in 1 until GRID_COLS) { val x = size.width * k / GRID_COLS; drawLine(if (k % 12 == 0) mid else faint, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), 1f) }
                for (k in (1 - topRows) until GRID_ROWS) { val y = top + H * k / GRID_ROWS; drawLine(if (k % 4 == 0) mid else faint, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), 1f) }
            }
        }
        val selCells = selected?.takeIf { extra.isEmpty() }?.let { tiles.getOrNull(it) }?.let { cellsOf(it) }
        val grp = group()

        tiles.forEachIndexed { i, t ->
            val xDp = with(density) { (t.x * W).toDp() }
            val yDp = with(density) { (top + t.y * H).toDp() }
            val wDp = with(density) { (t.w * W).toDp() }
            val hDp = with(density) { (t.h * H).toDp() }
            val shown = t.inst.show(d)
            val sel = editing && i in grp
            val single = grp.size <= 1
            Box(
                Modifier.offset(xDp, yDp).size(wDp, hDp)
                    .background(Sky.panelSolid.copy(alpha = maxOf(t.bg, minBg)), RoundedCornerShape(10.dp))
                    .then(if (editing) {
                        val same = !sel && selCells != null && cellsOf(t).let { it.cols == selCells.cols && it.rows == selCells.rows }
                        Modifier.border(if (sel || same) 2.dp else 1.dp, when { sel -> Sky.accent; same -> Sky.climb; else -> Sky.text.copy(alpha = 0.6f) }, RoundedCornerShape(10.dp))
                    } else if (cardEdge) Modifier.border(1.dp, (if (Sky.sun) Color.Black else Color.White).copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                    else Modifier)
                    .pointerInput(editing, page, i, flying, sel, single) {
                        if (editing && sel) {
                            // Only the selected tile can be changed (tap a tile to select it first).
                            // Drag from the bottom-right half (nearer that corner) to resize: the top-left corner stays put.
                            // Drag from the top-left half to move it. Both go in whole grid steps, with a tick at each step.
                            // Several selected: a drag on any of them moves them all together (no resizing).
                            var raw: TileSpec? = null
                            var start: Cells? = null
                            var last: Cells? = null
                            var resize = false
                            var groupStart: Map<Int, Cells> = emptyMap()
                            detectDragGestures(
                                onDragStart = { o ->
                                    val cur = work[page][i]
                                    raw = cur; start = cellsOf(cur); last = start; remember0()
                                    // which corner is the touch nearer to (in proportion to the tile's size)
                                    resize = single && o.x / size.width + o.y / size.height > 1f
                                    groupStart = if (single) emptyMap() else group().mapNotNull { k -> work[page].getOrNull(k)?.let { k to cellsOf(it) } }.toMap()
                                    dragging = i; resizing = resize
                                },
                                onDragEnd = { raw = null; dragging = null },
                                onDragCancel = { raw = null; dragging = null },
                            ) { change, drag ->
                                change.consume()
                                val r = raw ?: return@detectDragGestures
                                val st = start ?: return@detectDragGestures
                                val nr = if (resize) r.copy(w = r.w + drag.x / W, h = r.h + drag.y / H) else r.copy(x = r.x + drag.x / W, y = r.y + drag.y / H)
                                raw = nr
                                if (groupStart.isNotEmpty()) {
                                    // the whole group by the same whole cells, kept inside the screen
                                    val c0 = cellsOf(gridMove(nr))
                                    val minDc = -groupStart.values.minOf { it.col }; val maxDc = GRID_COLS - groupStart.values.maxOf { it.col + it.cols }
                                    val minDr = -topRows - groupStart.values.minOf { it.row }; val maxDr = GRID_ROWS - groupStart.values.maxOf { it.row + it.rows }
                                    val dc = (c0.col - st.col).coerceIn(minDc, maxDc); val dr = (c0.row - st.row).coerceIn(minDr, maxDr)
                                    val c = st.copy(col = st.col + dc, row = st.row + dr)
                                    if (c != last) {
                                        last = c; haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                        work = work.mapIndexed { pi, pg -> if (pi != page) pg else pg.mapIndexed { ti, old ->
                                            groupStart[ti]?.let { g -> old.onCells(g.copy(col = g.col + dc, row = g.row + dr)) } ?: old } }
                                    }
                                    return@detectDragGestures
                                }
                                val next = if (resize) gridResize(st, nr, work[page][i]) else gridMove(nr)
                                val c = cellsOf(next)
                                if (c != last) { last = c; haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) }
                                update(i, next)
                            }
                        } else if (editing) {
                            // not selected: a drag does nothing (a tap selects it)
                        } else if (!flying) {
                            // Edit only after a deliberate 1.5 s hold on the ground (no accidental edits in the air:
                            // in flight use ☰ → Edit instrument layout)
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val letGo = withTimeoutOrNull(1500) {
                                    while (true) {
                                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                        if (!c.pressed || (c.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                                    }
                                    true
                                }
                                if (letGo == null) {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    onEditingChange(true); selected = i
                                }
                            }
                        }
                    }
                    .pointerInput(editing, page, i, "tap", t.inst) {
                        // tap: select it too (several can be selected); tap a selected one to unselect it
                        if (editing) detectTapGestures(onTap = {
                            when {
                                i == selected -> { selected = extra.firstOrNull(); extra = extra - (selected ?: -1) }
                                i in extra -> extra = extra - i
                                selected == null -> selected = i
                                else -> extra = extra + i
                            }
                        })
                        else if (t.inst.group == InstGroup.FORECAST) detectTapGestures(onTap = { onForecastTap() })
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                // Value size follows the tile: ~60% of its height, limited by width for long values
                // a larger tile name (Settings → Display & units → Text size) takes its room from the value
                val hSp = with(density) { (t.h * H * 0.56f / (1f + 0.3f * (Sky.labelScale - 1f))).toSp() }
                val wSp = with(density) { (t.w * W / (shown.value.length.coerceAtLeast(2) * 0.55f + 0.9f)).toSp() }
                val size = if (hSp.value < wSp.value) hSp else wSp
                // the L/D and netto tiles name their averaging time, e.g. "L/D 20s", "Netto 3s"
                val name = when (t.inst) { Inst.LD -> "L/D ${d.glideAvgSec}s"; Inst.VV_LD -> "L/D VV ${d.glideAvgSec}s"
                    Inst.NETTO -> "Netto ${d.nettoAvgSec}s"; Inst.NETTO_EST -> "Netto est ${d.nettoAvgSec}s"
                    else -> t.inst.label.lowercase().replaceFirstChar { it.uppercase() } }
                InstrumentText(shown.value, shown.unit, name,
                    size, shown.color, Modifier.align(Alignment.Center), centered = true)
                if (sel && single) {
                    // move handle (top-left) and resize handle (bottom-right)
                    HandleDot(move = true, Modifier.align(Alignment.TopStart).offset((-6).dp, (-2).dp))
                    HandleDot(move = false, Modifier.align(Alignment.BottomEnd).offset(6.dp, 2.dp))
                    val c = cellsOf(t)
                    Text("${c.cols}×${c.rows}", color = Sky.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.TopEnd))
                }
            }
        }


        if (showArrows) PageArrows(d, (if (editing) work else layout).size, editing) { delta ->
            val count = (if (editing) work else layout).size.coerceAtLeast(1)
            page = (page + delta + count) % count; clearSel()
        }

        if (editing) {
            EditBar(
                title = "Edit",
                page = page, pages = work.size,
                onPage = { delta -> val n = work.size.coerceAtLeast(1); page = (page + delta + n) % n; clearSel() },
                selected = selected?.let { work[page].getOrNull(it) },
                onAdd = { picking = -1 },
                onChange = { selected?.let { picking = it } },
                onDelete = {
                    val del = group()
                    if (del.isNotEmpty()) {
                        remember0()
                        work = work.mapIndexed { pi, p -> if (pi != page) p else p.filterIndexed { ti, _ -> ti !in del } }
                        clearSel()
                        // A page with no tiles left removes itself
                        if (work[page].isEmpty() && work.size > 1) {
                            work = work.filterIndexed { pi, _ -> pi != page }
                            page = (page - 1).coerceAtLeast(0)
                        }
                    }
                },
                onDeletePage = {
                    remember0()
                    work = if (work.size > 1) work.filterIndexed { pi, _ -> pi != page } else listOf(emptyList())
                    page = (page - 1).coerceAtLeast(0)
                    clearSel()
                },
                onOpacity = { a -> group().forEach { s -> work[page].getOrNull(s)?.let { update(s, it.copy(bg = a)) } } },
                onOpacityAll = { a -> work = work.map { p -> p.map { it.copy(bg = a) } } },
                onAddPage = { remember0(); work = work + listOf(emptyList()); page = work.lastIndex; clearSel() },
                onReset = { remember0(); work = profile.defaults(); page = 0; clearSel() },
                onDuplicatePage = { remember0(); work = work.take(page + 1) + listOf(work[page]) + work.drop(page + 1); page += 1; clearSel() },
                onSharePages = { sharePages(ctx0, work, if (cardEdge) "split" else if (wideNow) "landscape" else "portrait") },
                onImportPages = { importer.launch(arrayOf("*/*")) },
                canUndo = history.isNotEmpty(),
                onGrid = { op ->
                    selected?.takeIf { extra.isEmpty() }?.let { s ->
                        val cur = work[page]
                        val next = op(cur.map { cellsOf(it) }, s)
                        remember0()
                        work = work.mapIndexed { pi, p -> if (pi != page) p else p.mapIndexed { ti, old -> old.onCells(next[ti]) } }
                    }
                },
                onUndo = {
                    history.lastOrNull()?.let { prev ->
                        work = prev; history = history.dropLast(1); clearSel()
                        if (page > work.lastIndex) page = work.lastIndex.coerceAtLeast(0)
                    }
                },
                onDone = { onLayoutChange(work.filter { it.isNotEmpty() }.ifEmpty { profile.defaults() }); onEditingChange(false) },
                busy = dragging != null,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }

    picking?.let { idx ->
        AlertDialog(
            onDismissRequest = { chosen.clear(); unticked.clear(); picking = null },
            title = { Text(if (idx < 0) "Add tiles" else "Show in this tile") },
            text = {
                // Grouped (Height, Climb and thermals, …), alphabetical inside each group, with a line
                // saying what each one shows and the short name it has on the tile
                val current = if (idx >= 0) work.getOrNull(page)?.getOrNull(idx)?.inst else null
                // tiles already in use: ✓ on this page, or the page they're on
                val onPage = work.getOrNull(page).orEmpty().map { it.inst }.toSet()
                val pageOf = HashMap<Inst, Int>(); work.forEachIndexed { pi, p -> if (pi != page) p.forEach { pageOf.putIfAbsent(it.inst, pi + 1) } }
                LazyColumn(Modifier.heightIn(max = 460.dp)) {
                    if (idx < 0) item(key = "hint") {
                        Text("Ticked = on this page. Tick more to add them, untick one to take it off.", color = Sky.dim, fontSize = 12.sp)
                    }
                    InstGroup.entries.forEach { g ->
                        item(key = "group-" + g.name) {
                            Text(g.title.uppercase(), color = Sky.accent, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
                        }
                        items(Inst.entries.filter { it.group == g }.sortedBy { it.title }, key = { "tile-" + it.name }) { inst ->
                            // ticked: on this page already (unless unticked here), or picked to add
                            val ticked = inst in chosen || (idx < 0 && inst in onPage && inst !in unticked)
                            Column(Modifier.fillMaxWidth().clickable {
                                if (idx < 0) {
                                    if (inst in onPage) { if (inst in unticked) unticked.remove(inst) else unticked.add(inst) }   // untick: take it off
                                    else if (inst in chosen) chosen.remove(inst) else chosen.add(inst)                       // tick: add it
                                }
                                else {
                                    remember0()
                                    work = work.mapIndexed { pi, p -> if (pi != page) p else p.mapIndexed { ti, old -> if (ti == idx) old.copy(inst = inst) else old } }
                                    picking = null
                                }
                            }.background(if (inst == current || ticked) Sky.accent.copy(alpha = 0.15f) else Color.Transparent, RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 7.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (idx < 0) Text(if (ticked) "☑ " else "☐ ", color = if (ticked) Sky.accent else Sky.dim, fontSize = 18.sp)
                                    Text(inst.title, color = Sky.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                                    if (inst !in onPage && pageOf[inst] != null) Text("page ${pageOf[inst]}  ", color = Sky.dim, fontSize = 11.sp)
                                    Text(inst.label, color = Sky.dim, fontSize = 11.sp)
                                }
                                Text(inst.desc, color = Sky.dim, fontSize = 12.sp, lineHeight = 15.sp)
                            }
                        }
                    }
                }
            },
            // adding: the ticked tiles go in together, side by side three to a row below the others' usual spot
            confirmButton = {
                if (idx < 0) TextButton(enabled = chosen.isNotEmpty() || unticked.isNotEmpty(), onClick = {
                    remember0()
                    // unticked: off the page
                    if (unticked.isNotEmpty()) work = work.mapIndexed { pi, p -> if (pi != page) p else p.filter { it.inst !in unticked } }
                    // the size of the page's last tile, else 8×10 in landscape and 16×4 in portrait (16×4 came out long
                    // and flat in landscape), side by side below the others' usual spot
                    val last = work[page].lastOrNull()?.let { cellsOf(it) }
                    val c = last?.cols ?: if (wideNow) 8 else 16
                    val r = last?.rows ?: if (wideNow) 10 else 4
                    val perRow = (GRID_COLS / c).coerceAtLeast(1)
                    val add = chosen.mapIndexed { k, inst ->
                        TileSpec(inst, 0f, 0f, 0f, 0f, TILE_BG).onCells(Cells((k % perRow) * c, (12 + (k / perRow) * r).coerceAtMost(GRID_ROWS - r), c, r)) }
                    work = work.mapIndexed { pi, p -> if (pi != page) p else p + add }
                    chosen.clear(); unticked.clear(); clearSel(); picking = null
                }) { Text(when {
                    unticked.isEmpty() && chosen.isEmpty() -> "Add"
                    unticked.isEmpty() -> "Add ${chosen.size}"
                    chosen.isEmpty() -> "Remove ${unticked.size}"
                    else -> "Add ${chosen.size}, remove ${unticked.size}"
                }) }
            },
            dismissButton = { TextButton(onClick = { chosen.clear(); unticked.clear(); picking = null }) { Text("Cancel") } },
        )
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun PageArrow(icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    // Small glass button like the map buttons; the touch area around it stays large for gloves.
    // Hold: [onLongClick] (task: skip / back a turnpoint), shown by a small dot under the arrow
    val k = mapButtonScale()
    Box(
        modifier.size(52.dp * k, 80.dp * k).combinedClickable(
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            indication = null, onLongClick = onLongClick, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(35.dp * k).mapGlass(), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (com.skynav.ui.Sky.sun) Color(0xFF1B1F27) else Color.White, modifier = Modifier.size(22.dp * k))
        }
        // holding it does something (skip / back a turnpoint): a small accent dot under the arrow
        if (onLongClick != null) Box(Modifier.align(Alignment.Center).offset(y = 24.dp * k).size(6.dp * k)
            .background(Sky.accent, androidx.compose.foundation.shape.CircleShape))
    }
}

/** False with a large system font or display size, when rows of buttons need to wrap onto their own lines. */
@Composable
internal fun roomy(): Boolean =
    androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.15f &&
        androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 360

@Composable
private fun EditBar(
    title: String, selected: TileSpec?,
    onAdd: () -> Unit, onChange: () -> Unit, onDelete: () -> Unit,
    onOpacity: (Float) -> Unit, onOpacityAll: (Float) -> Unit,
    onAddPage: () -> Unit, onDeletePage: () -> Unit, onReset: () -> Unit, onDone: () -> Unit,
    canUndo: Boolean = false, onUndo: () -> Unit = {},
    onGrid: ((List<Cells>, Int) -> List<Cells>) -> Unit = {},
    busy: Boolean = false,
    page: Int = 0, pages: Int = 1, onPage: (Int) -> Unit = {},
    onDuplicatePage: () -> Unit = {}, onSharePages: () -> Unit = {}, onImportPages: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // ‹ 2/3 ›: changes the page while editing (the page arrows on the sides are hidden then)
    @Composable fun PageNav() {
        if (pages > 1) {
            Box(Modifier.size(34.dp).clickable { onPage(-1) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.ChevronLeft, "Previous page", tint = Sky.accent) }
            Text("${page + 1}/$pages", color = Sky.text, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            Box(Modifier.size(34.dp).clickable { onPage(+1) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.ChevronRight, "Next page", tint = Sky.accent) }
        }
    }
    // Movable: drag the handle strip on top so tiles at the top of the screen can be reached.
    // Where it was left is kept for the next edit (as a fraction of the free height).
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("skynav_ui", android.content.Context.MODE_PRIVATE) }
    var frac by remember { mutableFloatStateOf(prefs.getFloat("editBarY", 0f)) }
    var room by remember { mutableFloatStateOf(0f) }        // free height below the bar, px
    fun save() = prefs.edit().putFloat("editBarY", frac).apply()
    // Folded to a small pill (▾ / tap the pill to open it again); kept for the next edit
    var mini by remember { mutableStateOf(prefs.getBoolean("editBarMini", false)) }
    fun setMini(v: Boolean) { mini = v; prefs.edit().putBoolean("editBarMini", v).apply() }
    // Reset asks first: one stray tap replaced a pilot's whole arrangement (TCL NxtPaper, Dec 2026)
    var askReset by remember { mutableStateOf(false) }
    if (askReset) AlertDialog(
        onDismissRequest = { askReset = false },
        title = { Text("Reset all pages?") },
        text = { Text("Every page goes back to the standard layout and your own arrangement is lost. (Until you tap Done, ↶ still brings it back.)") },
        confirmButton = { TextButton(onClick = { askReset = false; onReset() }) { Text("Reset", color = Sky.strongSink) } },
        dismissButton = { TextButton(onClick = { askReset = false }) { Text("Cancel") } },
    )
    // drag anywhere on the handle strip or the title row to move the bar up or down
    val dragBar = Modifier.pointerInput(Unit) {
        detectDragGestures(onDragEnd = { save() }) { ch, d ->
            ch.consume()
            if (room > 0f) frac = (frac + d.y / room).coerceIn(0f, 1f)
        }
    }
    if (mini) {
        Row(modifier
            .onGloballyPositioned { c ->
                val parentH = c.parentLayoutCoordinates?.size?.height ?: return@onGloballyPositioned
                room = (parentH - c.size.height).toFloat().coerceAtLeast(0f)
            }
            .offset { androidx.compose.ui.unit.IntOffset(0, (frac * room).toInt()) }
            .graphicsLayer { alpha = if (busy) 0.25f else 1f }
            .background(Sky.panelSolid.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .then(dragBar).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { setMini(false) }) { Text("▴ Expand · ${selected?.inst?.label ?: title}", fontWeight = FontWeight.Bold) }
            PageNav()
            TextButton(onClick = onUndo, enabled = canUndo) { Text("↶") }
            Button(onClick = onDone, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("Done") }
        }
        return
    }
    Column(modifier
        .onGloballyPositioned { c ->
            val parentH = c.parentLayoutCoordinates?.size?.height ?: return@onGloballyPositioned
            room = (parentH - c.size.height).toFloat().coerceAtLeast(0f)
        }
        .offset { androidx.compose.ui.unit.IntOffset(0, (frac * room).toInt()) }
        // see-through while a tile is being dragged under it
        .graphicsLayer { alpha = if (busy) 0.2f else 1f }
        // in landscape no wider than in portrait (the screen's shorter side), so the tiles beside it stay in view
        .widthIn(max = androidx.compose.ui.platform.LocalConfiguration.current.let { minOf(it.screenWidthDp, it.screenHeightDp) }.dp).fillMaxWidth()   // (the limit first: after fillMaxWidth it did nothing)
        .background(Sky.panelSolid.copy(alpha = 0.7f), RoundedCornerShape(14.dp)).padding(10.dp)) {
        // Drag handle: a full-width strip on top with a small bar in the middle (like a bottom sheet)
        // Drag handle strip, with the Minimise chip in its top-left corner (above "Edit")
        Box(Modifier.fillMaxWidth().height(30.dp).then(dragBar), contentAlignment = Alignment.Center) {
            Box(Modifier.width(44.dp).height(5.dp).background(Sky.dim, RoundedCornerShape(3.dp)))
            Row(Modifier.align(Alignment.CenterStart)
                .background(Sky.accent.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                .border(1.dp, Sky.accent, RoundedCornerShape(14.dp))
                .clickable { setMini(true) }
                .padding(horizontal = 10.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("▾ Minimise", color = Sky.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
        Row(dragBar, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (pages > 1) PageNav() else Text(title, color = Sky.text, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
            TextButton(onClick = onUndo, enabled = canUndo) { Text("↶ Undo") }
            TextButton(onClick = onAdd) { Text("+ Tile") }
            TextButton(onClick = onAddPage) { Text("+ Page") }
            Button(onClick = onDone) { Text("Done") }
        }
        if (selected == null) {
            Text("Tap a tile to select it, then drag near its top-left corner to move it or near its bottom-right corner to resize it · tiles snap to the grid",
                color = Sky.dim, fontSize = 12.sp)
            // copy this page; share all pages with other pilots, or bring in theirs
            Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDuplicatePage) { Text("⧉ Duplicate page") }
                TextButton(onClick = onSharePages) { Text("↗ Share pages") }
                TextButton(onClick = onImportPages) { Text("↘ Import pages") }
            }
            var all by remember { mutableFloatStateOf(0f) }
            if (!roomy()) {
                // large system font / display size: slider on its own row, or the buttons squeeze it to nothing
                Text("All backgrounds", color = Sky.text, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                Slider(all, { all = it; onOpacityAll(it) }, valueRange = 0f..1f, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDeletePage) { Text("Delete page", color = Sky.strongSink) }
                    TextButton(onClick = { askReset = true }) { Text("Reset") }
                }
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                Text("All backgrounds", color = Sky.text, fontSize = 13.sp)
                Slider(all, { all = it; onOpacityAll(it) }, valueRange = 0f..1f, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                TextButton(onClick = onDeletePage) { Text("Delete page", color = Sky.strongSink) }
                TextButton(onClick = { askReset = true }) { Text("Reset") }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(selected.inst.label, color = Sky.accent, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = onChange) { Text("Change") }
                TextButton(onClick = onDelete) { Text("Delete", color = Sky.strongSink) }
            }
            // Match size: every tile on the page gets this tile's size (Undo takes it back)
            OutlinedButton(onClick = { onGrid { t, i -> com.skynav.core.TileGrid.matchSize(t, i, GRID_COLS, GRID_ROWS) } },
                contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Match size: all tiles on this page") }
            if (!roomy()) {
                Text("Background", color = Sky.text, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                Slider(selected.bg, onOpacity, valueRange = 0f..1f, modifier = Modifier.fillMaxWidth())
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Background", color = Sky.text, fontSize = 13.sp)
                Slider(selected.bg, onOpacity, valueRange = 0f..1f, modifier = Modifier.weight(1f).padding(start = 8.dp))
            }
        }
    }
}


/**
 * Edit handle: a small round dot with its symbol drawn exactly in the middle (font glyphs like ✥ ⇲ sit
 * off-centre): four arrows = move, a diagonal double arrow = resize.
 */
@Composable
private fun HandleDot(move: Boolean, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier.size(22.dp)) {
        val c = center
        drawCircle(Sky.accent, radius = size.minDimension / 2f, center = c)
        val w = 1.8.dp.toPx(); val head = 3.dp.toPx()
        val col = Color.White
        fun arrow(dx: Float, dy: Float, len: Float) {
            // from the centre outwards, with a small head at the tip
            val tip = androidx.compose.ui.geometry.Offset(c.x + dx * len, c.y + dy * len)
            drawLine(col, c, tip, w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            val px = -dy; val py = dx   // perpendicular
            drawLine(col, tip, androidx.compose.ui.geometry.Offset(tip.x - dx * head + px * head, tip.y - dy * head + py * head), w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(col, tip, androidx.compose.ui.geometry.Offset(tip.x - dx * head - px * head, tip.y - dy * head - py * head), w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
        if (move) {
            val l = 6.5.dp.toPx()
            arrow(1f, 0f, l); arrow(-1f, 0f, l); arrow(0f, 1f, l); arrow(0f, -1f, l)
        } else {
            val d = 0.7071f; val l = 6.5.dp.toPx()
            arrow(d, d, l); arrow(-d, -d, l)
        }
    }
}

/** All pages as a small text file, to the share sheet (WhatsApp, mail…); another pilot opens it with Import pages. */
private fun sharePages(ctx: android.content.Context, p: PageLayout, shape: String) {
    runCatching {
        val dir = java.io.File(ctx.cacheDir, "share").apply { mkdirs() }
        val f = java.io.File(dir, "SkyNav pages.txt")
        f.writeText("SkyNav pages 1 $shape\n${writePages(p)}\n")   // as shared Pages.shareText (the iPhone app)
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            putExtra(android.content.Intent.EXTRA_SUBJECT, "SkyNav pages")
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(android.content.Intent.createChooser(send, "Share pages").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
