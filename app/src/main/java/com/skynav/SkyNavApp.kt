package com.skynav

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.skynav.data.AppDatabase
import com.skynav.data.NavData
import com.skynav.data.TerrainService
import com.skynav.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre

class SkyNavApp : Application() {
    val db by lazy { AppDatabase.create(this) }
    val settings by lazy { Settings(this) }
    val nav by lazy { NavData(this) }
    val terrain by lazy { TerrainService(this) }
    /** Background scope for work that must outlive a screen or the service (DB writes). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        com.skynav.data.CrashLog.install(this)   // first: a crash during start is caught too
        instance = this
        MapLibre.getInstance(this)
        // map downloads: gentle on MapTiler (no "429 Too Many Requests" errors from bursts of satellite images)
        com.skynav.data.GentleHttp.install()
        appScope.launch { nav.load() }
        // Flight archive: flights of the last week that didn't reach the server at landing (no signal)
        appScope.launch { kotlinx.coroutines.delay(20_000); runCatching { com.skynav.data.ArchiveClient.sendPending(this@SkyNavApp) } }
        appScope.launch { com.skynav.data.PackStore.loadInstalled(this@SkyNavApp) }
        settings.applyUnits()
        settings.applyFlyingDefaultsOnce()   // the 0.9.50 Flying Assistance defaults, once
        com.skynav.ui.Sky.sun = settings.sunTheme
        com.skynav.ui.Sky.labelScale = com.skynav.ui.textScale(settings.textSize)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_FLIGHT, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW)
        )
    }

    companion object {
        const val CHANNEL_FLIGHT = "flight"
        lateinit var instance: SkyNavApp
            private set
    }
}
