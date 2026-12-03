package com.skynav.ui.fly

import android.content.Context
import com.skynav.core.SkyNavMapStyle
import java.io.File

/**
 * SkyNav's own map style on Android: the style itself is built by the shared [SkyNavMapStyle] (the iPhone app
 * uses the same one); this writes it to a file MapLibre and the offline downloader can read.
 */
object SkyNavStyle {
    /** Style for display (with contours if a key is set). Returns a file:// URL. */
    fun displayUrl(ctx: Context, maptilerKey: String, pack: com.skynav.data.InstalledPack? = null, dark: Boolean = false): String {
        val tag = if (dark) "_dark" else ""
        val json = if (pack == null) build(maptilerKey.takeIf { it.isNotBlank() }, demMaxZoom = 14)
        else build(
            maptilerKey.takeIf { it.isNotBlank() }, demMaxZoom = 12,
            mapPack = "pmtiles://file://" + pack.mapFile.absolutePath,
            demPack = pack.demFile?.let { "pmtiles://file://" + it.absolutePath },
            contourPack = pack.contoursFile?.let { "pmtiles://file://" + it.absolutePath },
        )
        return write(ctx, if (pack == null) "skynav$tag.json" else "skynav${tag}_pack_${pack.id}.json", if (dark) darken(json) else json)
    }

    val RAMP_LIGHT get() = SkyNavMapStyle.RAMP_LIGHT
    val RAMP_DARK get() = SkyNavMapStyle.RAMP_DARK
    fun fixedRamp(dark: Boolean): String = SkyNavMapStyle.fixedRamp(dark)
    fun adaptiveRamp(lo: Double, hi: Double, dark: Boolean): String = SkyNavMapStyle.adaptiveRamp(lo, hi, dark)
    fun darken(light: String): String = SkyNavMapStyle.darken(light)
    fun build(maptilerKey: String?, demMaxZoom: Int, mapPack: String? = null, demPack: String? = null, contourPack: String? = null): String =
        SkyNavMapStyle.build(maptilerKey, demMaxZoom, mapPack, demPack, contourPack)

    /**
     * Style used for offline downloads: same look without contours (MapTiler data stays online-only)
     * and with relief capped at zoom 12 to keep downloads small (~10× fewer elevation tiles).
     */
    fun offlineUrl(ctx: Context): String = write(ctx, "skynav_offline.json", build(null, demMaxZoom = 12))

    private fun write(ctx: Context, name: String, json: String): String {
        val f = File(File(ctx.filesDir, "styles").apply { mkdirs() }, name)
        if (!f.exists() || f.readText() != json) f.writeText(json)
        return "file://" + f.absolutePath
    }
}
