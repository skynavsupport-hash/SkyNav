package com.skynav.core

/**
 * "Instant" vario: fuses vertical acceleration (fast, but drifts) with barometric altitude
 * (slow and noisy, but no drift) in a 3-state Kalman filter: altitude, vertical speed and
 * accelerometer bias. The accelerometer drives the prediction at ~100 Hz, so a change in lift
 * is heard within ~0.1 s; each barometer sample corrects altitude, speed and bias.
 *
 * @param accelNoise   variance of the vertical acceleration measurement ((m/s²)²)
 * @param baroNoise    variance of the barometric altitude (m²); larger = trust baro less = smoother
 * @param biasDrift    how fast the accelerometer bias may wander ((m/s²)² per second)
 */
class FusionVario(
    var accelNoise: Double = 0.35,
    var baroNoise: Double = 0.6,
    var biasDrift: Double = 0.002,
) {
    var altitude = 0.0; private set
    var verticalSpeed = 0.0; private set
    var bias = 0.0; private set

    // covariance P (symmetric 3×3)
    private val p = Array(3) { DoubleArray(3) }
    private var lastAccelMs = -1L
    private var initialised = false

    fun reset(alt: Double) {
        altitude = alt; verticalSpeed = 0.0; bias = 0.0
        for (i in 0..2) for (j in 0..2) p[i][j] = 0.0
        p[0][0] = 1.0; p[1][1] = 1.0; p[2][2] = 0.1
        initialised = true
    }

    /** Vertical (earth-frame, up positive) acceleration without gravity, m/s². */
    fun onAccel(a: Double, timeMs: Long) {
        if (!initialised) { lastAccelMs = timeMs; return }
        if (lastAccelMs < 0) { lastAccelMs = timeMs; return }
        val dt = ((timeMs - lastAccelMs) / 1000.0).coerceIn(0.0, 0.2)
        lastAccelMs = timeMs
        if (dt <= 0) return
        val acc = a - bias
        altitude += verticalSpeed * dt + 0.5 * acc * dt * dt
        verticalSpeed += acc * dt

        // F = [[1, dt, -dt²/2], [0, 1, -dt], [0, 0, 1]];  P = F P Fᵀ + Q
        val f = arrayOf(doubleArrayOf(1.0, dt, -0.5 * dt * dt), doubleArrayOf(0.0, 1.0, -dt), doubleArrayOf(0.0, 0.0, 1.0))
        val fp = Array(3) { i -> DoubleArray(3) { j -> (0..2).sumOf { k -> f[i][k] * p[k][j] } } }
        for (i in 0..2) for (j in 0..2) p[i][j] = (0..2).sumOf { k -> fp[i][k] * f[j][k] }
        val dt2 = dt * dt
        p[0][0] += accelNoise * dt2 * dt2 / 4; p[0][1] += accelNoise * dt2 * dt / 2; p[1][0] += accelNoise * dt2 * dt / 2
        p[1][1] += accelNoise * dt2; p[2][2] += biasDrift * dt
    }

    /** Barometric altitude sample (m). */
    fun onBaro(alt: Double) = onAltitude(alt, baroNoise)

    /** Any altitude measurement with its own noise variance (GPS altitude ≈ 10–25 m²). */
    fun onAltitude(alt: Double, noise: Double) {
        if (!initialised) { reset(alt); return }
        val s = p[0][0] + noise
        val k = DoubleArray(3) { p[it][0] / s }
        val y = alt - altitude
        altitude += k[0] * y; verticalSpeed += k[1] * y; bias += k[2] * y
        val row0 = DoubleArray(3) { p[0][it] }
        for (i in 0..2) for (j in 0..2) p[i][j] -= k[i] * row0[j]
    }

    val isInitialised: Boolean get() = initialised
    /** Start again from the next altitude (the height jumped: the simulator started or stopped). */
    fun restart() { initialised = false; lastAccelMs = -1L }
}

/**
 * Vario for phones WITHOUT a barometer: a complementary filter.
 *  - slow part: vertical speed from GPS altitude (smooth, but seconds late);
 *  - fast part: phone acceleration integrated with a leak (time constant [tau]), so it reacts
 *    instantly to a change and then hands over to the GPS part; the leak and a running bias
 *    estimate stop it drifting.
 * Much less precise than a barometer, but lifting/lowering the phone or a sharp thermal entry is heard.
 */
class AccelGpsVario(private val tau: Double = 1.2) {
    private val slow = KalmanVario(accelVariance = 0.3, measurementVariance = 16.0)
    private var fast = 0.0
    private var bias = 0.0
    private var lastAccelMs = -1L
    var verticalSpeed = 0.0; private set

    fun onAccel(a: Double, timeMs: Long) {
        if (lastAccelMs < 0) { lastAccelMs = timeMs; bias = a; return }
        val dt = ((timeMs - lastAccelMs) / 1000.0).coerceIn(0.0, 0.2)
        lastAccelMs = timeMs
        bias += (a - bias) * (dt / 20.0)          // ~20 s average = sensor bias
        fast += (a - bias) * dt
        fast -= fast * (dt / tau)                  // leak back to zero
        verticalSpeed = slow.verticalSpeed + fast
    }

    fun onGpsAltitude(alt: Double, timeMs: Long) {
        slow.update(alt, timeMs)
        verticalSpeed = slow.verticalSpeed + fast
    }
}
