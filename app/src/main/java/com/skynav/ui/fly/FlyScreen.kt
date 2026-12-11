package com.skynav.ui.fly

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skynav.SkyNavApp
import com.skynav.ble.BtStatus
import com.skynav.ble.ExternalVario
import com.skynav.core.FlightData
import com.skynav.core.FlightPhase
import com.skynav.service.FlightRepository
import com.skynav.service.FlightService
import com.skynav.service.PreviewGps
import com.skynav.ui.Fmt
import com.skynav.ui.OutlinedText
import com.skynav.ui.Sky
import kotlinx.coroutines.launch
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap

/**
 * The flying screen, laid out like SeeYou Navigator:
 *  - full-screen map with a compass ring around the glider,
 *  - a slim top bar (menu, status, sunlight, map layers) and a compass needle that toggles
 *    north-up / heading-up,
 *  - free-floating instrument tiles over the map (◀ ▶ pages, long-press to edit),
 *  - a small control bar at the bottom.
 */
@Composable
fun FlyScreen(
    onStart: () -> Unit,
    onOpenFlights: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTask: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenOffline: () -> Unit,
    onOpenHelp: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as SkyNavApp
    val settings = app.settings
    val data by FlightRepository.data.collectAsStateWithLifecycle()
    val track by FlightRepository.track.collectAsStateWithLifecycle()
    val allB by FlightRepository.buddies.collectAsStateWithLifecycle()
    val bf by FlightRepository.buddyFilter.collectAsStateWithLifecycle()
    val running by FlightRepository.running.collectAsStateWithLifecycle()
    val demo by FlightRepository.demo.collectAsStateWithLifecycle()
    val hasBaro by FlightRepository.hasBarometer.collectAsStateWithLifecycle()
    val bt by ExternalVario.state.collectAsStateWithLifecycle()
    val task by app.nav.task.collectAsStateWithLifecycle()
    val airspace by app.nav.airspace.collectAsStateWithLifecycle()
    val waypoints by app.nav.waypoints.collectAsStateWithLifecycle()

    var follow by remember { mutableStateOf(true) }
    // In flight, a pinch or drag pauses following and auto-zoom; it comes back by itself 10 s after
    // the last touch (like SeeYou). On the ground the map stays where you put it (planning).
    var lastGestureMs by remember { mutableLongStateOf(0L) }
    val flyingNow = data.phase == com.skynav.core.FlightPhase.FLYING
    LaunchedEffect(follow, lastGestureMs, flyingNow) {
        if (!follow && flyingNow && lastGestureMs > 0) {
            kotlinx.coroutines.delay(10_000)
            follow = true
        }
    }
    // Coming back to SkyNav in flight (from another app, the notification shade): follow the glider again.
    // On the ground the map stays where you left it (planning); Re-center brings it back at once.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME &&
                FlightRepository.data.value.phase == com.skynav.core.FlightPhase.FLYING) follow = true
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    var orientation by remember {
        mutableStateOf(if (settings.northUp) MapOrientation.NORTH_UP else MapOrientation.TRACK_UP)
    }
    val maptilerKey = remember { settings.maptilerKey }
    var mapType by remember {
        val saved = runCatching { MapType.valueOf(settings.mapType) }.getOrNull()
        mutableStateOf(saved?.takeIf { !it.needsMaptilerKey || maptilerKey.isNotBlank() } ?: MapType.SKYNAV)
    }
    var layers by remember { mutableStateOf(settings.layerVisibility) }
    // Landing: the map turns to satellite below the landing zone height (Flying Assistance → Satellite map when
    // low), back 50 m higher or once landed. Only with a MapTiler key, and with signal or a saved satellite area here.
    val landSat = rememberLandingSatellite(data, settings, maptilerKey, layers.landing)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    // Camera moves (every screen frame while following): only the small overlays that read this redraw,
    // never the whole fly screen – recomposing everything 60×/s starved the map's own drawing (it froze, then jumped)
    val cameraTick = remember { mutableIntStateOf(0) }
    val offlineJobs by OfflineMaps.jobs.collectAsStateWithLifecycle()
    var picked by remember { mutableStateOf<PickedPoint?>(null) }
    var kk7Season by remember { mutableStateOf(settings.kk7Season) }
    var kk7Time by remember { mutableStateOf(settings.kk7Time) }
    // "Auto" follows the clock: re-check every 10 minutes
    var tenMin by remember { mutableStateOf(System.currentTimeMillis() / 600_000) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(60_000); tenMin = System.currentTimeMillis() / 600_000 } }
    var gotoList by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }
    var calibOpen by remember { mutableStateOf(false) }
    var readoutPick by remember { mutableStateOf(false) }
    var fcInfo by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var pilotsOpen by remember { mutableStateOf(false) }
    var buddyTapped by remember { mutableStateOf<String?>(null) }
    var airTapped by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    airTapped?.let { (la, lo) -> AirspaceInfoDialog(airspace, la, lo, settings.airspaceClasses) { airTapped = null } }
    // which pilots nearby to show (saved in Settings), shared with the map and the flight service
    LaunchedEffect(Unit) {
        FlightRepository.setBuddyFilter(FlightRepository.buddyFilter.value.copy(onlyChosen = settings.buddyOnlyChosen, chosen = settings.buddyChosen,
            showAlt = settings.buddyShowAlt, showVario = settings.buddyShowVario))
    }
    var showLayers by remember { mutableStateOf(false) }
    var selectTask by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    fun startDemo() {
        if (!running) { onStart(); android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ FlightService.send(ctx, FlightService.ACTION_DEMO) }, 800) }
        else FlightService.send(ctx, FlightService.ACTION_DEMO)
    }
    // Requests from Settings / Help (edit layout, turn GPS off, demo flight)
    val request by FlyRequest.pending.collectAsStateWithLifecycle()
    LaunchedEffect(request) {
        when (request) {
            FlyRequest.EDIT_LAYOUT -> editing = true
            FlyRequest.STOP_GPS -> if (running && data.phase != FlightPhase.FLYING) confirmStop = true
            FlyRequest.DEMO -> if (demo) FlightService.send(ctx, FlightService.ACTION_DEMO_STOP)
                else if (data.phase != FlightPhase.FLYING) startDemo()
            FlyRequest.CALIBRATE -> calibOpen = true
            FlyRequest.BUDDIES -> pilotsOpen = true
        }
        if (request != null) FlyRequest.pending.value = null
    }
    // Standard layouts: TASK when a task is selected to fly, XC otherwise (each editable on its own)
    val profile = if (task != null) LayoutProfile.TASK else LayoutProfile.XC
    // One set of pages (1 = Task, 2 = XC); the screen opens on the page that fits
    var pages by remember { mutableStateOf(settings.pagesStd.ifBlank { null }?.let(::parsePages) ?: standardPages()) }
    // Landscape: its own pages once arranged there, else the portrait ones adapted (same tile sizes, same side);
    // portrait pages never arranged by hand follow the landscape ones the same way
    var pagesLand by remember { mutableStateOf(settings.pagesLand.ifBlank { null }?.let(::parsePages)) }
    val conf = androidx.compose.ui.platform.LocalConfiguration.current
    val isLand = conf.screenWidthDp > conf.screenHeightDp
    val tileW = conf.screenWidthDp.toFloat(); val tileH = (conf.screenHeightDp - 72).toFloat()   // the tiles' area: below the top bar
    val otherW = conf.screenHeightDp.toFloat(); val otherH = (conf.screenWidthDp - 72).toFloat()  // the same, the phone turned
    val adapted = remember(pages, tileW, tileH, otherW, otherH) { adaptPages(pages, otherW, otherH, tileW, tileH) }
    // Landscape split screen (Settings → Display & units): the map on the left half, the side view and the tiles on
    // the right half. Its own pages once arranged there, else the portrait ones fitted to that half.
    val split = isLand && settings.landSplit
    var pagesSplit by remember { mutableStateOf(settings.pagesSplit.ifBlank { null }?.let(::parsePages)) }
    val portW = if (isLand) otherW else tileW; val portH = if (isLand) otherH else tileH
    val splitW = conf.screenWidthDp / 2f; val splitH = (conf.screenHeightDp - 16).toFloat()
    // the portrait pages spread over the whole panel (no map between them there)
    val adaptedSplit = remember(pages) { fitPanel(pages) }
    // the page last chosen there, kept (not switched by loading or clearing a task)
    val splitPage = remember { mutableIntStateOf(ctx.getSharedPreferences("skynav_ui", android.content.Context.MODE_PRIVATE)
        .getInt("lastPageSplit", profile.startPage)) }
    val pagesShown = if (split) pagesSplit ?: adaptedSplit else if (isLand) pagesLand ?: adapted else pages
    // pages arranged before landscape had its own: they're the pilot's portrait pages (never overwritten from landscape)
    // (checked once only: after that, portrait pages that followed landscape ones aren't the pilot's own and keep following)
    LaunchedEffect(Unit) {
        if (!settings.pagesCustomChecked) {
            settings.pagesCustomChecked = true
            if (!settings.pagesStdCustom && writePages(pages) != writePages(standardPages())) settings.pagesStdCustom = true
        }
    }

    // Heading: phone compass when slow (instant when you turn the phone), GPS track when flying
    val compass by rememberDeviceHeading(data.lat, data.lon, data.gpsAltitude, settings.useCompass)
    val compassState by CompassStatus.state
    val compassHeading = compass != null && data.groundSpeed < 3.0
    // Standing still the GPS course is noise: keep the last direction you actually moved in
    var movedTrack by remember { mutableStateOf<Double?>(null) }
    if (data.groundSpeed >= 1.5) movedTrack = data.track
    val heading = if (compassHeading) compass!!.toDouble() else if (data.groundSpeed < 1.5) (movedTrack ?: 0.0) else data.track
    // the Heading (°) tile shows the same as the heading line (null until there's a compass or you've moved)
    com.skynav.core.instruments.HeadingLine.deg = if (compassHeading || data.groundSpeed >= 1.5 || movedTrack != null) heading else null

    // GPS preview while not recording: position, compass ring, Re-center and the purple leg work before "Fly"
    var permTick by remember { mutableIntStateOf(0) }
    DisposableEffect(running, permTick) {
        if (!running) PreviewGps.start(ctx)
        onDispose { PreviewGps.stop() }
    }
    LaunchedEffect(task, airspace) { PreviewGps.setNav(task, airspace) }
    // Location permission granted later (e.g. first launch): retry the preview
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(3000)
            if (!PreviewGps.active && !running) permTick++
        }
    }

    // "Show" in Offline maps: zoom to that area and stop following the glider
    val focus by OfflineMaps.focus.collectAsStateWithLifecycle()
    LaunchedEffect(map, focus) {
        val m = map ?: return@LaunchedEffect
        val b = focus ?: return@LaunchedEffect
        follow = false
        if (!layers.offline) { layers = layers.copy(offline = true); settings.layerVisibility = layers }
        m.animateCamera(org.maplibre.android.camera.CameraUpdateFactory.newLatLngBounds(
            org.maplibre.android.geometry.LatLngBounds.from(b.north, b.east, b.south, b.west), 80))
        OfflineMaps.focus.value = null
    }
    LaunchedEffect(Unit) { OfflineMaps.refresh(ctx) }

    // Recompose overlays (compass ring, needle) whenever the camera moves
    DisposableEffect(map) {
        val m = map
        val l = MapLibreMap.OnCameraMoveListener { cameraTick.intValue++ }
        m?.addOnCameraMoveListener(l)
        onDispose { m?.removeOnCameraMoveListener(l) }
    }

    // ---- Voice commands: tap the mic, say "find Mangesh", "go to TP1", "go to Mangesh", "show page 2" …
    val voice = remember { VoiceListener(ctx) }
    DisposableEffect(Unit) { onDispose { voice.stop() } }

    // Full screen while flying (Settings → Display & units → Full screen, off by default), as XCTrack: no status bar
    // and no navigation bar (a swipe from the edge shows them for a moment), and the map and tiles also under the camera
    // cut-out. Back to normal when the flying screen closes.
    val act = ctx as? android.app.Activity
    val full = settings.fullScreen
    DisposableEffect(act, full) {
        val w = act?.window?.takeIf { full }
        if (w != null) {
            val c = androidx.core.view.WindowCompat.getInsetsController(w, w.decorView)
            c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            if (android.os.Build.VERSION.SDK_INT >= 28) w.attributes = w.attributes.apply {
                layoutInDisplayCutoutMode = if (android.os.Build.VERSION.SDK_INT >= 30) android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    else android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        onDispose {
            if (w != null) {
                androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                if (android.os.Build.VERSION.SDK_INT >= 28) w.attributes = w.attributes.apply {
                    layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                }
            }
        }
    }
    var vListening by remember { mutableStateOf(false) }
    var vHeard by remember { mutableStateOf("") }
    var vMsg by remember { mutableStateOf<String?>(null) }
    var vChoices by remember { mutableStateOf<List<VoiceTarget>>(emptyList()) }
    val vc = remember { VoiceStarter() }
    fun say(t: String) = FlightService.send(ctx, FlightService.ACTION_SAY) { putExtra(FlightService.EXTRA_NAME, t) }
    /** 🔊: read out the values the pilot chose (tap the button, or double-tap the Bluetooth remote). */
    fun readOut() {
        val list = Readout.parse(settings.readoutInsts)
        if (list.isEmpty()) { readoutPick = true; return }   // nothing chosen yet: choose first
        // not again while it's still being read (and a moment after): some Bluetooth headsets and car kits send a
        // play / next of their own when sound starts, which was read as another press: the readout went on and on
        val now = android.os.SystemClock.uptimeMillis()
        if (now < ReadoutGuard.until) return
        Readout.text(list, data)?.let { ReadoutGuard.until = now + it.length * 80L + 2_000L; say(it) }
            ?: Toast.makeText(ctx, "None of the chosen values is available yet", Toast.LENGTH_SHORT).show()
    }
    fun reply(t: String) { vMsg = t; say(t) }
    fun goBuddy(b: com.skynav.service.Buddy) {
        FlightRepository.setBuddyFilter(FlightRepository.buddyFilter.value.copy(follow = b.id))
        FlightService.send(ctx, FlightService.ACTION_GOTO) {
            putExtra(FlightService.EXTRA_NAME, b.name.ifBlank { b.mapName }); putExtra(FlightService.EXTRA_LAT, b.lat)
            putExtra(FlightService.EXTRA_LON, b.lon); putExtra(FlightService.EXTRA_ELEV, 0.0)
        }
    }
    fun buddyDetail(b: com.skynav.service.Buddy) = listOfNotNull(
        if (data.hasFix) String.format(java.util.Locale.US, "%.1f km", com.skynav.core.Geo.distance(data.lat, data.lon, b.lat, b.lon) / 1000) else null,
        "${Fmt.alt(b.alt.toDouble())} ${Fmt.altU}").joinToString(" · ")
    fun pointTarget(w: com.skynav.core.Waypoint, label: String = w.name) = VoiceTarget(label,
        if (data.hasFix) String.format(java.util.Locale.US, "%.1f km", com.skynav.core.Geo.distance(data.lat, data.lon, w.lat, w.lon) / 1000) else "", w.code) {
        startGoTo(ctx, w.name, w.lat, w.lon, w.elevation); reply("Going to ${w.name}")
    }
    /** One match: do it; several: a numbered list, and listen for the number. */
    fun offer(query: String, targets: List<VoiceTarget>, none: String) {
        val idx = com.skynav.core.NameMatch.rank(query, targets.map { it.label }, targets.map { it.code })
        val uniq = idx.map { targets[it] }.distinctBy { it.label.lowercase() }.take(6)
        when (uniq.size) {
            0 -> reply(none)
            1 -> { vChoices = emptyList(); uniq[0].act() }
            else -> { vChoices = uniq; reply("${uniq.size} found. Say a number."); vc.start() }
        }
    }
    fun handle(alts: List<String>) {
        val cmds = alts.map { com.skynav.core.VoiceParser.parse(it) }
        // with a list on screen, a number anywhere in the alternatives is the choice
        val pick = cmds.firstOrNull { it is com.skynav.core.VoiceCommand.Pick } as? com.skynav.core.VoiceCommand.Pick
        if (vChoices.isNotEmpty() && pick != null) {
            val c = vChoices.getOrNull(pick.n - 1)
            if (c == null) { reply("Say a number from 1 to ${vChoices.size}"); vc.start() } else { vChoices = emptyList(); c.act() }
            return
        }
        vChoices = emptyList()
        val buddiesFind = allB.map { b -> VoiceTarget(b.name.ifBlank { b.mapName }, buddyDetail(b), b.mapName) {
            buddyTapped = b.id; vMsg = b.name.ifBlank { b.mapName }; say("${b.name.ifBlank { b.mapName }}, ${buddyDetail(b)}") } }
        val buddiesGo = allB.map { b -> VoiceTarget(b.name.ifBlank { b.mapName }, buddyDetail(b), b.mapName) {
            goBuddy(b); reply("Going to ${b.name.ifBlank { b.mapName }}") } }
        when (val c = cmds.firstOrNull { it !is com.skynav.core.VoiceCommand.Unknown } ?: cmds.firstOrNull()) {
            is com.skynav.core.VoiceCommand.Find -> offer(c.name, buddiesFind +
                waypoints.map { w -> VoiceTarget(w.name, "waypoint", w.code) { picked = PickedPoint(w.lat, w.lon, w); vMsg = w.name } },
                "No pilot or waypoint called ${c.name}")
            is com.skynav.core.VoiceCommand.GoTo -> offer(c.target,
                buddiesGo + task?.points.orEmpty().map { pointTarget(it.waypoint) } + waypoints.map { pointTarget(it) },
                "Can't find ${c.target}")
            is com.skynav.core.VoiceCommand.GoToTurnpoint -> {
                val pts = task?.points.orEmpty()
                val i = if (pts.firstOrNull()?.type == com.skynav.core.TpType.TAKEOFF) c.n else c.n - 1
                val p = pts.getOrNull(i)
                if (p == null) reply(if (pts.isEmpty()) "No task selected" else "The task has no turnpoint ${c.n}")
                else { startGoTo(ctx, p.waypoint.name, p.waypoint.lat, p.waypoint.lon, p.waypoint.elevation); reply("Going to turnpoint ${c.n}, ${p.waypoint.name}") }
            }
            com.skynav.core.VoiceCommand.GoToTakeoff -> {
                val la = data.takeoffLat; val lo = data.takeoffLon
                if (la == null || lo == null) reply("Takeoff isn't known yet")
                else { startGoTo(ctx, "Takeoff", la, lo, 0.0); reply("Going to takeoff") }
            }
            com.skynav.core.VoiceCommand.GoToGoal -> task?.points?.lastOrNull()?.waypoint?.let { w ->
                startGoTo(ctx, w.name, w.lat, w.lon, w.elevation); reply("Going to goal, ${w.name}") } ?: reply("No task selected")
            is com.skynav.core.VoiceCommand.Page -> { VoiceBus.page.value = VoiceBus.PageCmd(c.n, 0); vMsg = "Page ${c.n}" }
            com.skynav.core.VoiceCommand.NextPage -> { VoiceBus.page.value = VoiceBus.PageCmd(null, 1); vMsg = "Next page" }
            com.skynav.core.VoiceCommand.PrevPage -> { VoiceBus.page.value = VoiceBus.PageCmd(null, -1); vMsg = "Previous page" }
            com.skynav.core.VoiceCommand.Cancel -> { FlightService.send(ctx, FlightService.ACTION_GOTO_CLEAR); reply("Go to stopped") }
            com.skynav.core.VoiceCommand.SkipTurnpoint -> data.task.takeIf { running && it.active && !it.goalReached && it.nextType != com.skynav.core.TpType.GOAL }
                ?.let { reply("Skipped ${it.nextName}"); TaskSkip.skip(ctx, it.nextName, it.nextIndex) } ?: reply("Nothing to skip")
            is com.skynav.core.VoiceCommand.SkipTo -> {
                val pts = task?.points.orEmpty(); val tk = data.task
                // by number as "go to TP n" (takeoff not counted), else by name (codes like B02 too)
                val i = c.n?.let { if (pts.firstOrNull()?.type == com.skynav.core.TpType.TAKEOFF) it else it - 1 }
                    ?: com.skynav.core.NameMatch.rank(c.name.orEmpty(), pts.map { it.waypoint.name }, pts.map { it.waypoint.code }).firstOrNull()
                val p = i?.let { pts.getOrNull(it) }
                when {
                    !(running && tk.active) -> reply("No task being flown")
                    p == null || i == null -> reply(if (c.n != null) "The task has no turnpoint ${c.n}" else "No turnpoint ${c.name}")
                    p.type == com.skynav.core.TpType.GOAL -> reply("Goal can't be skipped")
                    i < tk.nextIndex -> reply("${p.waypoint.name} is already behind you")
                    else -> { reply("Skipped ${p.waypoint.name}"); TaskSkip.skip(ctx, p.waypoint.name, tk.nextIndex, i + 1) }
                }
            }
            com.skynav.core.VoiceCommand.PrevTurnpoint -> data.task.takeIf { running && it.active }?.backTo
                ?.let { b -> reply("Back to ${task?.points?.getOrNull(b)?.waypoint?.name ?: "turnpoint ${b + 1}"}"); TaskSkip.back(ctx) } ?: reply("No turnpoint before")
            com.skynav.core.VoiceCommand.NorthUp -> { orientation = MapOrientation.NORTH_UP; settings.northUp = true; follow = true; vMsg = "North up" }
            com.skynav.core.VoiceCommand.TrackUp -> { orientation = MapOrientation.TRACK_UP; settings.northUp = false; follow = true; vMsg = "Track up" }
            is com.skynav.core.VoiceCommand.Pick -> reply("Nothing to choose. Say find, go to, or page.")
            else -> reply("Sorry. Say find, go to, or page.")
        }
    }
    vc.start = {
        if (!voice.available()) vMsg = "This phone has no speech recognition (install Google app or Speech Services)"
        else {
            vListening = true; vHeard = ""
            if (vChoices.isEmpty()) vMsg = null
            voice.start(allB.map { it.name } + waypoints.map { it.name } + listOf("go to", "find", "page", "turnpoint", "takeoff", "goal"),
                onPartial = { vHeard = it },
                onDone = { alts -> vListening = false; vHeard = alts.firstOrNull().orEmpty(); handle(alts) },
                onError = { e -> vListening = false; vMsg = e })
        }
    }
    val micPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vc.start() else vMsg = "Allow the microphone to use voice commands"
    }
    fun micTapped() {
        if (vListening) { voice.stop(); vListening = false; return }
        if (ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) vc.start()
        else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
    }
    // ---- Bluetooth button (Settings → Sound & voice): tap = voice command; double-tap = 🔊 readout; hold (or
    // triple-tap, on a button that can't be held) = talk on Zello
    var btTalking by remember { mutableStateOf(false) }
    val micTap by androidx.compose.runtime.rememberUpdatedState { micTapped() }
    val readTap by androidx.compose.runtime.rememberUpdatedState { readOut() }
    val btScope = androidx.compose.runtime.rememberCoroutineScope()
    DisposableEffect(settings.btKey, settings.btKeyHold, settings.btDevice) {
        val key = settings.btKey
        val btn = com.skynav.core.BtButton(settings.btKeyHold)
        fun act(list: List<com.skynav.core.BtButton.Action>) {
            for (a in list) when (a) {
                com.skynav.core.BtButton.Action.VOICE -> { micTap() }
                com.skynav.core.BtButton.Action.READOUT -> { readTap() }
                com.skynav.core.BtButton.Action.TALK_START -> {
                    if (ZelloPtt.down(ctx)) { btTalking = true } else { btn.cancel(); micTap() }   // no Zello: a hold is a tap
                }
                com.skynav.core.BtButton.Action.TALK_STOP -> { ZelloPtt.up(ctx); btTalking = false }
            }
        }
        val dev = settings.btDevice
        if (key != 0) BtKeys.flying = { e ->
            if (e.keyCode != key) dev.isNotEmpty() && e.device?.descriptor == dev   // the remote's other keys: swallowed
            else {
                val t = android.os.SystemClock.uptimeMillis()
                btScope.launch {
                    if (e.action == android.view.KeyEvent.ACTION_DOWN) { if (e.repeatCount == 0) act(btn.down(t)) }
                    else act(btn.up(t))
                    kotlinx.coroutines.delay(btn.nextTickMs)
                    act(btn.tick(android.os.SystemClock.uptimeMillis()))
                }
                true
            }
        }
        onDispose {
            BtKeys.flying = null
            if (btn.talking) { ZelloPtt.up(ctx); btTalking = false }
        }
    }
    // ---- Remote keys (Settings → Sound & voice → Remote keys): zoom, pan, pages and back to my position
    val pageCount by androidx.compose.runtime.rememberUpdatedState(pagesShown.size)
    DisposableEffect(settings.remoteKeys) {
        val keys = RemoteKeys.read(settings.remoteKeys)
        var lastRepeat = 0L
        fun pan(fx: Float, fy: Float) {
            val m = map ?: return
            val c = m.cameraPosition.target ?: return
            val pt = m.projection.toScreenLocation(c)
            val dm = ctx.resources.displayMetrics
            follow = false; lastGestureMs = System.currentTimeMillis()   // back to following by itself later, as after a swipe
            val to = m.projection.fromScreenLocation(android.graphics.PointF(pt.x + fx * dm.widthPixels / 3f, pt.y + fy * dm.heightPixels / 3f))
            m.animateCamera(org.maplibre.android.camera.CameraUpdateFactory.newLatLng(to), 250)
        }
        BtKeys.remote = if (keys.isEmpty()) null else { e ->
            val a = RemoteKeys.match(keys, e)
            if (a == null) false
            else {
                val now = android.os.SystemClock.uptimeMillis()
                val go = e.action == android.view.KeyEvent.ACTION_DOWN &&
                    (e.repeatCount == 0 || (a.repeats && now - lastRepeat > 300))   // held: pan on, about 3 steps a second
                if (go) {
                    lastRepeat = now
                    btScope.launch {
                        when (a) {
                            RemoteKeys.Act.ZOOM_IN -> MapZoomNudge.nudge(1.0)
                            RemoteKeys.Act.ZOOM_OUT -> MapZoomNudge.nudge(-1.0)
                            RemoteKeys.Act.PAN_UP -> pan(0f, -1f)
                            RemoteKeys.Act.PAN_DOWN -> pan(0f, 1f)
                            RemoteKeys.Act.PAN_LEFT -> pan(-1f, 0f)
                            RemoteKeys.Act.PAN_RIGHT -> pan(1f, 0f)
                            RemoteKeys.Act.PAGE_NEXT, RemoteKeys.Act.PAGE_PREV -> {
                                val n = pageCount.coerceAtLeast(1)
                                splitPage.intValue = (splitPage.intValue + (if (a == RemoteKeys.Act.PAGE_NEXT) 1 else -1) + n) % n
                            }
                            RemoteKeys.Act.RECENTER -> follow = true
                        }
                    }
                }
                true
            }
        }
        onDispose { BtKeys.remote = null }
    }
    // ---- Headphone buttons (Settings → Sound & voice): press = voice command, double = Zello, triple = 🔊 readout
    HeadsetKeys(settings.headsetKeys, onPress = { micTap() }, onDouble = {
        if (btTalking) { ZelloPtt.up(ctx); btTalking = false }
        else if (ZelloPtt.down(ctx)) btTalking = true
        else micTap()                                                       // no Zello: as a press
    }, onTriple = { readTap() }, onUndoPress = { if (vListening) { voice.stop(); vListening = false } },
        onStop = { if (btTalking) { ZelloPtt.up(ctx); btTalking = false } })
    // the answer stays a few seconds, a list until a choice is made
    // Heading up and the compass went untrustworthy: say why the map stopped turning with the phone
    LaunchedEffect(compassState, orientation) {
        if (orientation == MapOrientation.TRACK_UP && settings.useCompass) when (compassState) {
            CompassState.NEEDS_CAL -> vMsg = "Compass not calibrated: move the phone in a figure 8. Using GPS direction."
            CompassState.NONE -> vMsg = "No compass in this device: the map turns with the GPS direction."
            else -> {}
        }
    }
    LaunchedEffect(vMsg, vListening, vChoices) {
        if (!vListening && vChoices.isEmpty() && (vMsg != null || vHeard.isNotEmpty())) {
            kotlinx.coroutines.delay(5000); vMsg = null; vHeard = "" }
    }

    // ---- Side view (Layers → Side view): terrain ahead and your glide line, at the bottom.
    // The instrument tiles then use the space above it.
    // "Only near terrain" (default): it pops up while you glide towards a hill you'd pass less than
    // 200 m above (or not clear at all), and goes away 15 s after the hill is behind you or you
    // start circling – the rest of the flight the screen stays free for the map and instruments.
    // The simulator follows the layer as a real flight does (it used to show it with the layer off too).
    // no airspace in the side view: terrain and glide only (airspace has its own alerts, Dec 2026)
    val (sideCalc, sideH) = rememberSideView(data, emptyList(), app.terrain, settings, layers.sideView, editing)
    // ---- Instrument tiles (between the top bar and the bottom controls)
    @Composable fun Tiles(modifier: Modifier, topRoom: androidx.compose.ui.unit.Dp = 0.dp) = FreeTiles(
        d = data, layout = pagesShown, profile = profile, editing = editing,
        onEditingChange = { editing = it },
        onForecastTap = { fcInfo = true },
        onLayoutChange = { lay ->
            val isDefault = writePages(lay) == writePages(standardPages())
            if (split) {
                // arranged in the split screen's right half: its own pages
                if (isDefault) { pagesSplit = null; settings.pagesSplit = "" } else { pagesSplit = lay; settings.pagesSplit = writePages(lay) }
            } else if (isLand) {
                // arranged in landscape: landscape's own pages (back to the standard pages: landscape follows portrait
                // again). Portrait is never changed from here (Dec 2026: a landscape edit changed the portrait pages too)
                if (isDefault) { pagesLand = null; settings.pagesLand = "" } else { pagesLand = lay; settings.pagesLand = writePages(lay) }
            } else {
                pages = lay; settings.pagesStd = writePages(lay); settings.pagesStdCustom = !isDefault
            }
        },
        modifier = modifier,
        // split screen: the page arrows go on the map, the tiles are cards on the panel
        pageState = splitPage, showArrows = !split, minBg = if (split) 0.9f else 0f, cardEdge = split, topRoom = topRoom,
    )
    /** The compass needle (tap: north-up / heading-up), with the wind when the compass ring is off. */
    @Composable fun MapNeedle() = CameraScope(cameraTick, map) { mapBearing ->
        CompassNeedle(mapBearing, orientation == MapOrientation.NORTH_UP) {
            orientation = if (orientation == MapOrientation.NORTH_UP) MapOrientation.TRACK_UP else MapOrientation.NORTH_UP
            settings.northUp = orientation == MapOrientation.NORTH_UP
            follow = true
        }
        // Compass ring switched off in Layers: keep the wind visible as a small arrow here
        if (!layers.compass && data.wind != null) WindIndicator(data.wind, mapBearing)
    }
    /** The top bar: menu, clock and status, buttons, the second line, voice and banners. [inPanel]: in the split
     *  screen (half the width): 🔊 moves up into the first row. */
    val cfgL = LocalConfiguration.current
    val bannersAtBottom = !split && cfgL.screenWidthDp > cfgL.screenHeightDp
    @Composable fun TopBar(compact: Boolean) {
        // landscape (full map): 🔊 and the compass needle in the top row, +/− on the right below it
        val wideTop = !compact && LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                TopIcon(Icons.Rounded.Menu, "Menu") { menuOpen = true }
                MainMenu(
                    menuOpen, { menuOpen = false }, onOpenTask, onOpenDevices, onOpenFlights,
                    {
                        // Offline maps (now in Settings) offers the area you were looking at
                        map?.projection?.visibleRegion?.latLngBounds?.let { b ->
                            OfflineMaps.lastVisible = com.skynav.core.GeoBox(b.latitudeSouth, b.longitudeWest, b.latitudeNorth, b.longitudeEast)
                                .takeIf { it.widthKm < 300 && it.heightKm < 300 }
                        }
                        onOpenSettings()
                    },
                    onEditLayout = { menuOpen = false; editing = true },
                    onDownload = {
                        menuOpen = false
                        map?.let { mm ->
                            val b = mm.projection.visibleRegion.latLngBounds
                            val box = com.skynav.core.GeoBox(b.latitudeSouth, b.longitudeWest, b.latitudeNorth, b.longitudeEast)
                            if (box.widthKm > 300 || box.heightKm > 300) Toast.makeText(ctx, "Zoom in first – or use Offline maps → Around me", Toast.LENGTH_LONG).show()
                            else OfflineMaps.download(ctx, box, com.skynav.core.OfflineArea.name(box, waypoints), settings.offlineSatellite)
                        }
                    },
                    onOffline = {
                        menuOpen = false
                        map?.projection?.visibleRegion?.latLngBounds?.let { b ->
                            OfflineMaps.lastVisible = com.skynav.core.GeoBox(b.latitudeSouth, b.longitudeWest, b.latitudeNorth, b.longitudeEast)
                                .takeIf { it.widthKm < 300 && it.heightKm < 300 }
                        }
                        onOpenOffline()
                    },
                    flying = data.phase == FlightPhase.FLYING,
                    recording = running,
                    onStartFlight = {
                        menuOpen = false
                        if (!running) onStart() else FlightService.send(ctx, FlightService.ACTION_TAKEOFF)
                    },
                    onEndFlight = { menuOpen = false; FlightService.send(ctx, FlightService.ACTION_LAND) },
                    onStopGps = { menuOpen = false; confirmStop = true },
                    onSelectTask = { menuOpen = false; selectTask = true },
                    onGotoWaypoint = { menuOpen = false; gotoList = true },
                    onPilots = { menuOpen = false; pilotsOpen = true },
                    onOpenHelp = { menuOpen = false; onOpenHelp() },
                    onExit = { menuOpen = false; confirmExit = true },
                    onCalibrate = { menuOpen = false; calibOpen = true },
                    demo = demo,
                    onDemo = {
                        menuOpen = false
                        if (demo) FlightService.send(ctx, FlightService.ACTION_DEMO_STOP) else startDemo()
                    },
                    onShareLive = {
                        menuOpen = false
                        val base = settings.liveServer.trim().trimEnd('/')
                        if (base.isEmpty() || !settings.shareLive) {
                            Toast.makeText(ctx, "Switch on \"Share my position\" in Settings → Pilots nearby & live tracking", Toast.LENGTH_LONG).show()
                        } else {
                            val link = "$base/live/${settings.deviceId}"
                            ctx.startActivity(android.content.Intent.createChooser(
                                android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(android.content.Intent.EXTRA_TEXT, "Follow my flight live: $link"), "Share live link",
                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                    // a one-off message with where I am now (works without live tracking, e.g. by SMS)
                    onSendLocation = {
                        menuOpen = false
                        if (!data.hasFix) Toast.makeText(ctx, "No GPS position yet", Toast.LENGTH_LONG).show()
                        else {
                            val ll = String.format(java.util.Locale.US, "%.5f,%.5f", data.lat, data.lon)
                            val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date(data.timeMs))
                            val state = when (data.phase) {
                                com.skynav.core.FlightPhase.FLYING -> "Flying"
                                com.skynav.core.FlightPhase.LANDED -> "Landed"
                                else -> "On the ground"
                            }
                            val txt = "My location ($time): $ll\n$state · ${Fmt.alt(data.altitude)} ${Fmt.altU}\nhttps://maps.google.com/?q=$ll"
                            ctx.startActivity(android.content.Intent.createChooser(
                                android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(android.content.Intent.EXTRA_TEXT, txt), "Send my location",
                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                )
            }
            Spacer(Modifier.width(6.dp))
            // the clock and status take what's left after the buttons, never the buttons' room: with a large
            // Android display size or font they lose their words first ("GPS", "BT"), then get smaller
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) {
                val level = when { maxWidth >= 200.dp -> 0; maxWidth >= 130.dp -> 1; else -> 2 }
                Row(verticalAlignment = Alignment.CenterVertically) { StatusItems(running, data, bt, hasBaro, level) }
            }
            TopIcon(if (Sky.sun) Icons.Outlined.DarkMode else Icons.Outlined.LightMode, "Sunlight mode") {
                Sky.sun = !Sky.sun; settings.sunTheme = Sky.sun
            }
            if (compact || wideTop) SpeakerButton(onLongClick = { readoutPick = true }) { readOut() }
            // landscape: the compass needle up here too, so the corners below stay free (+/− go to the right)
            if (wideTop) MapNeedle()
            // landscape: + and − up here too (plenty of room)
            if (wideTop && settings.zoomButtons) {
                TopIcon(androidx.compose.material.icons.Icons.Rounded.Add, "Zoom in") { MapZoomNudge.nudge(1.0) }
                TopIcon(androidx.compose.material.icons.Icons.Rounded.Remove, "Zoom out") { MapZoomNudge.nudge(-1.0) }
            }
            MicButton(vListening, settings.zelloHold, btTalking, onTap = { micTapped() })
            TopIcon(Icons.Outlined.Layers, "Map layers") { showLayers = true }
        }
        // Second line: flight time in the middle (in flight); on the right the 🔊 readout button, and below it the
        // compass needle (tap to switch north-up / heading-up), both the same round see-through buttons.
        Box(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            if (data.phase == FlightPhase.FLYING) Box(Modifier.align(Alignment.TopCenter).padding(top = 4.dp)) {
                StatusDot(Fmt.duration(data.flightSeconds), Sky.accent) }
            // + / − zoom (gloves, stylus): on the left edge below ☰, the same round buttons as the others
            // (landscape: on the right edge, where 🔊 and the needle are in portrait)
            if (settings.zoomButtons && !wideTop) Column(Modifier.align(Alignment.TopStart)) {
                TopIcon(androidx.compose.material.icons.Icons.Rounded.Add, "Zoom in") { MapZoomNudge.nudge(1.0) }
                TopIcon(androidx.compose.material.icons.Icons.Rounded.Remove, "Zoom out") { MapZoomNudge.nudge(-1.0) }
            }
            if (!wideTop) Column(Modifier.align(Alignment.TopEnd), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // 🔊 spoken readout of the values chosen in Settings → Sound & voice → Spoken readout
                if (!compact) SpeakerButton(onLongClick = { readoutPick = true }) { readOut() }
                MapNeedle()
            }
        }
        VoicePanel(vListening, vHeard, vMsg, vChoices, onPick = { n -> vChoices.getOrNull(n - 1)?.let { c -> vChoices = emptyList(); voice.stop(); vListening = false; c.act() } },
            onClose = { vChoices = emptyList(); vMsg = null; vHeard = ""; voice.stop(); vListening = false })
        // landscape with the full-screen map: the banners go to the bottom edge instead (below)
        if (!bannersAtBottom) StatusBanners(demo, running, data, onStart, task, settings, offlineJobs, onTraffic = { id -> buddyTapped = "t:$id" },
            alertBelow = compact)
    }
    Row(Modifier.fillMaxSize().background(Sky.bg)) {
    Box(Modifier.weight(1f).fillMaxHeight()) {
        val kk7Layers = remember(layers.kk7Thermals, layers.kk7Skyways, kk7Season, kk7Time, tenMin,
            data.hasFix, (data.lat * 10).toInt(), (data.lon * 10).toInt()) {
            if (!layers.kk7Thermals && !layers.kk7Skyways) emptyList() else {
                val lat = if (data.hasFix) data.lat else 20.0
                val lon = if (data.hasFix) data.lon else 78.0
                val (se, ti) = com.skynav.core.Kk7.resolve(kk7Season, kk7Time, lat, lon, System.currentTimeMillis())
                buildList {
                    if (layers.kk7Thermals) add(com.skynav.core.Kk7.Layer.THERMALS to com.skynav.core.Kk7.tileUrl(com.skynav.core.Kk7.Layer.THERMALS, se, ti))
                    if (layers.kk7Skyways) add(com.skynav.core.Kk7.Layer.SKYWAYS to com.skynav.core.Kk7.tileUrl(com.skynav.core.Kk7.Layer.SKYWAYS, se, ti))
                }
            }
        }
        FlightMap(
            data = data, track = track, follow = follow, orientation = orientation, mapType = if (landSat) MapType.SATELLITE else mapType,
            maptilerKey = maptilerKey, task = task, airspace = airspace, waypoints = waypoints,
            layers = layers, thermalMode = settings.thermalMode, autoZoomXc = settings.autoZoomXc,
            leeHeight = settings.leeWindHeight,
            thermalZoomScale = settings.thermalZoomScale,
            leeOpacity = settings.leeOpacity,
            landingOpacity = settings.landingOpacity,
            convergenceOpacity = settings.convergenceOpacity,
            convergenceCalmAll = settings.convCalmAll,
            triggersOpacity = settings.triggersOpacity,
            heading = heading, compassHeading = compassHeading,
            onUserPan = { follow = false; lastGestureMs = System.currentTimeMillis() }, onMapReady = { map = it },
            kk7 = kk7Layers,
            kk7Opacity = settings.kk7Opacity,
            adaptiveColours = settings.adaptiveColours,
            onPickPoint = { la, lo, name ->
                if (!editing) picked = PickedPoint(la, lo, name?.let { n -> waypoints.firstOrNull { it.name == n } })
            },
            onPickBuddy = { id -> if (!editing) buddyTapped = id },
            onPickAirspace = { la, lo -> if (!editing) airTapped = la to lo },
            onPickThermal = { t ->
                if (!editing) {
                    // the dot on the map is already drawn where the core is at your height (back down the column with the
                    // reporting pilot's wind, up again with today's); say how far that is from where it was reported
                    val ground = app.terrain.at(t.lat, t.lon)
                    val lean = if (data.hasFix) com.skynav.core.LiveThermals.coreAt(t, ground, data.wind, data.altitude) else null
                    val mins = t.ageS / 60
                    val found = "Climbed ${if (mins < 1) "just now" else if (mins < 60) "$mins min ago" else "${mins / 60} h ${mins % 60} min ago"}" +
                        (if (t.pilots > 1) " by ${t.pilots} pilots" else "") + ", up to ${Fmt.alt(t.top.toDouble())} ${Fmt.altU}."
                    val note = buildString {
                        if (t.kind == 'L') append("Lift, not a thermal: a weak or broken climb, or air going up along a line (a lift band).\n")
                        append(found)
                        if (lean != null && lean.shift > 0) append("\nAt your height (${Fmt.alt(data.altitude)} ${Fmt.altU}) the core is about " +
                            "${Fmt.distStr(lean.shift)} ${listOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west")[(((lean.bearing + 22.5) % 360) / 45).toInt() % 8]} of where it was reported, because the column leans " +
                            "with the wind; the dot is drawn there. Go to aims there.")
                        if (lean != null && lean.turned) append("\nThe wind has turned since it was reported: the thermal may have moved or stopped.")
                    }
                    picked = PickedPoint(lean?.lat ?: t.lat, lean?.lon ?: t.lon, null,
                        title = (if (t.kind == 'L') "Lift " else "Thermal ") + "+${"%.1f".format(java.util.Locale.US, t.avg)} ${Fmt.varioU}", note = note)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        // While editing the instrument layout the map stays still: drags and pinches on empty space don't pan or zoom it
        if (editing) Box(Modifier.fillMaxSize().pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false).consume()
                while (true) { val ev = awaitPointerEvent(); ev.changes.forEach { it.consume() }; if (ev.changes.none { it.pressed }) break }
            }
        })

        // ---- Compass ring around the glider, and pilots nearby on top of it
        val m = map
        val fixAt = remember(data.timeMs) { System.currentTimeMillis() }
        CameraScope(cameraTick, m) { mapBearing ->
        // distance rings, thermal bubbles and core target: under the compass ring
        if (m != null && data.hasFix) AroundGlider(m, follow, data, layers.rings, settings.thermalMode, fixAt)
        if (m != null && data.hasFix && layers.compass) {
            // While following, the glider is drawn at the camera's centre (moving smoothly between GPS fixes):
            // the ring goes there too, not to the last fix (which made it hop once a second)
            val pt = m.projection.toScreenLocation(if (follow) m.cameraPosition.target ?: LatLng(data.lat, data.lon) else LatLng(data.lat, data.lon))
            // Always shown – also while thermalling (drawn above the bubbles and track)
            // Measured wind (from your circles) while it's recent and from about your height; otherwise the
            // forecast wind at your altitude, drawn as a dark navy arrow marked "fcst" (see WindChoice)
            CompassRing(pt.x, pt.y, mapBearing, heading, compassHeading || data.groundSpeed > 1.5,
                null, Modifier.fillMaxSize())
        }
        // ---- SkyNav Buddies: dot and name drawn on top, so the compass ring never hides them
        if (m != null && layers.buddies) {
            val shownB = NavLayers.visibleBuddies(allB, bf)
            if (shownB.isNotEmpty()) BuddyOverlay(shownB.map { b ->
                val pt = m.projection.toScreenLocation(LatLng(b.lat, b.lon))
                BuddyMark(pt.x, pt.y, NavLayers.buddyLabel(b, bf), NavLayers.buddyColor(b.id), b.ageS > 60)
            }, Modifier.fillMaxSize())
        }
        // ---- Your glider while following: above the bubbles, the core disc, the heading line and the buddies
        //      (only the wind arrow is drawn over it)
        if (m != null && data.hasFix && follow) GliderOnTop(Modifier.fillMaxSize())
        // ---- Wind arrow and speed on the ring: on top of everything, pilot names included
        if (m != null && data.hasFix && layers.compass && !settings.windFixed) {
            val shown = com.skynav.data.ForecastStore.windToShow(data)
            if (shown != null) {
                val pt = m.projection.toScreenLocation(if (follow) m.cameraPosition.target ?: LatLng(data.lat, data.lon) else LatLng(data.lat, data.lon))
                // faded while the landing dot is shown, so the dot isn't hidden under it
                // a little faded and moved out from the ring (Dec 2026: 30 % was too faint)
                val landing = LandingSpot.shown.value
                CompassRing(pt.x, pt.y, mapBearing, heading, false, shown.first,
                    Modifier.fillMaxSize().graphicsLayer { alpha = if (landing) 0.7f else 1f },
                    windIsForecast = shown.second, windOnly = true, windOut = landing)
            }
        }
        }
        // Fixed wind indicator (its own function: keeps FlyScreen small enough for Android)
        if (settings.windFixed && data.hasFix) FixedWindBadge(data, settings, editing, cameraTick, map)

        // the tiles keep their place: the side view floats over the bottom of the screen, half see-through
        // the whole screen: the top bar's strip too (its buttons stay on top), positions counted from below it
        // edge to edge, as XCTrack: under the status bar, the camera cut-out and the gesture bar too (Dec 2026: the
        // safe-area margins left strips the pilot couldn't use). Positions still count from below the top bar.
        if (!split) {
            if (full) {
                val safeTop = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
                Tiles(Modifier.fillMaxSize(), topRoom = 64.dp + safeTop)
            } else Tiles(Modifier.fillMaxSize().safeDrawingPadding().padding(bottom = 4.dp), topRoom = 64.dp)
        }

        if (!split && sideH > 0.dp && sideCalc != null) MovableSideView(sideCalc, sideH, settings)

        // landscape (full-screen map): the banners at the bottom edge, 60 % wide and centred; just above the side view
        // while it's at the bottom
        if (bannersAtBottom && !editing) {
            val overSide = sideH > 0.dp && sideCalc != null && settings.sideViewDy < 0.03f
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().safeDrawingPadding()
                .padding(horizontal = 8.dp).padding(bottom = if (overSide) sideH + 14.dp else 8.dp)) {
                StatusBanners(demo, running, data, onStart, task, settings, offlineJobs, onTraffic = { id -> buddyTapped = "t:$id" })
            }
        }

        // ---- Task: Undo after a skip
        if (!editing) TaskSkipPills(data,
            Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 62.dp))

        // ---- Top bar (on the map in the split screen too, with 🔊 in its first row)
        // full screen: only the top's cut-out is kept clear (a camera hole in portrait); at the sides the buttons go to
        // the edges, as the tiles do (a landscape cut-out sits mid-side, away from the corner buttons)
        if (!editing) Column(Modifier.fillMaxWidth().then(if (full) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)) else Modifier.safeDrawingPadding())
            .padding(horizontal = 8.dp, vertical = 4.dp)) {
            TopBar(compact = split)
        }
        // split screen: the flight alert at the bottom of the map, out of the way of the task banners
        if (split && !editing) FlightAlertBar(data, settings, FlightRepository.trafficAlert.collectAsStateWithLifecycle().value?.alert?.t?.id,
            Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(horizontal = 8.dp, vertical = 8.dp).movable(settings, "alert_split")) { id -> buddyTapped = "t:$id" }
        // split screen: the page arrows (and holding them to skip / go back a turnpoint) on the map
        if (split) PageArrows(data, pagesShown.size, editing) { delta ->
            val n = pagesShown.size.coerceAtLeast(1); splitPage.intValue = (splitPage.intValue + delta + n) % n }

        // ---- Re-center: appears when you've panned away from the glider
        if (!editing && !follow) {
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).offset(y = (-60).dp)) {
                IconButton(
                    onClick = { follow = true },
                    modifier = Modifier.size(54.dp).background(Color(0xFF1F4FD1), CircleShape),
                ) { Icon(Icons.Filled.Navigation, "Re-center", tint = Color.White, modifier = Modifier.size(30.dp)) }
            }
        }
    }
    // ---- Landscape split screen: the side view (when shown) at the bottom of the right half, the tiles above it
    // ---- Landscape split screen: the right half is all tiles, as cards with an edge
    if (split) Column(Modifier.weight(1f).fillMaxHeight().background(Sky.bg).safeDrawingPadding().padding(horizontal = 6.dp, vertical = 6.dp)) {
        Tiles(Modifier.weight(1f).fillMaxWidth())
        // the side view (when it shows) below the tiles
        if (sideH > 0.dp && sideCalc != null) SideView(calc = sideCalc, modifier = Modifier.padding(top = 6.dp).fillMaxWidth().height(sideH),
            onClose = { SideViewClose.closed.value = true })
    }
    }

    if (selectTask) com.skynav.ui.task.SelectTaskDialog(onDismiss = { selectTask = false }, onEditTasks = onOpenTask)

    picked?.let { p ->
        GoToDialog(p, data, app, onDismiss = { picked = null }) { name, elev ->
            picked = null
            startGoTo(ctx, name, p.lat, p.lon, elev)
        }
    }
    if (gotoList) {
        val sorted = remember(waypoints, data.hasFix) {
            if (data.hasFix) waypoints.sortedBy { com.skynav.core.Geo.distance(data.lat, data.lon, it.lat, it.lon) } else waypoints
        }
        com.skynav.ui.task.WaypointPicker(sorted, onDismiss = { gotoList = false }, title = "Go to",
            subtitle = { w ->
                if (!data.hasFix) null else {
                    val dist = com.skynav.core.Geo.distance(data.lat, data.lon, w.lat, w.lon)
                    val brg = com.skynav.core.Geo.bearing(data.lat, data.lon, w.lat, w.lon)
                    "${Fmt.distStr(dist)} · ${brg.toInt()}° · ${w.elevation.toInt()} m"
                }
            }) { w ->
            gotoList = false
            picked = PickedPoint(w.lat, w.lon, w)
        }
    }

    if (showLayers) {
        MapLayersSheet(
            current = mapType, hasMaptilerKey = maptilerKey.isNotBlank(), layers = layers,
            onPick = { mapType = it; settings.mapType = it.name },
            onLayers = { layers = it; settings.layerVisibility = it },
            onDismiss = { showLayers = false },
            kk7Season = kk7Season, kk7Time = kk7Time,
            onKk7 = { se, ti -> kk7Season = se; kk7Time = ti; settings.kk7Season = se; settings.kk7Time = ti },
        )
    }

    // Tap on a pilot's dot or an aircraft, and the SkyNav Buddies list
    PilotDialogs(buddyTapped, pilotsOpen, data, settings, onTapped = { buddyTapped = it }, onPilots = { pilotsOpen = it })

    // "Has your flight ended?" after an automatic landing detection
    val landingPrompt by FlightRepository.landingPrompt.collectAsStateWithLifecycle()
    var confirmDiscard by remember { mutableStateOf<String?>(null) }   // the service action to send once confirmed
    if (landingPrompt && confirmDiscard == null) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Has your flight ended?") },
            text = { Text("You seem to have landed. The flight will be saved automatically in 2 minutes if you don't answer.") },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = { FlightService.send(ctx, FlightService.ACTION_CONFIRM_LANDED) }) { Text("Yes, save flight") }
                    TextButton(onClick = { FlightService.send(ctx, FlightService.ACTION_NOT_LANDED) }) { Text("No, still flying") }
                    TextButton(onClick = { confirmDiscard = FlightService.ACTION_DISCARD }) { Text("Discard: not a flight", color = Sky.strongSink) }
                }
            },
        )
    }
    // Discarding asks once more: a real flight thrown away by a slip of the finger can't be brought back from Tracklogs
    confirmDiscard?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmDiscard = null },
            title = { Text("Discard this recording?") },
            text = { Text("It won't be saved in Tracklogs or sent anywhere. Use this for ground handling, drives or a false start, not for a real flight.") },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = null; if (action == FlightService.ACTION_STOP_DISCARD) confirmStop = false
                    FlightService.send(ctx, action) }) { Text("Discard", color = Sky.strongSink) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = null }) { Text("Keep it") } },
        )
    }

    // Exit: stop GPS, vario and recording (saving a flight in progress) and close the app; it stays off
    if (confirmExit) ExitDialog(data) { confirmExit = false }

    if (confirmStop && confirmDiscard == null) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Stop recording?") },
            text = { Text(if (data.phase == FlightPhase.FLYING) "You are still flying. The flight will be saved and the vario will stop." else "GPS and vario will be switched off.") },
            confirmButton = {
                val inFlight = data.phase == FlightPhase.FLYING || landingPrompt
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = { confirmStop = false; FlightService.send(ctx, FlightService.ACTION_STOP) }) {
                        Text(if (inFlight) "Stop and save" else "Stop") }
                    if (inFlight) TextButton(onClick = { confirmDiscard = FlightService.ACTION_STOP_DISCARD }) {
                        Text("Stop and discard", color = Sky.strongSink) }
                    TextButton(onClick = { confirmStop = false }) { Text("Cancel") }
                }
            },
        )
    }

    // 🔊 held (or tapped with nothing chosen): choose what it reads out
    if (readoutPick) com.skynav.ui.settings.ReadoutPicker(settings) { readoutPick = false }

    // tap on a forecast tile: when and where the forecast was downloaded, and a refresh
    if (fcInfo) ForecastInfoDialog(data) { fcInfo = false }

    // Settings → GPS & altitude → Calibrate altitude: type the known elevation where you stand (on launch), SkyNav sets the altimeter to it
    if (calibOpen) CalibrateDialog(data) { calibOpen = false }
}

/**
 * The side view floating over the screen (half see-through), at the bottom to start with. Hold it ~½ s and drag it up
 * or down to where it's in the way least; it stays there (Settings: sideViewDy). Touches elsewhere go to the map.
 */
@Composable
private fun BoxScope.MovableSideView(calc: SideCalc, h: androidx.compose.ui.unit.Dp, settings: com.skynav.data.Settings) {
    var dy by remember { mutableFloatStateOf(settings.sideViewDy) }
    var dx by remember { mutableFloatStateOf(settings.sideViewDx) }
    var dragging by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.matchParentSize()) {
        val hPx = constraints.maxHeight.toFloat(); val wPx = constraints.maxWidth.toFloat()
        val density = androidx.compose.ui.platform.LocalDensity.current
        // up to just under the top row (the panel's own height and the top bar kept clear)
        val maxUp = with(density) { (hPx - h.toPx() - 90.dp.toPx()).coerceAtLeast(0f) } / hPx
        // landscape: 60 % of the width, centred to start with, and it can be moved sideways too
        val land = wPx > hPx
        val maxSide = if (land) 0.2f else 0f
        SideView(
            calc = calc,
            modifier = Modifier.align(Alignment.BottomCenter).then(if (land) Modifier.fillMaxWidth(0.6f) else Modifier.fillMaxWidth())
                .safeDrawingPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .offset { androidx.compose.ui.unit.IntOffset((dx.coerceIn(-maxSide, maxSide) * wPx).toInt(), (-dy.coerceIn(0f, maxUp) * hPx).toInt()) }
                .height(h)
                .then(if (dragging) Modifier.border(2.dp, Color(0xFFFFA000), RoundedCornerShape(14.dp)) else Modifier)
                .pointerInput(hPx, wPx, maxUp) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { dragging = true },
                        onDragEnd = { dragging = false; settings.sideViewDy = dy; settings.sideViewDx = dx },
                        onDragCancel = { dragging = false; settings.sideViewDy = dy; settings.sideViewDx = dx },
                        onDrag = { ch, d -> ch.consume(); dy = (dy - d.y / hPx).coerceIn(0f, maxUp)
                            if (maxSide > 0f) dx = (dx + d.x / wPx).coerceIn(-maxSide, maxSide) },
                    )
                },
            bgAlpha = 0.5f,
            onClose = { SideViewClose.closed.value = true },
        )
    }
}

/** The wind badge fixed where the pilot put it: drag it while editing the instrument layout, or hold it ~½ s and drag
 *  at any time; its place is remembered. */
@Composable
private fun FixedWindBadge(data: FlightData, settings: com.skynav.data.Settings, editing: Boolean,
                           cameraTick: androidx.compose.runtime.IntState, map: MapLibreMap?) {
    var windPos by remember { mutableStateOf(settings.windPosX to settings.windPosY) }
    var windDragging by remember { mutableStateOf(false) }
    val shown = com.skynav.data.ForecastStore.windToShow(data)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat(); val hPx = constraints.maxHeight.toFloat()
        val density = androidx.compose.ui.platform.LocalDensity.current
        val bw = with(density) { 170.dp.toPx() }; val bh = with(density) { 60.dp.toPx() }
        Box(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset((windPos.first * wPx - bw / 2).toInt(), (windPos.second * hPx - bh / 2).toInt()) }
                .then(if (editing || windDragging) Modifier.border(2.dp, Color(0xFFFFA000), RoundedCornerShape(10.dp)) else Modifier)
                // Touches on the badge never reach the map (no "Go to" from a long press here).
                // Move it: drag while editing the layout, or hold it ~½ s and drag at any time.
                .pointerInput(wPx, hPx, editing) {
                    val move: (androidx.compose.ui.input.pointer.PointerInputChange, androidx.compose.ui.geometry.Offset) -> Unit = { ch, d ->
                        ch.consume()
                        windPos = (windPos.first + d.x / wPx).coerceIn(0.08f, 0.92f) to (windPos.second + d.y / hPx).coerceIn(0.06f, 0.94f)
                    }
                    val save = { windDragging = false; settings.windPosX = windPos.first; settings.windPosY = windPos.second }
                    if (editing) detectDragGestures(onDragEnd = save, onDragCancel = save, onDrag = move)
                    else detectDragGesturesAfterLongPress(onDragStart = { windDragging = true }, onDragEnd = save, onDragCancel = save, onDrag = move)
                },
        ) { CameraScope(cameraTick, map) { b -> WindBadge(shown?.first, b, shown?.second == true) } }
    }
}

/**
 * The status items in the top row: clock, GPS and the vario (Bluetooth, or the phone's barometer). Its own function
 * so FlyScreen stays small enough for Android's code check (a 700-line FlyScreen was rejected with a VerifyError).
 */
@Composable
private fun StatusItems(running: Boolean, data: FlightData, bt: com.skynav.ble.BtState, hasBaro: Boolean?, level: Int = 0) {
    // Status in SeeYou style: clock + GPS/vario dots. Short of room (level 1) the dots lose their words, the
    // Bluetooth vario's battery stays; very short (2) the clock gets smaller too.
    OutlinedText(java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date()), if (level >= 2) 22.sp else 30.sp)
    Spacer(Modifier.width(if (level >= 1) 4.dp else 8.dp))
    @Composable fun Dot(label: String, color: Color) =
        StatusDot(if (level == 0) label else label.substringAfter(' ', "").takeIf { it.endsWith("%") } ?: "", color)
    Dot("GPS", when { !running || !data.hasFix -> Sky.strongSink; data.accuracy < 10 -> Sky.climb; else -> Sky.warn })
    // Battery comes in only some of the vario's sentences: keep the last value so it doesn't flicker
    var btBattery by remember { mutableStateOf<Int?>(null) }
    bt.lastReading?.batteryPercent?.let { btBattery = it }
    if (bt.status != BtStatus.CONNECTED && bt.status != BtStatus.CONNECTING) btBattery = null
    when (bt.status) {
        BtStatus.CONNECTED -> Dot("BT" + (btBattery?.let { " $it%" } ?: ""),
            if (System.currentTimeMillis() - bt.lastReadingMs < 3000) Sky.climb else Sky.warn)
        BtStatus.CONNECTING -> Dot("BT", Sky.warn)
        else -> Dot(if (hasBaro == false) "No baro" else "Baro",
            if (hasBaro == false) Sky.warn else if (data.altitudeCalibrated) Sky.climb else Sky.dim)
    }
}

/** The banners under the top row (GPS help, thermal cue, demo, Go to, task, start, ceiling, airspace,
 *  offline-map downloads). Its own function for the same reason as [StatusItems]. */
/** Flight alert: the nearest aircraft within the chosen distance (tap: details, ✕: close; it closes by itself beyond
 *  it). Not shown for the aircraft the red close-traffic warning ([warnedId]) already shows. */
@Composable
private fun FlightAlertBar(data: FlightData, settings: com.skynav.data.Settings, warnedId: String?, modifier: Modifier = Modifier,
                           onTraffic: (String) -> Unit) {
    val near by FlightRepository.flightNear.collectAsStateWithLifecycle()
    val trafficAll by FlightRepository.traffic.collectAsStateWithLifecycle()
    near?.takeIf { warnedId != it.t.id }?.let { a ->
        // how many others are within the alert distance too: the bar shows the nearest, a tap lists them all
        val more = trafficWithin(trafficAll, data, settings.flightAlertKm * 1000.0).size - 1
        Row(modifier.fillMaxWidth().background(Color(0x991A237E), RoundedCornerShape(12.dp))
            .clickable { onTraffic(if (more > 0) "*" else a.t.id) }.padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TrafficGlyph(a.t.kind, Color.White, 36.dp)
            Text("  " + listOf(a.t.callsign.ifBlank { a.t.type }, Fmt.distStr(a.distM),
                    "${if (a.dz >= 0) "+" else "−"}${Fmt.alt(kotlin.math.abs(a.dz).toDouble())} ${Fmt.altU}").filter { it.isNotBlank() }.joinToString(" · "),
                color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            if (more > 0) Text("+$more", color = Color(0xFF1A237E), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(Color.White, RoundedCornerShape(10.dp)).padding(horizontal = 7.dp, vertical = 1.dp))
            androidx.compose.material3.TextButton(onClick = { FlightRepository.dismissFlight(a.t.id) }) {
                Text("✕", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StatusBanners(demo: Boolean, running: Boolean, data: FlightData, onStart: () -> Unit, task: com.skynav.core.Task?,
                          settings: com.skynav.data.Settings, offlineJobs: List<OfflineJob>, onTraffic: (String) -> Unit = {},
                          alertBelow: Boolean = false) {
    // landscape (full-screen map): the banners as wide as in portrait (the screen's shorter side), centred, so the map
    // shows on both sides
    val cfg = LocalConfiguration.current
    val land = !alertBelow && cfg.screenWidthDp > cfg.screenHeightDp
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        // hold ~½ s and drag to move the whole stack (alerts included) where it hides the least; one place per layout
        val key = when { alertBelow -> "ban_split"; land -> "ban_land"; else -> "ban_port" }
        Column((if (land) Modifier.widthIn(max = minOf(cfg.screenWidthDp, cfg.screenHeightDp).dp).fillMaxWidth() else Modifier.fillMaxWidth()).movable(settings, key)) {
            StatusBannersList(demo, running, data, onStart, task, settings, offlineJobs, onTraffic, alertBelow)
        }
    }
}

@Composable
private fun StatusBannersList(demo: Boolean, running: Boolean, data: FlightData, onStart: () -> Unit, task: com.skynav.core.Task?,
                              settings: com.skynav.data.Settings, offlineJobs: List<OfflineJob>, onTraffic: (String) -> Unit,
                              alertBelow: Boolean) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    if (!demo) GpsHelpBanner(running, data.hasFix, onStart, Modifier.padding(top = 6.dp))
    val cue = data.thermalCue
    if (cue != null && data.phase != com.skynav.core.FlightPhase.FLYING) ThermalCueBanner(cue, data.tempTrend, Modifier.padding(top = 6.dp))
    if (demo && !settings.demoHideButtons) {   // hidden for screenshots: Settings → Simulator
        var ff by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(1) }
        DemoBanner(Modifier.padding(top = 6.dp), ff, onSpeed = { v -> ff = v
            FlightService.send(ctx, FlightService.ACTION_DEMO_SPEED) { putExtra(FlightService.EXTRA_TO, v) } },
            onPlane = { FlightService.send(ctx, FlightService.ACTION_DEMO_PLANE) }) {
            ff = 1; FlightService.send(ctx, FlightService.ACTION_DEMO_STOP)
        }
    }
    // Aircraft conflict (ADS-B), at the top of the list: red when its path enters the 500 m sphere around you, amber
    // when it comes within 1 km; with the way out (turn right / left, go down)
    val tAlert by FlightRepository.trafficAlert.collectAsStateWithLifecycle()
    tAlert?.let { c ->
        val a = c.alert; val dz = a.dz; val red = c.level == 2
        val fg = if (red) Color.White else Color(0xFF1A1200)
        // a little see-through (70 %), in the same red and orange as the map's alert (line, ring, zone); the aircraft
        // symbol (plane or helicopter) then distance, height and time, all large
        Column(Modifier.padding(top = 6.dp).fillMaxWidth()
            .background(if (red) Color(0xB3D50000) else Color(0xB3FF8F00), RoundedCornerShape(12.dp))
            .clickable { onTraffic("*") }.padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrafficGlyph(a.t.kind, fg, 36.dp)
                Text("  ${Fmt.distStr(a.distM)} · ${if (dz >= 0) "+" else "−"}${Fmt.alt(kotlin.math.abs(dz).toDouble())} ${Fmt.altU}" +
                    (if (a.inS > 0) " · in ${a.inS} s" else " · now"), color = fg, fontWeight = FontWeight.Bold, fontSize = 26.sp, maxLines = 1)
            }
            c.advice?.let { ad ->
                Text(when (ad) { com.skynav.core.TrafficAlert.Advice.RIGHT -> "➜ "; com.skynav.core.TrafficAlert.Advice.LEFT -> "⬅ "; else -> "⬇ " } + ad.show,
                    color = fg, fontWeight = FontWeight.Black, fontSize = 33.sp)
            }
        }
    }
    // Flight alert (in the split screen: at the bottom of the map instead)
    if (!alertBelow) FlightAlertBar(data, settings, tAlert?.alert?.t?.id, Modifier.padding(top = 6.dp), onTraffic)
    data.goTo?.let { g -> GoToBanner(g, data, Modifier.padding(top = 6.dp)) { FlightService.send(ctx, FlightService.ACTION_GOTO_CLEAR) } }
    TaskEventBanner(Modifier.padding(top = 6.dp))
    StartBanner(data, task, settings.startWindowMin, Modifier.padding(top = 6.dp))
    CeilingBanner(data.altitude, data.hasFix && data.phase == com.skynav.core.FlightPhase.FLYING, settings.ceiling.toDouble(), settings.ceilingWarn.toDouble(), Modifier.padding(top = 6.dp))
    AirspaceBanner(data.airspaceWarnings, Modifier.padding(top = 6.dp))
    offlineJobs.forEach { j ->
        Row(Modifier.padding(top = 6.dp).background(Sky.panel, RoundedCornerShape(8.dp)).padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(j.text, color = if (j.error != null) Sky.warn else Sky.text, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
            if (j.error != null) TextButton(onClick = { OfflineMaps.dismissJob(j.name) }) { Text("OK") }
            else Spacer(Modifier.width(8.dp).height(32.dp))
        }
    }
}

@Composable
private fun MainMenu(
    open: Boolean, onDismiss: () -> Unit,
    onOpenTask: () -> Unit, onOpenDevices: () -> Unit, onOpenFlights: () -> Unit, onOpenSettings: () -> Unit,
    onEditLayout: () -> Unit, onDownload: () -> Unit,
    flying: Boolean, recording: Boolean,
    onStartFlight: () -> Unit, onEndFlight: () -> Unit, onStopGps: () -> Unit,
    onSelectTask: () -> Unit, onShareLive: () -> Unit, onSendLocation: () -> Unit, onGotoWaypoint: () -> Unit,
    demo: Boolean, onDemo: () -> Unit, onOffline: () -> Unit,
    onOpenHelp: () -> Unit = {},
    onExit: () -> Unit = {},
    onPilots: () -> Unit = {},
    onCalibrate: () -> Unit = {},
) {
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        if (demo) DropdownMenuItem(text = { Text("Stop the flight simulator") }, leadingIcon = { Icon(Icons.Filled.Stop, null) },
            onClick = onDemo)
        // Actions here; preferences (task files, offline maps, Bluetooth vario …) are in Settings, and so are SkyNav
        // Buddies (Pilots nearby & live tracking), the flight simulator (Simulator), Calibrate altitude and Turn off
        // GPS & vario (GPS & altitude)
        DropdownMenuItem(text = { Text("Select task to fly") }, leadingIcon = { Icon(Icons.Filled.PlaylistPlay, null) },
            onClick = onSelectTask)
        DropdownMenuItem(text = { Text("Go to waypoint…") }, leadingIcon = { Icon(Icons.Filled.NearMe, null) },
            onClick = onGotoWaypoint)
        if (demo) Unit
        else if (flying) DropdownMenuItem(text = { Text("End flight now") }, leadingIcon = { Icon(Icons.Filled.FlightLand, null) },
            onClick = onEndFlight)
        else DropdownMenuItem(text = { Text("Start flight manually") }, leadingIcon = { Icon(Icons.Filled.FlightTakeoff, null) },
            onClick = onStartFlight)
        DropdownMenuItem(text = { Text("Share live tracking link") }, leadingIcon = { Icon(Icons.Filled.Share, null) },
            onClick = onShareLive)
        DropdownMenuItem(text = { Text("Send my location") }, leadingIcon = { Icon(Icons.Filled.MyLocation, null) },
            onClick = onSendLocation)
        DropdownMenuItem(text = { Text("View tracklogs") }, leadingIcon = { Icon(Icons.Filled.History, null) },
            onClick = { onDismiss(); onOpenFlights() })
        DropdownMenuItem(text = { Text("Settings") }, leadingIcon = { Icon(Icons.Filled.Settings, null) },
            onClick = { onDismiss(); onOpenSettings() })
        DropdownMenuItem(text = { Text("Help") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.HelpOutline, null) },
            onClick = { onDismiss(); onOpenHelp() })
        DropdownMenuItem(text = { Text("Exit SkyNav") }, leadingIcon = { Icon(Icons.Filled.PowerSettingsNew, null) },
            onClick = { onDismiss(); onExit() })
    }
}

/** Bare outlined icon on the map, like SeeYou's top bar. */
/**
 * The mic button: tap for voice commands; with Zello installed (and Settings → Sound & voice → Hold to talk on Zello),
 * hold it to talk on Zello, like a radio's talk button: after ~⅓ s Zello's talk button is pressed (a short buzz, the
 * button turns red), released when you let go.
 */
@Composable
private fun MicButton(listening: Boolean, zelloHold: Boolean, btTalking: Boolean = false, onTap: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var talking by remember { mutableStateOf(false) }
    // never leave Zello transmitting if the screen goes away mid-press
    DisposableEffect(Unit) { onDispose { if (talking) ZelloPtt.up(ctx) } }
    val k = mapButtonScale()
    Box(
        Modifier.padding(4.dp).size(35.dp * k)
            .then(if (talking || btTalking) Modifier.background(Color(0xFFD32F2F), CircleShape) else Modifier.mapGlass())
            .pointerInput(zelloHold) {
                detectTapGestures(onPress = {
                    val quick = kotlinx.coroutines.withTimeoutOrNull(350) { tryAwaitRelease() }
                    if (quick != null) { if (quick) onTap(); return@detectTapGestures }
                    // still held: talk on Zello (or, without it, a long press is just a tap)
                    if (zelloHold && ZelloPtt.down(ctx)) {
                        talking = true
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        tryAwaitRelease()
                        ZelloPtt.up(ctx); talking = false
                    } else if (tryAwaitRelease()) onTap()
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (listening) Icons.Filled.MicOff else Icons.Filled.Mic, if (talking || btTalking) "Talking on Zello" else "Voice command (hold: Zello)",
            tint = if (talking || btTalking || !Sky.sun) Color.White else Color(0xFF1B1F27), modifier = Modifier.size(21.dp * k))
    }
}

@Composable
private fun TopIcon(icon: ImageVector, desc: String, onClick: () -> Unit) {
    // Round see-through "glass" button (light in sunlight mode, dark otherwise)
    val k = mapButtonScale()
    Box(
        Modifier.padding(4.dp).size(35.dp * k).mapGlass().clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = if (Sky.sun) Color(0xFF1B1F27) else Color.White, modifier = Modifier.size(21.dp * k)) }
}

@Composable
private fun StatusDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = if (label.isEmpty()) 2.dp else 4.dp)) {
        Box(Modifier.size(12.dp).background(Color.White, CircleShape).padding(1.5.dp).background(color, CircleShape))
        if (label.isNotEmpty()) {
            Spacer(Modifier.width(3.dp))
            OutlinedText(label, 18.sp, weight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, desc: String, active: Boolean = false, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(42.dp).background(if (active) Sky.accent.copy(alpha = 0.25f) else Sky.panelSolid, CircleShape),
    ) {
        Icon(icon, desc, tint = if (active) Sky.accent else Sky.text)
    }
}


/** A spot picked on the map (long-press) or a waypoint (tap / list). */
data class PickedPoint(val lat: Double, val lon: Double, val waypoint: com.skynav.core.Waypoint?,
    /** For a live thermal: title and explanation shown in the Go-to dialog. */
    val title: String? = null, val note: String? = null)

private fun startGoTo(ctx: android.content.Context, name: String, lat: Double, lon: Double, elevation: Double) {
    if (!FlightRepository.running.value) {
        Toast.makeText(ctx, "Turn on GPS first (☰ menu), then choose Go to again", Toast.LENGTH_LONG).show()
        return
    }
    FlightService.send(ctx, FlightService.ACTION_GOTO) {
        putExtra(FlightService.EXTRA_NAME, name)
        putExtra(FlightService.EXTRA_LAT, lat)
        putExtra(FlightService.EXTRA_LON, lon)
        putExtra(FlightService.EXTRA_ELEV, elevation)
    }
}

/** Details of the picked point and a "Go to" button. */
@Composable
private fun GoToDialog(
    p: PickedPoint, d: FlightData, app: SkyNavApp,
    onDismiss: () -> Unit, onGo: (name: String, elevation: Double) -> Unit,
) {
    val wp = p.waypoint
    // Elevation: the waypoint's own, else the terrain model (may still be loading)
    var terrain by remember(p) { mutableStateOf<Double?>(null) }
    LaunchedEffect(p) {
        repeat(10) {
            terrain = app.terrain.at(p.lat, p.lon)
            if (terrain != null) return@LaunchedEffect
            kotlinx.coroutines.delay(300)
        }
    }
    val elev = wp?.elevation?.takeIf { it > 0 } ?: terrain
    val name = wp?.name ?: p.title ?: String.format(java.util.Locale.US, "%.4f, %.4f", p.lat, p.lon)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(wp?.name ?: p.title ?: "Point on the map") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                p.note?.let { Text(it, color = Sky.text, fontSize = 14.sp) }
                if (wp != null && wp.description.isNotBlank()) Text(wp.description, color = Sky.dim, fontSize = 13.sp)
                Text(String.format(java.util.Locale.US, "%.5f, %.5f", p.lat, p.lon), color = Sky.dim, fontSize = 13.sp)
                if (elev != null) Text("Elevation ${Fmt.alt(elev)} ${Fmt.altU}", color = Sky.text)
                if (d.hasFix) {
                    val dist = com.skynav.core.Geo.distance(d.lat, d.lon, p.lat, p.lon)
                    val brg = com.skynav.core.Geo.bearing(d.lat, d.lon, p.lat, p.lon)
                    Text("${Fmt.distStr(dist)} away · bearing ${brg.toInt()}°", color = Sky.text)
                    if (elev != null) {
                        val arr = d.altitude - elev - dist / app.settings.arrivalGlide
                        Text("Arrival ${if (arr >= 0) "+" else ""}${Fmt.alt(arr)} ${Fmt.altU} at L/D ${app.settings.arrivalGlide.toInt()}",
                            color = if (arr >= 100) Sky.climb else Sky.warn, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onGo(name, elev ?: 0.0) }) {
                Icon(Icons.Filled.NearMe, null); Text("  Go to")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** Shown while a Go to is active: where to, how far, arrival height, and a Stop button. */
@Composable
private fun GoToBanner(g: com.skynav.core.GoToState, d: FlightData, modifier: Modifier = Modifier, onStop: () -> Unit) {
    val rel = ((g.bearing - d.track) % 360 + 360) % 360
    val arrow = "↑↗→↘↓↙←↖"[(((rel + 22.5) / 45).toInt()) % 8]
    Row(modifier.fillMaxWidth().background(Color(0xFF0A9D58), RoundedCornerShape(12.dp))
        .padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (g.arrived) "Arrived: ${g.name}" else "GO TO ${g.name}", color = Color.White,
                fontWeight = FontWeight.Bold, fontSize = 20.sp, maxLines = 1)
            if (!g.arrived) Text(
                "$arrow ${Fmt.distStr(g.distance)} · ${g.bearing.toInt()}°" +
                    (g.arrival?.let { " · arrival ${if (it >= 0) "+" else ""}${Fmt.alt(it)} ${Fmt.altU}" } ?: ""),
                color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, maxLines = 1)
        }
        TextButton(onClick = onStop) { Text("Stop", color = Color.White, fontWeight = FontWeight.Bold) }
    }
}


/**
 * Task moments, big and unmissable: turnpoint tagged / start / ESS for 6 s, GOAL for 30 s (tap to close).
 */
@Composable
private fun TaskEventBanner(modifier: Modifier = Modifier) {
    val ev by FlightRepository.taskEvent.collectAsStateWithLifecycle()
    var shown by remember { mutableStateOf<com.skynav.service.TaskEvent?>(null) }
    LaunchedEffect(ev) {
        val e = ev ?: return@LaunchedEffect
        val life = if (e.kind == com.skynav.service.TaskEvent.Kind.GOAL) 30_000L else 6_000L
        val left = life - (System.currentTimeMillis() - e.atMs)
        if (left <= 0) return@LaunchedEffect
        shown = e
        kotlinx.coroutines.delay(left)
        if (shown == e) shown = null
    }
    val e = shown ?: return
    // the start is shown once, by the green TASK STARTED banner (with the next turnpoint and its distance)
    if (e.kind == com.skynav.service.TaskEvent.Kind.STARTED) return
    val (title, colour) = when (e.kind) {
        com.skynav.service.TaskEvent.Kind.GOAL -> "GOAL!  ${e.name}" to Color(0x800A9D58)
        com.skynav.service.TaskEvent.Kind.ESS -> "ESS  ${e.name}  ✓" to Color(0x800A9D58)
        com.skynav.service.TaskEvent.Kind.STARTED -> "STARTED  ${e.name}" to Color(0x801E6FE0)
        com.skynav.service.TaskEvent.Kind.TAGGED -> "✓  ${e.name}  tagged" to Color(0x808E24AA)
    }
    val sub = when (e.kind) {
        com.skynav.service.TaskEvent.Kind.GOAL ->
            "Task complete" + (e.speedSectionSec?.let { " · speed section ${Fmt.duration(it)}" } ?: "")
        else -> listOfNotNull(
            e.nextName?.let { "Next: $it" },
            e.nextDistance?.let { "${Fmt.distStr(it)}" },
            e.speedSectionSec?.takeIf { e.kind == com.skynav.service.TaskEvent.Kind.ESS }?.let { "time ${Fmt.duration(it)}" },
        ).joinToString(" · ")
    }
    Column(
        modifier.fillMaxWidth().background(colour, RoundedCornerShape(12.dp))
            .clickable { shown = null }.padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold,
            fontSize = if (e.kind == com.skynav.service.TaskEvent.Kind.GOAL) 26.sp else 20.sp, maxLines = 1)
        if (sub.isNotEmpty()) Text(sub, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, maxLines = 1)
    }
}




/**
 * Why the GPS dot is red, and the fix in one tap: precise location not allowed (Android lets people pick
 * "Approximate", which is enough for Google Maps but gives no GPS), phone location switched off, recording
 * stopped, or simply no satellites yet (indoors).
 */
@Composable
private fun GpsHelpBanner(running: Boolean, hasFix: Boolean, onStart: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var precise by remember { mutableStateOf(true) }
    var gpsOn by remember { mutableStateOf(true) }
    var noFixSince by remember { mutableStateOf(0L) }
    var hidden by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {   // checked every 2 s, so the banner goes away by itself after the change in Settings
            precise = ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
            gpsOn = try { ctx.getSystemService(android.location.LocationManager::class.java).isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) } catch (_: Exception) { true }
            kotlinx.coroutines.delay(2000)
        }
    }
    LaunchedEffect(running, hasFix) { noFixSince = if (running && !hasFix) System.currentTimeMillis() else 0L; if (hasFix) hidden = false }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(noFixSince) { while (noFixSince > 0) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(5000) } }
    fun open(action: String, pkg: Boolean) = try {
        ctx.startActivity(android.content.Intent(action).apply {
            if (pkg) data = android.net.Uri.fromParts("package", ctx.packageName, null)
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    } catch (_: Exception) { }
    val (text, action) = when {
        !precise -> "GPS off: allow Precise location for SkyNav" to { open(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true) }
        !gpsOn -> "Phone location is switched off" to { open(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS, false) }
        !running -> "GPS is stopped" to onStart
        noFixSince > 0 && now - noFixSince > 45_000 && !hidden -> "Waiting for GPS satellites · go outside under open sky" to { hidden = true }
        else -> return
    }
    Row(modifier.fillMaxWidth().background(Sky.warn, RoundedCornerShape(12.dp)).clickable(onClick = action)
        .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        Text(if (action == onStart) "Tap to start" else if (text.startsWith("Waiting")) "OK" else "Tap to fix", color = Color.Black, fontSize = 13.sp)
    }
}


/** Takeoff thermal cue: warm air reaching launch (temperature rising), stronger when the wind picks up too. */
@Composable
private fun ThermalCueBanner(cue: Int, trend: Double?, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().background(Sky.climb, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(if (cue >= 2) "Warm air arriving · wind picking up" else "Warm air arriving",
            color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        Text(trend?.let { String.format(java.util.Locale.US, "%+.1f °C/min", it) } ?: "", color = Color.Black, fontSize = 13.sp)
    }
}


/**
 * SkyNav Buddies: who is flying around you (nearest first), which ones to show on the map, and
 * "Where is …" to get the Go to line to one of them, following them as they fly.
 * Choosing (search, ticks, what the labels show) is done on the ground, at launch; in the air the
 * window is just a short list with big Where? buttons, nothing to type or set up.
 */
@Composable
private fun PilotsDialog(d: FlightData, settings: com.skynav.data.Settings, onClose: () -> Unit, onWhere: (com.skynav.service.Buddy) -> Unit) {
    val all by FlightRepository.buddies.collectAsStateWithLifecycle()
    val f by FlightRepository.buddyFilter.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    fun save(n: FlightRepository.BuddyFilter) {
        FlightRepository.setBuddyFilter(n); settings.buddyOnlyChosen = n.onlyChosen; settings.buddyChosen = n.chosen
        settings.buddyShowAlt = n.showAlt; settings.buddyShowVario = n.showVario
    }
    val flying = d.phase == com.skynav.core.FlightPhase.FLYING
    val list = all.filter {
        if (flying) !f.onlyChosen || it.id in f.chosen || it.id == f.follow
        else query.isBlank() || it.name.contains(query, true) || it.mapName.contains(query, true)
    }.sortedBy { if (d.hasFix) com.skynav.core.Geo.distance(d.lat, d.lon, it.lat, it.lon) else 0.0 }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("SkyNav Buddies (${if (flying) list.size else all.size})") },
        text = {
            Column {
                if (flying) Text("Choosing buddies, search and labels are set up on the ground before takeoff.",
                    color = Sky.dim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp))
                if (!flying) Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.RadioButton(!f.onlyChosen, { save(f.copy(onlyChosen = false)) }); Text("Show all", modifier = Modifier.clickable { save(f.copy(onlyChosen = false)) })
                    Spacer(Modifier.width(12.dp))
                    androidx.compose.material3.RadioButton(f.onlyChosen, { save(f.copy(onlyChosen = true)) }); Text("Only ticked", modifier = Modifier.clickable { save(f.copy(onlyChosen = true)) })
                }
                // what the map shows next to each pilot: always their code, then height and/or climb if wanted
                if (!flying) Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(f.showAlt, { save(f.copy(showAlt = it)) }); Text("Height", fontSize = 13.sp)
                    androidx.compose.material3.Checkbox(f.showVario, { save(f.copy(showVario = it)) }); Text("Climb", fontSize = 13.sp)
                }
                if (!flying) androidx.compose.material3.OutlinedTextField(query, { query = it }, singleLine = true, label = { Text("Find a pilot") }, modifier = Modifier.fillMaxWidth())
                if (list.isEmpty()) Text(if (all.isEmpty()) "No SkyNav pilots sharing their position within 60 km right now."
                    else if (flying) "None of your ticked buddies is in range right now." else "No pilot by that name.",
                    color = Sky.dim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(list.size) { i ->
                        val b = list[i]
                        val ticked = b.id in f.chosen
                        val km = if (d.hasFix) com.skynav.core.Geo.distance(d.lat, d.lon, b.lat, b.lon) / 1000 else null
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = if (flying) 6.dp else 2.dp)) {
                            if (!flying) androidx.compose.material3.Checkbox(ticked, { on -> save(f.copy(chosen = if (on) f.chosen + b.id else f.chosen - b.id)) })
                            Box(Modifier.size(if (flying) 16.dp else 12.dp).background(Color(android.graphics.Color.parseColor(NavLayers.buddyColor(b.id))), CircleShape))
                            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                                Text("${b.mapName} · ${b.name}", color = Sky.text, fontSize = if (flying) 18.sp else 15.sp, maxLines = 1)
                                Text(listOfNotNull(km?.let { String.format(java.util.Locale.US, "%.1f km", it) }, "${Fmt.alt(b.alt.toDouble())} ${Fmt.altU}",
                                    "${Fmt.vario(b.vario)} ${Fmt.varioU}").joinToString(" · "), color = Sky.dim, fontSize = 12.sp)
                            }
                            if (flying) androidx.compose.material3.Button(onClick = { onWhere(b) }) { Text(if (f.follow == b.id) "Going" else "Where?", fontSize = 16.sp) }
                            else TextButton(onClick = { onWhere(b) }) { Text(if (f.follow == b.id) "Going" else "Where?") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}


/** A pilot nearby, tapped on the map: full name, glider, height, climb, distance; Go to, keep on map, list. */
/** The plane or helicopter as on the map, in one colour (white on the dark bars and lists; emoji were drawn in
 *  the phone's own colours, blue on some phones, and hard to see). */
@Composable
private fun TrafficGlyph(kind: Char, color: Color, size: androidx.compose.ui.unit.Dp) {
    val bmp = remember(kind) { NavLayers.trafficIcon(if (kind == 'H') 'H' else 'A').asImageBitmap() }
    androidx.compose.foundation.Image(bmp, if (kind == 'H') "Helicopter" else "Aircraft", Modifier.size(size),
        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(color))
}

/** Aircraft within [withinM] of you (where they are now: moved on by the age of their position), nearest first,
 *  with their distance. */
private fun trafficWithin(list: List<com.skynav.core.Traffic>, d: FlightData, withinM: Double): List<Pair<com.skynav.core.Traffic, Double>> {
    if (!d.hasFix) return emptyList()
    return list.filter { it.age() <= 60 }.map { t ->
        val (la, lo) = com.skynav.core.TrafficAlert.movedOn(t)
        t to com.skynav.core.Geo.distance(d.lat, d.lon, la, lo)
    }.filter { it.second <= withinM }.sortedBy { it.second }
}

/** Tap on the flight alert bar with several aircraft near: all of them within the alert distance, nearest first. */
@Composable
private fun TrafficListDialog(d: FlightData, withinM: Double, onClose: () -> Unit) {
    val list by FlightRepository.traffic.collectAsStateWithLifecycle()
    val near = trafficWithin(list, d, withinM)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text("${near.size} aircraft within ${Fmt.distStr(withinM)}") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                if (near.isEmpty()) Text("None now.", color = Sky.dim)
                near.forEach { (t, dist) ->
                    val dz = t.alt - d.altitude
                    val trend = when { (t.vr ?: 0.0) > 2.5 -> " ↑"; (t.vr ?: 0.0) < -2.5 -> " ↓"; else -> "" }
                    val close = dist <= com.skynav.core.TrafficAlert.H_M && kotlin.math.abs(dz) <= com.skynav.core.TrafficAlert.V_M
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        TrafficGlyph(t.kind, if (close) Color(0xFFFF5252) else Sky.text, 26.dp)
                        Column(Modifier.padding(start = 10.dp)) {
                            Text("${Fmt.distStr(dist)} · ${if (dz >= 0) "+" else "−"}${Fmt.alt(kotlin.math.abs(dz))} ${Fmt.altU}$trend",
                                fontWeight = FontWeight.Bold, fontSize = 16.sp, color = if (close) Color(0xFFD50000) else Sky.text)
                            Text(listOfNotNull(
                                listOf(t.callsign, t.type).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { if (t.kind == 'H') "Helicopter" else "Aircraft" },
                                t.gs?.let { "$it km/h" },
                                "${t.age()} s old",
                            ).joinToString(" · "), fontSize = 13.sp, color = Sky.dim)
                        }
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text("OK") } },
    )
}

@Composable
private fun TrafficDialog(id: String, d: FlightData, onClose: () -> Unit) {
    val list by FlightRepository.traffic.collectAsStateWithLifecycle()
    val t = list.firstOrNull { it.id == id } ?: run { onClose(); return }
    val dist = com.skynav.core.Geo.distance(d.lat, d.lon, t.lat, t.lon)
    val dz = t.alt - d.altitude
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text(listOf(t.callsign, t.type).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { if (t.kind == 'H') "Helicopter" else "Aircraft" }) },
        text = {
            Text(listOfNotNull(
                (if (t.kind == 'H') "Helicopter" else "Aircraft") + " · ${Fmt.distStr(dist)} away",
                "Height ${Fmt.alt(t.alt.toDouble())} ${Fmt.altU} (${if (dz >= 0) "+" else "−"}${Fmt.alt(kotlin.math.abs(dz))} ${Fmt.altU} from you)",
                t.vr?.let { "Climb ${Fmt.vario(it)} ${Fmt.varioU}" },
                t.gs?.let { "Speed $it km/h, track ${t.trk}°" },
                "Position ${t.age()} s old (ADS-B)",
            ).joinToString("\n"))
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text("OK") } },
    )
}

@Composable
private fun BuddyDialog(id: String, d: FlightData, settings: com.skynav.data.Settings, onClose: () -> Unit, onList: () -> Unit,
                        onGoTo: (com.skynav.service.Buddy) -> Unit) {
    val all by FlightRepository.buddies.collectAsStateWithLifecycle()
    val others by FlightRepository.others.collectAsStateWithLifecycle()
    val f by FlightRepository.buddyFilter.collectAsStateWithLifecycle()
    // Other Pilots (OGN…): ids start "o:"; anonymous, so no name, glider or tick box
    val other = id.startsWith("o:")
    val b = (if (other) others else all).firstOrNull { it.id == id }
    if (b == null) { LaunchedEffect(id) { onClose() }; return }   // the pilot has gone off the list
    val km = if (d.hasFix) com.skynav.core.Geo.distance(d.lat, d.lon, b.lat, b.lon) / 1000 else null
    val ticked = b.id in f.chosen
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (other) Box(Modifier.size(14.dp).background(Color(NavLayers.OTHER_COLOR_INT), CircleShape).padding(3.dp).background(Color.White, CircleShape))
                else Box(Modifier.size(14.dp).background(Color(android.graphics.Color.parseColor(NavLayers.buddyColor(b.id))), CircleShape))
                Text("  " + if (other) (if (b.short == "HG") "Hang glider" else "Paraglider") else b.name.ifBlank { b.mapName },
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            }
        },
        text = {
            Column {
if (other) Text("Another app or tracker · via ${b.glider.ifBlank { "OGN" }} · ${b.id.substringAfterLast(':').takeLast(4)}" +
                        (if (b.name.isNotBlank() && !b.name.startsWith(b.glider)) " · ${b.name}" else ""), color = Sky.dim, fontSize = 13.sp)
                else if (b.glider.isNotBlank()) Text(b.glider, color = Sky.dim, fontSize = 13.sp)
                Text("Height ${Fmt.alt(b.alt.toDouble())} ${Fmt.altU}" + (if (d.hasFix) "  (${if (b.alt >= d.altitude) "+" else ""}${Fmt.alt(b.alt - d.altitude)} ${Fmt.altU} from you)" else ""),
                    color = Sky.text, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
                Text("Climb ${Fmt.vario(b.vario)} ${Fmt.varioU}", color = if (b.vario >= 0.3) Sky.climb else Sky.text, fontSize = 16.sp)
                km?.let { Text(String.format(java.util.Locale.US, "%.1f km away", it), color = Sky.text, fontSize = 16.sp) }
                Text(if (other) (if (b.ageS >= 60) "Position ${b.ageS / 60} min ${b.ageS % 60} s old" else "Position ${b.ageS} s old") +
                        " · OGN positions lag 10–60 s: not for avoiding collisions"
                    else if (b.ageS > 60) "Position ${b.ageS / 60} min old" else "Position just now", color = Sky.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                if (!other) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    androidx.compose.material3.Checkbox(ticked, { on ->
                        val n = f.copy(chosen = if (on) f.chosen + b.id else f.chosen - b.id)
                        FlightRepository.setBuddyFilter(n); settings.buddyChosen = n.chosen
                    })
                    Text("Keep on my map when showing only ticked pilots", fontSize = 13.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onGoTo(b) }) { Text(if (f.follow == b.id) "Going there" else "Go to") } },
        dismissButton = {
            Row {
                if (!other) TextButton(onClick = onList) { Text("Buddies") }
                TextButton(onClick = onClose) { Text("Close") }
            }
        },
    )
}


/**
 * Reads the camera (bearing) in its own small scope: when the camera moves only [content] is redrawn,
 * not the composable around it.
 */
@Composable
private fun CameraScope(tick: androidx.compose.runtime.IntState, map: MapLibreMap?, content: @Composable (bearing: Double) -> Unit) {
    val bearing = if (tick.intValue >= 0) map?.cameraPosition?.bearing ?: 0.0 else 0.0
    content(bearing)
}


/**
 * Things tied to the glider, drawn over the map every screen frame so they glide with it instead of
 * hopping once a second: distance rings (centred on the glider as drawn), thermal bubbles and the core
 * target (where the lift was, carried on with the wind between GPS fixes).
 */
@Composable
private fun AroundGlider(m: MapLibreMap, follow: Boolean, d: FlightData, rings: Boolean, thermalMode: String, fixAtMs: Long) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val gl = if (follow) m.cameraPosition.target ?: LatLng(d.lat, d.lon) else LatLng(d.lat, d.lon)
    val gp = m.projection.toScreenLocation(gl)
    val np = m.projection.toScreenLocation(LatLng(gl.latitude + 100.0 / 111_320.0, gl.longitude))
    val ppm = kotlin.math.hypot((np.x - gp.x).toDouble(), (np.y - gp.y).toDouble()) / 100.0   // screen pixels per metre
    val th = d.thermal
    val dt = ((System.currentTimeMillis() - fixAtMs) / 1000.0).coerceIn(0.0, 3.0)
    val we = (d.wind?.east ?: 0.0) * dt; val wn = (d.wind?.north ?: 0.0) * dt
    val cosLat = kotlin.math.cos(Math.toRadians(d.lat))
    fun at(east: Double, north: Double) = m.projection.toScreenLocation(
        LatLng(d.lat + (north + wn) / 111_320.0, d.lon + (east + we) / (111_320.0 * cosLat)))
    val bubbles = if (thermalMode == "BUBBLES" && th.thermalling) th.samples.map { at(it.east, it.north) to it.vario } else emptyList()
    val core = if (thermalMode != "OFF" && th.thermalling && th.coreEast != null && th.coreNorth != null) at(th.coreEast!!, th.coreNorth!!) else null
    if (!rings && bubbles.isEmpty() && core == null) return
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val g = androidx.compose.ui.geometry.Offset(gp.x, gp.y)
        if (rings && ppm > 0) {
            val halfH = size.height / 2 / ppm
            val halfDiag = kotlin.math.hypot(size.width / 2.0, size.height / 2.0) / ppm
            val radii = NavLayers.RING_KM.map { it * 1000 }.filter { it >= halfH * 0.12 && it <= halfDiag }.takeLast(4)
            val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
            val ink = Color(0xFF24303D)
            // the ring labels follow Settings → Display & units → Text size, like the tile names
            val ts = androidx.compose.ui.text.TextStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = (12f * com.skynav.ui.Sky.labelScale).sp, color = ink)
            radii.forEach { r ->
                val rp = (r * ppm).toFloat()
                drawCircle(ink.copy(alpha = 0.55f), radius = rp, center = g,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.3.dp.toPx(), pathEffect = dash))
                // label on the ring, up and to the right, on a light tag
                val t = measurer.measure(Fmt.distStr(r), ts)
                val lp = androidx.compose.ui.geometry.Offset(g.x + rp * 0.7071f, g.y - rp * 0.7071f)
                val pad = 3.dp.toPx()
                drawRoundRect(Color.White.copy(alpha = 0.75f),
                    topLeft = androidx.compose.ui.geometry.Offset(lp.x - t.size.width / 2f - pad, lp.y - t.size.height / 2f),
                    size = androidx.compose.ui.geometry.Size(t.size.width + 2 * pad, t.size.height.toFloat()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
                drawText(t, topLeft = androidx.compose.ui.geometry.Offset(lp.x - t.size.width / 2f, lp.y - t.size.height / 2f))
            }
        }
        // thermal bubbles: bigger and redder where the lift was stronger
        bubbles.forEach { (p, v) ->
            val rDp = when {
                v <= -2 -> 3.0; v <= 0 -> 3 + (v + 2) / 2; v <= 1 -> 4 + 2 * v; v <= 2.5 -> 6 + (v - 1) / 1.5 * 4
                v <= 4 -> 10 + (v - 2.5) / 1.5 * 4; else -> 14.0 }
            // 50 % see-through, so the map and the track show through (as on iPhone)
            val c = Color(liftColor(v)).copy(alpha = 0.5f)
            val o = androidx.compose.ui.geometry.Offset(p.x, p.y)
            drawCircle(c, radius = rDp.toFloat().dp.toPx(), center = o)
            drawCircle(Color(0xFF3A2A00).copy(alpha = 0.5f), radius = rDp.toFloat().dp.toPx(), center = o, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
        }
        // estimated core: filled disc, dashed line from the glider, distance
        core?.let { p ->
            val o = androidx.compose.ui.geometry.Offset(p.x, p.y)
            val mag = Color(0xFFB4119B)
            drawLine(mag, g, o, 3.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.5.dp.toPx())))
            // filled disc with a white edge: easy to see on any map
            drawCircle(mag.copy(alpha = 0.85f), radius = 20.dp.toPx(), center = o)
            drawCircle(Color.White, radius = 20.dp.toPx(), center = o, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx()))
            val t = measurer.measure("${Fmt.alt(th.coreDistance ?: 0.0)} ${Fmt.altU}",
                androidx.compose.ui.text.TextStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF6D0A5E)))
            val tl = androidx.compose.ui.geometry.Offset(o.x - t.size.width / 2f, o.y + 25.dp.toPx())
            drawRoundRect(Color.White.copy(alpha = 0.8f), topLeft = tl - androidx.compose.ui.geometry.Offset(3.dp.toPx(), 0f),
                size = androidx.compose.ui.geometry.Size(t.size.width + 6.dp.toPx(), t.size.height.toFloat()),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
            drawText(t, topLeft = tl)
        }
    }
}

/** Lift colour scale of the map bubbles: −3 … +3.5 m/s over [LIFT_COLORS]. */
private fun liftColor(v: Double): Int {
    val stops = doubleArrayOf(-3.0, -1.5, 0.0, 1.0, 2.0, 3.5)
    if (v <= stops.first()) return LIFT_COLORS[0]
    if (v >= stops.last()) return LIFT_COLORS[stops.size - 1]
    val i = (0 until stops.size - 1).first { v <= stops[it + 1] }
    val f = ((v - stops[i]) / (stops[i + 1] - stops[i])).toFloat()
    return androidx.core.graphics.ColorUtils.blendARGB(LIFT_COLORS[i], LIFT_COLORS[i + 1], f)
}


// ---- Parts of the fly screen in their own functions: one huge FlyScreen function made Android refuse to load it
// (VerifyError: too many registers), so dialogs and helpers live here.

/** Landing: the map turns to satellite below the landing zone height (Settings → Glide & landing → Satellite map when
 *  low), back 50 m higher or once landed. Only with a MapTiler key, and with signal or a saved satellite area here. */
@Composable
private fun rememberLandingSatellite(data: FlightData, settings: com.skynav.data.Settings, maptilerKey: String, landingLayer: Boolean): Boolean {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var landSat by remember { mutableStateOf(false) }
    val st = settings.landingAreaAgl.toDouble(); val agl = data.agl
    val onHills by LandingHills.on
    val flyingLow = settings.landingSatellite && maptilerKey.isNotBlank() && st > 0 && landingLayer &&
        data.phase == com.skynav.core.FlightPhase.FLYING && data.hasFix && agl != null && !onHills
    LaunchedEffect(flyingLow, agl?.let { (it / 10).toInt() }) {
        if (!flyingLow) { landSat = false; return@LaunchedEffect }
        if (!landSat && agl!! <= st) {
            val cm = ctx.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val online = cm.getNetworkCapabilities(cm.activeNetwork)
                ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            if (online || OfflineMaps.satelliteSaved(data.lat, data.lon)) landSat = true
        } else if (landSat && agl!! > st + 50) landSat = false
    }
    return landSat
}

/** Tap on a forecast tile: when and where the forecast was downloaded, and a refresh. */
@Composable
private fun ForecastInfoDialog(data: FlightData, onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val fc by com.skynav.data.ForecastStore.current.collectAsStateWithLifecycle()
    var refreshing by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val f = fc
    AlertDialog(
        onDismissRequest = { onClose() },
        title = { Text("Forecast") },
        text = {
            Column {
                if (f == null) Text("No forecast downloaded yet: it comes with the first GPS fix online.", color = Sky.dim)
                else {
                    val mins = ((System.currentTimeMillis() - f.fetchedMs) / 60_000).coerceAtLeast(0)
                    val at = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(f.fetchedMs))
                    Text("Downloaded at $at (" + when { mins < 1 -> "just now"; mins < 60 -> "$mins min ago"
                        else -> "${mins / 60} h ${mins % 60} min ago" } + ")", color = Sky.text, fontSize = 16.sp)
                    val p = com.skynav.data.ForecastStore.askedFor ?: (f.lat to f.lon)
                    val km = if (data.hasFix) com.skynav.core.Geo.distance(p.first, p.second, data.lat, data.lon) / 1000 else null
                    Text("For " + String.format(java.util.Locale.US, "%.2f°N %.2f°E", p.first, p.second) +
                        (km?.let { " · " + (if (it < 1) "here" else String.format(java.util.Locale.US, "%.0f km from you", it)) } ?: ""),
                        color = Sky.dim, fontSize = 13.sp)
                    Text("Open-Meteo, best model for this area. It updates by itself every hour, and when you're 5 km away; without signal the saved one is used.",
                        color = Sky.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }
                msg?.let { Text(it, color = Sky.warn, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            TextButton(enabled = !refreshing && data.hasFix, onClick = {
                refreshing = true; msg = null
                com.skynav.data.ForecastStore.refreshNow(ctx, data.lat, data.lon) { ok ->
                    refreshing = false; msg = if (ok) null else "No connection: kept the saved forecast"
                }
            }) { Text(if (refreshing) "Refreshing…" else "Refresh now") }
        },
        dismissButton = { TextButton(onClick = { onClose() }) { Text("Close") } },
    )
}

/** Settings → GPS & altitude → Calibrate altitude: type the known elevation where you stand (on launch). */
@Composable
private fun CalibrateDialog(data: FlightData, onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var elev by remember { mutableStateOf("") }
    val n = elev.toDoubleOrNull()
    AlertDialog(
        onDismissRequest = { onClose() },
        title = { Text("Calibrate altitude") },
        text = {
            Column {
                Text("Without this the altitude is set from GPS. For the best accuracy, on launch type its known elevation" +
                    (if (data.hasFix) " (now ${Fmt.alt(data.altitude)} ${Fmt.altU})." else "."), color = Sky.dim, fontSize = 13.sp)
                OutlinedTextField(elev, { elev = it.filter { c -> c.isDigit() || c == '-' }.take(5) },
                    label = { Text("Elevation here (${Fmt.altU})") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                    modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = n != null, onClick = {
                // typed in the chosen altitude unit, set in metres
                n?.let { FlightService.send(ctx, FlightService.ACTION_SET_ALT) { putExtra(FlightService.EXTRA_ALT, it / com.skynav.core.Units.alt.factor) } }
                onClose()
                Toast.makeText(ctx, "Altitude set", Toast.LENGTH_SHORT).show()
            }) { Text("Set") }
        },
        dismissButton = { TextButton(onClick = { onClose() }) { Text("Cancel") } },
    )
}

/** Exit: stop GPS, vario and recording (saving a flight in progress) and close the app; it stays off. */
@Composable
private fun ExitDialog(data: FlightData, onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    AlertDialog(
        onDismissRequest = { onClose() },
        title = { Text("Exit SkyNav?") },
        text = { Text(if (data.phase == FlightPhase.FLYING) "You are still flying. The flight will be saved, then GPS, vario and live tracking stop."
            else "GPS, vario and live tracking stop and SkyNav closes. Open it again whenever you need it.") },
        confirmButton = {
            TextButton(onClick = {
                onClose()
                FlightService.send(ctx, FlightService.ACTION_STOP)
                (ctx as? android.app.Activity)?.finishAndRemoveTask()
            }) { Text("Exit") }
        },
        dismissButton = { TextButton(onClick = { onClose() }) { Text("Cancel") } },
    )
}

/** Side view (Layers → Side view): its profile, and its height (0 = hidden: only near hills, by default). */
@Composable
private fun rememberSideView(data: FlightData, airspace: List<com.skynav.core.Airspace>, terrain: com.skynav.core.GroundElevation,
                             settings: com.skynav.data.Settings, layerOn: Boolean, editing: Boolean): Pair<SideCalc?, androidx.compose.ui.unit.Dp> {
    val sideCalc = if (layerOn && data.hasFix)
        rememberSideProfile(data, airspace, terrain, settings.arrivalGlide.toDouble().coerceAtLeast(2.0)) else null
    var sideNeeded by remember { mutableStateOf(false) }
    var lastHillMs by remember { mutableLongStateOf(0L) }
    val sideAuto = settings.sideViewAuto
    LaunchedEffect(sideCalc?.result, sideAuto, data.thermal.circling, data.phase) {
        val r = sideCalc?.result
        val gliding = data.phase == com.skynav.core.FlightPhase.FLYING && !data.thermal.circling && !data.thermal.thermalling
        val hill = gliding && r != null && com.skynav.core.SideProfile.hillAhead(r) != null
        val now = System.currentTimeMillis()
        if (hill) lastHillMs = now
        sideNeeded = hill || (gliding && now - lastHillMs < 15_000)
        // ✕ lasts until this hill is behind you (auto), or until you land
        if ((sideAuto && !sideNeeded) || data.phase == com.skynav.core.FlightPhase.LANDED) SideViewClose.closed.value = false
    }
    val closed by SideViewClose.closed
    val sideH = if (sideCalc != null && !editing && !closed && (!sideAuto || sideNeeded)) {
        // the same size in portrait and landscape (from the screen's longer side), room for its large text
        (maxOf(LocalConfiguration.current.screenHeightDp, LocalConfiguration.current.screenWidthDp) * 0.17f).coerceIn(130f, 170f).dp
    } else 0.dp
    return sideCalc to sideH
}

/** A tapped pilot's dot (buddy or OGN) or aircraft ("t:…"), and the SkyNav Buddies list (pilotsOpen). */
@Composable
private fun PilotDialogs(buddyTapped: String?, pilotsOpen: Boolean, data: FlightData, settings: com.skynav.data.Settings,
                         onTapped: (String?) -> Unit, onPilots: (Boolean) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Tap on a pilot's dot: who it is, height and climb, and what you can do
    buddyTapped?.takeIf { it.startsWith("t:") }?.let { id ->
        if (id == "t:*") TrafficListDialog(data, settings.flightAlertKm * 1000.0) { onTapped(null) }
        else TrafficDialog(id.removePrefix("t:"), data) { onTapped(null) } }
    buddyTapped?.takeIf { !it.startsWith("t:") }?.let { id -> BuddyDialog(id, data, settings, { onTapped(null) }, { onPilots(true); onTapped(null) }) { b ->
        FlightRepository.setBuddyFilter(FlightRepository.buddyFilter.value.copy(follow = b.id))
        FlightService.send(ctx, FlightService.ACTION_GOTO) {
            putExtra(FlightService.EXTRA_NAME, if (b.id.startsWith("o:")) "${b.short} ${b.id.takeLast(4)}" else b.name.ifBlank { b.mapName }); putExtra(FlightService.EXTRA_LAT, b.lat)
            putExtra(FlightService.EXTRA_LON, b.lon); putExtra(FlightService.EXTRA_ELEV, 0.0)
        }
        onTapped(null)
    } }

    if (pilotsOpen) PilotsDialog(data, settings, { onPilots(false) }) { b ->
        // Where is …: Go to follows this pilot (their position is updated as it comes in)
        FlightRepository.setBuddyFilter(FlightRepository.buddyFilter.value.copy(follow = b.id))
        FlightService.send(ctx, FlightService.ACTION_GOTO) {
            putExtra(FlightService.EXTRA_NAME, b.name.ifBlank { b.mapName }); putExtra(FlightService.EXTRA_LAT, b.lat)
            putExtra(FlightService.EXTRA_LON, b.lon); putExtra(FlightService.EXTRA_ELEV, 0.0)
        }
        onPilots(false)
    }
}

/** When the 🔊 readout may start again: after the one being read (≈ 80 ms a letter) and 2 s more. */
private object ReadoutGuard { @Volatile var until = 0L }
