package com.skynav.sensors

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.altitude.AltitudeConverter
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import com.skynav.core.Fix
import com.skynav.core.Geo

/**
 * Raw GPS straight from LocationManager (no Google Play Services: smaller, works on de-Googled
 * phones, and gives us the true 1 Hz GNSS stream rather than a fused/smoothed one).
 */
class GpsSource(private val ctx: Context, private val handler: Handler, private val onFix: (Fix) -> Unit) {
    private val lm = ctx.getSystemService(LocationManager::class.java)
    private var prev: Location? = null
    private val altConverter by lazy { if (Build.VERSION.SDK_INT >= 34) AltitudeConverter() else null }

    // A full LocationListener, not the one-line lambda: on Android 8–10 the other three methods have no default body,
    // so the first GPS status change crashed SkyNav there (AbstractMethodError, Huawei MediaPad on Android 8.0).
    private val listener = object : LocationListener {
        override fun onLocationChanged(loc: android.location.Location) = handle(loc)
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    @SuppressLint("MissingPermission")
    fun start() {
        lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, handler.looper)
    }

    fun stop() = lm.removeUpdates(listener)

    private fun handle(loc: Location) {
        // the same fix delivered again (some phones repeat it): once is enough
        prev?.let { if (it.time == loc.time && it.latitude == loc.latitude && it.longitude == loc.longitude) return }
        // MSL altitude (geoid-corrected). Matters a lot in e.g. India where the geoid is ~-90 m.
        var msl: Double? = null
        if (Build.VERSION.SDK_INT >= 34 && loc.hasAltitude()) {
            try {
                altConverter?.addMslAltitudeToLocation(ctx, loc) // blocking: we are on the flight thread
                if (loc.hasMslAltitude()) msl = loc.mslAltitudeMeters
            } catch (_: Exception) { }
        }
        val p = prev
        val track = when {
            loc.hasBearing() -> loc.bearing.toDouble()
            p != null -> Geo.bearing(p.latitude, p.longitude, loc.latitude, loc.longitude)
            else -> 0.0
        }
        val speed = if (loc.hasSpeed()) loc.speed.toDouble()
            else if (p != null) loc.distanceTo(p) / ((loc.time - p.time).coerceAtLeast(1) / 1000.0) else 0.0
        prev = loc
        onFix(
            Fix(
                timeMs = loc.time,
                lat = loc.latitude, lon = loc.longitude,
                gpsAltitude = loc.altitude,
                mslAltitude = msl,
                pressureAlt = null,
                groundSpeed = speed,
                track = track,
                accuracy = if (loc.hasAccuracy()) loc.accuracy else 99f,
            )
        )
    }
}

/** Phone barometer at ~50 Hz. Most mid/high-end Android phones have one; cheap ones often don't. */
class BaroSource(ctx: Context, private val handler: Handler, private val onPressure: (Double, Long) -> Unit) :
    SensorEventListener {
    private val sm = ctx.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_PRESSURE)
    val available: Boolean get() = sensor != null

    fun start() {
        sensor?.let { sm.registerListener(this, it, 20_000 /* µs = 50 Hz */, handler) }
    }

    fun stop() = sm.unregisterListener(this)

    override fun onSensorChanged(e: SensorEvent) {
        // Convert sensor timestamp (ns since boot) to wall-clock ms
        val wall = System.currentTimeMillis() - (SystemClock.elapsedRealtimeNanos() - e.timestamp) / 1_000_000
        onPressure(e.values[0].toDouble(), wall)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}

/**
 * Vertical acceleration for the "instant" vario: linear acceleration (gravity removed) projected
 * onto the gravity direction, at ~100 Hz. Works in any phone orientation.
 */
class AccelSource(ctx: Context, private val handler: Handler, private val onVertical: (Double, Long) -> Unit) :
    SensorEventListener {
    private val sm = ctx.getSystemService(SensorManager::class.java)
    private val linear: Sensor? = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val gravitySensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val g = FloatArray(3)
    private var haveGravity = false
    val available: Boolean get() = linear != null && gravitySensor != null

    fun start() {
        if (!available) return
        sm.registerListener(this, gravitySensor, 20_000, handler)
        sm.registerListener(this, linear, 10_000, handler)
    }

    fun stop() = sm.unregisterListener(this)

    override fun onSensorChanged(e: SensorEvent) {
        if (e.sensor.type == Sensor.TYPE_GRAVITY) {
            g[0] = e.values[0]; g[1] = e.values[1]; g[2] = e.values[2]; haveGravity = true
            return
        }
        if (!haveGravity) return
        val norm = kotlin.math.sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2])
        if (norm < 1f) return
        // gravity sensor points "up" in device coordinates, so the dot product is the upward acceleration
        val up = (e.values[0] * g[0] + e.values[1] * g[1] + e.values[2] * g[2]) / norm
        val wall = System.currentTimeMillis() - (SystemClock.elapsedRealtimeNanos() - e.timestamp) / 1_000_000
        onVertical(up.toDouble(), wall)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
