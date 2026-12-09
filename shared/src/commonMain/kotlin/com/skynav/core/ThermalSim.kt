package com.skynav.core

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Demo flight for trying the thermal screen on the ground: glides to a thermal, circles in it
 * (starting off-centre and slowly centring, like a real pilot), climbs, then glides on to the next.
 *
 * Works in the air-mass frame: thermals stay put there while the whole air mass drifts with the
 * wind, so the ground track shows the realistic drifting circles that the wind estimator and the
 * thermal assistant need.
 *
 * With [tour] (the pilot's own demo): it flies a small FAI triangle, 2.5 km a side, from where it starts — or, with
 * [route], through those points (a task: lat, lon and how close to get) — thermal by thermal (3–5 turns in each),
 * then lands: spirals down to 250 m above the ground, a straight glide below that (the landing zone shows from
 * 100 m), the last part into wind, and stops on the ground. [groundAt] gives the ground height; without it, [ground0].
 */
class ThermalSim(
    private val lat0: Double,
    private val lon0: Double,
    startAlt: Double,
    seed: Long = 7,
    /** Wind the air mass moves with, m/s towards east / north (default: 3 m/s from WSW). */
    private val windEast: Double = 2.8,
    private val windNorth: Double = 1.0,
    private val tour: Boolean = false,
    private val ground0: Double = startAlt - 600.0,
    private val groundAt: ((Double, Double) -> Double?)? = null,
    private val route: List<Triple<Double, Double, Double>>? = null,
) {
    /** The tour's corners (ground metres east/north of the start, and how close counts as there), and the one being
     *  flown to. */
    private val corners: List<Triple<Double, Double, Double>> = route?.map { (la, lo, r) ->
        Triple((lo - lon0) * 111_320.0 * cos(KMath.toRadians(lat0)), (la - lat0) * 111_320.0, r)
    } ?: listOf(Triple(2500 * sin(KMath.toRadians(40.0)), 2500 * cos(KMath.toRadians(40.0)), 500.0),
        Triple(2500 * sin(KMath.toRadians(100.0)), 2500 * cos(KMath.toRadians(100.0)), 500.0), Triple(0.0, 0.0, 500.0))
    /** Turns to make in this thermal (tour: 3–5, else until 450 m gained). */
    private var turnsHere = 99.0
    private var corner = 0
    /** On the last leg with height enough to glide in: no more thermals, straight to the goal (as a pilot would). */
    var finalGlide = false; private set
    /** Gliding down to land (the tour flown, or after 25 minutes). */
    var landing = false; private set
    /** Circling in a thermal now (the demo's fast forward drops back to real time for these). */
    val isCircling: Boolean get() = circling
    /** On the ground. */
    var landed = false; private set
    private var lastLat = lat0; private var lastLon = lon0
    data class State(
        val lat: Double, val lon: Double, val altitude: Double,
        val vario: Double, val groundSpeed: Double, val track: Double, val circling: Boolean,
    )

    private class Thermal(val x: Double, val y: Double, val strength: Double, val radius: Double)

    private val rnd = JRandom(seed)
    private val airspeed = 10.0
    private val turnRate = KMath.toRadians(18.0) // one circle in 20 s, radius ≈ 32 m
    private var t = 0.0
    private var x = 0.0; private var y = 0.0      // air-mass position, metres
    private var heading = KMath.toRadians(40.0)
    private var alt = startAlt
    private var vario = 0.0
    private var circling = false
    private var turnDir = 1.0
    private var circleStartAlt = 0.0
    private var circleTime = 0.0
    private var thermal = Thermal(400.0, 450.0, 3.2, 75.0)
    private val thermals = mutableListOf(thermal)

    private fun lift(px: Double, py: Double): Double =
        thermals.sumOf { th ->
            val d = hypot(px - th.x, py - th.y)
            th.strength * exp(-(d / th.radius) * (d / th.radius))
        }

    fun step(dt: Double): State {
        if (landed) return State(lastLat, lastLon, alt, 0.0, 0.0, KMath.toDegrees(heading), false)
        t += dt
        if (tour && !landing) {
            // round the triangle: next corner once within 800 m of this one; land once back at the start
            val ge = x + windEast * t; val gn = y + windNorth * t
            val (cx, cy, r) = corners[corner]
            if (hypot(cx - ge, cy - gn) < r && !circling) { if (++corner >= corners.size) landing = true else nextThermal() }
            if (route == null && t > 25 * 60 && !circling) landing = true
        }
        if (landing) return land(dt)
        // the last leg: as soon as the height is enough to glide to the goal (over the ground on the way), leave the
        // thermal and go — a pilot doesn't climb more than he needs (Dec 2026: it climbed on and landed short)
        if (tour && !finalGlide && canGlideHome()) { finalGlide = true; circling = false }
        val dx = thermal.x - x; val dy = thermal.y - y
        val dist = hypot(dx, dy)
        if (finalGlide) heading = headingToGoal()
        else if (!circling) {
            // fly straight at the thermal, then roll in just before reaching it (a little off-centre)
            heading = atan2(dx, dy)
            if (dist < 45) {
                circling = true
                // the tour: 3–5 turns, unless it's getting low (then up a good 450 m first)
                turnsHere = if (tour && aglHere() > 500) 3.0 + rnd.nextInt(3) else 99.0
                turnDir = if (rnd.nextBoolean()) 1.0 else -1.0
                circleStartAlt = alt; circleTime = 0.0
            }
        } else {
            circleTime += dt
            heading += turnDir * turnRate * dt
            // centring: shift the circle slowly towards the core (what the pilot does each turn)
            if (dist > 12) { x += dx / dist * 0.6 * dt; y += dy / dist * 0.6 * dt }
            val gained = alt - circleStartAlt
            if (gained > 450 || circleTime > 240 || circleTime > turnsHere * 20) { circling = false; nextThermal() }
        }
        x += airspeed * sin(heading) * dt
        y += airspeed * cos(heading) * dt
        val sink = if (circling) 1.3 else 1.1
        // a little turbulence so it sounds and looks real
        val gust = 0.35 * sin(t * 1.3) + 0.25 * sin(t * 0.47 + 1.0) + rnd.nextGaussian() * 0.12
        vario = lift(x, y) - sink + gust
        alt += vario * dt

        val ge = x + windEast * t; val gn = y + windNorth * t
        val ve = airspeed * sin(heading) + windEast; val vn = airspeed * cos(heading) + windNorth
        val lat = lat0 + gn / 111_320.0
        val lon = lon0 + ge / (111_320.0 * cos(KMath.toRadians(lat0)))
        val track = (KMath.toDegrees(atan2(ve, vn)) + 360) % 360
        return State(lat, lon, alt, vario, sqrt(ve * ve + vn * vn), track, circling)
    }

    /**
     * Task demo: on a glide still more than 700 m from the next thermal, move on another [dt] seconds' worth of
     * gliding with no height lost — the long glides go by 4× faster while climbs, turnpoints and the landing stay
     * in real time (so the thermal assistant and the map stay in step). Nothing on the triangle demo.
     */
    fun glideAhead(dt: Double) {
        if (!tour || route == null || circling || landing || landed) return
        if (finalGlide) { val (ge, gn) = groundPos(); val (cx, cy, r) = corners.last(); if (hypot(cx - ge, cy - gn) - r < 700) return }
        else if (hypot(thermal.x - x, thermal.y - y) < 700) return
        x += airspeed * sin(heading) * dt
        y += airspeed * cos(heading) * dt
    }

    private fun groundPos(): Pair<Double, Double> = (x + windEast * t) to (y + windNorth * t)
    private fun groundAtXY(e: Double, n: Double): Double {
        val lat = lat0 + n / 111_320.0; val lon = lon0 + e / (111_320.0 * cos(KMath.toRadians(lat0)))
        return runCatching { groundAt?.invoke(lat, lon) }.getOrNull() ?: ground0
    }

    /** Ground speed towards the goal, and the air heading that keeps the track on it (wind allowed for). */
    private fun goalVector(): Triple<Double, Double, Double> {
        val (ge, gn) = groundPos(); val (cx, cy, _) = corners.last()
        val d = hypot(cx - ge, cy - gn).coerceAtLeast(1.0)
        val ue = (cx - ge) / d; val un = (cy - gn) / d
        val along = windEast * ue + windNorth * un
        val pe = windEast - along * ue; val pn = windNorth - along * un      // crosswind
        val fwd = sqrt((airspeed * airspeed - pe * pe - pn * pn).coerceAtLeast(1.0))
        return Triple(fwd + along, -pe + fwd * ue, -pn + fwd * un)          // ground speed, air vector east/north
    }
    private fun headingToGoal(): Double { val (_, ae, an) = goalVector(); return atan2(ae, an) }

    /** On the last leg, high enough to reach the goal's cylinder with 150 m to spare over it and 100 m over the ground
     *  on the way (checked at 4 points along the line)? */
    private fun canGlideHome(): Boolean {
        if (corner != corners.size - 1) return false
        val (ge, gn) = groundPos(); val (cx, cy, r) = corners.last()
        val d = (hypot(cx - ge, cy - gn) - r * 0.8).coerceAtLeast(0.0)
        val gs = goalVector().first
        if (gs < 3.0) return false
        val sinkPerM = 1.1 / gs
        if (alt - d * sinkPerM < groundAtXY(cx, cy) + 150) return false
        for (k in 1..4) {
            val f = k / 5.0
            if (alt - d * f * sinkPerM < groundAtXY(ge + (cx - ge) * f, gn + (cy - gn) * f) + 100) return false
        }
        return true
    }

    private fun aglHere(): Double {
        val ge = x + windEast * t; val gn = y + windNorth * t
        val lat = lat0 + gn / 111_320.0; val lon = lon0 + ge / (111_320.0 * cos(KMath.toRadians(lat0)))
        return alt - (runCatching { groundAt?.invoke(lat, lon) }.getOrNull() ?: ground0)
    }

    /** The landing, at the goal (or where the tour ended): a spiral at 4 m/s to 250 m above the ground, then slow
     *  circles down to 60 m, all over the same spot (drifting with the wind), then a short final into wind. */
    private fun land(dt: Double): State {
        val ge = x + windEast * t; val gn = y + windNorth * t
        val lat = lat0 + gn / 111_320.0
        val lon = lon0 + ge / (111_320.0 * cos(KMath.toRadians(lat0)))
        val ground = runCatching { groundAt?.invoke(lat, lon) }.getOrNull() ?: ground0
        val agl = alt - ground
        if (agl <= 0.5) { alt = ground; landed = true; lastLat = lat; lastLon = lon; vario = 0.0
            return State(lat, lon, alt, 0.0, 0.0, KMath.toDegrees(heading), false) }
        // circles over the landing spot, then into wind for the last 60 m (it used to glide on for kilometres and
        // came down on a hillside far from the goal)
        if (agl < 60) heading = atan2(-windEast, -windNorth) else heading += turnDir * turnRate * dt
        val sink = when { agl > 250 -> 4.0; agl >= 60 -> 1.4; else -> 1.1 }
        vario = -sink + 0.15 * sin(t * 1.3)
        alt += vario * dt
        x += airspeed * sin(heading) * dt
        y += airspeed * cos(heading) * dt
        circling = false
        val ve = airspeed * sin(heading) + windEast; val vn = airspeed * cos(heading) + windNorth
        val track = (KMath.toDegrees(atan2(ve, vn)) + 360) % 360
        lastLat = lat; lastLon = lon
        return State(lat, lon, alt, vario, sqrt(ve * ve + vn * vn), track, false)
    }

    /** Next thermal 1.2–2.2 km on, roughly in the same direction (a little downwind); on the tour, towards the
     *  next corner (placed so that the wind's drift brings it there). */
    private fun nextThermal() {
        // the task demo: thermals 2.5–4 km apart (most of the glide goes by fast), else 1.2–2.2 km
        val d = if (route != null) 2500 + rnd.nextDouble() * 1500 else 1200 + rnd.nextDouble() * 1000
        val base = if (tour) {
            val ge = x + windEast * t; val gn = y + windNorth * t
            val (cx, cy) = corners[corner.coerceAtMost(corners.size - 1)]
            atan2(cx - ge, cy - gn) + (rnd.nextDouble() - 0.5) * 0.3
        } else heading + (rnd.nextDouble() - 0.5) * 1.2
        val dd = if (tour) {
            val ge = x + windEast * t; val gn = y + windNorth * t
            val (cx, cy) = corners[corner.coerceAtMost(corners.size - 1)]
            minOf(d, hypot(cx - ge, cy - gn).coerceAtLeast(300.0))
        } else d
        // air-mass position that the drift brings to that ground point by the time the pilot gets there
        val tx = x + dd * sin(base) - (if (tour) windEast * dd / airspeed else 0.0)
        val ty = y + dd * cos(base) - (if (tour) windNorth * dd / airspeed else 0.0)
        thermal = Thermal(tx, ty, (if (tour) 3.4 else 2.4) + rnd.nextDouble() * 2.2, 60 + rnd.nextDouble() * 35)
        thermals += thermal
        if (thermals.size > 4) thermals.removeAt(0)
    }
}
