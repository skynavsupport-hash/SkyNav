package com.skynav.core

import kotlin.math.abs
import kotlin.math.cos

/**
 * Live thermals: thermals found by SkyNav pilots who share their position, shown as golden dots
 * on everyone's map nearby.
 *
 * [Reporter] watches your own flight: after you have circled in lift for [MIN_SECONDS] at
 * [MIN_CLIMB] or better it reports the thermal (core position, average climb, bottom and top),
 * updates it every [UPDATE_S] while you stay in it, and once more when you leave it.
 *
 * Thermal or lift ([Report.kind]): calling any lift a thermal is wrong, so each report says which.
 *  - T, a thermal: 5+ full turns at an average of [T_CLIMB] (0.6 m/s) or better, most turns climbing and the
 *    turning mostly one way (weak climbs); or short but strong: 3+ turns at [T_STRONG] (1.5 m/s), or [T_GAIN] (150 m)
 *    gained at 0.6 m/s or better (pilots often leave strong thermals early, at base or on a glide).
 *  - L, lift: circling at 0.25–0.6 m/s, or a climb with too few or too messy turns to call it a thermal. Also
 *    straight-line lift bands: holding height or climbing for [BAND_S] (60 s) without circling, at least
 *    [BAND_AGL] (300 m) above the ground — so ridge lift (obvious to every pilot) isn't marked.
 * Within one climb a report can go from L to T as it builds, never back.
 *
 * A thermal stays where its trigger on the ground is; the wind only makes the column lean with
 * height. [coreAt] gives where the core is at your height now: back down the column to its trigger
 * with the wind the reporting pilot had, then up again to your height with the wind now. With the same
 * wind then and now that is the same as [lean] (wind × height difference ÷ climb rate); when the wind
 * has changed, only this gets it right.
 */
object LiveThermals {
    /** One full turn (s) when finding the core: the best-climbing turn. */
    const val TURN_S = 25
    const val MIN_SECONDS = 45
    /** Reported (as L at least) from this average climb while circling. */
    const val MIN_CLIMB = 0.25
    /** A thermal (T): average climb, full turns. */
    const val T_CLIMB = 0.6
    const val T_TURNS = 5.0
    /** ... or short but strong: this climb over [T_STRONG_TURNS] turns, or [T_GAIN] m gained at [T_CLIMB]. */
    const val T_STRONG = 1.5
    const val T_STRONG_TURNS = 3.0
    const val T_GAIN = 150.0
    /** Straight-line lift band: this long holding height or climbing without circling, this high above the ground. */
    const val BAND_S = 60
    const val BAND_AGL = 300.0
    const val UPDATE_S = 60
    /** Dots older than this are not shown. */
    const val MAX_AGE_S = 2 * 60 * 60
    /** Below this wind (m/s, 8 km/h) the lean is not worth showing. */
    const val MIN_LEAN_WIND = 8 / 3.6
    /** Don't extrapolate the lean further than 15 min of climbing. */
    const val MAX_LEAN_S = 900.0

    /** [windE]/[windN]: the reporting pilot's wind (m/s it blows towards) while climbing it; null if not known. */
    data class Report(val key: Long, val lat: Double, val lon: Double, val avg: Double,
                      val bottom: Int, val top: Int, val endMs: Long, val windE: Double? = null, val windN: Double? = null,
                      /** Height of the core: the turn that climbed best, where [lat]/[lon] are (null: the average, older). */
                      val coreAlt: Int? = null,
                      /** 'T' thermal or 'L' lift (see above); [turns] full turns (null: a straight-line band). */
                      val kind: Char = 'T', val turns: Double? = null) {
        /** The height [lat]/[lon] belong to: the core's, else the middle of the climb. */
        val alt: Int get() = coreAlt ?: (bottom + top) / 2
    }

    /**
     * A thermal as received from the server: core position at about [alt] (middle of the climb),
     * [top] of the climb, [ageS] since it was last climbed, [pilots] who climbed it.
     */
    data class Dot(val lat: Double, val lon: Double, val avg: Double, val alt: Int, val top: Int, val ageS: Long, val pilots: Int,
                   /** The reporting pilot's wind (m/s it blows towards); null from older apps. */
                   val windE: Double? = null, val windN: Double? = null,
                   /** 'T' thermal or 'L' lift (older servers: 'T'). */
                   val kind: Char = 'T')

    /**
     * T or L for a circling climb: [avg] m/s over [secs], [turns] full turns, [upFrac] of the turns climbing,
     * [oneWay] how much the turning went one way (1 = all one way), [gain] m.
     */
    fun classify(avg: Double, turns: Double, upFrac: Double, oneWay: Double, gain: Double): Char? {
        if (avg < MIN_CLIMB) return null
        val clean = upFrac >= 0.6 && (avg >= 1.0 || oneWay >= 0.5)
        return when {
            turns >= T_TURNS && avg >= T_CLIMB && clean -> 'T'
            turns >= T_STRONG_TURNS && avg >= T_STRONG -> 'T'
            gain >= T_GAIN && avg >= T_CLIMB -> 'T'
            else -> 'L'
        }
    }

    class Reporter {
        private var startMs = 0L
        private var startAlt = 0.0
        private var bottom = 0.0
        private var top = 0.0
        private var sumLat = 0.0; private var sumLon = 0.0; private var n = 0
        private var lastSentMs = 0L
        private var active = false
        private var wE = 0.0; private var wN = 0.0; private var wn = 0
        private var last: FlightData? = null
        // the core: over the last full turn (~[TURN_S] s), where the climb was best — the centre of that turn and its height
        private val turn = ArrayDeque<DoubleArray>()   // [timeMs, lat, lon, alt] of the core estimate
        private var bestClimb = -1e9; private var bestLat = 0.0; private var bestLon = 0.0; private var bestAlt = 0.0
        // turns: heading change added up (and signed, for one-way), climb of each full turn
        private var prevTrk = Double.NaN; private var absTurn = 0.0; private var signedTurn = 0.0
        private var turnMark = 0.0; private var turnAlt = 0.0; private var turnsDone = 0; private var turnsUp = 0
        private var kind = 'L'
        // straight-line lift band: [timeMs, lat, lon, alt, agl] while flying straight
        private val band = ArrayDeque<DoubleArray>()
        private var bandKey = 0L; private var bandSentMs = 0L; private var bandLo = 0.0; private var bandHi = 0.0
        private var bandLat = 0.0; private var bandLon = 0.0

        /** Feed every fix; returns a report when one is due (null otherwise). */
        fun onFix(d: FlightData): Report? {
            val th = d.thermal
            val inLift = d.phase == FlightPhase.FLYING && th.thermalling
            if (inLift) {
                if (!active) { active = true; startMs = d.timeMs; startAlt = d.altitude; bottom = d.altitude; top = d.altitude; sumLat = 0.0; sumLon = 0.0; n = 0; wE = 0.0; wN = 0.0; wn = 0; lastSentMs = d.timeMs - UPDATE_S * 1000L
                    turn.clear(); bestClimb = -1e9
                    prevTrk = Double.NaN; absTurn = 0.0; signedTurn = 0.0; turnMark = 0.0; turnAlt = d.altitude; turnsDone = 0; turnsUp = 0; kind = 'L' }
                band.clear()
                // turning: heading change since the last fix (only when moving: a stopped glider has no real track)
                if (d.groundSpeed > 2.0) {
                    if (!prevTrk.isNaN()) {
                        val dh = ((d.track - prevTrk + 540.0) % 360.0) - 180.0
                        absTurn += abs(dh); signedTurn += dh
                        if (absTurn - turnMark >= 360.0) { turnMark += 360.0; turnsDone++; if (d.altitude > turnAlt) turnsUp++; turnAlt = d.altitude }
                    }
                    prevTrk = d.track
                }
                bottom = minOf(bottom, d.altitude); top = maxOf(top, d.altitude)
                // the estimated core if there is one, else where you are
                val (cLat, cLon) = core(d)
                sumLat += cLat; sumLon += cLon; n++
                // one full turn back from now: its climb, and if it's the best so far, its centre and height (the first
                // 10 s, still flying in, don't count)
                turn.addLast(doubleArrayOf(d.timeMs.toDouble(), cLat, cLon, d.altitude))
                while (turn.isNotEmpty() && turn.first()[0] < d.timeMs - TURN_S * 1000.0) turn.removeFirst()
                val span = (d.timeMs - turn.first()[0]) / 1000.0
                if (span >= TURN_S * 0.8 && turn.first()[0] >= startMs + 10_000) {
                    val climb = (d.altitude - turn.first()[3]) / span
                    if (climb > bestClimb) {
                        bestClimb = climb; bestLat = turn.sumOf { it[1] } / turn.size; bestLon = turn.sumOf { it[2] } / turn.size
                        bestAlt = turn.sumOf { it[3] } / turn.size
                    }
                }
                last = d
                d.wind?.let { w -> wE += w.east; wN += w.north; wn++ }
                val secs = (d.timeMs - startMs) / 1000
                val avg = (d.altitude - startAlt) / secs.coerceAtLeast(1)
                if (secs >= MIN_SECONDS && avg >= MIN_CLIMB && d.timeMs - lastSentMs >= UPDATE_S * 1000L) {
                    lastSentMs = d.timeMs
                    return report(d.timeMs, avg)
                }
                return null
            }
            if (!active) return band(d)
            if (active) {
                active = false
                // leaving the thermal: final report if it was worth one
                val l = last ?: return null
                val secs = (l.timeMs - startMs) / 1000
                val avg = (l.altitude - startAlt) / secs.coerceAtLeast(1)
                if (secs >= MIN_SECONDS && avg >= MIN_CLIMB) return report(l.timeMs, avg)
            }
            return null
        }

        /**
         * Straight-line lift: over the last [BAND_S] s, flying without circling, holding height or climbing, and at
         * least [BAND_AGL] above the ground all the way (no ridge). Reported as L at the middle of that stretch,
         * then updated every [UPDATE_S] while it lasts (same key).
         */
        private fun band(d: FlightData): Report? {
            val agl = d.agl
            if (d.phase != FlightPhase.FLYING || d.thermal.circling || agl == null || agl < BAND_AGL || d.groundSpeed < 5.0) { band.clear(); bandKey = 0; return null }
            band.addLast(doubleArrayOf(d.timeMs.toDouble(), d.lat, d.lon, d.altitude, agl))
            while (band.size > 2 && band.first()[0] < d.timeMs - BAND_S * 1000.0) band.removeFirst()
            val span = (d.timeMs - band.first()[0]) / 1000.0
            if (span < BAND_S * 0.95) return null
            val gain = d.altitude - band.first()[3]
            // holding height: within a few metres of sinking over the minute counts; dipping in between doesn't break it
            if (gain < -5.0) { if (bandKey != 0L) { bandKey = 0 }; return null }
            if (bandKey == 0L) {
                bandKey = band.first()[0].toLong(); bandSentMs = 0L; bandLo = band.minOf { it[3] }; bandHi = band.maxOf { it[3] }
                val mid = band.elementAt(band.size / 2); bandLat = mid[1]; bandLon = mid[2]
            }
            bandLo = minOf(bandLo, d.altitude); bandHi = maxOf(bandHi, d.altitude)
            if (d.timeMs - bandSentMs < UPDATE_S * 1000L) return null
            bandSentMs = d.timeMs
            val avg = KMath.round(gain / span * 10) / 10.0
            return Report(bandKey, bandLat, bandLon, avg, bandLo.toInt(), bandHi.toInt(), d.timeMs,
                d.wind?.east?.let { KMath.round(it * 10) / 10.0 }, d.wind?.north?.let { KMath.round(it * 10) / 10.0 }, null, 'L', null)
        }

        // the core (best turn) once there is one, else the average over the climb so far
        private fun report(t: Long, avg: Double): Report {
            val hasCore = bestClimb > -1e8
            val turns = absTurn / 360.0
            val k = classify(avg, turns, if (turnsDone > 0) turnsUp.toDouble() / turnsDone else 1.0,
                if (absTurn > 0) abs(signedTurn) / absTurn else 1.0, top - bottom) ?: 'L'
            if (k == 'T') kind = 'T'   // L → T as it builds, never back
            return Report(startMs, if (hasCore) bestLat else sumLat / n, if (hasCore) bestLon else sumLon / n,
                KMath.round(avg * 10) / 10.0, bottom.toInt(), top.toInt(), t,
                if (wn > 0) KMath.round(wE / wn * 10) / 10.0 else null, if (wn > 0) KMath.round(wN / wn * 10) / 10.0 else null,
                if (hasCore) bestAlt.toInt() else null, kind, KMath.round(turns * 10) / 10.0)
        }

        private fun core(d: FlightData): Pair<Double, Double> {
            val e = d.thermal.coreEast; val nn = d.thermal.coreNorth
            if (e == null || nn == null) return d.lat to d.lon
            return (d.lat + nn / 111_195.0) to (d.lon + e / (111_195.0 * cos(KMath.toRadians(d.lat))))
        }
    }

    /**
     * Where the core of a thermal reported at [foundAlt] climbing at [avg] is at [myAlt] in [wind]
     * (m/s components it blows towards). Null when the wind is too light to matter or unknown.
     * Returns the shifted position and the shift in metres (negative = upwind).
     */
    /** Where to look for a thermal's core: [shift] metres from the dot, towards [bearing] (degrees); [turned]: the wind has
     *  turned more than 90° since it was reported, so the thermal may have moved or stopped. */
    data class Placed(val lat: Double, val lon: Double, val shift: Double, val bearing: Double, val turned: Boolean)

    /**
     * The core of [t] at [myAlt] with the wind [now] (null: unknown, taken as unchanged). [ground]: the ground height
     * under the dot (null: not loaded yet). With the reporter's wind and the ground known: down to the trigger with
     * the wind they had, up to your height with the wind now. Otherwise [lean] (the wind now for both). Null when
     * there is nothing to shift (under 30 m) or nothing to go on.
     */
    fun coreAt(t: Dot, ground: Double?, now: Wind?, myAlt: Double): Placed? {
        if (t.avg < 0.2) return null
        val rE = t.windE; val rN = t.windN
        if (rE == null || rN == null || ground == null) {
            val l = lean(t.lat, t.lon, t.alt.toDouble(), t.avg, now, myAlt) ?: return null
            val dir = if (l.third >= 0) now!!.let { KMath.toDegrees(kotlin.math.atan2(it.east, it.north)) } else now!!.let { KMath.toDegrees(kotlin.math.atan2(-it.east, -it.north)) }
            return Placed(l.first, l.second, abs(l.third), (dir + 360) % 360, false)
        }
        val dtDot = ((t.alt - ground).coerceAtLeast(0.0) / t.avg).coerceAtMost(MAX_LEAN_S)
        val dtMe = ((myAlt - ground).coerceAtLeast(0.0) / t.avg).coerceAtMost(MAX_LEAN_S)
        val nE = now?.east ?: rE; val nN = now?.north ?: rN
        val dE = nE * dtMe - rE * dtDot; val dN = nN * dtMe - rN * dtDot
        val shift = kotlin.math.hypot(dE, dN)
        val turned = now != null && kotlin.math.hypot(rE, rN) >= 1.0 && now.speed >= 1.0 &&
            (rE * nE + rN * nN) < 0.0   // more than 90° apart
        if (shift < 30) return if (turned) Placed(t.lat, t.lon, 0.0, 0.0, true) else null
        return Placed(t.lat + dN / 111_195.0, t.lon + dE / (111_195.0 * cos(KMath.toRadians(t.lat))), shift,
            (KMath.toDegrees(kotlin.math.atan2(dE, dN)) + 360) % 360, turned)
    }

    /**
     * Where [t] starts on the ground: back down the column from the dot with the reporting pilot's wind
     * (lower down it is upwind). Null without that wind (older apps) or the ground height.
     */
    fun trigger(t: Dot, ground: Double?): Pair<Double, Double>? {
        if (t.kind == 'L') return null   // lift that isn't a thermal: too weak or broken to trace back to a trigger
        val rE = t.windE ?: return null; val rN = t.windN ?: return null
        if (ground == null || t.avg < 0.2) return null
        val dt = ((t.alt - ground).coerceAtLeast(0.0) / t.avg).coerceAtMost(MAX_LEAN_S)
        return (t.lat - rN * dt / 111_195.0) to (t.lon - rE * dt / (111_195.0 * cos(KMath.toRadians(t.lat))))
    }

    /**
     * The trigger worked out height by height (the wind changes with height): the column from the ground to the dot
     * in [step] slices, each drifting with the wind at its height for the time the thermal takes to rise through it.
     * Inside the reported climb that is the reporting pilot's measured wind; elsewhere the forecast [profile] at the
     * time of the report (height above sea level → wind), nudged towards the measured wind near the climb (the
     * difference between them at the middle of the climb, fading over ~400 m). Climb rate: the reported average.
     * Null without the ground height, or with neither a measured nor a forecast wind.
     */
    fun triggerByHeight(t: Dot, ground: Double?, profile: (Double) -> Wind?, step: Double = 100.0): Pair<Double, Double>? {
        if (ground == null || t.avg < 0.2 || t.kind == 'L') return null
        val rep = if (t.windE != null && t.windN != null) Wind(t.windE, t.windN, 3) else null
        val top = t.top.toDouble(); val bottom = (2.0 * t.alt - t.top).coerceAtLeast(ground)
        val mid = profile(t.alt.toDouble())
        val offE = if (rep != null && mid != null) rep.east - mid.east else 0.0
        val offN = if (rep != null && mid != null) rep.north - mid.north else 0.0
        val height = (t.alt - ground).coerceAtLeast(0.0); if (height < 1) return t.lat to t.lon
        val scale = minOf(1.0, MAX_LEAN_S / (height / t.avg))   // the same 15-min cap as the simple lean
        var dE = 0.0; var dN = 0.0; var h = ground
        while (h < t.alt - 1e-6) {
            val sl = minOf(step, t.alt - h); val at = h + sl / 2
            val inClimb = at >= bottom && at <= top
            val f = if (inClimb && rep != null) null else profile(at)
            val (wE, wN) = when {
                inClimb && rep != null -> rep.east to rep.north
                f != null -> {
                    val dist = if (at < bottom) bottom - at else if (at > top) at - top else 0.0
                    val k = kotlin.math.exp(-dist / 400.0)
                    (f.east + offE * k) to (f.north + offN * k)
                }
                rep != null -> rep.east to rep.north
                else -> return null
            }
            val dt = sl / t.avg * scale
            dE += wE * dt; dN += wN * dt; h += sl
        }
        return (t.lat - dN / 111_195.0) to (t.lon - dE / (111_195.0 * cos(KMath.toRadians(t.lat))))
    }

    fun lean(lat: Double, lon: Double, foundAlt: Double, avg: Double, wind: Wind?, myAlt: Double): Triple<Double, Double, Double>? {
        if (wind == null || wind.speed < MIN_LEAN_WIND || avg < 0.2) return null
        val dt = ((myAlt - foundAlt) / avg).coerceIn(-MAX_LEAN_S, MAX_LEAN_S)
        if (abs(dt) < 20) return null
        val dE = wind.east * dt; val dN = wind.north * dt
        val shift = wind.speed * dt
        return Triple(lat + dN / 111_195.0, lon + dE / (111_195.0 * cos(KMath.toRadians(lat))), shift)
    }
}
