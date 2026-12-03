package com.skynav.ui.fly

import android.content.Context
import com.skynav.SkyNavApp
import com.skynav.core.GeoBox
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition

/** One saved offline area. */
data class OfflineAreaInfo(
    val id: Long,
    val name: String,
    val box: GeoBox,
    val savedMs: Long,
    val sizeBytes: Long,
    val complete: Boolean,
    val percent: Int,
    /** The satellite map for the same area (a second region), if saved: its id, size, done and %. */
    val satId: Long? = null,
    val satBytes: Long = 0,
    val satComplete: Boolean = false,
    val satPercent: Int = 0,
) {
    val totalBytes get() = sizeBytes + satBytes
}

/** A download that is running right now (map + terrain). */
data class OfflineJob(
    val regionId: Long?,
    val name: String,
    val mapPercent: Int = 0,
    val mapDone: Boolean = false,
    val terrainDone: Int = 0,
    val terrainTotal: Int = 0,
    val error: String? = null,
    /** The satellite map is being saved too. */
    val sat: Boolean = false,
    val satPercent: Int = 0,
    val satDone: Boolean = false,
    /** Only the satellite map (added to an area saved before). */
    val satOnly: Boolean = false,
) {
    val finished get() = error != null || ((satOnly || (mapDone && terrainTotal > 0 && terrainDone >= terrainTotal)) && (!sat || satDone))
    val text get() = error ?: ("Downloading ${name.removePrefix("pack:")} – " + (if (satOnly) "" else "map ${if (mapDone) "✓" else "$mapPercent%"} · terrain " +
        (if (terrainTotal == 0) "…" else if (terrainDone >= terrainTotal) "✓" else "$terrainDone/$terrainTotal")) +
        (if (sat) (if (satOnly) "" else " · ") + "satellite ${if (satDone) "✓" else "$satPercent%"}" else ""))
}

/**
 * Offline maps using MapLibre's offline database (SkyNav map: vector map z6–14 + relief) plus the
 * terrain tiles used for AGL. Keeps a list of saved areas and running downloads for the UI.
 */
object OfflineMaps {
    private const val MIN_ZOOM = 6.0
    private const val MAX_ZOOM = 14.0
    private const val META = "SKN1|"
    /** The satellite map of an area: a region of its own, named like the area. */
    private const val SAT_META = "SKS1|"
    /** Satellite photos to this zoom (about 5 m a pixel); closer in, the map enlarges these. */
    const val SAT_MAX = 14.0
    /** Hidden region holding just the map fonts (labels) for region packs. */
    private const val FONTS = "SKN1FONTS"

    /** A satellite map saved on its own, for a region pack (packs are files of their own, not MapLibre regions). */
    data class PackSat(val id: Long, val name: String, val box: GeoBox, val bytes: Long, val complete: Boolean, val percent: Int)
    private val _packSats = MutableStateFlow<List<PackSat>>(emptyList())
    val packSats: StateFlow<List<PackSat>> = _packSats.asStateFlow()
    /** The name a region pack's satellite map is saved under. */
    fun packSatName(packId: String) = "pack:$packId"

    private val _areas = MutableStateFlow<List<OfflineAreaInfo>>(emptyList())
    val areas: StateFlow<List<OfflineAreaInfo>> = _areas.asStateFlow()

    /** The area on the map when the pilot opened Offline maps (for "Area shown on the map"). */
    @Volatile var lastVisible: GeoBox? = null

    /** Set by "Show" in Offline maps: the fly screen zooms to this box. */
    val focus = MutableStateFlow<GeoBox?>(null)

    private val _jobs = MutableStateFlow<List<OfflineJob>>(emptyList())
    val jobs: StateFlow<List<OfflineJob>> = _jobs.asStateFlow()

    private fun mgr(ctx: Context) = OfflineManager.getInstance(ctx).apply { setOfflineMapboxTileCountLimit(500_000) }

    private fun meta(name: String, sat: Boolean = false) = ((if (sat) SAT_META else META) + System.currentTimeMillis() + "|" + name).toByteArray()
    private fun isSat(r: OfflineRegion) = r.metadata?.toString(Charsets.UTF_8)?.startsWith(SAT_META) == true
    private fun satName(r: OfflineRegion) = r.metadata?.toString(Charsets.UTF_8)?.removePrefix(SAT_META)?.split('|', limit = 2)?.getOrNull(1)

    private fun parseMeta(b: ByteArray?): Pair<String, Long> {
        val s = b?.toString(Charsets.UTF_8).orEmpty()
        if (s.startsWith(META)) {
            val parts = s.removePrefix(META).split('|', limit = 2)
            return (parts.getOrNull(1) ?: "Area") to (parts[0].toLongOrNull() ?: 0L)
        }
        // areas saved by earlier versions were named "area-<time>"
        val t = s.removePrefix("area-").toLongOrNull() ?: 0L
        return "Map area" to t
    }

    private fun box(r: OfflineRegion): GeoBox? {
        val b = (r.definition as? OfflineTilePyramidRegionDefinition)?.bounds ?: return null
        return GeoBox(b.latitudeSouth, b.longitudeWest, b.latitudeNorth, b.longitudeEast)
    }

    /** Reload the list of saved areas (with their sizes). */
    fun refresh(ctx: Context) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            android.os.Handler(android.os.Looper.getMainLooper()).post { refresh(ctx) }; return
        }
        mgr(ctx).listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                val all = offlineRegions.orEmpty().filterNot {
                    it.metadata?.toString(Charsets.UTF_8)?.startsWith(FONTS) == true
                }
                val (sats, regions) = all.partition(::isSat)
                // satellite maps of region packs: on their own, named "pack:<id>"
                val lone = sats.filter { s -> satName(s)?.startsWith("pack:") == true }
                if (lone.isEmpty()) _packSats.value = emptyList()
                else { val ps = arrayOfNulls<PackSat>(lone.size); var lleft = lone.size
                    lone.forEachIndexed { i, s ->
                        fun put(st: OfflineRegionStatus?) {
                            box(s)?.let { b -> ps[i] = PackSat(s.id, satName(s) ?: "", b, st?.completedResourceSize ?: 0L, st?.isComplete ?: false,
                                st?.let { if (it.requiredResourceCount > 0) (100 * it.completedResourceCount / it.requiredResourceCount).toInt() else 0 } ?: 0) }
                            if (--lleft == 0) _packSats.value = ps.filterNotNull()
                        }
                        s.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
                            override fun onStatus(status: OfflineRegionStatus?) = put(status)
                            override fun onError(error: String?) = put(null)
                        })
                    } }
                if (regions.isEmpty()) { _areas.value = emptyList(); return }
                val out = arrayOfNulls<OfflineAreaInfo>(regions.size)
                var left = regions.size
                fun pct(st: OfflineRegionStatus?) = st?.let { if (it.requiredResourceCount > 0) (100 * it.completedResourceCount / it.requiredResourceCount).toInt() else 0 } ?: 0
                regions.forEachIndexed { i, r ->
                    val (name, t) = parseMeta(r.metadata)
                    val bx = box(r)
                    val sat = sats.firstOrNull { satName(it) == name }
                    fun done(st: OfflineRegionStatus?, ss: OfflineRegionStatus?) {
                        if (bx != null) out[i] = OfflineAreaInfo(
                            r.id, name, bx, t, st?.completedResourceSize ?: 0L, st?.isComplete ?: false, pct(st),
                            sat?.id, ss?.completedResourceSize ?: 0L, ss?.isComplete ?: false, pct(ss),
                        )
                        if (--left == 0) _areas.value = out.filterNotNull().sortedByDescending { it.savedMs }
                    }
                    fun withSat(st: OfflineRegionStatus?) {
                        if (sat == null) done(st, null)
                        else sat.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
                            override fun onStatus(status: OfflineRegionStatus?) = done(st, status)
                            override fun onError(error: String?) = done(st, null)
                        })
                    }
                    r.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
                        override fun onStatus(status: OfflineRegionStatus?) = withSat(status)
                        override fun onError(error: String?) = withSat(null)
                    })
                }
            }
            override fun onError(error: String) {}
        })
    }

    private fun updateJob(name: String, f: (OfflineJob) -> OfflineJob) {
        _jobs.value = _jobs.value.map { if (it.name == name) f(it) else it }
        val j = _jobs.value.firstOrNull { it.name == name }
        if (j != null && j.finished && j.error == null) {
            _jobs.value = _jobs.value.filterNot { it.name == name }
        }
    }

    fun dismissJob(name: String) { _jobs.value = _jobs.value.filterNot { it.name == name } }

    /** Download map + terrain (and, with [satellite] and a MapTiler key, the satellite map) for [box]. Progress
     *  appears in [jobs]; the area in [areas] when done. */
    fun download(ctx: Context, box: GeoBox, name: String, satellite: Boolean = false) {
        val app = ctx.applicationContext as SkyNavApp
        if (_jobs.value.any { it.name == name && !it.finished }) return
        val sat = satellite && app.settings.maptilerKey.isNotBlank()
        _jobs.value = _jobs.value.filterNot { it.name == name } + OfflineJob(null, name, sat = sat)
        if (sat) createSat(ctx, box, name)

        app.appScope.launch {
            val (ok, total) = app.terrain.downloadArea(box.south, box.west, box.north, box.east) { d, t ->
                updateJob(name) { it.copy(terrainDone = d, terrainTotal = t) }
            }
            updateJob(name) {
                if (ok < total) it.copy(terrainDone = ok, terrainTotal = total, error = "Terrain $ok/$total – no internet? Tap Resume later")
                else it.copy(terrainDone = ok, terrainTotal = total)
            }
            refresh(ctx)
        }

        val bounds = LatLngBounds.from(box.north, box.east, box.south, box.west)
        val def = OfflineTilePyramidRegionDefinition(
            SkyNavStyle.offlineUrl(ctx), bounds, MIN_ZOOM, MAX_ZOOM, ctx.resources.displayMetrics.density,
        )
        mgr(ctx).createOfflineRegion(def, meta(name), object : OfflineManager.CreateOfflineRegionCallback {
            override fun onCreate(offlineRegion: OfflineRegion) {
                updateJob(name) { it.copy(regionId = offlineRegion.id) }
                observe(ctx, offlineRegion, name)
                refresh(ctx)
            }
            override fun onError(error: String) = updateJob(name) { it.copy(error = friendly(error)) }
        })
    }

    /** The satellite map (MapTiler hybrid: photos and labels, with the pilot's key) for [box], as its own region. */
    private fun createSat(ctx: Context, box: GeoBox, name: String) {
        val key = (ctx.applicationContext as SkyNavApp).settings.maptilerKey
        val def = OfflineTilePyramidRegionDefinition(
            maptilerStyleUrl(MapType.SATELLITE, key), LatLngBounds.from(box.north, box.east, box.south, box.west),
            MIN_ZOOM, SAT_MAX, 1f,   // pixel ratio 1: the plain 512-pixel photos (sharp enough, a quarter of the data)
        )
        mgr(ctx).createOfflineRegion(def, meta(name, sat = true), object : OfflineManager.CreateOfflineRegionCallback {
            override fun onCreate(offlineRegion: OfflineRegion) { observe(ctx, offlineRegion, name, sat = true); refresh(ctx) }
            override fun onError(error: String) = updateJob(name) { it.copy(error = "Satellite: " + friendly(error)) }
        })
    }

    /** A satellite map saved for this spot (complete), so satellite works here without signal. */
    fun satelliteSaved(lat: Double, lon: Double): Boolean =
        _areas.value.any { it.satId != null && it.satComplete && it.box.contains(lat, lon) } ||
            _packSats.value.any { it.complete && it.box.contains(lat, lon) }

    /** Save the satellite map for a region pack's area (MapTiler, with your key), or resume it. */
    fun addPackSatellite(ctx: Context, packId: String, box: GeoBox) {
        if ((ctx.applicationContext as SkyNavApp).settings.maptilerKey.isBlank()) return
        val name = packSatName(packId)
        if (_jobs.value.any { it.name == name && !it.finished }) return
        _jobs.value = _jobs.value.filterNot { it.name == name } + OfflineJob(null, name, sat = true, satOnly = true)
        val old = _packSats.value.firstOrNull { it.name == name }
        if (old != null) withRegion(ctx, old.id) { r -> observe(ctx, r, name, sat = true) } else createSat(ctx, box, name)
    }

    /** Delete a region pack's satellite map (with the pack, or on its own). */
    fun deletePackSatellite(ctx: Context, packId: String) {
        val s = _packSats.value.firstOrNull { it.name == packSatName(packId) } ?: return
        dismissJob(s.name)
        withRegion(ctx, s.id) { r ->
            r.setDownloadState(OfflineRegion.STATE_INACTIVE)
            r.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                override fun onDelete() = refresh(ctx)
                override fun onError(error: String) = refresh(ctx)
            })
        }
    }

    /** Add the satellite map to an area saved without it. */
    fun addSatellite(ctx: Context, area: OfflineAreaInfo) {
        if ((ctx.applicationContext as SkyNavApp).settings.maptilerKey.isBlank()) return
        if (_jobs.value.any { it.name == area.name && !it.finished }) return
        _jobs.value = _jobs.value.filterNot { it.name == area.name } + OfflineJob(area.id, area.name, sat = true, satOnly = true)
        createSat(ctx, area.box, area.name)
    }

    /** "Too many requests" from the map server (MapTiler, mostly): passing, so not an error until it lasts. */
    private fun rateLimited(msg: String?) = msg.orEmpty().let { "429" in it || "too many" in it.lowercase() || "rate limit" in it.lowercase() }
    private const val RATE_LIMIT_PATIENCE_MS = 3 * 60_000L

    private fun observe(ctx: Context, region: OfflineRegion, name: String, sat: Boolean = false) {
        var lastRefresh = 0L
        var limitedSince = 0L   // refused with "too many requests" since then, with no progress
        region.setObserver(object : OfflineRegion.OfflineRegionObserver {
            override fun onStatusChanged(status: OfflineRegionStatus) {
                val pct = if (status.requiredResourceCount > 0)
                    (100 * status.completedResourceCount / status.requiredResourceCount).toInt() else 0
                if (status.isComplete) {
                    region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                    updateJob(name) { if (sat) it.copy(satPercent = 100, satDone = true) else it.copy(mapPercent = 100, mapDone = true) }
                    refresh(ctx)
                } else {
                    // progress again: the network is back
                    if (status.completedResourceCount > 0) limitedSince = 0L
                    updateJob(name) { if (sat) it.copy(satPercent = pct, error = null) else it.copy(mapPercent = pct, error = null) }
                    val now = System.currentTimeMillis()
                    if (now - lastRefresh > 3000) { lastRefresh = now; refresh(ctx) }
                }
            }
            override fun onError(error: OfflineRegionError) {
                // MapLibre retries by itself; only show it if it's not just a passing network hiccup. "Too many
                // requests" (MapTiler) clears by itself: said only when it lasts minutes
                if (rateLimited(error.message)) {
                    val now = System.currentTimeMillis()
                    if (limitedSince == 0L) limitedSince = now
                    if (now - limitedSince < RATE_LIMIT_PATIENCE_MS) return
                }
                updateJob(name) { it.copy(error = (if (sat) "Satellite: " else "") + friendly(error.message)) }
            }
            override fun mapboxTileCountLimitExceeded(limit: Long) {
                region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                updateJob(name) { it.copy(error = "Area too large – choose a smaller one") }
            }
        })
        region.setDownloadState(OfflineRegion.STATE_ACTIVE)
    }

    private fun withRegion(ctx: Context, id: Long, f: (OfflineRegion) -> Unit) {
        mgr(ctx).listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) { offlineRegions?.firstOrNull { it.id == id }?.let(f) }
            override fun onError(error: String) {}
        })
    }

    /** Continue an unfinished download, or refresh a finished one with the latest map data. */
    fun resumeOrUpdate(ctx: Context, area: OfflineAreaInfo) {
        val app = ctx.applicationContext as SkyNavApp
        _jobs.value = _jobs.value.filterNot { it.name == area.name } + OfflineJob(area.id, area.name, sat = area.satId != null)
        area.satId?.let { sid -> withRegion(ctx, sid) { r ->
            if (area.satComplete) r.invalidate(object : OfflineRegion.OfflineRegionInvalidateCallback {
                override fun onInvalidate() = observe(ctx, r, area.name, sat = true)
                override fun onError(error: String) = observe(ctx, r, area.name, sat = true)
            }) else observe(ctx, r, area.name, sat = true)
        } }
        app.appScope.launch {
            val b = area.box
            val (ok, total) = app.terrain.downloadArea(b.south, b.west, b.north, b.east) { d, t ->
                updateJob(area.name) { it.copy(terrainDone = d, terrainTotal = t) }
            }
            updateJob(area.name) { it.copy(terrainDone = ok, terrainTotal = total) }
        }
        withRegion(ctx, area.id) { r ->
            if (area.complete) r.invalidate(object : OfflineRegion.OfflineRegionInvalidateCallback {
                override fun onInvalidate() = observe(ctx, r, area.name)
                override fun onError(error: String) = observe(ctx, r, area.name)
            }) else observe(ctx, r, area.name)
        }
    }

    fun delete(ctx: Context, area: OfflineAreaInfo) {
        area.satId?.let { sid -> withRegion(ctx, sid) { r ->
            r.setDownloadState(OfflineRegion.STATE_INACTIVE)
            r.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                override fun onDelete() = refresh(ctx)
                override fun onError(error: String) = refresh(ctx)
            })
        } }
        withRegion(ctx, area.id) { r ->
            r.setDownloadState(OfflineRegion.STATE_INACTIVE)
            r.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                override fun onDelete() { dismissJob(area.name); refresh(ctx) }
                override fun onError(error: String) = refresh(ctx)
            })
        }
    }

    /**
     * Region packs contain the map data but not the fonts for place names. MapLibre's offline
     * download fetches the fonts with any region, so a tiny hidden region at zoom 0 is enough.
     */
    fun ensureFonts(ctx: Context) {
        mgr(ctx).listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                val existing = offlineRegions.orEmpty().firstOrNull { it.metadata?.toString(Charsets.UTF_8)?.startsWith(FONTS) == true }
                if (existing != null) {
                    existing.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
                        override fun onStatus(status: OfflineRegionStatus?) {
                            if (status?.isComplete != true) existing.setDownloadState(OfflineRegion.STATE_ACTIVE)
                        }
                        override fun onError(error: String?) {}
                    })
                    return
                }
                val def = OfflineTilePyramidRegionDefinition(
                    SkyNavStyle.offlineUrl(ctx), LatLngBounds.from(0.01, 0.01, 0.0, 0.0), 0.0, 0.0, ctx.resources.displayMetrics.density,
                )
                mgr(ctx).createOfflineRegion(def, FONTS.toByteArray(), object : OfflineManager.CreateOfflineRegionCallback {
                    override fun onCreate(offlineRegion: OfflineRegion) {
                        offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                            override fun onStatusChanged(status: OfflineRegionStatus) {
                                if (status.isComplete) offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                            }
                            override fun onError(error: OfflineRegionError) {}
                            override fun mapboxTileCountLimitExceeded(limit: Long) {}
                        })
                        offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
                    }
                    override fun onError(error: String) {}
                })
            }
            override fun onError(error: String) {}
        })
    }

    /** Turn network/library errors into something a pilot can act on. */
    fun friendly(msg: String?): String {
        val m = msg.orEmpty().lowercase()
        return when {
            "resolve host" in m || "unable to resolve" in m || "network" in m || "connect" in m || "timeout" in m ->
                "No internet – connect (and switch off flight mode), then tap Resume"
            "space" in m || "disk" in m -> "Phone storage is full"
            "429" in m || "too many" in m || "rate limit" in m ->
                "MapTiler is refusing requests on your key for now (too many at once, or its free monthly allowance is used up). " +
                    "It carries on by itself; check your usage at maptiler.com → Analytics"
            else -> msg ?: "Download failed"
        }
    }
}
