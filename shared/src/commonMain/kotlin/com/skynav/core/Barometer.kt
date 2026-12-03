package com.skynav.core

import kotlin.math.pow

/** Converts pressure to altitude and calibrates a QNH offset against GPS. */
object Barometer {
    const val ISA_HPA = 1013.25

    /** Altitude in metres for pressure [hPa] relative to reference pressure [refHpa]. */
    fun altitude(pressureHpa: Double, refHpa: Double = ISA_HPA): Double =
        44330.0 * (1.0 - (pressureHpa / refHpa).pow(1.0 / 5.255))

    /** Sea-level reference pressure that makes [pressureHpa] read [altitudeM]. */
    fun qnhFor(pressureHpa: Double, altitudeM: Double): Double =
        pressureHpa / (1.0 - altitudeM / 44330.0).pow(5.255)
}

/**
 * Auto-QNH: averages (gpsMsl - pressureAlt) over good fixes before takeoff so the displayed
 * altitude is MSL without the pilot having to enter QNH. Frozen once flying, because GPS
 * altitude is noisy and the offset must not drift in the air.
 */
class AltitudeCalibrator(private val samplesNeeded: Int = 20) {
    private var sum = 0.0
    private var count = 0
    var frozen = false
        private set

    val offset: Double?
        get() = if (count >= samplesNeeded) sum / count else null

    fun addSample(mslGps: Double, pressureAlt: Double, verticalAccuracy: Float?) {
        if (frozen) return
        if (verticalAccuracy != null && verticalAccuracy > 15f) return
        sum += mslGps - pressureAlt
        count++
    }

    /** Pilot-entered altitude (e.g. known launch elevation) overrides everything. */
    fun setManual(knownAltitude: Double, pressureAlt: Double) {
        sum = (knownAltitude - pressureAlt) * samplesNeeded
        count = samplesNeeded
    }

    fun freeze() { frozen = true }
    fun reset() { sum = 0.0; count = 0; frozen = false }
}
