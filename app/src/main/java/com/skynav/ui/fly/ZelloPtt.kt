package com.skynav.ui.fly

import android.content.Context
import android.content.Intent

/**
 * Talk on Zello from SkyNav: hold the mic button on the flying screen. Uses the broadcasts Zello documents for
 * push-to-talk buttons ("com.zello.ptt.down" on press, "com.zello.ptt.up" on release), sent straight to the installed
 * Zello app (the free one, or Zello Work). No SDK, account or fee; Zello does the talking, on its current channel.
 */
object ZelloPtt {
    /** The free Zello app, then Zello Work. */
    private val PACKAGES = listOf("com.loudtalks", "net.loudtalks")

    /** The installed Zello's package, or null. */
    fun installed(ctx: Context): String? =
        PACKAGES.firstOrNull { runCatching { ctx.packageManager.getLaunchIntentForPackage(it) != null }.getOrDefault(false) }

    private fun send(ctx: Context, action: String): Boolean {
        val pkg = installed(ctx) ?: return false
        return runCatching {
            ctx.sendBroadcast(Intent(action).setPackage(pkg)
                .putExtra("com.zello.stayHidden", true))   // keep SkyNav on screen while talking
            true
        }.getOrDefault(false)
    }

    /** Start talking (the talk button pressed). False when Zello isn't installed. */
    fun down(ctx: Context) = send(ctx, "com.zello.ptt.down")

    /** Stop talking (the talk button released). */
    fun up(ctx: Context) = send(ctx, "com.zello.ptt.up")
}
