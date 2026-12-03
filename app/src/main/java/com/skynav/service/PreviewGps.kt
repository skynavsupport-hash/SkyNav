package com.skynav.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.HandlerThread
import androidx.core.content.ContextCompat
import com.skynav.core.Airspace
import com.skynav.core.FlightComputer
import com.skynav.core.Task
import com.skynav.core.TaskNavigator
import com.skynav.sensors.GpsSource

/**
 * GPS while the flying screen is open but you haven't pressed Fly yet (planning on launch,
 * driving to the start): shows your position, the compass ring, Re-center, and the purple leg
 * to the next cylinder. Nothing is recorded and there's no vario. Stops as soon as the real
 * flight service starts, which then takes over publishing.
 */
object PreviewGps {
    private var thread: HandlerThread? = null
    private var gps: GpsSource? = null
    private val computer = FlightComputer()
    private var task: Task? = null

    val active: Boolean get() = gps != null

    fun start(ctx: Context) {
        if (gps != null || FlightRepository.running.value) return
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val t = HandlerThread("preview-gps").also { it.start() }
        thread = t
        val h = Handler(t.looper)
        gps = GpsSource(ctx.applicationContext, h) { fix ->
            if (FlightRepository.running.value) return@GpsSource
            computer.onFix(fix)
            FlightRepository.publish(computer.data)
        }.also { runCatching { it.start() } }
    }

    fun stop() {
        gps?.let { runCatching { it.stop() } }
        gps = null
        thread?.quitSafely()
        thread = null
    }

    /** Keep the preview's task/airspace in sync with what's loaded. */
    fun setNav(task: Task?, airspace: List<Airspace>) {
        val h = thread?.let { Handler(it.looper) }
        val apply = {
            if (this.task != task) { this.task = task; computer.taskNavigator = task?.let(::TaskNavigator) }
            computer.airspace = airspace
        }
        if (h != null) h.post(apply) else apply()
    }
}
