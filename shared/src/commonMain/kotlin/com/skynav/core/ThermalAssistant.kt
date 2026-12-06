package com.skynav.core

import kotlin.math.abs
import kotlin.math.max

/** One point of the recent climb history, positioned relative to the glider (metres, east/north). */
data class ClimbSample(val east: Double, val north: Double, val vario: Double)

data class ThermalState(
    val circling: Boolean = false,
    /** +1 right turns, -1 left turns, 0 not circling. */
    val turnDirection: Int = 0,
    /** Drift-corrected recent samples relative to the glider's current position. */
    val samples: List<ClimbSample> = emptyList(),
    /** Estimated core relative to the glider in metres (east, north), null if not enough data. */
    val coreEast: Double? = null,
    val coreNorth: Double? = null,
    /** Average climb since circling started. */
    val thermalAverage: Double = 0.0,
    val thermalGain: Double = 0.0,
    val thermalSeconds: Int = 0,
    /**
     * Circling in lift. Turning in sinking air (losing height, spiral, landing pattern) is
     * circling but not a thermal: no thermal zoom, banner, core or thermal tiles then.
     */
    val thermalling: Boolean = false,
) {
    val coreDistance: Double? get() = if (coreEast != null && coreNorth != null) kotlin.math.hypot(coreEast, coreNorth) else null
    val coreBearing: Double? get() = if (coreEast != null && coreNorth != null)
        (KMath.toDegrees(kotlin.math.atan2(coreEast, coreNorth)) + 360) % 360 else null
}

/**
 * Thermal centring assistant in the style of Flyskyhy / SeeYou Navigator:
 *  - detects circling from accumulated heading change,
 *  - remembers where the lift was strongest over the last ~2 turns,
 *  - drifts those samples with the wind (thermals move with the air mass),
 *  - computes a lift-weighted centroid = estimated core.
 */
class ThermalAssistant(
    private val historyMs: Long = 60_000,
    private val coreWindowMs: Long = 45_000,
) {
    private data class Raw(val t: Long, val lat: Double, val lon: Double, val vario: Double)
    private data class Turn(val t: Long, val delta: Double)

    private val history = ArrayDeque<Raw>()
    private val turns = ArrayDeque<Turn>()
    private var lastTrack: Double? = null
    private var lastT = 0L
    private var circling = false
    private var circleStart: Raw? = null
    private var startAlt = 0.0
    private var inLift = false
    private var circleFromMs = 0L

    fun onFix(fix: Fix, vario: Double, altitude: Double, wind: Wind?, flying: Boolean = true): ThermalState {
        val now = fix.timeMs
        // Only in flight: on the ground GPS noise makes the "track" spin around randomly
        if (!flying) { reset(); return ThermalState(circling = false) }
        history.addLast(Raw(now, fix.lat, fix.lon, vario))
        while (history.isNotEmpty() && now - history.first().t > historyMs) history.removeFirst()

        // --- circling detection on accumulated heading change
        // Count heading change only from good, moving fixes. A single bad fix (poor accuracy, very slow
        // ground speed into wind, a jump of > 60° in one step) is skipped rather than resetting the turn
        // history: otherwise one glitch ended thermal mode in the middle of a climb. Only a real gap in
        // the fixes (> 10 s) starts over.
        val gap = lastT != 0L && now - lastT > 10_000
        lastT = now
        if (gap) { turns.clear(); lastTrack = null }
        if (fix.groundSpeed < 1.5 || fix.accuracy > 25f) lastTrack = null
        else {
            lastTrack?.let {
                val d = Geo.angleDiff(fix.track, it)
                if (abs(d) <= 60) turns.addLast(Turn(now, d))
            }
            lastTrack = fix.track
        }
        while (turns.isNotEmpty() && now - turns.first().t > 45_000) turns.removeFirst()
        // Start: three quarters of a turn (270°) within 25 s, or half a turn (180°) climbing 1 m/s or more. Stop: less than half a turn (180°) in the last 45 s,
        // or flying straight (under 30° in the last 15 s). Slow or wide circles (40–50 s a turn in weak
        // lift, or stretched by the wind) keep thermal mode; leaving the thermal ends it after ~15 s.
        val turnedShort = turns.filter { now - it.t <= 25_000 }.sumOf { it.delta }
        // (only turns since this thermal began: earlier circles the other way would cancel them out)
        val turnedLong = turns.filter { it.t >= circleFromMs }.sumOf { it.delta }
        val turnedRecent = turns.filter { now - it.t <= 15_000 }.sumOf { it.delta }
        // In strong lift sooner: half a turn (180°) is enough when the climb over that half turn averaged 1 m/s or more
        // (the time back to where the last 180° of turning began, within the same 25 s)
        val strongHalfTurn = abs(turnedShort) >= 180 && run {
            var sum = 0.0; var from = now
            for (k in turns.indices.reversed()) {
                val tn = turns[k]; if (now - tn.t > 25_000) break
                sum += tn.delta; from = tn.t
                if (abs(sum) >= 180) break
            }
            if (abs(sum) < 180) false
            else {
                val v = history.filter { it.t >= from }.map { it.vario }
                v.isNotEmpty() && v.average() >= 1.0
            }
        }
        if (!circling && (abs(turnedShort) >= 270 || strongHalfTurn) && abs(turnedRecent) >= 90) {   // still turning now (no on/off flicker)
            circling = true
            circleFromMs = now - 25_000
            circleStart = history.first()
            startAlt = altitude
        } else if (circling && (abs(turnedLong) < 180 || abs(turnedRecent) < 30)) {
            circling = false
            circleStart = null
        }
        val turned = if (circling) turnedLong else turnedShort

        if (!circling) { inLift = false; return ThermalState(circling = false) }

        // --- lift or sink? Climb over the last 20 s, with hysteresis so a weak patch on one side
        // of the circle doesn't flick the thermal screen on and off
        val recent = history.filter { now - it.t <= 20_000 }
        val climb = if (recent.isEmpty()) 0.0 else recent.sumOf { it.vario } / recent.size
        inLift = if (inLift) climb > -0.3 else climb > 0.1

        // --- drift-corrected samples relative to current glider position
        val samples = history.filter { now - it.t <= coreWindowMs }.map { r ->
            val (e, n) = Geo.offsetMeters(fix.lat, fix.lon, r.lat, r.lon)
            val age = (now - r.t) / 1000.0
            ClimbSample(e + (wind?.east ?: 0.0) * age, n + (wind?.north ?: 0.0) * age, r.vario)
        }

        // --- lift-weighted centroid of above-average samples
        var core: Pair<Double, Double>? = null
        if (samples.size >= 12) {
            val mean = samples.sumOf { it.vario } / samples.size
            var we = 0.0; var wn = 0.0; var w = 0.0
            for (s in samples) {
                val k = max(0.0, s.vario - mean)
                val weight = k * k
                we += s.east * weight; wn += s.north * weight; w += weight
            }
            if (w > 1e-6) core = (we / w) to (wn / w)
        }

        val startT = circleStart?.t ?: now
        val secs = ((now - startT) / 1000).toInt()
        val gain = altitude - startAlt
        return ThermalState(
            circling = true,
            turnDirection = if (turned > 0) 1 else -1,
            samples = samples,
            coreEast = core?.first,
            coreNorth = core?.second,
            thermalAverage = if (secs > 0) gain / secs else 0.0,
            thermalGain = gain,
            thermalSeconds = secs,
            thermalling = inLift,
        )
    }

    private fun reset() {
        history.clear(); turns.clear(); lastTrack = null; lastT = 0L; circling = false; circleStart = null; inLift = false
    }
}
