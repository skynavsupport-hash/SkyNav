package com.skynav.core

import kotlin.math.abs
import kotlin.math.max

enum class FlightPhase { ON_GROUND, FLYING, LANDED }

/**
 * Automatic takeoff / landing detection, made robust against GPS jumps (indoors, in a car park,
 * phone on the table):
 *
 * Takeoff needs [takeoffSeconds] of *continuous* good fixes (gaps ≤ [maxGapMs], accuracy ≤
 * [maxAccuracy] m, no position jump faster than [maxPlausibleSpeed]) where either
 *  - you really moved: most fixes faster than [takeoffSpeed] AND at least [minDisplacement] m
 *    covered in a straight line, or
 *  - you really climbed or sank (ridge launch in strong wind, ground speed near zero): only with a
 *    barometer, at least [minAltChange] m of barometric height change, steady in one direction.
 *    GPS altitude is far too noisy for this.
 *
 * False start: if, [falseStartCheckSec] s after "takeoff", you never got more than [falseStartRadius] m
 * from the takeoff point nor [falseStartAlt] m (barometer; [falseStartAltGps] m with GPS height) from its
 * height, it wasn't a flight – the
 * detector goes back to ON_GROUND (and the flight is discarded).
 *
 * Not a flight (driving, walking): with terrain heights available, an automatic takeoff must within
 * [aglCheckSec] s either get [minFlightAgl] m higher above the ground than it was at the takeoff
 * spot, or glide down like a glider (a top-to-bottom flight off a low hill: at least [minGlideDrop] m
 * lost, steeper than 1 in [maxGlideRatio]), or it's undone the same way. The height above ground is
 * measured from the takeoff spot's own value because phone GPS height and the terrain model easily
 * disagree by 20–40 m: a car on the road then looked "30 m above the ground" and counted as flying.
 * Without terrain heights: a fast trip that stays level (at [aglCheckSec] s, more than
 * [driveMinDist] m away and flatter than 1 in [driveMinRatio]) is a drive. A car keeps to the
 * road's gentle grade; walking is too slow to count as a takeoff at all.
 *
 * "Landed" (or the recording stopped) before any of that was settled and the height never changed by
 * [falseStartAltGps] m ([falseStartAlt] m with a barometer): it wasn't a flight either.
 *
 * Landing: for [landingSeconds], 80 % of fixes below [landingSpeed], all within [landingRadius] m, and
 * (barometer only) height steady within 5 m. Or no GPS fix at all for 5 minutes after flying slowly.
 */
class FlightDetector(
    private val takeoffSpeed: Double = 4.0,
    private val takeoffSeconds: Int = 10,
    private val minDisplacement: Double = 50.0,
    private val minAltChange: Double = 10.0,
    private val maxGapMs: Long = 3_000,
    private val maxAccuracy: Float = 25f,
    private val maxPlausibleSpeed: Double = 40.0,
    private val falseStartCheckSec: Int = 60,
    private val falseStartRadius: Double = 100.0,
    private val falseStartAlt: Double = 15.0,
    private val falseStartAltGps: Double = 30.0,
    private val minFlightAgl: Double = 50.0,
    private val aglCheckSec: Int = 180,
    private val minGlideDrop: Double = 25.0,
    private val maxGlideRatio: Double = 12.0,
    private val driveMinDist: Double = 1500.0,
    private val driveMinRatio: Double = 25.0,
    private val landingSpeed: Double = 1.5,
    private val landingSeconds: Int = 30,
    private val landingRadius: Double = 30.0,
    /** No GPS fix at all for this long while slow = landed (phone indoors / in the bag after landing). */
    private val noFixLandingMs: Long = 300_000,
) {
    var phase = FlightPhase.ON_GROUND
        private set
    var takeoffTimeMs: Long? = null
        private set

    private class S(val t: Long, val lat: Double, val lon: Double, val speed: Double, val alt: Double, val vario: Double, val agl: Double? = null)
    private val window = ArrayDeque<S>()
    private val land = ArrayDeque<S>()
    private var lastFixMs = 0L
    private var lastSpeed = 0.0
    private var candidateSinceMs: Long? = null

    // false-start check
    private var toLat = 0.0; private var toLon = 0.0; private var toAlt = 0.0
    private var maxDist = 0.0; private var maxAltDiff = 0.0
    private var autoTakeoff = false
    // AGL check: highest height above ground so far, and how many fixes had a terrain height
    private var maxAgl = 0.0; private var aglFixes = 0; private var aglChecked = false
    /** Height above the terrain model at the takeoff spot (median over the launch run), null if unknown. */
    private var aglBase: Double? = null
    /** Consecutive fixes well above the ground (one GPS height spike doesn't count). */
    private var highRun = 0
    private var lastBaro = false
    private class P(val t: Long, val lat: Double, val lon: Double, val alt: Double)
    private val sinceTakeoff = ArrayList<P>()
    // After a drive or walk was undone: no new automatic takeoff until the phone has been still for
    // 2 minutes (arrived, setting up) or is clearly above the ground, so a long drive isn't a string
    // of "flights"
    private var groundTravelMode = false; private var stillSinceMs: Long? = null

    /** No flight: back on the ground, flight discarded. */
    private fun undo(): FlightPhase {
        phase = FlightPhase.ON_GROUND; takeoffTimeMs = null; candidateSinceMs = null
        autoTakeoff = false; aglChecked = true; land.clear(); window.clear()
        groundTravelMode = true; stillSinceMs = null
        return phase
    }
    /** Only ground-level travel so far (terrain known for most of it, never [minFlightAgl] m above it,
     *  and no glider-like descent). */
    private fun groundTravel(t0: Long, now: Long): Boolean =
        if (aglFixes >= 20 && aglFixes >= (now - t0) / 1000 / 3) maxAgl < minFlightAgl && !glidedDown()
        // no terrain heights: a long, level, fast trip is a drive
        else now - t0 >= aglCheckSec * 1000L && maxDist >= driveMinDist && maxAltDiff * driveMinRatio < maxDist && !glidedDown()

    /** The height never changed: nothing that leaves the ground does that. */
    private fun neverLeftGround(baro: Boolean) = maxAltDiff < (if (baro) falseStartAlt else falseStartAltGps) && maxAgl < minFlightAgl && !glidedDown()

    /**
     * An automatic takeoff that is still being checked (first [aglCheckSec] s) and so far shows no sign
     * of flying: no height change, never above the ground. Stopping the recording now discards it.
     */
    fun unconfirmed(): Boolean = phase != FlightPhase.ON_GROUND && takeoffTimeMs != null && !aglChecked && neverLeftGround(lastBaro)

    /** Somewhere in the flight so far: [minGlideDrop] m or more lost at a glider's angle (over ≥ 20 s). */
    private fun glidedDown(): Boolean {
        val p = sinceTakeoff
        for (i in p.indices) for (j in i + 1 until p.size) {
            if (p[j].t - p[i].t < 20_000) continue
            val drop = p[i].alt - p[j].alt
            if (drop >= minGlideDrop && drop * maxGlideRatio >= Geo.distance(p[i].lat, p[i].lon, p[j].lat, p[j].lon)) return true
        }
        return false
    }

    /**
     * @param altitude  best altitude (barometric when [baro])
     * @param baro      a barometer feeds [altitude] and [vario]
     * Returns the new phase if it changed on this fix, else null. ON_GROUND = a false start was undone.
     */
    fun onFix(fix: Fix, vario: Double, altitude: Double = 0.0, baro: Boolean = false, agl: Double? = null): FlightPhase? {
        lastFixMs = fix.timeMs; lastSpeed = fix.groundSpeed; lastBaro = baro
        when (phase) {
            FlightPhase.ON_GROUND, FlightPhase.LANDED -> if (groundTravelBlocks(fix, agl)) return null
            else if (takeoffDetected(fix, vario, altitude, baro, agl)) {
                val first = window.first()
                aglBase = window.mapNotNull { it.agl }.sorted().let { if (it.size >= 3) it[it.size / 2] else null }
                phase = FlightPhase.FLYING
                takeoffTimeMs = first.t
                toLat = first.lat; toLon = first.lon; toAlt = first.alt
                maxDist = 0.0; maxAltDiff = 0.0
                autoTakeoff = true
                maxAgl = 0.0; aglFixes = 0; aglChecked = false; highRun = 0; sinceTakeoff.clear()
                window.clear(); land.clear()
                return phase
            }
            FlightPhase.FLYING -> {
                // False start? (only for automatic takeoffs, and only with a decent fix)
                val t0 = takeoffTimeMs
                // AGL check for automatic takeoffs: driving or walking never gets well above the ground
                if (!aglChecked && t0 != null && fix.accuracy <= maxAccuracy) {
                    maxDist = max(maxDist, Geo.distance(toLat, toLon, fix.lat, fix.lon))
                    maxAltDiff = max(maxAltDiff, abs(altitude - toAlt))
                    if (agl != null) {
                        aglFixes++
                        if (aglBase == null) aglBase = agl
                        // above the ground compared with the takeoff spot, held for 3 fixes in a row
                        val rel = agl - aglBase!!
                        highRun = if (rel >= minFlightAgl) highRun + 1 else 0
                        if (highRun >= 3) maxAgl = max(maxAgl, rel)
                    }
                    // a point every 5 s for the glide check (≤ 36 over the 3 minutes)
                    if (sinceTakeoff.isEmpty() || fix.timeMs - sinceTakeoff.last().t >= 5_000) sinceTakeoff.add(P(fix.timeMs, fix.lat, fix.lon, altitude))
                    if (maxAgl >= minFlightAgl) aglChecked = true
                    else if (fix.timeMs - t0 >= aglCheckSec * 1000L) {
                        if (groundTravel(t0, fix.timeMs)) return undo()
                        aglChecked = true
                    }
                }
                if (autoTakeoff && t0 != null && fix.accuracy <= maxAccuracy) {
                    maxDist = max(maxDist, Geo.distance(toLat, toLon, fix.lat, fix.lon))
                    maxAltDiff = max(maxAltDiff, abs(altitude - toAlt))
                    if (fix.timeMs - t0 >= falseStartCheckSec * 1000L) {
                        autoTakeoff = false
                        if (maxDist < falseStartRadius && maxAltDiff < (if (baro) falseStartAlt else falseStartAltGps)) {
                            phase = FlightPhase.ON_GROUND
                            takeoffTimeMs = null
                            candidateSinceMs = null
                            return phase
                        }
                    }
                }
                // Landing: over the last [landingSeconds], you stayed within [landingRadius] m, nearly all
                // fixes were slow, and (with a barometer) the height didn't change. A GPS speed spike or a
                // noisy GPS vario no longer resets it; vario is only used when it's barometric.
                if (fix.accuracy > maxAccuracy * 2) return null
                land.addLast(S(fix.timeMs, fix.lat, fix.lon, fix.groundSpeed, altitude, vario))
                while (land.size > 2 && fix.timeMs - land[1].t >= landingSeconds * 1000L) land.removeFirst()
                val f0 = land.first()
                if (fix.timeMs - f0.t >= landingSeconds * 1000L && land.size >= landingSeconds / 3) {
                    val slow = land.count { it.speed < landingSpeed }
                    val spread = land.maxOf { Geo.distance(f0.lat, f0.lon, it.lat, it.lon) }
                    val level = !baro || abs(altitude - f0.alt) < 5.0
                    if (slow >= land.size * 0.8 && spread < landingRadius && level) {
                        land.clear()
                        // "Landed" without ever leaving the ground (a stop while driving or walking): no flight
                        if (!aglChecked && t0 != null && (groundTravel(t0, fix.timeMs) || neverLeftGround(baro))) return undo()
                        // "Landed" before the false-start check, never having gone anywhere: no flight
                        if (autoTakeoff && maxDist < falseStartRadius && maxAltDiff < (if (baro) falseStartAlt else falseStartAltGps)) {
                            phase = FlightPhase.ON_GROUND
                            takeoffTimeMs = null
                            candidateSinceMs = null
                            autoTakeoff = false
                            return phase
                        }
                        phase = FlightPhase.LANDED
                        candidateSinceMs = null
                        return phase
                    }
                }
            }
        }
        return null
    }

    private fun groundTravelBlocks(fix: Fix, agl: Double?): Boolean {
        if (!groundTravelMode) return false
        if (fix.groundSpeed < 1.0) {
            val s0 = stillSinceMs ?: fix.timeMs.also { stillSinceMs = it }
            if (fix.timeMs - s0 >= 120_000) groundTravelMode = false
        } else stillSinceMs = null
        if (agl != null && agl >= minFlightAgl * 2) groundTravelMode = false   // terrain model and GPS height can disagree by tens of metres
        if (groundTravelMode) window.clear()
        return groundTravelMode
    }

    private fun takeoffDetected(fix: Fix, vario: Double, altitude: Double, baro: Boolean, agl: Double? = null): Boolean {
        if (fix.accuracy > maxAccuracy) { window.clear(); return false }
        val last = window.lastOrNull()
        if (last != null) {
            val dt = fix.timeMs - last.t
            if (dt <= 0) return false                       // duplicate / out-of-order fix
            val jump = Geo.distance(last.lat, last.lon, fix.lat, fix.lon) / (dt / 1000.0)
            // Gap in the fixes, or a position jump no glider can do: start over from this fix
            if (dt > maxGapMs || jump > maxPlausibleSpeed || fix.groundSpeed > maxPlausibleSpeed) window.clear()
        }
        window.addLast(S(fix.timeMs, fix.lat, fix.lon, fix.groundSpeed, altitude, vario, agl))
        val spanMs = takeoffSeconds * 1000L
        while (window.size > 2 && fix.timeMs - window[1].t >= spanMs) window.removeFirst()

        val first = window.first()
        if (fix.timeMs - first.t < spanMs || window.size < takeoffSeconds / 2) return false

        // 1) Really moving: most fixes fast, and real distance covered (GPS jitter goes nowhere)
        val fast = window.count { it.speed > takeoffSpeed }
        val moved = Geo.distance(first.lat, first.lon, fix.lat, fix.lon)
        if (fast >= window.size * 0.8 && moved >= minDisplacement) return true

        // 2) Really climbing/sinking (barometer only): steady vertical speed and real height change
        if (baro) {
            val dAlt = altitude - first.alt
            val sameWay = window.count { if (dAlt > 0) it.vario > 0.5 else it.vario < -0.5 }
            if (abs(dAlt) >= minAltChange && sameWay >= window.size * 0.8) return true
        }
        return false
    }

    /**
     * Called every second from the phone clock: a flight with no GPS fix at all for [noFixLandingMs],
     * last seen slow, has ended (landed, phone put away indoors). Returns LANDED when that happens.
     */
    fun onClock(nowMs: Long): FlightPhase? {
        if (phase != FlightPhase.FLYING || lastFixMs == 0L) return null
        if (nowMs - lastFixMs > noFixLandingMs && lastSpeed < 3.0) {
            phase = FlightPhase.LANDED; land.clear(); return phase
        }
        return null
    }

    /** Manual override from the UI. */
    fun forceLanded() { phase = FlightPhase.LANDED; candidateSinceMs = null; window.clear(); land.clear() }
    /** Back to FLYING after a landing that wasn't one (pilot said "No"); keeps the takeoff time. */
    fun resumeFlying() { phase = FlightPhase.FLYING; candidateSinceMs = null; land.clear(); autoTakeoff = false; aglChecked = true }

    /** Moves the takeoff time by [deltaMs] (to put a manual takeoff made before the first fix on GPS time). */
    fun shiftTakeoff(deltaMs: Long) { takeoffTimeMs = takeoffTimeMs?.plus(deltaMs) }

    fun forceFlying(nowMs: Long) {
        phase = FlightPhase.FLYING; takeoffTimeMs = nowMs; candidateSinceMs = null; autoTakeoff = false; aglChecked = true; window.clear()
        groundTravelMode = false
    }
}
