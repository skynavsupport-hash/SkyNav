package com.skynav.data

import android.content.Context
import java.io.File

/**
 * When SkyNav crashes, the error is written to a file on the phone; the next start shows it once (with Copy and
 * Share), so it can be sent to the developer. Nothing is sent by itself.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val v = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() ?: "?"
                val text = "SkyNav $v · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n" +
                    "${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())} · thread ${t.name}\n\n" +
                    android.util.Log.getStackTraceString(e)
                File(app.filesDir, FILE).writeText(text.take(60_000))
            }
            old?.uncaughtException(t, e)
        }
    }

    /** The last crash report, once (the file is removed), or null. */
    fun take(ctx: Context): String? = runCatching {
        val f = File(ctx.filesDir, FILE)
        if (!f.exists()) null else f.readText().also { f.delete() }
    }.getOrNull()
}
