package com.skynav.core.instruments

import com.skynav.core.*

import kotlin.math.abs
import kotlin.math.round

/*
 * SkyNav's instrument tiles, shared by both apps: what each instrument shows (value, unit, colour tone, formatted with
 * the chosen Units), the free-floating page layout (positions as fractions of the instrument area, edit grid,
 * snapping), the standard Task and XC pages and how layouts are saved. Moved from the Android app's
 * ui/fly/InstrumentPages.kt unchanged in behaviour; saved layouts use the same text, so they move between phones.
 */

/** How a value is coloured; each app maps tones to its own colours (Android: Sky.*). */
enum class Tone { TEXT, DIM, WARN, CLIMB, STRONG_SINK, ACCENT, VARIO }

/** The formatting helpers the instruments use (Android's ui.Fmt). */
object Fmt {
    fun alt(m: Double) = Units.alt(m)
    fun vario(v: Double) = Units.vario(v)
    fun kmh(ms: Double) = Units.speed(ms)
    fun dist(m: Double) = Units.distPair(m)
    val altU get() = Units.alt.label
    val varioU get() = Units.vario.label
    val speedU get() = Units.speed.label
    val distU get() = Units.dist.label
    fun glide(g: Double?) = g?.let { fmt("%.0f", it) } ?: "--"
    /** "2.4 km", "850 m" (metres under 1 km). */
    fun distStr(m: Double): String = dist(m).let { "${it.first} ${it.second}" }
    /** "1450 m" in the chosen unit. */
    fun altStr(m: Double): String = "${alt(m)} $altU"
    fun duration(sec: Long): String {
        val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
        return if (h > 0) fmt("%d:%02d", h, m) else fmt("%d:%02d", m, s)
    }
}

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
/** The heading the map's heading line shows (phone compass when slow, the last direction moved when standing,
 *  the GPS track when flying), set by each app as it draws the line; null before the first. The Heading (°) tile. */
object HeadingLine { var deg: Double? = null }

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

    data class Shown(val value: String, val unit: String, val tone: Tone = Tone.TEXT, /** the climb that colours a VARIO tone */ val vario: Double = 0.0)
    /** A distance tile value: metres under 1 km. */
    private fun dShown(m: Double, tone: Tone = Tone.TEXT) = Fmt.dist(m).let { Shown(it.first, it.second, tone) }

    /**
     * The tile's value for [d]. [forecast] gives the forecast here at an altitude (null: no forecast loaded);
     * [tzOffsetMin] is the phone's UTC offset for the clock.
     */
    fun show(d: FlightData, forecast: ((Double?) -> Forecast.Now?)? = null, tzOffsetMin: Int = 0): Shown = when (this) {
        VARIO -> Shown(Fmt.vario(d.varioShown), Fmt.varioU, Tone.VARIO, d.varioShown)
        ALT -> Shown(Fmt.alt(d.altitude), Fmt.altU)
        AGL -> d.agl?.let { Shown(Fmt.alt(it), Fmt.altU, if (it < 150) Tone.WARN else Tone.TEXT) } ?: Shown("--", Fmt.altU)
        GPS_ALT -> Shown(Fmt.alt(d.gpsAltitude), Fmt.altU)
        GROUND -> d.groundElevation?.let { Shown(Fmt.alt(it), Fmt.altU) } ?: Shown("--", Fmt.altU)
        SPEED -> Shown(Fmt.kmh(d.groundSpeed), Fmt.speedU)
        LD -> Shown(Fmt.glide(d.glideRatio), "")
        AVG -> Shown(Fmt.vario(d.avgVario), "", Tone.VARIO, d.avgVario)
        // same wind as the arrow; dimmed when it's the forecast or a rough/old measurement
        WIND -> windToShow(d, forecast).let { w ->
            Shown(w?.let { Fmt.kmh(it.first.speed) } ?: "--", Fmt.speedU + if (w?.first?.fromVario == true) " VV" else "",
                if (w != null && (w.second || w.first.quality < 3 ||
                        !WindChoice.isRepresentative(w.first, d.timeMs, d.altitude))) Tone.DIM else Tone.TEXT)
        }
        FC_BASE, FC_TOP, FC_TO_TOP -> {
            val f = if (d.hasFix) forecast?.invoke(null) else null
            when (this) {
                FC_BASE -> when {
                    f?.cloudBase == null -> Shown("--", Fmt.altU)
                    f.blue -> Shown("BLUE", "")
                    else -> Shown(Fmt.alt(f.cloudBase!!), Fmt.altU)
                }
                FC_TOP -> f?.usableTop?.let { Shown(Fmt.alt(it), Fmt.altU) } ?: Shown("--", Fmt.altU)
                else -> f?.usableTop?.let { val h = it - d.altitude
                    Shown((if (h >= 0) "+" else "") + Fmt.alt(h), Fmt.altU, if (h < 100) Tone.WARN else Tone.TEXT) } ?: Shown("--", Fmt.altU)
            }
        }
        WIND_DIR -> windToShow(d, forecast).let { w ->
            Shown(w?.let { compass(it.first.fromDeg) } ?: "--", if (w?.first?.fromVario == true) "VV" else "",
                if (w != null && (w.second || w.first.quality < 3 ||
                        !WindChoice.isRepresentative(w.first, d.timeMs, d.altitude))) Tone.DIM else Tone.TEXT)
        }
        TRACK -> Shown(fmt("%03.0f", d.track), "°")
        HEADING_DEG -> HeadingLine.deg?.let { Shown(fmt("%03.0f", (it % 360 + 360) % 360), "° " + compass((it % 360 + 360) % 360)) } ?: Shown("--", "°")
        THERMAL_AVG -> if (d.thermal.thermalling) Shown(Fmt.vario(d.thermal.thermalAverage), "", Tone.VARIO, d.thermal.thermalAverage) else Shown("--", "")
        THERMAL_GAIN -> if (d.thermal.thermalling) Shown(Fmt.alt(d.thermal.thermalGain), Fmt.altU) else Shown("--", "")
        CORE -> {
            val dist = d.thermal.coreDistance; val brg = d.thermal.coreBearing
            if (d.thermal.thermalling && dist != null && brg != null) {
                // arrow relative to where you're flying: ↑ = straight ahead, → = to your right
                val rel = ((brg - d.track) % 360 + 360) % 360
                val arrow = "↑↗→↘↓↙←↖"[(((rel + 22.5) / 45).toInt()) % 8]
                Shown("$arrow ${Fmt.alt(dist)}", Fmt.altU, Tone.ACCENT)
            } else Shown("--", Fmt.altU)
        }
        THERMAL_TIME -> if (d.thermal.thermalling) Shown(Fmt.duration(d.thermal.thermalSeconds.toLong()), "") else Shown("--", "")
        FLIGHT_TIME -> Shown(Fmt.duration(d.flightSeconds), "")
        DIST_TAKEOFF -> dShown(d.distanceFromTakeoff)
        TRACK_LEN -> dShown(d.trackLength)
        MAX_ALT -> Shown(Fmt.alt(d.maxAltitude), Fmt.altU)
        MAX_CLIMB -> Shown(Fmt.vario(d.maxClimb), "")
        CLOCK -> UtcDate.parts((if (d.timeMs > 0) d.timeMs else currentTimeMillis()) + tzOffsetMin * 60_000L).let { Shown(fmt("%02d:%02d", it.hour, it.minute), "") }
        // While a "Go to" is set it takes over the NEXT TP tile (like SeeYou's goto)
        NEXT_DIST -> d.goTo?.let { dShown(it.distance, Tone.ACCENT) }
            // after goal there's no next turnpoint (it showed the distance back to the goal line, Dec 2026)
            ?: if (d.task.active && !d.task.goalReached) dShown(d.task.distanceToNext) else Shown("--", "")
        GOTO_DIST -> d.goTo?.let {
            val rel = ((it.bearing - d.track) % 360 + 360) % 360
            Fmt.dist(it.distance).let { (v, u) -> Shown("${"↑↗→↘↓↙←↖"[(((rel + 22.5) / 45).toInt()) % 8]} $v", u, Tone.ACCENT) }
        } ?: Shown("--", Fmt.distU)
        ARR_TAKEOFF -> d.takeoffArrival?.let {
            Shown((if (it >= 0) "+" else "") + Fmt.alt(it), Fmt.altU, if (it >= 0) Tone.CLIMB else Tone.STRONG_SINK)
        } ?: Shown("--", Fmt.altU)
        GOTO_ARR -> d.goTo?.arrival?.let {
            Shown((if (it >= 0) "+" else "") + Fmt.alt(it), Fmt.altU, if (it < 100) Tone.WARN else Tone.CLIMB)
        } ?: Shown("--", Fmt.altU)
        GOAL_DIST -> if (d.task.active) dShown(d.task.distanceToGoal) else Shown("--", "")
        REQ_LD -> Shown((d.goTo?.requiredGlide ?: d.task.requiredGlideGoal)?.let { if (it >= 99) "--" else fmt("%.1f", it) } ?: "--", "")
        ARR_GOAL -> d.arrivalGoal?.let {
            Shown((if (it >= 0) "+" else "") + Fmt.alt(it), Fmt.altU, if (it >= 0) Tone.CLIMB else Tone.STRONG_SINK)
        } ?: Shown("--", "")
        SPEED_SECTION -> Shown(d.task.speedSectionSeconds?.let { Fmt.duration(it) } ?: "--", "")
        // Triangle you'd have if you headed back now; green once it's a valid FAI triangle
        FAI_TRI -> if (d.fai.active) dShown(d.fai.triangleIfClosed, if (d.fai.inSector) Tone.CLIMB else Tone.TEXT) else Shown("--", Fmt.distU)
        TASK_DONE -> when {
            // from the start; a task without a start (SSS) counts from takeoff
            !d.task.active || (d.task.hasStart && !d.task.started) -> Shown("--", Fmt.distU)
            d.task.goalReached -> dShown(d.task.taskDistance, Tone.CLIMB)
            else -> dShown((d.task.taskDistance - d.task.distanceToGoal).coerceIn(0.0, d.task.taskDistance))
        }
        XC_DIST -> dShown(d.xcDistance)
        FAI_CLOSE -> if (d.fai.active) Shown(if (d.fai.closedNow) "✓" else Fmt.dist(d.fai.closingDistance).first,
            if (d.fai.closedNow) "" else Fmt.dist(d.fai.closingDistance).second, if (d.fai.closedNow) Tone.CLIMB else Tone.TEXT) else Shown("--", Fmt.distU)
        FAI_BEST -> if (d.fai.bestDistance > 0) dShown(d.fai.bestDistance, Tone.CLIMB) else Shown("--", Fmt.distU)
        FLAT_BEST -> if (d.fai.flatScored > 0) dShown(d.fai.flatScored, Tone.TEXT) else Shown("--", Fmt.distU)
        FAI_TO_AREA -> if (d.fai.active) Shown(if (d.fai.inSector) "IN" else Fmt.dist(d.fai.distanceToSector).first,
            if (d.fai.inSector) "" else Fmt.dist(d.fai.distanceToSector).second, if (d.fai.inSector) Tone.CLIMB else Tone.TEXT) else Shown("--", "")
        CB_MEAS -> d.cloudbaseMeasured?.let { Shown(Fmt.alt(it), Fmt.altU, if (d.timeMs - d.cloudbaseAtMs > 3_600_000) Tone.DIM else Tone.TEXT) } ?: Shown("--", Fmt.altU)
        CB_TO -> d.cloudbaseMeasured?.let { val h = it - d.altitude
            Shown((if (h >= 0) "" else "+") + Fmt.alt(abs(h)), Fmt.altU, if (h < 200) Tone.WARN else Tone.TEXT) } ?: Shown("--", Fmt.altU)
        AIR_TEMP -> d.airTemp?.let { Shown(fmt("%.1f", it), "°C") } ?: Shown("--", "°C")
        TEMP_TREND -> d.tempTrend?.let {
            Shown(fmt("%+.1f", it), "°C/min", when { it >= 0.3 -> Tone.CLIMB; it <= -0.3 -> Tone.ACCENT; else -> Tone.TEXT })
        } ?: Shown("--", "°C/min")
        HUMIDITY -> d.humidity?.let { Shown(fmt("%.0f", it), "%") } ?: Shown("--", "%")
        AIRSPEED -> d.airspeed?.let { Shown(Fmt.kmh(it), Fmt.speedU) } ?: Shown("--", Fmt.speedU)
        NETTO_EST -> d.nettoEst?.let { Shown(Fmt.vario(it), Fmt.varioU, Tone.VARIO, it) } ?: Shown("--", Fmt.varioU)
        NETTO -> d.netto?.let { Shown(Fmt.vario(it), Fmt.varioU, Tone.VARIO, it) } ?: Shown("--", Fmt.varioU)
        AVG_NETTO -> d.avgNetto?.let { Shown(Fmt.vario(it), Fmt.varioU, Tone.VARIO, it) } ?: Shown("--", Fmt.varioU)
        AVG_NETTO_EST -> d.avgNettoEst?.let { Shown(Fmt.vario(it), Fmt.varioU, Tone.VARIO, it) } ?: Shown("--", Fmt.varioU)
        IAS -> d.ias?.let { Shown(Fmt.kmh(it), Fmt.speedU) } ?: Shown("--", Fmt.speedU)
        VV_LD -> Shown(Fmt.glide(d.vvGlide), "")
        VV_HEADING -> d.vvHeading?.let { Shown(fmt("%03.0f", it), "° " + compass(it)) } ?: Shown("--", "°")
        G_LOAD -> d.gLoad?.let { Shown(fmt("%.1f", it), "G", when { it >= 3.0 -> Tone.STRONG_SINK; it >= 2.0 -> Tone.WARN; else -> Tone.TEXT }) } ?: Shown("--", "G")
        START_IN -> Shown(d.task.startCountdown?.let { c -> if (c > 0) fmt("%d:%02d", c / 60, c % 60) else "OPEN" } ?: "--", "")
    }

    companion object {
        fun parse(s: String) = entries.firstOrNull { it.name == s.trim() }
        /** Measured wind if it's recent and from about this height, else the forecast at this altitude (and whether it's the forecast). */
        fun windToShow(d: FlightData, forecast: ((Double?) -> Forecast.Now?)?): Pair<Wind, Boolean>? {
            val fc = if (d.hasFix) forecast?.invoke(d.altitude) else null
            return WindChoice.pick(d.wind, WindChoice.forecastWind(fc?.windKmh, fc?.windFrom, d.altitude),
                if (d.timeMs > 0) d.timeMs else currentTimeMillis(), d.altitude)
        }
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

private fun f(v: Float) = fmt("%.3f", v)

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
    cands.minByOrNull { abs(it - v) }?.takeIf { abs(it - v) < thr }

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
/** Grid rows above row 0: the strip of the top bar, where tiles may go too (under its buttons). Positions stay
 *  fractions of the area below that strip, so earlier layouts keep their places; a tile up there has a negative y.
 *  Set by the tile view from the screen's size ([Pages.topRows]). */
var gridTopRows = 0

/** Cells of a tile: column, row, width in columns, height in rows (see core/TileGrid for the layout helpers). */
typealias Cells = GridBlock

fun cellsOf(t: TileSpec): Cells {
    val cols = round((t.w + 2 * GM_X) / GW).toInt().coerceIn(gridMinCols, GRID_COLS)
    val rows = round((t.h + 2 * GM_Y) / GH).toInt().coerceIn(2, GRID_ROWS + gridTopRows)
    val col = round((t.x - GM_X) / GW).toInt().coerceIn(0, GRID_COLS - cols)
    val row = round((t.y - GM_Y) / GH).toInt().coerceIn(-gridTopRows, GRID_ROWS - rows)
    return Cells(col, row, cols, rows)
}

fun TileSpec.onCells(c: Cells) = copy(x = c.col * GW + GM_X, y = c.row * GH + GM_Y, w = c.cols * GW - 2 * GM_X, h = c.rows * GH - 2 * GM_Y)

/** Move on the grid: the top-left corner goes to the nearest grid point; the size keeps its cells. */
fun gridMove(raw: TileSpec): TileSpec { val c = cellsOf(raw); return raw.onCells(c) }

/** Resize on the grid from the bottom-right corner: the top-left corner stays where it is. */
fun gridResize(start: Cells, raw: TileSpec, base: TileSpec): TileSpec {
    val cols = round((raw.w + 2 * GM_X) / GW).toInt().coerceIn(gridMinCols, GRID_COLS - start.col)
    val rows = round((raw.h + 2 * GM_Y) / GH).toInt().coerceIn(2, GRID_ROWS - start.row)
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
        left != null && (right == null || abs(left - t.x) <= abs(right - (t.x + t.w))) -> left
        right != null -> right - t.w
        else -> t.x
    }
    val top = snapTo(t.y, yT, SNAP_Y); val bottom = snapTo(t.y + t.h, yB, SNAP_Y)
    val y = when {
        top != null && (bottom == null || abs(top - t.y) <= abs(bottom - (t.y + t.h))) -> top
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

/** Which page to open on: Task when a task is selected to fly, XC otherwise. */
enum class LayoutProfile(val label: String, val startPage: Int) {
    TASK("Task", 0), XC("XC", 1);
    fun defaults(): PageLayout = standardPages()
}


/** The page editor's operations in one place (used by the iPhone app; the same rules as Android's editor). */
object Pages {
    fun standard(): List<List<TileSpec>> = standardPages()
    fun parse(s: String): List<List<TileSpec>> = parsePages(s)
    /** Pages arranged for one screen shape, for another (portrait ↔ landscape), keeping the tiles' look (Android's). */
    fun adapt(p: List<List<TileSpec>>, srcW: Double, srcH: Double, dstW: Double, dstH: Double): List<List<TileSpec>> =
        adaptPages(p, srcW.toFloat(), srcH.toFloat(), dstW.toFloat(), dstH.toFloat())
    fun write(p: List<List<TileSpec>>): String = writePages(p)

    // ---- sharing a page arrangement with other pilots: a small text file
    // "SkyNav pages 1 portrait" on the first line, the pages (as saved) on the second
    private const val SHARE_HEAD = "SkyNav pages 1"
    /** [p] as a file to share; [shape]: portrait, landscape or split (where it was arranged). */
    fun shareText(p: List<List<TileSpec>>, shape: String): String = "$SHARE_HEAD $shape\n${writePages(p)}\n"
    /** The pages in a shared file (or pasted text); null if there are none in it. Unknown instruments are left out. */
    fun fromShare(text: String): List<List<TileSpec>>? {
        val line = text.lineSequence().map { it.trim() }.firstOrNull { it.contains('@') && !it.startsWith(SHARE_HEAD) } ?: return null
        val p = line.split('|').map { page ->
            page.split(';').mapNotNull { t ->
                val inst = Inst.parse(t.substringBefore('@')) ?: return@mapNotNull null
                val n = t.substringAfter('@').split(',').mapNotNull { it.toFloatOrNull() }
                if (n.size < 4) null
                else TileSpec(inst, n[0].coerceIn(0f, 1f), n[1].coerceIn(0f, 1f), n[2].coerceIn(0.01f, 1f), n[3].coerceIn(0.01f, 1f),
                    n.getOrElse(4) { 0f }.coerceIn(0f, 1f))
            }
        }.filter { it.isNotEmpty() }
        return p.ifEmpty { null }
    }
    /** Where the shared file was arranged (portrait, landscape, split), or "". */
    fun shareShape(text: String): String = text.lineSequence().firstOrNull { it.startsWith(SHARE_HEAD) }?.removePrefix(SHARE_HEAD)?.trim().orEmpty()
    /** [p] with a copy of page [index] right after it. */
    fun duplicated(p: List<List<TileSpec>>, index: Int): List<List<TileSpec>> =
        if (index !in p.indices) p else p.subList(0, index + 1) + listOf(p[index]) + p.subList(index + 1, p.size)
    /** Every instrument, in picker order (grouped). */
    fun instruments(): List<Inst> = InstGroup.entries.flatMap { g -> Inst.entries.filter { it.group == g } }
    fun groups(): List<InstGroup> = InstGroup.entries.toList()
    /** [t] dragged by (dx, dy) (fractions of the area), on the edit grid, kept on screen. */
    fun moved(t: TileSpec, dx: Float, dy: Float): TileSpec =
        gridMove(t.copy(x = (t.x + dx).coerceIn(0f, 1f - t.w), y = (t.y + dy).coerceIn(0f, 1f - t.h)))
    /** [t] resized from its bottom-right corner by (dw, dh), on the edit grid. */
    fun resized(t: TileSpec, dw: Float, dh: Float): TileSpec = gridResize(cellsOf(t), t.copy(w = t.w + dw, h = t.h + dh), t)
    fun withInstrument(t: TileSpec, inst: Inst): TileSpec = t.copy(inst = inst)
    fun withBackground(t: TileSpec, bg: Float): TileSpec = t.copy(bg = bg.coerceIn(0f, 1f))
    /** A new tile in the middle of the area. */
    fun makeTile(inst: Inst): TileSpec = gridMove(TileSpec(inst, 0.34f, 0.45f, 0.32f, 0.1f, TILE_BG))

    // ---- the grid editor, exactly as Android's FreeTiles
    val gridCols: Int get() = GRID_COLS
    val gridRows: Int get() = GRID_ROWS
    /** Grid rows in the top bar's strip above the tile area (see [gridTopRows]). */
    var topRows: Int
        get() = gridTopRows
        set(v) { gridTopRows = v }
    fun cells(t: TileSpec): GridBlock = cellsOf(t)
    fun onCells(t: TileSpec, c: GridBlock): TileSpec = t.onCells(c)
    /** Dragging: the raw (unsnapped) tile put on the grid. */
    fun snapMove(raw: TileSpec): TileSpec = gridMove(raw)
    /** Resizing from the bottom-right corner, the top-left corner staying at [start]. */
    fun snapResize(start: GridBlock, raw: TileSpec, base: TileSpec): TileSpec = gridResize(start, raw, base)
    /** A group of tiles moved together by whole cells: (dCol, dRow) limited so all stay on screen. */
    fun groupMove(page: List<TileSpec>, members: List<Int>, start: List<GridBlock>, wantDc: Int, wantDr: Int): List<TileSpec> {
        if (start.isEmpty()) return page
        val dc = wantDc.coerceIn(-start.minOf { it.col }, GRID_COLS - start.maxOf { it.col + it.cols })
        val dr = wantDr.coerceIn(-gridTopRows - start.minOf { it.row }, GRID_ROWS - start.maxOf { it.row + it.rows })
        return page.mapIndexed { i, t ->
            val k = members.indexOf(i)
            if (k < 0) t else t.onCells(start[k].copy(col = start[k].col + dc, row = start[k].row + dr))
        }
    }
    /** Match size: every tile on the page gets the size of tile [sel]. */
    fun matchSize(page: List<TileSpec>, sel: Int): List<TileSpec> {
        val next = TileGrid.matchSize(page.map { cellsOf(it) }, sel, GRID_COLS, GRID_ROWS)
        return page.mapIndexed { i, t -> t.onCells(next[i]) }
    }
    /** Narrowest tile in grid columns (see [gridMinCols]). */
    var minCols: Int
        get() = gridMinCols
        set(v) { gridMinCols = v }

    /** New tiles, side by side below the others' usual spot: the size of the page's last tile, else 8×10 in landscape
     *  and 16×4 in portrait (in landscape 16×4 came out long and flat). */
    fun addTiles(insts: List<Inst>, page: List<TileSpec> = emptyList(), wide: Boolean = false): List<TileSpec> {
        val last = page.lastOrNull()?.let { cellsOf(it) }
        val c = last?.cols ?: if (wide) 8 else 16
        val r = last?.rows ?: if (wide) 10 else 4
        val perRow = (GRID_COLS / c).coerceAtLeast(1)
        return insts.mapIndexed { k, inst -> TileSpec(inst, 0f, 0f, 0f, 0f, TILE_BG)
            .onCells(GridBlock((k % perRow) * c, (12 + (k / perRow) * r).coerceAtMost(GRID_ROWS - r), c, r)) }
    }
    /** The name under a tile's value: "Altitude"-style capitalised label; L/D and netto name their averaging time. */
    fun tileName(inst: Inst, d: FlightData): String = when (inst) {
        Inst.LD -> "L/D ${d.glideAvgSec}s"; Inst.VV_LD -> "L/D VV ${d.glideAvgSec}s"
        Inst.NETTO -> "Netto ${d.nettoAvgSec}s"; Inst.NETTO_EST -> "Netto est ${d.nettoAvgSec}s"
        else -> inst.label.lowercase().replaceFirstChar { it.uppercase() }
    }
    /** Instruments of one group, sorted by title (the picker's order). */
    fun inGroup(g: InstGroup): List<Inst> = Inst.entries.filter { it.group == g }.sortedBy { it.title }
}
