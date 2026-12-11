package com.skynav.ui.fly

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skynav.core.Airspace
import com.skynav.core.FlightData
import com.skynav.core.Task
import com.skynav.core.Waypoint
import com.skynav.service.TrackPoint
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.color
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.interpolate
import org.maplibre.android.style.expressions.Expression.linear
import org.maplibre.android.style.expressions.Expression.stop
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.ColorReliefLayer
import org.maplibre.android.style.layers.HillshadeLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.colorReliefColor
import org.maplibre.android.style.layers.PropertyFactory.colorReliefOpacity
import org.maplibre.android.style.layers.PropertyFactory.hillshadeAccentColor
import org.maplibre.android.style.layers.PropertyFactory.hillshadeMethod
import org.maplibre.android.style.layers.PropertyFactory.hillshadeExaggeration
import org.maplibre.android.style.layers.PropertyFactory.hillshadeHighlightColor
import org.maplibre.android.style.layers.PropertyFactory.hillshadeShadowColor
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconRotate
import org.maplibre.android.style.layers.PropertyFactory.iconRotationAlignment
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.visibility
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.RasterDemSource
import org.maplibre.android.style.sources.TileSet
import java.util.Locale
import com.skynav.ui.Fmt

/**
 * Free vector map style from OpenFreeMap (no API key, OSM data). Vector tiles stay sharp at any
 * zoom and are a fraction of the size of raster tiles, which matters for offline areas.
 * Swap in your own style (e.g. one with hillshading/contours) here.
 */
const val MAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

enum class MapOrientation { TRACK_UP, NORTH_UP }

/** Base map choices, cycled by the layers button on the flying screen. */
enum class MapType(val label: String, val needsMaptilerKey: Boolean = false) {
    /** SkyNav's own flying map: height colours, relief, peaks, few roads (+contours with a MapTiler key). */
    SKYNAV("SkyNav"),
    /** The same SkyNav map in a dark palette (offline from the same region packs). */
    SKYNAV_DARK("SkyNav Dark"),
    /** MapTiler Satellite Hybrid: imagery with place names, roads and borders. */
    SATELLITE("Satellite", true),
    TOPO("OpenTopo"),  // contour lines, peaks, hillshade baked in
    STREETS("Streets"),   // plain vector map, lightest on data and battery
}

/** MapTiler style URL for the satellite map (current v4 style family). The key comes from Settings. */
fun maptilerStyleUrl(@Suppress("UNUSED_PARAMETER") type: MapType, key: String): String =
    "https://api.maptiler.com/maps/hybrid-v4/style.json?key=$key"

/**
 * Elevation tiles (Mapzen/Tilezen "terrarium" encoding) from the AWS Open Data registry: free,
 * worldwide, attribution required. MapLibre turns them into shaded relief on the phone, so the
 * same tiles could later drive 3D terrain and height-above-ground.
 */
private const val DEM_TILES = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png"

/**
 * OpenTopoMap raster tiles (CC-BY-SA). Fine for personal use and testing; their servers are
 * donation-funded, so before publishing the app to many users, ask them or host your own tiles.
 */
private val TOPO_STYLE_JSON = """
{"version":8,
 "glyphs":"https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
 "sources":{"otm":{"type":"raster","tileSize":256,"maxzoom":17,
   "tiles":["https://tile.opentopomap.org/{z}/{x}/{y}.png"],
   "attribution":"© OpenStreetMap contributors, SRTM | © OpenTopoMap (CC-BY-SA)"}},
 "layers":[{"id":"otm","type":"raster","source":"otm"}]}
""".trimIndent()

@Composable
fun FlightMap(
    data: FlightData,
    track: List<TrackPoint>,
    follow: Boolean,
    orientation: MapOrientation,
    mapType: MapType,
    maptilerKey: String,
    task: Task?,
    airspace: List<Airspace>,
    waypoints: List<Waypoint>,
    layers: LayerVisibility,
    thermalMode: String,
    /** XC without a task: zoom by height above ground. */
    autoZoomXc: Boolean = true,
    /** Wind height for the lee shading: "AUTO", "GROUND" or metres MSL. */
    leeHeight: String = "AUTO",
    /** Thermal zoom factor: 1 = zoom 15.6, 1.5 = 1.5× closer (zoom levels are powers of 2). */
    thermalZoomScale: Float = 1.5f,
    /** Red lee shading: opacity of the deepest red (0.1–0.9). */
    leeOpacity: Float = 0.7f,
    /** Landing area: 0.2–1 times its normal opacity. */
    landingOpacity: Float = 1f,
    /** Convergence and thermal-trigger layers: 0.2–1 times their normal opacity. */
    convergenceOpacity: Float = 1f,
    /** Calm shading of all forecast wind under ~8 km/h, not only where it's calmer than around. */
    convergenceCalmAll: Boolean = false,
    triggersOpacity: Float = 1f,
    /** Heading to show: phone compass when slow/stationary, GPS track when moving (see FlyScreen). */
    heading: Double,
    /** True while [heading] comes from the phone compass (updates ~20×/s). */
    compassHeading: Boolean,
    onUserPan: () -> Unit,
    onMapReady: (MapLibreMap) -> Unit,
    /** thermal.kk7.ch overlays to show: layer -> tile URL (already resolved for season/time). */
    kk7: List<Pair<com.skynav.core.Kk7.Layer, String>> = emptyList(),
    /** Height colours relative to the heights on screen (SkyNav maps only). */
    adaptiveColours: Boolean = false,
    /** Opacity of the kk7 overlays (thermals; skyways ×0.875). */
    kk7Opacity: Float = 0.8f,
    /** Long-press anywhere, or tap a waypoint: (lat, lon, waypoint name if one was hit). */
    onPickPoint: (Double, Double, String?) -> Unit = { _, _, _ -> },
    /** Tap on a golden live-thermal dot. */
    onPickThermal: (com.skynav.core.LiveThermals.Dot) -> Unit = {},
    /** Tap on a pilot nearby (their id). */
    onPickBuddy: (String) -> Unit = {},
    /** Tap on airspace (no pilot, thermal or waypoint there): where. */
    onPickAirspace: (Double, Double) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember { MapView(context).apply { onCreate(null) } }
    // Last map position, so the app opens where you were (right region pack, no India-wide load first)
    val camPrefs = remember { context.getSharedPreferences("map_camera", android.content.Context.MODE_PRIVATE) }
    // First start (nothing saved yet): use the phone's last known location, so the map opens at the
    // pilot's area straight away (and picks the right region pack) instead of an India overview
    // that then reloads when GPS arrives.
    val savedCenter = remember {
        if (camPrefs.contains("lat")) LatLng(camPrefs.getFloat("lat", 0f).toDouble(), camPrefs.getFloat("lon", 0f).toDouble())
        else lastKnownLocation(context)?.also {
            camPrefs.edit().putFloat("lat", it.latitude.toFloat()).putFloat("lon", it.longitude.toFloat())
                .putFloat("zoom", 12f).apply()
        }
    }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val panCallback by rememberUpdatedState(onUserPan)
    val pickCallback by rememberUpdatedState(onPickPoint)
    val thermalCallback by rememberUpdatedState(onPickThermal)
    val buddyCallback by rememberUpdatedState(onPickBuddy)
    val airspaceCallback by rememberUpdatedState(onPickAirspace)
    val liveThermals by com.skynav.service.FlightRepository.liveThermals.collectAsStateWithLifecycle()
    val liveThermalsNow by rememberUpdatedState(liveThermals)

    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            // Leaving the fly screen while the app is still resumed: unwind the MapView properly
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { m ->
            m.uiSettings.isCompassEnabled = false
            m.uiSettings.isAttributionEnabled = true
            m.uiSettings.isLogoEnabled = false
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) panCallback()
            }
            m.moveCamera(
                if (savedCenter != null) CameraUpdateFactory.newLatLngZoom(savedCenter, camPrefs.getFloat("zoom", 12f).toDouble())
                else CameraUpdateFactory.newLatLngZoom(LatLng(20.0, 78.0), 4.0)
            )
            // "Go to": tap a waypoint, or long-press any spot on the map
            fun waypointAt(ll: LatLng, radiusDp: Float): String? {
                val p = m.projection.toScreenLocation(ll)
                val r = radiusDp * context.resources.displayMetrics.density
                return m.queryRenderedFeatures(android.graphics.RectF(p.x - r, p.y - r, p.x + r, p.y + r), "wpt-dot", "wpt-label")
                    .firstNotNullOfOrNull { f -> runCatching { f.getStringProperty("name") }.getOrNull() }
            }
            m.addOnMapClickListener { ll ->
                // a pilot nearby first, then a live thermal
                run {
                    val p = m.projection.toScreenLocation(ll)
                    val r = 20f * context.resources.displayMetrics.density
                    val id = m.queryRenderedFeatures(android.graphics.RectF(p.x - r, p.y - r, p.x + r, p.y + r), "buddy-dot", "buddy-label", "other-dot", "other-label", "traffic-icon", "traffic-label")
                        .firstNotNullOfOrNull { f -> runCatching { f.getStringProperty("id") }.getOrNull() }   // Other Pilots' ids start "o:"
                    if (id != null) { buddyCallback(id); return@addOnMapClickListener true }
                }
                run {
                    val p = m.projection.toScreenLocation(ll)
                    val r = 20f * context.resources.displayMetrics.density
                    val i = m.queryRenderedFeatures(android.graphics.RectF(p.x - r, p.y - r, p.x + r, p.y + r), "lth-dot")
                        .firstNotNullOfOrNull { f -> runCatching { f.getNumberProperty("i")?.toInt() }.getOrNull() }
                    val dot = i?.let { liveThermalsNow.getOrNull(it) }
                    if (dot != null) { thermalCallback(dot); return@addOnMapClickListener true }
                }
                val name = waypointAt(ll, 18f)
                if (name == null) {
                    // airspace drawn there: what it is (name, class, from–to, the eAIP's notes)
                    val p = m.projection.toScreenLocation(ll)
                    if (m.queryRenderedFeatures(p, "air-fill").isNotEmpty()) { airspaceCallback(ll.latitude, ll.longitude); return@addOnMapClickListener true }
                    return@addOnMapClickListener false
                }
                pickCallback(ll.latitude, ll.longitude, name); true
            }
            m.addOnMapLongClickListener { ll ->
                pickCallback(ll.latitude, ll.longitude, waypointAt(ll, 24f)); true
            }
            mapView.addOnDidFailLoadingMapListener { msg ->
                android.util.Log.w("SkyNav", "Map failed to load: $msg")
                android.widget.Toast.makeText(context, "Map couldn't load: $msg", android.widget.Toast.LENGTH_LONG).show()
            }
            map = m
            onMapReady(m)
        }
    }

    // First launch: location permission usually arrives a moment after the map. Until GPS has a fix,
    // jump to the phone's last known location as soon as it can be read (checked for up to 1 min).
    val hasFixNow by rememberUpdatedState(data.hasFix)
    LaunchedEffect(map) {
        val m = map ?: return@LaunchedEffect
        if (savedCenter != null) return@LaunchedEffect
        repeat(60) {
            if (hasFixNow) return@LaunchedEffect
            lastKnownLocation(context)?.let { m.moveCamera(CameraUpdateFactory.newLatLngZoom(it, 12.0)); return@LaunchedEffect }
            kotlinx.coroutines.delay(1000)
        }
    }

    // Region packs: when the map shows an area covered by a downloaded pack, the SkyNav map reads
    // map + relief from the pack file on the phone (fully offline, no tile downloads).
    val packs by com.skynav.data.PackStore.installed.collectAsStateWithLifecycle()
    var viewCenter by remember { mutableStateOf(savedCenter) }
    var ringZoom by remember { mutableStateOf(camPrefs.getFloat("zoom", 12f).toDouble()) }
    DisposableEffect(map) {
        val m = map
        val l = MapLibreMap.OnCameraIdleListener {
            val cp = m?.cameraPosition ?: return@OnCameraIdleListener
            viewCenter = cp.target
            ringZoom = cp.zoom
            cp.target?.let { t ->
                camPrefs.edit().putFloat("lat", t.latitude.toFloat()).putFloat("lon", t.longitude.toFloat())
                    .putFloat("zoom", cp.zoom.toFloat()).apply()
            }
        }
        m?.addOnCameraIdleListener(l)
        onDispose { m?.removeOnCameraIdleListener(l) }
    }
    val center = viewCenter ?: if (data.hasFix) LatLng(data.lat, data.lon) else null
    val isSkyNav = mapType == MapType.SKYNAV || mapType == MapType.SKYNAV_DARK
    val activePack = if (!isSkyNav || center == null) null
        else packs.filter { it.box.contains(center.latitude, center.longitude) }.minByOrNull { it.box.areaKm2 }

    // (Re)load the base map whenever the map type (or the active region pack) changes; overlays are re-added on top.
    LaunchedEffect(map, mapType, maptilerKey, activePack?.id, activePack?.mapFile?.lastModified()) {
        val m = map ?: return@LaunchedEffect
        style = null
        val builder = when {
            isSkyNav -> Style.Builder().fromUri(SkyNavStyle.displayUrl(context, maptilerKey, activePack, dark = mapType == MapType.SKYNAV_DARK))
            mapType.needsMaptilerKey && maptilerKey.isNotBlank() ->
                Style.Builder().fromUri(maptilerStyleUrl(mapType, maptilerKey))
            mapType == MapType.TOPO -> Style.Builder().fromJson(TOPO_STYLE_JSON)
            else -> Style.Builder().fromUri(MAP_STYLE_URL)
        }
        m.setStyle(builder) { s ->
            addOverlays(s)
            style = s
            com.skynav.data.PackStore.setActiveOnMap(if (isSkyNav) activePack?.name else null)
        }
    }

    // Thermal bubbles: recent samples, drifted downwind, placed around the glider's position
    // (drawn over the map by AroundGlider in FlyScreen, every frame, so they glide with the map; the map's
    // own layer stays empty – sending it new points once a second made them jump)
    val showBubbles = false
    LaunchedEffect(style, data.thermal, showBubbles) {
        val s = style ?: return@LaunchedEffect
        val json = if (!showBubbles) """{"type":"FeatureCollection","features":[]}""" else buildString {
            append("""{"type":"FeatureCollection","features":[""")
            data.thermal.samples.forEachIndexed { i, b ->
                if (i > 0) append(',')
                val la = data.lat + Math.toDegrees(b.north / com.skynav.core.Geo.EARTH_RADIUS_M)
                val lo = data.lon + Math.toDegrees(b.east / (com.skynav.core.Geo.EARTH_RADIUS_M * Math.cos(Math.toRadians(data.lat))))
                append(String.format(Locale.US, """{"type":"Feature","properties":{"v":%.1f},"geometry":{"type":"Point","coordinates":[%.6f,%.6f]}}""", b.vario, lo, la))
            }
            append("]}")
        }
        s.getSourceAs<GeoJsonSource>(SRC_BUBBLES)?.setGeoJson(json)
    }

    // Estimated thermal core: target ring with its distance, and a dashed line from the glider
    val showCore = false   // drawn by AroundGlider too
    LaunchedEffect(style, data.thermal, showCore) {
        val s = style ?: return@LaunchedEffect
        val th = data.thermal
        val json = if (!showCore) """{"type":"FeatureCollection","features":[]}""" else {
            val la = data.lat + Math.toDegrees(th.coreNorth!! / com.skynav.core.Geo.EARTH_RADIUS_M)
            val lo = data.lon + Math.toDegrees(th.coreEast!! / (com.skynav.core.Geo.EARTH_RADIUS_M * Math.cos(Math.toRadians(data.lat))))
            val label = "${Fmt.alt(th.coreDistance ?: 0.0)} ${Fmt.altU}"
            String.format(Locale.US,
                """{"type":"FeatureCollection","features":[""" +
                    """{"type":"Feature","properties":{"k":"pt","label":"%s"},"geometry":{"type":"Point","coordinates":[%.6f,%.6f]}},""" +
                    """{"type":"Feature","properties":{"k":"ln"},"geometry":{"type":"LineString","coordinates":[[%.6f,%.6f],[%.6f,%.6f]]}}]}""",
                label, lo, la, data.lon, data.lat, lo, la)
        }
        s.getSourceAs<GeoJsonSource>(SRC_CORE)?.setGeoJson(json)
    }

    // thermal.kk7.ch thermals / skyways: raster overlays just above the base map, below our own layers
    LaunchedEffect(style, kk7) {
        val s = style ?: return@LaunchedEffect
        for (l in com.skynav.core.Kk7.Layer.entries) {
            s.getLayer("kk7-${l.id}")?.let { s.removeLayer(it) }
            s.getSource("kk7-${l.id}")?.let { s.removeSource(it) }
        }
        for ((l, url) in kk7) {
            val id = "kk7-${l.id}"
            val tiles = org.maplibre.android.style.sources.TileSet("2.2.0", url).apply {
                scheme = "tms"              // kk7 numbers tile rows from the bottom
                minZoom = 0f
                maxZoom = l.maxZoom          // over-zoomed beyond this
                attribution = com.skynav.core.Kk7.ATTRIBUTION
            }
            s.addSource(org.maplibre.android.style.sources.RasterSource(id, tiles, 256))
            val layer = org.maplibre.android.style.layers.RasterLayer(id, id).withProperties(
                PropertyFactory.rasterOpacity(kk7Alpha(l, kk7Opacity)))
            if (s.getLayer("offline-line") != null) s.addLayerBelow(layer, "offline-line") else s.addLayer(layer)
        }
    }
    // Transparency slider (Layers sheet): change the opacity without reloading the tiles
    LaunchedEffect(style, kk7Opacity) {
        val s = style ?: return@LaunchedEffect
        for (l in com.skynav.core.Kk7.Layer.entries)
            s.getLayer("kk7-${l.id}")?.setProperties(PropertyFactory.rasterOpacity(kk7Alpha(l, kk7Opacity)))
    }

    // Lee side: a second hillshade lit FROM the wind direction, whose shadow colour is red. Slopes facing
    // away from the wind (the lee) come out red, the steeper the redder; windward and flat ground stay
    // clear. One wind direction lights the whole layer, so it's only shown at local zooms (screen ≲ 30 km
    // across, fades in from zoom 10 to 11) and the wind is taken where you're looking:
    //  - map on you (following, or panned < 10 km away): the same wind as the arrow (measured if recent
    //    and from about your height, else the forecast at your altitude);
    //  - map panned to another area (planning a site): the forecast there, ~300 m above its ground.
    // Below 8 km/h there's no meaningful lee.
    val viewVersion by com.skynav.data.ForecastStore.viewVersion.collectAsStateWithLifecycle()
    val vc = viewCenter
    val leeNearPilot = data.hasFix && (follow || vc == null ||
        com.skynav.core.Geo.distance(data.lat, data.lon, vc.latitude, vc.longitude) < 10_000)
    LaunchedEffect(layers.lee, leeNearPilot, vc?.let { (it.latitude * 10).toInt() to (it.longitude * 10).toInt() }) {
        if (layers.lee && !leeNearPilot && vc != null) com.skynav.data.ForecastStore.requestView(context, vc.latitude, vc.longitude)
    }
    // While the forecast for a newly panned-to area is loading, keep the last panned-area wind
    // (instead of switching the shading off for a moment every few km while zooming in).
    var lastViewWind by remember { mutableStateOf<com.skynav.core.Wind?>(null) }
    val leeWind = when {
        viewVersion < 0 -> null
        leeNearPilot -> com.skynav.data.ForecastStore.leeWind(data, leeHeight)
        vc != null -> (com.skynav.data.ForecastStore.viewWind(vc.latitude, vc.longitude, leeHeight)
            ?.also { lastViewWind = it } ?: lastViewWind)
        else -> null
    }
    val leeFrom: Int? = leeWind?.takeIf { it.speed * 3.6 >= 8 }?.fromDeg?.toInt()?.let { (it + 2) / 5 * 5 % 360 }
    LaunchedEffect(style, layers.lee, leeFrom, leeOpacity) {
        val s = style ?: return@LaunchedEffect
        if (s.getSource("dem") == null || s.getLayer("hillshade") == null) return@LaunchedEffect
        var layer = s.getLayer("lee-shade") as? org.maplibre.android.style.layers.HillshadeLayer
        if (layer == null) {
            // "basic" = true light angle (Lambert). With the light 35° up, flat ground and slopes side-on to the
            // wind come out clear; only faces tilted away from the wind get red, more the steeper they are.
            // (The "standard" method tints side-on slopes half red, so nearly everything looked lee.)
            layer = org.maplibre.android.style.layers.HillshadeLayer("lee-shade", "dem").withProperties(
                PropertyFactory.hillshadeMethod("basic"),
                PropertyFactory.hillshadeIlluminationAltitude(arrayOf(35f)),
                PropertyFactory.hillshadeIlluminationAnchor(org.maplibre.android.style.layers.Property.HILLSHADE_ILLUMINATION_ANCHOR_MAP),
                PropertyFactory.hillshadeShadowColor(arrayOf("rgba(212, 42, 30, 0.69)")),
                PropertyFactory.hillshadeHighlightColor(arrayOf("rgba(0, 0, 0, 0)")),
                PropertyFactory.hillshadeAccentColor(0x00000000),
                // 0.5 = real slopes (the shader doubles it); faded out below zoom 11, gone below 10
                PropertyFactory.hillshadeExaggeration(org.maplibre.android.style.expressions.Expression.interpolate(
                    org.maplibre.android.style.expressions.Expression.linear(), org.maplibre.android.style.expressions.Expression.zoom(),
                    org.maplibre.android.style.expressions.Expression.stop(10, 0f),
                    org.maplibre.android.style.expressions.Expression.stop(11, 0.5f))),
            )
            layer.minZoom = 10f
            s.addLayerAbove(layer, "hillshade")
        }
        val on = layers.lee && leeFrom != null
        layer.setProperties(
            PropertyFactory.visibility(if (on) org.maplibre.android.style.layers.Property.VISIBLE else org.maplibre.android.style.layers.Property.NONE),
            PropertyFactory.hillshadeIlluminationDirection(arrayOf((leeFrom ?: 0).toFloat())),
            // strength = how opaque the deepest red is (Settings → Map)
            PropertyFactory.hillshadeShadowColor(arrayOf(
                String.format(java.util.Locale.US, "rgba(212, 42, 30, %.2f)", leeOpacity.coerceIn(0.1f, 0.9f)))),
        )
    }

    // Height colours "relative to screen": when the map stops moving, sample the terrain on screen
    // (15 × 15 points from the elevation tiles already in memory – a fraction of a millisecond) and
    // stretch the colour scale over its 5th–95th percentile heights. Only when the range changes by
    // more than 25 m is the map re-coloured, so panning around one area doesn't cause churn.
    var lastRamp by remember(style) { mutableStateOf("") }   // a new style starts with the fixed colours
    LaunchedEffect(style, adaptiveColours, viewCenter, ringZoom, mapType) {
        val s = style ?: return@LaunchedEffect
        val m = map ?: return@LaunchedEffect
        val layer = s.getLayer("relief-colour") ?: return@LaunchedEffect
        val dark = mapType == MapType.SKYNAV_DARK
        var ramp = SkyNavStyle.fixedRamp(dark)
        if (adaptiveColours && ringZoom >= 9.5) {
            kotlinx.coroutines.delay(300)   // let the camera settle; re-run cancels this one
            val b = m.projection.visibleRegion.latLngBounds
            val terrain = (context.applicationContext as com.skynav.SkyNavApp).terrain
            val hs = ArrayList<Double>(225)
            // Elevation tiles not in memory yet are loaded in the background: look again up to 3 times
            for (attempt in 0 until 4) {
                hs.clear()
                for (i in 0 until 15) for (j in 0 until 15) {
                    val la = b.latitudeSouth + (b.latitudeNorth - b.latitudeSouth) * (i + 0.5) / 15
                    val lo = b.longitudeWest + (b.longitudeEast - b.longitudeWest) * (j + 0.5) / 15
                    terrain.at(la, lo)?.let { hs += it }
                }
                if (hs.size >= 200) break
                kotlinx.coroutines.delay(1500)
            }
            if (hs.size >= 60) {
                hs.sort()
                val lo = (hs[(hs.size * 0.05).toInt()] / 25).toInt() * 25.0
                val hi = (Math.ceil(hs[(hs.size * 0.95).toInt().coerceAtMost(hs.size - 1)] / 25) * 25)
                ramp = SkyNavStyle.adaptiveRamp(lo, maxOf(hi, lo + 100), dark)
            } else if (lastRamp.isNotEmpty()) ramp = lastRamp  // tiles still loading: keep what we have
        }
        if (ramp != lastRamp) {
            lastRamp = ramp
            layer.setProperties(PropertyFactory.colorReliefColor(org.maplibre.android.style.expressions.Expression.raw(ramp)))
        }
    }

    // Distance rings around the glider; redrawn when you move ~40 m or the zoom changes
    LaunchedEffect(style, layers.rings, data.hasFix, (data.lat * 2500).toInt(), (data.lon * 2500).toInt(), (ringZoom * 4).toInt()) {
        val s = style ?: return@LaunchedEffect
        val src = s.getSourceAs<GeoJsonSource>(NavLayers.SRC_RINGS) ?: return@LaunchedEffect
        // drawn by AroundGlider (FlyScreen) every frame now; the map layer stays empty
        if (true || !layers.rings || !data.hasFix || mapView.height == 0) { src.setGeoJson("""{"type":"FeatureCollection","features":[]}"""); return@LaunchedEffect }
        val dens = context.resources.displayMetrics.density
        val mpp = 40_075_016.0 * kotlin.math.cos(Math.toRadians(data.lat)) / (512.0 * Math.pow(2.0, ringZoom))
        val halfH = mapView.height / dens / 2 * mpp
        val halfDiag = kotlin.math.hypot(mapView.width / dens / 2, mapView.height / dens / 2) * mpp
        src.setGeoJson(NavLayers.ringsJson(data.lat, data.lon, halfH, halfDiag))
    }

    // Convergence (Layers): lines where measured winds meet (yours, pilots nearby, recent thermal reports), and the
    // forecast's converging areas around you
    val buddiesNow by com.skynav.service.FlightRepository.buddies.collectAsStateWithLifecycle()
    val convGrid by com.skynav.data.ConvergenceStore.grid.collectAsStateWithLifecycle()
    val convAtNow = remember { mutableStateOf<Pair<Double, Double>?>(null) }
    val convStepNow = remember { mutableStateOf(com.skynav.data.ConvergenceStore.STEP_M) }
    // the forecast part: in flight around you; on the ground around the middle of the screen (where the map stops)
    val convFlying = data.phase == com.skynav.core.FlightPhase.FLYING && data.hasFix
    val convAt = if (convFlying) data.lat to data.lon
        else viewCenter?.let { it.latitude to it.longitude } ?: if (data.hasFix) data.lat to data.lon else null
    // grid spacing for the zoom: the grid reaches past the screen's corners (the same 121 points, wider apart zoomed out)
    val convConf = androidx.compose.ui.platform.LocalConfiguration.current
    val convStep = run {
        val lat = convAt?.first ?: 0.0
        val mPerDp = 78_271.5 * Math.cos(Math.toRadians(lat)) / Math.pow(2.0, ringZoom)
        val halfDp = Math.hypot(convConf.screenWidthDp / 2.0, convConf.screenHeightDp / 2.0)
        com.skynav.data.ConvergenceStore.stepFor(halfDp * mPerDp)
    }
    LaunchedEffect(layers.convergence, convStep, convAt?.let { (it.first * 200).toInt() to (it.second * 200).toInt() }) {
        if (layers.convergence && convAt != null) com.skynav.data.ConvergenceStore.maybeFetch(context, convAt.first, convAt.second, convStep)
    }
    // checked again every 20 s (a download that failed is retried after a minute), centred on where you are then
    LaunchedEffect(layers.convergence) {
        while (layers.convergence) { kotlinx.coroutines.delay(20_000L); convAtNow.value?.let { com.skynav.data.ConvergenceStore.maybeFetch(context, it.first, it.second, convStepNow.value) } }
    }
    SideEffect { convAtNow.value = convAt; convStepNow.value = convStep }
    LaunchedEffect(style, layers.convergence, buddiesNow, liveThermals, data.wind, (data.lat * 200).toInt(), (data.lon * 200).toInt()) {
        val s = style ?: return@LaunchedEffect
        val src = s.getSourceAs<GeoJsonSource>(NavLayers.SRC_CONV) ?: return@LaunchedEffect
        if (!layers.convergence) { src.setGeoJson("""{"type":"FeatureCollection","features":[]}"""); return@LaunchedEffect }
        val terrain = (context.applicationContext as com.skynav.SkyNavApp).terrain
        val obs = ArrayList<com.skynav.core.Convergence.Obs>()
        fun agl(la: Double, lo: Double, alt: Double) = terrain.at(la, lo)?.let { alt - it }
        data.wind?.takeIf { data.hasFix }?.let { w ->
            val age = if (w.atMs > 0) ((data.timeMs - w.atMs) / 1000).coerceAtLeast(0) else 0
            val alt = if (w.altitude > 0) w.altitude else data.altitude
            obs += com.skynav.core.Convergence.Obs(data.lat, data.lon, alt, w.east, w.north, age, agl(data.lat, data.lon, alt)) }
        buddiesNow.forEach { b -> if (b.windE != null && b.windN != null) {
            val alt = if (b.windAlt > 0) b.windAlt else b.alt.toDouble()
            obs += com.skynav.core.Convergence.Obs(b.lat, b.lon, alt, b.windE, b.windN, b.windAgeS + b.ageS, agl(b.lat, b.lon, alt)) } }
        liveThermals.forEach { t -> if (t.windE != null && t.windN != null)
            obs += com.skynav.core.Convergence.Obs(t.lat, t.lon, t.alt.toDouble(), t.windE!!, t.windN!!, t.ageS, agl(t.lat, t.lon, t.alt.toDouble())) }
        // head-on lines only (the slowing-wind bands were dropped: too often terrain, not convergence)
        src.setGeoJson(NavLayers.convergenceJson(com.skynav.core.Convergence.fromWinds(obs), emptyList()))
    }
    // the forecast part: the hour blended, redrawn every 5 minutes
    LaunchedEffect(style, layers.convergence, convGrid, convergenceCalmAll) {
        val s = style ?: return@LaunchedEffect
        val src = s.getSourceAs<GeoJsonSource>(NavLayers.SRC_CONV_FC) ?: return@LaunchedEffect
        while (true) {
            val g = convGrid
            val nowMs = System.currentTimeMillis()
            src.setGeoJson(if (layers.convergence && g != null) g.calmAt(nowMs, !convergenceCalmAll).let { calm -> NavLayers.convergenceCellsJson(calm, g.windsAt(nowMs), g.linesAt(nowMs), calm.isEmpty()) }
                else """{"type":"FeatureCollection","features":[]}""")
            if (!layers.convergence || g == null) break
            kotlinx.coroutines.delay(5 * 60_000L)
        }
    }

    // Low down (below Settings → Glide & landing): where you can still land, as two rings. Each direction is
    // flown out over the terrain with the wind: outer = the glide set (the wing's at trim by default), inner = 30% worse
    // (sinking air, the turns of the approach). Worked out off the main thread, about once a second.
    // the simulator follows the layers as a real flight does (FAI areas, landing zone: only when their layer is on)
    val demoOn by com.skynav.service.FlightRepository.demo.collectAsStateWithLifecycle()
    // On a hill (the ground under you 60 m or more above the lowest within 300 m) there's no landing zone: low there you're soaring
    // the slope or working a thermal off it. Checked every ~50 m of movement, off the main thread.
    val terrainRef = (context.applicationContext as com.skynav.SkyNavApp).terrain
    val onHills by LandingHills.on
    LaunchedEffect(data.hasFix, (data.lat * 2000).toInt(), (data.lon * 2000).toInt()) {
        if (!data.hasFix) return@LaunchedEffect
        val lat = data.lat; val lon = data.lon; val was = LandingHills.on.value
        LandingHills.on.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.skynav.core.SideProfile.onHills(terrainRef, lat, lon, was) } ?: false
    }
    val landOn = run { val st = (context.applicationContext as com.skynav.SkyNavApp).settings.landingAreaAgl
        layers.landing && st > 0 && data.phase == com.skynav.core.FlightPhase.FLYING && data.agl != null && data.agl!! <= st && data.hasFix &&
            !onHills }
    // Landing: the kk7 thermal and skyway colours go while the landing zone shows (they'd hide fields and the rings),
    // and come back when you're higher again or have landed
    LaunchedEffect(style, kk7, landOn) {
        val s = style ?: return@LaunchedEffect
        for (l in com.skynav.core.Kk7.Layer.entries)
            s.getLayer("kk7-${l.id}")?.setProperties(PropertyFactory.visibility(if (landOn) Property.NONE else Property.VISIBLE))
    }
    // One loop while it's on, about once a second, always from the newest fix. (It used to start over on every GPS
    // fix, which cancelled a slow phone's sum before it finished: no rings at all.)
    val landData = androidx.compose.runtime.rememberUpdatedState(data)
    LaunchedEffect(style, landOn) {
        val s = style ?: return@LaunchedEffect
        val src = s.getSourceAs<GeoJsonSource>(NavLayers.SRC_REACH) ?: return@LaunchedEffect
        val empty = """{"type":"FeatureCollection","features":[]}"""
        if (!landOn) { src.setGeoJson(empty); LandingSpot.shown.value = false; return@LaunchedEffect }
        // the touchdown dot on top of the map's own layers (track, waypoints, Go-to line…)
        for (id in listOf("reach-spotline", "reach-spot")) s.getLayer(id)?.let { l -> s.removeLayer(l); s.addLayer(l) }
        val app = context.applicationContext as com.skynav.SkyNavApp
        while (true) {
            val data = landData.value
            val g0 = data.groundElevation
            if (g0 == null) { src.setGeoJson(empty); kotlinx.coroutines.delay(1000); continue }
            val polar = app.settings.polar(); val va = polar.trimKmh / 3.6
            val ld = app.settings.landingGlide.toDouble().takeIf { it >= 2 } ?: (va / polar.trimSink)
            // the wind the badge shows: measured from your circles if recent, else the forecast at your height
            val lat = data.lat; val lon = data.lon; val alt = data.altitude
            val w = com.skynav.data.ForecastStore.windToShow(data)?.first ?: data.wind
            // straight on at the measured glide over the ground (only while gliding: none while circling or climbing)
            val gl = data.glideRatio?.takeIf { !data.thermal.circling }; val trk = data.track
            val now = com.skynav.core.LandingReach.nowGlide(data.groundSpeed, trk, gl, w)
            val spotInto = w == null || w.speed < com.skynav.core.LandingReach.SPLIT_WIND ||
                kotlin.math.abs(((trk - w.fromDeg + 540) % 360) - 180) <= 90.0
            val t0 = android.os.SystemClock.uptimeMillis()
            val json = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                // outer: the farther, direction by direction, of the wing's glide at trim and the glide you're getting
                // now, so the touchdown spot (at your measured glide) is never outside it
                val wingRing = com.skynav.core.LandingReach.area(lat, lon, alt, va, va / ld, w, app.terrain, g0)
                val nowRing = now?.let { (a, sk) -> com.skynav.core.LandingReach.area(lat, lon, alt, a, sk, w, app.terrain, g0) }.orEmpty()
                val outer = com.skynav.core.LandingReach.farther(wingRing, nowRing, lat, lon)
                val inner = com.skynav.core.LandingReach.area(lat, lon, alt, va, va / (ld * 0.7), w, app.terrain, g0)
                val spot = if (now != null) gl?.let { com.skynav.core.LandingReach.spot(lat, lon, alt, trk, it, app.terrain, g0) } else null
                NavLayers.reachJson(outer, inner, com.skynav.core.LandingReach.intoWind(outer.size, w), lat to lon, spot, spotInto)
            }
            src.setGeoJson(json)
            LandingSpot.shown.value = json.contains("\"k\":\"spot\"")
            kotlinx.coroutines.delay((1000 - (android.os.SystemClock.uptimeMillis() - t0)).coerceAtLeast(200))
        }
    }

    // its opacity (Settings → Map): fills and rings scaled together
    LaunchedEffect(style, landingOpacity) {
        val s = style ?: return@LaunchedEffect
        val k = landingOpacity.coerceIn(0.1f, 1f)
        s.getLayer("reach-fill")?.setProperties(PropertyFactory.fillOpacity(Expression.raw("""["case",["==",["get","p"],"core"],${0.2f * k},${0.09f * k}]""")))
        s.getLayer("reach-max")?.setProperties(PropertyFactory.lineOpacity(0.9f * k))
        s.getLayer("reach-min")?.setProperties(PropertyFactory.lineOpacity(0.9f * k))
        s.getLayer("reach-spotline")?.setProperties(PropertyFactory.lineOpacity(0.85f * k))
        s.getLayer("reach-spot")?.setProperties(PropertyFactory.circleOpacity(k), PropertyFactory.circleStrokeOpacity(k))
    }

    // Convergence and trigger opacity (Settings → Map): every part scaled together
    LaunchedEffect(style, convergenceOpacity, triggersOpacity) {
        val s = style ?: return@LaunchedEffect
        val c = convergenceOpacity.coerceIn(0.1f, 1f); val t = triggersOpacity.coerceIn(0.1f, 1f)
        s.getLayer("conv-fc")?.setProperties(PropertyFactory.fillOpacity(Expression.raw("""["interpolate",["linear"],["get","c"],0,${0.08f * c},1,${0.55f * c}]""")))
        s.getLayer("conv-arrow")?.setProperties(PropertyFactory.iconOpacity(0.8f * c))
        s.getLayer("conv-fline")?.setProperties(PropertyFactory.lineOpacity(0.85f * c))
        s.getLayer("conv-calm")?.setProperties(PropertyFactory.circleStrokeOpacity(0.75f * c))
        s.getLayer("conv-band")?.setProperties(PropertyFactory.fillOpacity(Expression.raw("""["interpolate",["linear"],["get","c"],0.0001,${0.12f * c},0.0006,${0.35f * c}]""")))
        s.getLayer("conv-band-edge")?.setProperties(PropertyFactory.lineOpacity(0.7f * c))
        s.getLayer("conv-pair")?.setProperties(PropertyFactory.lineOpacity(0.5f * c))
        s.getLayer("conv-line")?.setProperties(PropertyFactory.lineOpacity(0.9f * c))
        val dot = """["interpolate",["linear"],["get","age"],0,${1f * t},1800,${0.85f * t},7200,${0.35f * t}]"""
        listOf("lth-trig", "lth-trig2").forEach { id -> s.getLayer(id)?.setProperties(PropertyFactory.circleOpacity(Expression.raw(dot)),
            PropertyFactory.circleStrokeOpacity(t)) }
        listOf("lth-trig-line", "lth-trig2-line").forEach { id -> s.getLayer(id)?.setProperties(PropertyFactory.lineOpacity(0.8f * t)) }
    }

    // In flight: dashed line back to takeoff, green when it's within glide, red when not
    LaunchedEffect(style, data.takeoffArrival, data.lat, data.lon) {
        val s = style ?: return@LaunchedEffect
        val arr = data.takeoffArrival
        val tLat = data.takeoffLat; val tLon = data.takeoffLon
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_HOME)?.setGeoJson(
            if (arr != null && tLat != null && tLon != null && data.distanceFromTakeoff > 150)
                NavLayers.homeJson(tLat, tLon, data.lat, data.lon, arr >= 0)
            else """{"type":"FeatureCollection","features":[]}""")
    }

    // "Go to" target: green ring + name, dashed green line from the glider
    LaunchedEffect(style, data.goTo, data.lat, data.lon) {
        val s = style ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_GOTO)?.setGeoJson(
            data.goTo?.let { NavLayers.gotoJson(it.name, it.lat, it.lon, data.lat, data.lon, data.hasFix) }
                ?: """{"type":"FeatureCollection","features":[]}""")
    }

    // Zoom in while circling (Zoom only / Bubbles), back to the previous zoom afterwards
    val thermalZoom = thermalMode != "OFF" && data.thermal.thermalling
    var savedZoom by remember { mutableStateOf<Double?>(null) }
    // a turnpoint, the start or goal just tagged: the close view holds until then (ms)
    var taskTagHoldUntil by remember { mutableLongStateOf(0L) }
    // + / − zoom buttons (gloves): while an auto zoom drives the camera (thermal, landing, task, XC) a press shifts
    // that auto zoom by one step (2×), remembered per kind for this session; otherwise it zooms the map itself.
    val zoomOffsets = remember { mutableMapOf<String, Double>() }
    var autoKind by remember { mutableStateOf("") }
    var autoRaw by remember { mutableStateOf<Double?>(null) }

    // ---- Smooth following. GPS fixes come once a second: stepping the camera and the glider to each one
    // made the map jump (worst while thermalling, zoomed in and track-up). Now both glide from where they
    // are to the new fix over that second, redrawn every screen frame, so the glider stays centred.
    val follower = remember { SmoothFollow() }
    // shared with the flying screen, which draws the glider on top of the thermal bubbles and core (GliderOnTop)
    var gliderRot by GliderPose.rot
    // While following, the map's own glider symbol is hidden and the overlay below is drawn instead
    LaunchedEffect(style, follow) {
        style?.getLayer(LAYER_GLIDER)?.setProperties(org.maplibre.android.style.layers.PropertyFactory.visibility(
            if (follow) Property.NONE else Property.VISIBLE))
    }
    LaunchedEffect(map, style, follow) {
        val m = map ?: return@LaunchedEffect
        val s = style ?: return@LaunchedEffect
        if (!follow) return@LaunchedEffect
        while (true) {
            androidx.compose.runtime.withFrameNanos { }
            val p = follower.frame(System.currentTimeMillis())
            if (p == null) {   // nothing moving: don't redraw the map every frame (the compass may still turn the arrow)
                gliderRot = (follower.shownArrow - m.cameraPosition.bearing).toFloat()
                kotlinx.coroutines.delay(40); continue
            }
            val b = if (follower.keepBearing) m.cameraPosition.bearing else p.bearing
            m.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(LatLng(p.lat, p.lon))
                .zoom(p.zoom).bearing(b).build()))
            // The glider sits at the camera centre, drawn over the map in the same frame. (Sending it to the
            // map as GeoJSON goes through a background worker and arrives a frame or two late: it shook.)
            gliderRot = (follower.shownArrow - b).toFloat()
        }
    }

    // Glider arrow: position + heading (heading changes instantly when it comes from the phone compass)
    LaunchedEffect(style, data.lat, data.lon, heading.toInt(), follow) {
        val s = style ?: return@LaunchedEffect
        if (!data.hasFix) return@LaunchedEffect
        follower.arrow = heading
        if (follow) return@LaunchedEffect   // the smooth follower draws it
        s.getSourceAs<GeoJsonSource>(SRC_GLIDER)?.setGeoJson(
            String.format(
                Locale.US,
                """{"type":"Feature","properties":{"b":%.1f},"geometry":{"type":"Point","coordinates":[%.7f,%.7f]}}""",
                heading, data.lon, data.lat,
            )
        )
    }

    // Heading-up while slow: turn the map with the phone, without animation, so it feels instant
    LaunchedEffect(map, heading.toInt(), compassHeading, follow, orientation) {
        val m = map ?: return@LaunchedEffect
        if (follow && compassHeading && orientation == MapOrientation.TRACK_UP) {
            m.moveCamera(CameraUpdateFactory.bearingTo(heading))
        }
    }

    // Camera follow (1 Hz from GPS)
    // Re-center / back in the app: jump to the glider at once instead of gliding over for a second
    var wasFollowing by remember { mutableStateOf(follow) }
    var lastMode by remember { mutableStateOf("") }
    // aircraft conflict: zoom out (never in) so the aircraft is on screen; back to the zoom before once it's over
    val conflictCam by com.skynav.service.FlightRepository.trafficAlert.collectAsStateWithLifecycle()
    var preTrafficZoom by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(style, data.lat, data.lon, data.track, follow, orientation, thermalZoom, thermalZoomScale, landOn, conflictCam?.alert?.distM) {
        val m = map ?: return@LaunchedEffect
        if (style == null || !data.hasFix) return@LaunchedEffect
        val justResumed = follow && !wasFollowing
        wasFollowing = follow
        if (follow) {
            val cur = m.cameraPosition
            // the pilot's +/− shift for the auto zoom in charge, and its hysteresis on the shifted zoom
            fun off(kind: String) = zoomOffsets[kind] ?: 0.0
            fun steady(z: Double, kind: String, tol: Double = 0.3) =
                if (kotlin.math.abs(z + off(kind) - cur.zoom) < tol) cur.zoom - off(kind) else z
            // Task auto-zoom: in flight between turnpoints, keep the next turnpoint on screen: the distance to where
            // you'll touch its cylinder (or cross the start or goal) fills ~40 % of the map height. Between zoom 10.5
            // and 17, so it closes right in as you reach the edge (it stopped at 15, about 500 m out). Once a point is
            // tagged (start crossed, turnpoint, goal) it stays close for 8 s, then eases out to show the next one.
            val nowMs = System.currentTimeMillis()
            if (data.task.justTagged != null) taskTagHoldUntil = nowMs + 8_000
            val taskHold = data.task.active && nowMs < taskTagHoldUntil
            val taskZoom = if (data.phase == com.skynav.core.FlightPhase.FLYING && data.task.active && mapView.height > 0 &&
                (taskHold || (!data.task.goalReached && data.task.distanceToNext > 20))) {
                if (taskHold) steady(16.5, "task")
                else {
                    val fitDp = mapView.height / context.resources.displayMetrics.density * 0.4
                    val d = data.task.distanceToNext.coerceAtLeast(120.0)
                    val z = kotlin.math.log2(40_075_016.0 * kotlin.math.cos(Math.toRadians(data.lat)) * fitDp / (512.0 * d))
                    steady(z.coerceIn(10.5, 17.0), "task")
                }
            } else null
            // XC auto-zoom (no task): by height above ground. ≤ 200 m AGL → 14 (≈ 2.5 km across, pick a
            // field), ≥ 1500 m → 11 (≈ 20 km across, see where you can glide), in between linearly.
            val xcZoom = if (autoZoomXc && taskZoom == null && !data.task.active &&
                data.phase == com.skynav.core.FlightPhase.FLYING) data.agl?.let { agl ->
                val f = ((agl - 200.0) / 1300.0).coerceIn(0.0, 1.0)
                val z = 14.0 - 3.0 * f
                steady(z, "xc")
            } else null
            // Landing zone showing (low): zoom so its outer ring (about height × glide) fills ~70 % of the screen's
            // narrower side, whatever the task or XC zoom wanted: fields, not the next turnpoint 20 km away.
            // Between 13.5 (≈ 3 km across) and 16.5 (a few hundred m), steady within 0.3.
            val landZoom = if (landOn && mapView.width > 0) data.agl?.let { agl ->
                val st = (context.applicationContext as com.skynav.SkyNavApp).settings
                val ld = st.landingGlide.toDouble().takeIf { it >= 2 } ?: st.polar().let { it.trimKmh / 3.6 / it.trimSink }
                val r = (agl.coerceAtLeast(0.0) * ld).coerceAtLeast(150.0)
                val fitDp = minOf(mapView.width, mapView.height) / context.resources.displayMetrics.density * 0.35
                val z = kotlin.math.log2(40_075_016.0 * kotlin.math.cos(Math.toRadians(data.lat)) * fitDp / (512.0 * r))
                steady(z.coerceIn(13.5, 16.5), "land")
            } else null
            val kind = when { thermalZoom -> "thermal"; landZoom != null -> "land"; taskZoom != null -> "task"; xcZoom != null -> "xc"; else -> "" }
            val raw = when {
                thermalZoom -> { if (savedZoom == null) savedZoom = cur.zoom
                    (15.6 + kotlin.math.log2(thermalZoomScale.toDouble().coerceIn(0.5, 4.0))).coerceAtMost(19.0) }
                landZoom != null -> { savedZoom = null; landZoom }
                taskZoom != null -> { savedZoom = null; taskZoom }
                xcZoom != null -> { savedZoom = null; xcZoom }
                else -> null
            }
            autoKind = kind; autoRaw = raw
            val base = when {
                raw != null -> (raw + off(kind)).coerceIn(3.0, 19.0)
                savedZoom != null -> savedZoom!!.also { savedZoom = null }
                cur.zoom < 8 -> 13.0
                // no auto zoom: keep the zoom the camera is easing to (a + / − press), or what the pilot pinched to
                else -> preTrafficZoom ?: (if (justResumed) cur.zoom else follower.targetZoom ?: cur.zoom)
            }
            // aircraft conflict: its distance fits ~42 % of the screen's narrower side (you're in the middle), so it
            // stays on screen as it comes closer; the zoom only goes out for it, and comes back once it's over
            val trafficFit = conflictCam?.takeIf { mapView.width > 0 }?.let { c ->
                val fitDp = minOf(mapView.width, mapView.height) / context.resources.displayMetrics.density * 0.42
                val z = kotlin.math.log2(40_075_016.0 * kotlin.math.cos(Math.toRadians(data.lat)) * fitDp / (512.0 * c.alert.distM.coerceAtLeast(600.0)))
                z.coerceIn(8.5, 17.0)
            }
            val zoom = if (trafficFit != null && trafficFit < base) {
                if (preTrafficZoom == null) preTrafficZoom = base
                trafficFit.let { if (kotlin.math.abs(it - cur.zoom) < 0.2) cur.zoom else it }
            } else { if (trafficFit == null) preTrafficZoom = null; base }
            val bearing = when {
                orientation == MapOrientation.NORTH_UP -> 0.0
                compassHeading -> cur.bearing        // the compass effect above handles rotation
                else -> heading      // GPS track (the last real one while standing still)
            }
            val target = CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder().target(LatLng(data.lat, data.lon)).zoom(zoom).bearing(bearing).build()
            )
            // Re-center: straight to the glider, no animation; normal following glides smoothly (frame by frame)
            // north up ↔ heading up (or the compass taking over when slow): turn the map at once
            val mode = "$orientation/$compassHeading"
            if (lastMode.isNotEmpty() && mode != lastMode) follower.quickTurn()
            lastMode = mode
            follower.keepBearing = orientation != MapOrientation.NORTH_UP && compassHeading
            if (justResumed) { m.cancelTransitions(); m.moveCamera(target); follower.jump(data.lat, data.lon, zoom, bearing) }
            else follower.to(data.lat, data.lon, zoom, bearing, System.currentTimeMillis(),
                fix = data.timeMs, speed = data.groundSpeed, track = if (compassHeading) data.track else heading,
                trackUp = orientation == MapOrientation.TRACK_UP && !compassHeading, fromCompass = compassHeading)
        }
    }

    // + / − buttons
    val nudgeTick by MapZoomNudge.tick
    LaunchedEffect(nudgeTick) {
        val m = map ?: return@LaunchedEffect
        val d = MapZoomNudge.take(); if (d == 0.0) return@LaunchedEffect
        val raw = autoRaw
        if (follow && data.hasFix) {
            if (autoKind.isNotEmpty() && raw != null) {
                val o = ((zoomOffsets[autoKind] ?: 0.0) + d).coerceIn(-4.0, 4.0)
                zoomOffsets[autoKind] = o
                follower.setZoom((raw + o).coerceIn(3.0, 19.0))
            } else follower.setZoom(((follower.targetZoom ?: m.cameraPosition.zoom) + d).coerceIn(3.0, 19.0))
        } else m.animateCamera(CameraUpdateFactory.zoomBy(d), 250)
    }

    // ---- Phase 2 layers. Airspace & waypoints refresh when the pilot moves ~20 km (cheap).
    val areaKey = (data.lat * 5).toInt() to (data.lon * 5).toInt()
    // the airspace within 150 km of what the map shows (the pilot, or wherever it was panned to), and only the classes
    // chosen in Settings → Airspace warnings: what's shown is what warns
    val airCentre = center ?: LatLng(0.0, 0.0)
    val airKey = (airCentre.latitude * 5).toInt() to (airCentre.longitude * 5).toInt()
    val airClasses = (context.applicationContext as com.skynav.SkyNavApp).settings.airspaceClasses
    LaunchedEffect(style, airspace, airKey, airClasses) {
        val s = style ?: return@LaunchedEffect
        val json = if (center != null) NavLayers.airspaceJson(airspace, airCentre.latitude, airCentre.longitude, classes = airClasses)
            else NavLayers.airspaceJson(airspace, 0.0, 0.0, radiusM = 1e9, classes = airClasses)
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_AIR)?.setGeoJson(json)
    }
    LaunchedEffect(style, waypoints, areaKey) {
        val s = style ?: return@LaunchedEffect
        val (lat, lon) = if (data.hasFix) data.lat to data.lon else 0.0 to 0.0
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_WPT)?.setGeoJson(NavLayers.waypointsJson(waypoints, lat, lon))
    }
    // Start window for the start cylinder band (OPEN from the start gate until the deadline), from the clock
    var startOpen by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(task, data.task.started) {
        while (true) {
            startOpen = if (task == null || task.sssIndex < 0 || data.task.started) null
                else task.startWindowOpen(com.skynav.core.TaskClock.secOfDay())
            kotlinx.coroutines.delay(1_000)
        }
    }
    LaunchedEffect(style, task, startOpen) {
        val s = style ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_START)?.setGeoJson(NavLayers.startJson(task, startOpen))
    }
    LaunchedEffect(style, task, data.task.nextIndex, data.task.goalReached, data.task.skipped) {
        val s = style ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_CYL)?.setGeoJson(NavLayers.cylindersJson(task, data.task))
    }
    // In flight the blue route is the rest of the task from the next cylinder, optimised from where you are (so it
    // follows how you actually flew it), redrawn with every fix
    val routeAhead = data.task.route.takeIf { data.task.active && data.hasFix && !data.task.goalReached &&
        data.phase == com.skynav.core.FlightPhase.FLYING }
    // (every new fix: near a cylinder the touch point, and so the rest of the route, moves a lot with a few metres)
    LaunchedEffect(style, task, data.task.nextIndex, routeAhead) {
        val s = style ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_ROUTE)?.setGeoJson(NavLayers.routeJson(task, routeAhead))
    }
    LaunchedEffect(style, data.task.route, data.lat, data.lon) {
        val s = style ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_NEXT)?.setGeoJson(
            NavLayers.nextLegJson(data.task, data.lat.takeIf { data.hasFix }, data.lon.takeIf { data.hasFix })
        )
    }

    // Map labels follow Settings → Display & units → Text size
    LaunchedEffect(style, com.skynav.ui.Sky.labelScale) {
        val s = style ?: return@LaunchedEffect
        NavLayers.SCALED_LABELS.forEach { (id, base) -> s.getLayer(id)?.setProperties(PropertyFactory.textSize(base * com.skynav.ui.Sky.labelScale)) }
    }

    // Golden thermal dots drawn where the core is at your height: the column leans with the wind (reporter's wind
    // back down to the trigger, today's wind up to you). Redrawn every 25 m of height or when the wind changes.
    val thAltStep = if (data.hasFix) (data.altitude / 25).toInt() else Int.MIN_VALUE
    val thWindKey = data.wind?.let { (it.east * 2).toInt() * 1000 + (it.north * 2).toInt() }
    LaunchedEffect(style, liveThermals, thAltStep, thWindKey) {
        val s = style ?: return@LaunchedEffect
        val terrain = (context.applicationContext as com.skynav.SkyNavApp).terrain
        val at = if (data.hasFix) liveThermals.map { t ->
            com.skynav.core.LiveThermals.coreAt(t, terrain.at(t.lat, t.lon), data.wind, data.altitude)
                ?.takeIf { it.shift > 0 }?.let { it.lat to it.lon } } else null
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_LIVE_TH)?.setGeoJson(NavLayers.liveThermalsJson(liveThermals, at))
        val trig = liveThermals.map { t -> com.skynav.core.LiveThermals.trigger(t, terrain.at(t.lat, t.lon)) }
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_LIVE_TRIG)?.setGeoJson(NavLayers.triggersJson(liveThermals, trig, at))
        // the same height by height: the forecast wind at each height, at the time the thermal was reported
        val nowMs = System.currentTimeMillis()
        val trig2 = liveThermals.map { t ->
            val when0 = nowMs - t.ageS * 1000
            com.skynav.core.LiveThermals.triggerByHeight(t, terrain.at(t.lat, t.lon), { h ->
                com.skynav.data.ForecastStore.now(t.lat, t.lon, h, when0)?.let { f ->
                    val kmh = f.windKmh; val from = f.windFrom
                    if (kmh == null || from == null) null
                    else com.skynav.core.Wind(-kmh / 3.6 * kotlin.math.sin(Math.toRadians(from)), -kmh / 3.6 * kotlin.math.cos(Math.toRadians(from)), 2)
                } }) }
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_LIVE_TRIG2)?.setGeoJson(NavLayers.triggersJson(liveThermals, trig2, at))
    }

    val allBuddies by com.skynav.service.FlightRepository.buddies.collectAsStateWithLifecycle()
    val buddyFilter by com.skynav.service.FlightRepository.buddyFilter.collectAsStateWithLifecycle()
    // only the pilots ticked in "SkyNav Buddies" when that is chosen; the one you're going to always shows
    val buddies = NavLayers.visibleBuddies(allBuddies, buddyFilter)
    LaunchedEffect(style, buddies, buddyFilter) {
        val s = style ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_BUDDIES)?.setGeoJson(NavLayers.buddiesJson(buddies, buddyFilter))
    }

    // Other Pilots (OGN): positions over 3 min old are already dropped by the server, as for buddies
    val others by com.skynav.service.FlightRepository.others.collectAsStateWithLifecycle()
    LaunchedEffect(style, others, buddyFilter) {
        val s = style ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_OTHERS)?.setGeoJson(NavLayers.othersJson(others, buddyFilter))
    }

    // Air traffic (ADS-B), labelled with its height relative to you
    val traffic by com.skynav.service.FlightRepository.traffic.collectAsStateWithLifecycle()
    // every aircraft and the flight alert line are drawn where it is now (its last position moved on along its
    // track at its speed), redrawn every second between updates, so the symbol and the line's end stay together
    var trafficTick by remember { mutableStateOf(0L) }
    LaunchedEffect(traffic.isNotEmpty()) {
        while (traffic.isNotEmpty()) { kotlinx.coroutines.delay(1000); trafficTick++ }
    }
    LaunchedEffect(style, traffic, trafficTick, (data.altitude / 20).toInt()) {
        val s = style ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_TRAFFIC)?.setGeoJson(NavLayers.trafficJson(traffic, data.lat, data.lon, data.altitude))
    }

    // flight alert: dashed line from you to that aircraft (where it is now)
    val flightNear by com.skynav.service.FlightRepository.flightNear.collectAsStateWithLifecycle()
    LaunchedEffect(style, flightNear, trafficTick, data.lat, data.lon) {
        val s = style ?: return@LaunchedEffect
        // the same aircraft from the latest list (the alert may hold an older copy)
        val a = flightNear?.let { n -> traffic.firstOrNull { it.id == n.t.id }?.let { n.copy(t = it) } ?: n }
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_TRAFFIC_LINE)?.setGeoJson(if (a == null || !data.hasFix) """{"type":"FeatureCollection","features":[]}"""
            else com.skynav.core.TrafficAlert.movedOn(a.t).let { (la, lo) ->
                String.format(java.util.Locale.US, """{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[[%.6f,%.6f],[%.6f,%.6f]]}}""",
                    data.lon, data.lat, lo, la) })
    }

    // aircraft conflict (red / amber): zone, its path relative to you, the part inside the zone, bold line and ring
    val conflict by com.skynav.service.FlightRepository.trafficAlert.collectAsStateWithLifecycle()
    LaunchedEffect(style, conflict, trafficTick, data.lat, data.lon) {
        val s = style ?: return@LaunchedEffect
        val c = conflict
        val t = c?.let { k -> traffic.firstOrNull { it.id == k.alert.t.id } ?: k.alert.t }
        val (la, lo) = t?.let { com.skynav.core.TrafficAlert.movedOn(it) } ?: (0.0 to 0.0)
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_CONFLICT)?.setGeoJson(
            NavLayers.conflictJson(if (data.hasFix) c else null, data.lat, data.lon, la, lo))
    }

    val offlineAreas by OfflineMaps.areas.collectAsStateWithLifecycle()
    LaunchedEffect(style, offlineAreas, packs) {
        val s = style ?: return@LaunchedEffect
        val all = offlineAreas + packs.map { OfflineAreaInfo(-1, it.name + " (pack)", it.box, 0, it.bytes, true, 100) }
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_OFFLINE)?.setGeoJson(NavLayers.offlineJson(all))
    }

    LaunchedEffect(style, data.fai.sectors, data.fai.rings, data.fai.active, data.fai.best, data.fai.candidate) {
        val s = style ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>(NavLayers.SRC_FAI)?.setGeoJson(NavLayers.faiJson(data.fai))
    }

    // Layer switches from the Map layers panel
    LaunchedEffect(style, layers, demoOn) {
        val s = style ?: return@LaunchedEffect
        fun vis(on: Boolean, vararg ids: String) = ids.forEach { id ->
            s.getLayer(id)?.setProperties(visibility(if (on) Property.VISIBLE else Property.NONE))
        }
        vis(layers.airspace, "air-fill", "air-line")
        vis(layers.waypoints, "wpt-dot", "wpt-label")
        vis(layers.task, "cyl-fill", "cyl-line", "start-band", "start-label", "route-line", "next-line")
        vis(layers.track, LAYER_TRACK)
        vis(layers.fai, "fai-fill", "fai-line", "fai-ring", "fai-ring-label", "fai-best", "fai-cand", "fai-close")
        vis(layers.buddies, "buddy-dot")
        vis(layers.others, "other-dot", "other-label")
        vis(layers.traffic, "traffic-icon", "traffic-label", "traffic-line",
            "conflict-zone", "conflict-zone-line", "conflict-path", "conflict-cross", "conflict-line", "conflict-ring")
        vis(false, "buddy-label")   // names are drawn over the compass ring instead (BuddyOverlay)
        vis(layers.liveThermals, "lth-dot")
        vis(layers.liveThermals && layers.triggers, "lth-trig", "lth-trig-line")
        vis(layers.liveThermals && layers.triggersByHeight, "lth-trig2", "lth-trig2-line")
        vis(layers.offline, "offline-line", "offline-label")
    }

    // Track: rebuilt every 2nd point (~2 s) – cheap even for long flights
    LaunchedEffect(style, track.size / 2, track.isEmpty()) {
        val s = style ?: return@LaunchedEffect
        s.getSourceAs<GeoJsonSource>(SRC_TRACK)?.setGeoJson(trackGeoJson(track))
    }

    androidx.compose.foundation.layout.Box(modifier) {
        AndroidView(factory = { mapView }, modifier = Modifier.matchParentSize())
        // while following, the glider itself is drawn by the flying screen (GliderOnTop), above the bubbles and core
    }
}

/** Lift colour scale, max sink → max lift: blue, light blue, green, yellow, orange, red (SeeYou-like). */
val LIFT_COLORS = intArrayOf(
    0xFF1E50FF.toInt(), 0xFF2EB4FF.toInt(), 0xFF2FCB5C.toInt(), 0xFFFFE135.toInt(), 0xFFFF9A1F.toInt(), 0xFFE8231A.toInt(),
)

private const val SRC_TRACK = "track"
private const val SRC_BUBBLES = "bubbles"
private const val SRC_CORE = "thermal-core"
private const val SRC_DEM = "dem"
private const val LAYER_HILLSHADE = "hillshade"
private const val LAYER_RELIEF = "color-relief"
private const val SRC_GLIDER = "glider"
private const val LAYER_TRACK = "track-line"
private const val LAYER_GLIDER = "glider-icon"

/**
 * Elevation colours (hypsometric tint) like SeeYou Navigator: green valleys, pale yellow
 * mid-slopes, tan high ground, light grey/white peaks. Tuned so 500–1500 m terrain (Western
 * Ghats, most Indian and Alpine foothill sites) gets clearly different colours.
 */
private const val RELIEF_COLORS = """
["interpolate",["linear"],["elevation"],
  0,"#f3f3f0", 100,"#e2eed8", 250,"#bcdda3", 450,"#99cd7d", 600,"#acd77f", 750,"#d0e27a",
  900,"#ece873", 1050,"#f5dd62", 1200,"#ecc456", 1350,"#d8a34b", 1500,"#bb8644", 1800,"#9f7856",
  2300,"#b6a697", 3200,"#ddd8d3", 4500,"#ffffff"]
"""

/**
 * Height colours + soft multi-directional shaded relief, inserted under water, roads, contour
 * lines and labels so the base map stays crisp on top. Computed on the phone from free
 * elevation tiles, so it costs nothing per user.
 */
private fun addRelief(s: Style, tint: Boolean) {
    val tiles = TileSet("2.2.0", DEM_TILES).apply {
        encoding = "terrarium"
        maxZoom = 15f
        attribution = "Elevation: Mapzen terrain tiles (AWS Open Data)"
    }
    s.addSource(RasterDemSource(SRC_DEM, tiles, 256))
    // Put relief just under the first water/road/contour/label layer of whatever base style is loaded
    val below = s.layers.firstOrNull { l ->
        val id = l.id.lowercase()
        l is SymbolLayer || "water" in id || "contour" in id || "road" in id || "highway" in id
    }?.id
    fun add(layer: org.maplibre.android.style.layers.Layer) =
        if (below != null) s.addLayerBelow(layer, below) else s.addLayer(layer)

    if (tint) {
        add(
            ColorReliefLayer(LAYER_RELIEF, SRC_DEM).withProperties(
                colorReliefColor(Expression.raw(RELIEF_COLORS)),
                colorReliefOpacity(0.85f),
            )
        )
    }
    add(
        HillshadeLayer(LAYER_HILLSHADE, SRC_DEM).withProperties(
            hillshadeMethod(Property.HILLSHADE_METHOD_MULTIDIRECTIONAL),
            hillshadeExaggeration(0.7f),
            hillshadeShadowColor(arrayOf("#2a2418")),
            hillshadeHighlightColor(arrayOf("rgba(255, 246, 225, 0.35)")),
            hillshadeAccentColor(0xFF6B6B6B.toInt()),
        )
    )
}

/** Our own layers on top of any base map: climb-coloured track and the glider icon. */
private fun addOverlays(s: Style) {
    NavLayers.add(s) // airspace, task, waypoints – below the track and glider
    s.addImage("glider", gliderBitmap(android.content.res.Resources.getSystem().displayMetrics))
    s.addSource(GeoJsonSource(SRC_TRACK))
    s.addSource(GeoJsonSource(SRC_GLIDER))
    // Track coloured by climb rate: blue sink → grey → green → yellow → red strong climb
    s.addLayer(
        LineLayer(LAYER_TRACK, SRC_TRACK).withProperties(
            lineWidth(5f),
            lineCap(Property.LINE_CAP_ROUND),
            lineJoin(Property.LINE_JOIN_ROUND),
            lineColor(
                interpolate(
                    linear(), get("v"),
                    stop(-3, color(LIFT_COLORS[0])),
                    stop(-1.5, color(LIFT_COLORS[1])),
                    stop(0, color(LIFT_COLORS[2])),
                    stop(1, color(LIFT_COLORS[3])),
                    stop(2, color(LIFT_COLORS[4])),
                    stop(3.5, color(LIFT_COLORS[5])),
                )
            ),
        )
    )
    // Thermal bubbles (shown while circling): bigger and redder where the lift was stronger
    s.addSource(GeoJsonSource(SRC_BUBBLES))
    s.addLayer(
        CircleLayer("bubbles", SRC_BUBBLES).withProperties(
            circleRadius(Expression.raw("""["interpolate",["linear"],["get","v"],-2,3,0,4,1,6,2.5,10,4,14]""")),
            circleColor(
                interpolate(
                    linear(), get("v"),
                    stop(-3, color(LIFT_COLORS[0])), stop(-1.5, color(LIFT_COLORS[1])), stop(0, color(LIFT_COLORS[2])),
                    stop(1, color(LIFT_COLORS[3])), stop(2, color(LIFT_COLORS[4])), stop(3.5, color(LIFT_COLORS[5])),
                )
            ),
            circleStrokeColor(0xFF3A2A00.toInt()), circleStrokeWidth(1.2f), circleOpacity(0.92f),
        )
    )
    // Thermal core target (above the bubbles, below the glider)
    s.addSource(GeoJsonSource(SRC_CORE))
    s.addLayer(LineLayer("core-line", SRC_CORE).withFilter(Expression.raw("""["==",["get","k"],"ln"]""")).withProperties(
        PropertyFactory.lineColor("#b4119b"), PropertyFactory.lineWidth(3f), PropertyFactory.lineDasharray(arrayOf(2f, 1.5f))))
    s.addLayer(CircleLayer("core-ring", SRC_CORE).withFilter(Expression.raw("""["==",["get","k"],"pt"]""")).withProperties(
        PropertyFactory.circleRadius(14f), PropertyFactory.circleColor("#b4119b"), PropertyFactory.circleOpacity(0.15f),
        PropertyFactory.circleStrokeColor("#b4119b"), PropertyFactory.circleStrokeWidth(4f)))
    s.addLayer(SymbolLayer("core-label", SRC_CORE).withFilter(Expression.raw("""["==",["get","k"],"pt"]""")).withProperties(
        PropertyFactory.textField(get("label")), PropertyFactory.textFont(arrayOf("Noto Sans Bold")), PropertyFactory.textSize(15f),
        PropertyFactory.textColor("#6d0a5e"), PropertyFactory.textHaloColor("#ffffff"), PropertyFactory.textHaloWidth(2.5f),
        PropertyFactory.textOffset(arrayOf(0f, 1.6f)), PropertyFactory.textAllowOverlap(true)))
    s.addLayer(
        SymbolLayer(LAYER_GLIDER, SRC_GLIDER).withProperties(
            iconImage("glider"),
            iconRotate(get("b")),
            iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            iconAllowOverlap(true),
            iconIgnorePlacement(true),
        )
    )
}

/** One LineString feature per segment so each can carry its own climb value. */
private fun trackGeoJson(track: List<TrackPoint>): String {
    val sb = StringBuilder(track.size * 90 + 64)
    sb.append("""{"type":"FeatureCollection","features":[""")
    for (i in 1 until track.size) {
        val a = track[i - 1]; val b = track[i]
        if (i > 1) sb.append(',')
        sb.append("""{"type":"Feature","properties":{"v":""")
            .append(String.format(Locale.US, "%.1f", b.vario))
            .append("""},"geometry":{"type":"LineString","coordinates":[[""")
            .append(String.format(Locale.US, "%.6f,%.6f],[%.6f,%.6f", a.lon, a.lat, b.lon, b.lat))
            .append("]]}}")
    }
    sb.append("]}")
    return sb.toString()
}

/** Glider arrow drawn in code (no image assets needed). */
/** The glider symbol, always 30 dp on screen whatever the display density (phone or tablet). */
internal fun gliderBitmap(dm: android.util.DisplayMetrics): Bitmap {
    val size = 96
    val px = (30 * dm.density).toInt().coerceAtLeast(24)
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    bmp.density = dm.densityDpi   // so MapLibre shows it at px / density = 30 dp
    val c = Canvas(bmp)
    c.scale(px / size.toFloat(), px / size.toFloat())   // draw in the original 96-unit design
    val path = Path().apply {
        moveTo(48f, 6f); lineTo(84f, 84f); lineTo(48f, 66f); lineTo(12f, 84f); close()
    }
    // Blue arrow with a white edge, like SeeYou Navigator's glider symbol
    c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 12f; strokeJoin = Paint.Join.ROUND })
    c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1F4FD1.toInt(); style = Paint.Style.FILL })
    return bmp
}

/** Newest cached fix from any provider (GPS, network, passive); null without permission or history. Instant, no GPS needed. */
@android.annotation.SuppressLint("MissingPermission")
internal fun lastKnownLocation(ctx: android.content.Context): LatLng? {
    val fine = ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
    val coarse = ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
    if (!fine && !coarse) return null
    val lm = ctx.getSystemService(android.location.LocationManager::class.java) ?: return null
    return runCatching {
        lm.getProviders(false).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }?.let { LatLng(it.latitude, it.longitude) }
    }.getOrNull()
}

private fun kk7Alpha(l: com.skynav.core.Kk7.Layer, o: Float): Float =
    (if (l == com.skynav.core.Kk7.Layer.THERMALS) o else o * 0.875f).coerceIn(0.05f, 1f)


/**
 * Camera and glider between GPS fixes, redrawn every screen frame.
 *
 * Fixes come about once a second, and not exactly on time. Gliding from fix to fix (the old way) made the
 * map speed up, stop and restart at every fix, which shows as a jerk even in straight flight. Now the
 * glider is carried forward from the last fix at its ground speed, along its current turn (so circling
 * stays a circle), exactly like a dead-reckoning plot. When the next fix arrives, the small difference
 * between where we drew it and where it really is is eased out over two seconds instead of snapping.
 */
class SmoothFollow {
    data class P(val lat: Double, val lon: Double, val zoom: Double, val bearing: Double)
    @Volatile var arrow = 0.0
    @Volatile var keepBearing = false

    private var have = false
    private var fLat = 0.0; private var fLon = 0.0; private var fT = 0L; private var fixId = Long.MIN_VALUE
    private var spd = 0.0; private var trk = 0.0; private var omega = 0.0        // m/s, °, °/s
    private var bearingT = 0.0; private var bearingIsTrack = false; private var compass = false
    private var zoomT = 0.0; private var z = 0.0; private var lastFrame = 0L
    private var eLat = 0.0; private var eLon = 0.0; private var eB = 0.0; private var eA = 0.0; private var eT = 0L
    /** Bearing difference fades on its own clock: quickly (0.35 s) when the pilot switches north-up / track-up. */
    private var eBT = 0L; private var bDur = 2000.0
    private var quickNext = false
    /** The pilot switched north up / heading up: the next bearing change turns the map at once. */
    fun quickTurn() { quickNext = true }
    private var idleDrawn = false
    /** Arrow heading as drawn on the map now (°, true north). */
    var shownArrow = 0.0; private set

    private fun wrap(d: Double) = ((d % 360.0) + 540.0) % 360.0 - 180.0

    /** The zoom being eased to (null before the first fix). */
    val targetZoom: Double? get() = if (have) zoomT else null
    /** Zoom buttons: ease to a new zoom without touching position or bearing. */
    fun setZoom(zoom: Double) { if (!have) return; zoomT = zoom; idleDrawn = false }

    /** Re-center: no smoothing, straight there. */
    fun jump(lat: Double, lon: Double, zoom: Double, bearing: Double) {
        fLat = lat; fLon = lon; fT = System.currentTimeMillis(); spd = 0.0; omega = 0.0
        bearingT = bearing; bearingIsTrack = false; zoomT = zoom; z = zoom
        eLat = 0.0; eLon = 0.0; eB = 0.0; eA = 0.0; have = true; idleDrawn = false
    }

    /**
     * A new target. [fix] identifies the GPS fix (its time): calls with the same fix only change zoom or
     * bearing (zoom steps while circling, orientation switched) without restarting the prediction.
     */
    fun to(lat: Double, lon: Double, zoom: Double, bearing: Double, now: Long,
           fix: Long = now, speed: Double = 0.0, track: Double = bearing,
           trackUp: Boolean = false, fromCompass: Boolean = false) {
        if (!have) { jump(lat, lon, zoom, bearing) }
        val old = predict(now)
        val oldArrow = shownArrow
        zoomT = zoom; compass = fromCompass
        if (fix != fixId) {
            val dt = (now - fT) / 1000.0
            // turn rate from the change of track between fixes (circling ≈ 10–30 °/s)
            omega = if (fixId != Long.MIN_VALUE && dt in 0.3..3.0 && speed > 3.0 && spd > 3.0)
                (omega * 0.4 + 0.6 * (wrap(track - trk) / dt)).coerceIn(-45.0, 45.0) else 0.0
            fixId = fix; fLat = lat; fLon = lon; fT = now; spd = speed; trk = track
        }
        // the map orientation was switched (north up ↔ track up): turn there quickly, not over 2 s
        val switched = quickNext || trackUp != bearingIsTrack || kotlin.math.abs(wrap(bearing - bearingT)) > 45
        quickNext = false
        bearingT = bearing; bearingIsTrack = trackUp
        // keep what is on screen where it is; fade the difference out
        eLat = 0.0; eLon = 0.0; eB = 0.0
        val new = predict(now)
        val far = kotlin.math.abs(old.lat - new.lat) * 111_320 > 400 || kotlin.math.abs(old.lon - new.lon) * 111_320 *
            kotlin.math.cos(Math.toRadians(lat)) > 400
        if (far) { eLat = 0.0; eLon = 0.0; eB = 0.0; eA = 0.0 }
        else { eLat = old.lat - new.lat; eLon = old.lon - new.lon; eB = wrap(old.bearing - new.bearing); eA = wrap(oldArrow - arrowAt(now, 0.0)) }
        eT = now; eBT = now; bDur = if (switched) 200.0 else 2000.0; idleDrawn = false
    }

    private fun ahead(now: Long) = ((now - fT) / 1000.0).coerceIn(0.0, 1.6)   // a late fix: carry on a bit, then hold
    private fun fade(now: Long) = ((now - eT) / 2000.0).coerceIn(0.0, 1.0).let { 1 - it * it * (3 - 2 * it) }   // eased, no kick

    private fun arrowAt(now: Long, err: Double) = if (compass) arrow
        else (trk + omega * ahead(now) + err + 360.0) % 360.0

    /** Where the glider and camera are now, before the fix error fades (no side effects). */
    private fun predict(now: Long): P {
        val tau = ahead(now)
        val h0 = Math.toRadians(trk); val w = Math.toRadians(omega)
        val (north, east) = if (spd < 0.5) 0.0 to 0.0
            else if (kotlin.math.abs(w) < 0.004) spd * tau * kotlin.math.cos(h0) to spd * tau * kotlin.math.sin(h0)
            else (spd / w * (kotlin.math.sin(h0 + w * tau) - kotlin.math.sin(h0))) to (spd / w * (kotlin.math.cos(h0) - kotlin.math.cos(h0 + w * tau)))
        val k = fade(now)
        val lat = fLat + north / 111_320.0 + eLat * k
        val lon = fLon + east / (111_320.0 * kotlin.math.cos(Math.toRadians(fLat))) + eLon * k
        val kb = ((now - eBT) / bDur).coerceIn(0.0, 1.0).let { 1 - it * it * (3 - 2 * it) }
        val b = (bearingT + (if (bearingIsTrack) omega * tau else 0.0) + eB * kb + 360.0) % 360.0
        return P(lat, lon, z, b)
    }

    /** Where to draw now; null when nothing is moving and it has been drawn (saves battery). */
    fun frame(now: Long): P? {
        if (!have) return null
        val dt = (now - lastFrame).coerceIn(0L, 100L); lastFrame = now
        z += (zoomT - z) * (1 - kotlin.math.exp(-dt / 350.0))
        val k = fade(now)
        shownArrow = arrowAt(now, eA * k)
        val still = spd < 0.5 && k < 0.01 && kotlin.math.abs(zoomT - z) < 0.003
        if (still) { if (idleDrawn) return null; idleDrawn = true; z = zoomT }
        return predict(now)
    }
}

/** On a hill: no landing zone, zoom to fields or satellite-when-low (worked out in FlightMap, read by FlyScreen too). */
object LandingHills { val on = androidx.compose.runtime.mutableStateOf(false) }

/** + / − zoom button presses, from the flying screen to the map (one step = 2×). */
object MapZoomNudge {
    val tick = androidx.compose.runtime.mutableIntStateOf(0)
    private var pending = 0.0
    fun nudge(d: Double) { synchronized(this) { pending += d }; tick.intValue++ }
    fun take(): Double = synchronized(this) { pending.also { pending = 0.0 } }
}

/** The glider's turn on screen while following (set every frame by FlightMap, drawn by [GliderOnTop]). */
internal object GliderPose { val rot = androidx.compose.runtime.mutableFloatStateOf(0f) }

/**
 * The glider at the middle of the screen (where the camera is), turned to its heading. Drawn by the flying screen
 * after the thermal bubbles, the core disc and the compass ring's heading line, so it's never hidden under them.
 * Only the drawing reads the turn, so only this canvas redraws each frame.
 */
@androidx.compose.runtime.Composable
internal fun GliderOnTop(modifier: Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val img = remember { gliderBitmap(ctx.resources.displayMetrics).asImageBitmap() }
    androidx.compose.foundation.Canvas(modifier) {
        val mid = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
        rotate(degrees = GliderPose.rot.floatValue, pivot = mid) {
            drawImage(image = img, topLeft = androidx.compose.ui.geometry.Offset(size.width / 2f - img.width / 2f, size.height / 2f - img.height / 2f))
        }
    }
}


/** The landing zone's touchdown dot is on the map: the wind arrow and speed on the compass ring fade so it shows. */
object LandingSpot { val shown = androidx.compose.runtime.mutableStateOf(false) }
