package com.skynav.core

/**
 * Two-state (altitude, vertical speed) Kalman filter driven by barometric altitude samples.
 *
 * The process model assumes constant vertical speed disturbed by random vertical
 * acceleration with variance [accelVariance]. [measurementVariance] is the baro altitude noise.
 * A phone barometer sampled at ~25-50 Hz gives a responsive yet quiet vario with the defaults.
 * For GPS-only phones, use a larger measurement variance (e.g. 9.0) and expect ~2 s lag.
 */
class KalmanVario(
    var accelVariance: Double = 0.6,
    var measurementVariance: Double = 0.3,
) {
    var altitude = 0.0
        private set
    var verticalSpeed = 0.0
        private set

    private var p00 = 100.0
    private var p01 = 0.0
    private var p10 = 0.0
    private var p11 = 100.0
    private var lastTimeMs = -1L

    fun reset(alt: Double, timeMs: Long) {
        altitude = alt
        verticalSpeed = 0.0
        p00 = 1.0; p01 = 0.0; p10 = 0.0; p11 = 1.0
        lastTimeMs = timeMs
    }

    /** Start again from the next measurement (the height jumped: the simulator started or stopped). */
    fun restart() { lastTimeMs = -1L }

    /** Feed one altitude measurement; returns filtered vertical speed in m/s. */
    fun update(measuredAlt: Double, timeMs: Long): Double {
        if (lastTimeMs < 0) {
            reset(measuredAlt, timeMs)
            return 0.0
        }
        val dt = ((timeMs - lastTimeMs) / 1000.0).coerceIn(0.001, 2.0)
        lastTimeMs = timeMs

        // Predict
        altitude += verticalSpeed * dt
        val dt2 = dt * dt
        val dt3 = dt2 * dt
        val dt4 = dt3 * dt
        val q = accelVariance
        val np00 = p00 + dt * (p10 + p01) + dt2 * p11 + q * dt4 / 4
        val np01 = p01 + dt * p11 + q * dt3 / 2
        val np10 = p10 + dt * p11 + q * dt3 / 2
        val np11 = p11 + q * dt2
        p00 = np00; p01 = np01; p10 = np10; p11 = np11

        // Update
        val y = measuredAlt - altitude
        val s = p00 + measurementVariance
        val k0 = p00 / s
        val k1 = p10 / s
        altitude += k0 * y
        verticalSpeed += k1 * y
        val a00 = p00; val a01 = p01
        p00 -= k0 * a00
        p01 -= k0 * a01
        p10 -= k1 * a00
        p11 -= k1 * a01
        return verticalSpeed
    }
}

/** Time-windowed average of a value (e.g. 30 s average climb, netto, glide ratio inputs). */
class RollingAverage(windowMs: Long) {
    /** Can be changed at any time (a setting): older values drop out at the next [add]. */
    var windowMs: Long = windowMs
    private val times = ArrayDeque<Long>()
    private val values = ArrayDeque<Double>()
    private var sum = 0.0

    fun add(timeMs: Long, value: Double) {
        times.addLast(timeMs); values.addLast(value); sum += value
        while (times.isNotEmpty() && timeMs - times.first() > windowMs) {
            times.removeFirst(); sum -= values.removeFirst()
        }
    }

    val average: Double get() = if (values.isEmpty()) 0.0 else sum / values.size
    val size: Int get() = values.size
    fun clear() { times.clear(); values.clear(); sum = 0.0 }
}
