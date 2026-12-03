package com.skynav.ui.fly

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs

/** Compass trust: OK, NEEDS_CAL (the sensor says it's off; shown as a hint), NONE (no magnetometer). */
enum class CompassState { OK, NEEDS_CAL, NONE }
object CompassStatus { val state = androidx.compose.runtime.mutableStateOf(CompassState.OK) }

/**
 * Phone compass heading (true north, degrees), updated ~20×/s, or null if the phone has no
 * compass. Uses the rotation-vector sensor (gyro + magnetometer fusion) so it's steady and
 * reacts instantly when you turn the phone; corrects for the screen orientation and for
 * magnetic declination at your position.
 */
@Composable
fun rememberDeviceHeading(lat: Double, lon: Double, alt: Double, enabled: Boolean = true): State<Float?> {
    val ctx = LocalContext.current
    val state = remember { mutableStateOf<Float?>(null) }
    val decl = remember((lat * 10).toInt(), (lon * 10).toInt()) {
        if (lat == 0.0 && lon == 0.0) 0f
        else GeomagneticField(lat.toFloat(), lon.toFloat(), alt.toFloat(), System.currentTimeMillis()).declination
    }
    DisposableEffect(decl, enabled) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        // No magnetometer (many tablets): the rotation vector then has no idea where north is.
        val hasMag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null
        val sensor = if (!enabled || !hasMag) null else sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sm.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
        val magSensor = if (sensor != null) sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) else null
        state.value = null
        CompassStatus.state.value = if (enabled && !hasMag) CompassState.NONE else CompassState.OK
        // Trust: the magnetometer's calibration status and the rotation vector's own heading-error estimate
        var magAcc = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM
        var errDeg = 0f; var badSince = 0L; var goodSince = 0L; var trusted = true
        val magListener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { magAcc = e.accuracy }
            override fun onAccuracyChanged(s: Sensor?, a: Int) { magAcc = a }
        }
        val rot = FloatArray(9); val remapped = FloatArray(9)
        var smooth: Float? = null
        var lastEmit = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                // values[4]: estimated heading accuracy in radians (-1 when unknown)
                errDeg = if (e.values.size > 4 && e.values[4] > 0f) Math.toDegrees(e.values[4].toDouble()).toFloat() else 0f
                val now0 = System.currentTimeMillis()
                val bad = magAcc <= SensorManager.SENSOR_STATUS_ACCURACY_LOW || errDeg > 35f
                if (bad) { goodSince = 0L; if (badSince == 0L) badSince = now0 } else { badSince = 0L; if (goodSince == 0L) goodSince = now0 }
                // drop it after 1 s of doubt, take it back after 2 s of good readings (no flapping)
                if (trusted && bad && now0 - badSince > 1000) { trusted = false; state.value = null; smooth = null
                    CompassStatus.state.value = CompassState.NEEDS_CAL }
                if (!trusted && !bad && now0 - goodSince > 2000) { trusted = true; CompassStatus.state.value = CompassState.OK }
                if (!trusted) return
                SensorManager.getRotationMatrixFromVector(rot, e.values)
                // Account for the screen being rotated (landscape use on a cockpit mount)
                @Suppress("DEPRECATION")
                val rotation = (ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
                val (ax, ay) = when (rotation) {
                    Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                    Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                    Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                    else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
                }
                SensorManager.remapCoordinateSystem(rot, ax, ay, remapped)
                // Where the pilot looks, whatever the tilt: flat → the top edge of the screen (Y),
                // upright on a mount → out of the back of the device (−Z). Y − Z covers both and every tilt
                // in between. (The old azimuth used Y alone: on an upright tablet it points at the sky and
                // the heading came out 90° or more off.) Matrix rows are east, north, up.
                val fe = remapped[1] - remapped[2]
                val fn = remapped[4] - remapped[5]
                if (fe * fe + fn * fn < 0.04f) return          // face down / lying on its back flipped: keep the last
                val az = Math.toDegrees(kotlin.math.atan2(fe.toDouble(), fn.toDouble())).toFloat()
                val raw = ((az + decl) + 720f) % 360f
                // Low-pass filter that handles the 359°→0° wrap
                val prev = smooth
                smooth = if (prev == null) raw else {
                    var d = raw - prev
                    if (d > 180) d -= 360; if (d < -180) d += 360
                    (prev + d * 0.25f + 360f) % 360f
                }
                val now = System.currentTimeMillis()
                val out = smooth!!
                val cur = state.value
                if (now - lastEmit >= 50 && (cur == null || angleDiff(out, cur) > 0.7f)) {
                    lastEmit = now
                    state.value = out
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        if (magSensor != null) sm.registerListener(magListener, magSensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(listener); sm.unregisterListener(magListener); state.value = null }
    }
    return state
}

private fun angleDiff(a: Float, b: Float): Float {
    var d = abs(a - b) % 360f
    if (d > 180f) d = 360f - d
    return d
}

/** 16-point compass name for a heading. */
fun compassPoint(deg: Double): String {
    val n = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
    return n[(((deg % 360 + 360) % 360 + 11.25) / 22.5).toInt() % 16]
}
