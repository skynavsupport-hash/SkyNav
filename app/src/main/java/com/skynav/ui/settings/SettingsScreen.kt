package com.skynav.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skynav.SkyNavApp
import com.skynav.core.AltUnit
import com.skynav.core.DistUnit
import com.skynav.core.SpeedUnit
import com.skynav.core.Units
import com.skynav.core.VarioUnit
import com.skynav.service.FlightService
import com.skynav.ui.Fmt
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.foundation.layout.heightIn
import com.skynav.ui.Sky
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Settings: first what a new pilot sets up, in this order (Pilot, Bluetooth vario, Task,
 * waypoints & airspace, Offline maps), then every other section A–Z, and inside each section its parts and items
 * A–Z (an item's own options stay right under it). Each section is folded (one open at a time) with a one-line
 * summary of its current values; explanations live in Help (☰ → Help, or the ? at the top).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit, onHelp: () -> Unit = {},
    onOpenTask: () -> Unit = {}, onOpenOffline: () -> Unit = {}, onOpenDevices: () -> Unit = {},
    onEditLayout: () -> Unit = {}, onDemo: () -> Unit = {}, onStopGps: () -> Unit = {}, onCalibrate: () -> Unit = {},
    onBuddies: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val s = (ctx.applicationContext as SkyNavApp).settings
    var open by rememberSaveable { mutableStateOf("") }
    fun fold(id: String) = { open = if (open == id) "" else id }

    Column(Modifier.fillMaxSize().background(Sky.bg).safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Sky.text) }
            Text("Settings", color = Sky.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onHelp) { Icon(Icons.AutoMirrored.Filled.HelpOutline, "Help", tint = Sky.text) }
        }
        // search: tap a result to open its section (or screen)
        var query by rememberSaveable { mutableStateOf("") }
        SearchBox(query, "Search settings") { query = it }
        val scroll = rememberScrollState()
        // for the simulator and GPS buttons: what's running now
        val gpsOn by com.skynav.service.FlightRepository.running.collectAsState()
        val simOn by com.skynav.service.FlightRepository.demo.collectAsState()
        val phase = com.skynav.service.FlightRepository.data.collectAsState().value.phase
        val flyingNow = phase == com.skynav.core.FlightPhase.FLYING && !simOn
        if (query.isNotBlank()) {
            val hits = SETTING_HITS.filter { matches(query, it.name, it.where, it.words) }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (hits.isEmpty()) Text("No setting found for \"$query\". Help (?) explains every feature.", color = Sky.dim, fontSize = 14.sp)
                hits.forEach { h ->
                    Column(Modifier.fillMaxWidth().background(Sky.panelSolid, androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                        .clickable {
                            query = ""
                            when (h.nav) {
                                "devices" -> onOpenDevices(); "layout" -> onEditLayout(); "task" -> onOpenTask()
                                "offline" -> onOpenOffline(); "demo" -> onDemo(); "calib" -> onCalibrate(); "gps" -> onStopGps(); "buddies" -> onBuddies()
                                else -> open = h.fold.orEmpty()
                            }
                        }.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text(h.name, color = Sky.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(h.where, color = Sky.dim, fontSize = 12.sp)
                    }
                }
            }
            return@Column
        }
        Column(
            Modifier.verticalScroll(scroll).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // First what a new pilot sets up (in this order), then every other section A–Z
            GroupHead("Setup")
            // ---- Pilot
            var pilot by remember { mutableStateOf(s.pilotName) }
            var glider by remember { mutableStateOf(s.gliderType) }
            Fold("Pilot & wing", if (pilot.isBlank()) "Not set – needed for your IGC files" else listOf(pilot, glider).filter { it.isNotBlank() }.joinToString(" · "),
                open == "pilot", fold("pilot"), summaryColor = if (pilot.isBlank()) Sky.warn else Sky.dim) {
                OutlinedTextField(glider, { glider = it; s.gliderType = it }, label = { Text("Glider (e.g. Ozone Rush 6)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(pilot, { pilot = it; s.pilotName = it }, label = { Text("Pilot name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                // Wing polar for the estimated netto (any vario). Pick the wing model (sets its class and published speeds)
                // or "Other wing" + class; the four fields show the figures in use and can be overwritten.
                var pcls by remember { mutableStateOf(s.polarClass) }
                var pwing by remember { mutableStateOf(s.polarWing) }
                var wingMenu by remember { mutableStateOf(false) }
                var polarRev by remember { mutableStateOf(0) }   // bumps when the wing changes, to refill the fields
                fun pickWing(name: String, cls: String) {
                    pwing = name; pcls = cls; s.polarWing = name; s.polarClass = cls
                    s.polarTrimKmh = 0f; s.polarTrimSink = 0f; s.polarFullKmh = 0f; s.polarFullSink = 0f   // back to this wing's figures
                    // XContest claims use the same class (a tandem pilot's choice is kept)
                    if (com.skynav.data.XContestClient.category(ctx) != "T")
                        com.skynav.data.XContestClient.setCategory(ctx, com.skynav.core.Polar.xcontestCategory(cls))
                    // no glider typed yet: the picked model becomes the glider name (IGC header, XContest)
                    val model = com.skynav.core.Polar.xcontestGlider(name)
                    if (glider.isBlank() && model.isNotEmpty()) { glider = model; s.gliderType = model }
                    polarRev++; wingMenu = false
                }
                androidx.compose.foundation.layout.Box {
                    OutlinedTextField(
                        value = if (pwing.isNotEmpty()) "$pwing  (${com.skynav.core.Polar.CLASS_NAMES[pcls] ?: pcls})"
                            else "Other wing: ${com.skynav.core.Polar.CLASS_NAMES[pcls] ?: pcls}",
                        onValueChange = {}, readOnly = true, singleLine = true,
                        label = { Text("Wing model (tap to choose)") },
                        trailingIcon = { Icon(Icons.Filled.ArrowDropDown, "Choose wing", tint = Sky.text) },
                        modifier = Modifier.fillMaxWidth())
                    androidx.compose.foundation.layout.Box(Modifier.matchParentSize().clickable { wingMenu = true })
                    androidx.compose.material3.DropdownMenu(expanded = wingMenu, onDismissRequest = { wingMenu = false },
                        modifier = Modifier.heightIn(max = 420.dp)) {
                        com.skynav.core.Polar.WINGS_SORTED.forEach { (name, cls) ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("$name  ·  ${com.skynav.core.Polar.CLASS_NAMES[cls] ?: cls}") },
                                onClick = { pickWing(name, cls) })
                        }
                        com.skynav.core.Polar.CLASSES.keys.forEach { cls ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("Other wing: " + (com.skynav.core.Polar.CLASS_NAMES[cls] ?: cls), color = Sky.dim) },
                                onClick = { pickWing("", cls) })
                        }
                    }
                }
                val pd = com.skynav.core.Polar.of(pcls, wing = pwing)   // this wing's figures, before the pilot's own
                @Composable fun polarNum(label: String, stored: Float, dflt: Double, decimals: Int, save: (Float) -> Unit, mod: Modifier) {
                    var t by remember(polarRev) { mutableStateOf(
                        if (stored > 0f) stored.toString().removeSuffix(".0") else "%.${decimals}f".format(Locale.US, dflt)) }
                    OutlinedTextField(t, { x -> t = x.filter { c -> c.isDigit() || c == '.' }.take(5); save(t.toFloatOrNull() ?: 0f) },
                        label = { Text(label) }, singleLine = true, modifier = mod,
                        keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    polarNum("Trim km/h", s.polarTrimKmh, pd.trimKmh, 0, { s.polarTrimKmh = it }, Modifier.weight(1f))
                    polarNum("Trim sink m/s", s.polarTrimSink, pd.trimSink, 2, { s.polarTrimSink = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    polarNum("Full bar km/h", s.polarFullKmh, pd.fullKmh, 0, { s.polarFullKmh = it }, Modifier.weight(1f))
                    polarNum("Full bar sink m/s", s.polarFullSink, pd.fullSink, 2, { s.polarFullSink = it }, Modifier.weight(1f))
                }
                // XContest login, saved the first time you claim a flight from Tracklogs
                val ctx = androidx.compose.ui.platform.LocalContext.current
                var xcUser by remember { mutableStateOf(com.skynav.data.XContestClient.username(ctx)) }
                // what this build can do (keys come from local.properties when the app is built)
                Text("XContest direct claim: " + (if (com.skynav.data.XContestClient.available) "on" else "off (no key in this build)") +
                    " · IGC signing: " + (if (com.skynav.BuildConfig.IGC_SIGN_KEY.isNotBlank()) "on" else "off"), color = Sky.dim, fontSize = 12.sp)
                if (xcUser.isNotBlank()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("XContest: $xcUser", color = Sky.dim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { com.skynav.data.XContestClient.forgetAccount(ctx); xcUser = "" }) { Text("Sign out") }
                }
                var short by remember { mutableStateOf(s.shortName) }
                OutlinedTextField(short, { v -> short = v.trim().uppercase().take(3); s.shortName = short }, label = { Text("Your code on live maps (3 letters)") },
                    placeholder = { Text(com.skynav.service.Buddy.codeOf(s.pilotName).ifBlank { "e.g. ALT" }) },
                    supportingText = { Text("Shown next to your glider on other pilots' maps. Empty: the first 3 letters of your name.") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
            }
            NavRow(Icons.Filled.Bluetooth, "Bluetooth vario", "Connect an external vario or GPS", onClick = onOpenDevices)
            NavRow(Icons.Filled.Flag, "Task, waypoints & airspace", "Load tasks (QR, .xctsk), waypoint and airspace files", onClick = onOpenTask)
            NavRow(Icons.Filled.DownloadForOffline, "Offline maps & region packs", "Maps, relief and contours without signal", onClick = onOpenOffline)
            GroupHead("All settings A–Z")

            // ---- About (+ what this phone's sensors can do)
            val version = remember {
                runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
            }
            val sm = remember { ctx.getSystemService(android.hardware.SensorManager::class.java) }
            val hasBaro = remember { sm.getDefaultSensor(android.hardware.Sensor.TYPE_PRESSURE) != null }
            val hasMotion = remember {
                sm.getDefaultSensor(android.hardware.Sensor.TYPE_LINEAR_ACCELERATION) != null &&
                    sm.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY) != null
            }
            Fold("About", "SkyNav $version · ${android.os.Build.MODEL}" + if (hasBaro) "" else " · no barometer",
                open == "about", fold("about"), summaryColor = if (hasBaro) Sky.dim else Sky.warn) {
                Text("SkyNav $version – free paragliding flight computer", color = Sky.text)
                UpdateCheck()
                Text("${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}", color = Sky.text, fontWeight = FontWeight.SemiBold)
                Text((if (hasBaro) "✓" else "✗") + " Barometer", color = if (hasBaro) Sky.climb else Sky.strongSink)
                Text((if (hasMotion) "✓" else "✗") + " Motion sensors", color = if (hasMotion) Sky.climb else Sky.strongSink)
                if (!hasBaro) Text("Without a barometer the vario is slower – a Bluetooth vario is recommended (see Help).",
                    color = Sky.dim, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onHelp) { Text("Help") }
                    OutlinedButton(onClick = {
                        runCatching {
                            ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(com.skynav.AppConfig.LIVE_SERVER + "/privacy")))
                        }
                    }) { Text("Privacy policy") }
                }
                Text("Maps © OpenStreetMap contributors, OpenFreeMap · Terrain: Mapzen / AWS Terrain Tiles · " +
                    "Forecast: Open-Meteo · Thermals & skyways: thermal.kk7.ch (Michael von Känel) · Live tracking via SkyLines / FlyXC.",
                    color = Sky.dim, fontSize = 12.sp)
            }

            // ---- Air traffic (what each does: Help and the manual)
            var fAlert by remember { mutableStateOf(s.flightAlert) }
            var fKm by remember { mutableStateOf(s.flightAlertKm) }
            var tRed by remember { mutableStateOf(s.trafficRed) }
            var tAmber by remember { mutableStateOf(s.trafficAmber) }
            var redM by remember { mutableStateOf(s.trafficRedM) }
            var amberM by remember { mutableStateOf(s.trafficAmberM) }
            Fold("Air traffic", (if (fAlert) "Flight alert $fKm km" else "Flight alert off") + " · " +
                (if (tRed) "red $redM m" else "red off") + " · " + (if (tAmber) "amber $amberM m" else "amber off"),
                open == "traffic", fold("traffic")) {
                Toggle("Flight alert", fAlert) { fAlert = it; s.flightAlert = it }
                if (fAlert) Choice("Flight Alert Radius", listOf(5, 10, 20, 30, 50).map { "$it" to "$it km" }, "$fKm") {
                    fKm = it.toInt(); s.flightAlertKm = fKm }
                Toggle("Red alert", tRed) { tRed = it; s.trafficRed = it }
                if (tRed) Choice("Pilot Red Zone", listOf(200, 500).map { "$it" to "$it m" }, "$redM") {
                    redM = it.toInt(); s.trafficRedM = redM }
                Toggle("Amber alert", tAmber) { tAmber = it; s.trafficAmber = it }
                if (tAmber) Choice("Pilot Amber Zone", listOf(500, 1000).map { "$it" to if (it == 1000) "1 km" else "$it m" }, "$amberM") {
                    amberM = it.toInt(); s.trafficAmberM = amberM }
            }

            // ---- Airspace warnings
            var airClasses by remember { mutableStateOf(s.airspaceClasses) }
            var airH by remember { mutableFloatStateOf(s.airspaceHorizontal) }
            var airV by remember { mutableFloatStateOf(s.airspaceVertical) }
            var airWarn by remember { mutableStateOf(s.airspaceWarn) }
            Fold("Airspace warnings", if (!airWarn) "Off" else "${airClasses.size} classes · ${airH.toInt()} m sideways · ${airV.toInt()} m vertically",
                open == "air", fold("air")) {
                Toggle("Airspace warnings (banner and sound)", airWarn) { airWarn = it; s.airspaceWarn = it }
                Text("They also stay off while Layers → Airspace is off. Loading airspace turns that layer on.", color = Sky.dim, fontSize = 12.sp)
                Text("Classes to warn of", color = Sky.dim, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("A", "B", "C", "D", "E", "F", "G", "CTR", "TMA", "R", "P", "Q", "TMZ", "RMZ", "W", "GP").forEach { c ->
                        FilterChip(c in airClasses, {
                            airClasses = if (c in airClasses) airClasses - c else airClasses + c
                            s.airspaceClasses = airClasses
                        }, { Text(c) })
                    }
                }
                Labeled("Warn within ${airH.toInt()} m sideways") {
                    Slider(airH, { airH = it; s.airspaceHorizontal = it }, valueRange = 100f..2000f, steps = 18)
                }
                Labeled("Warn within ${airV.toInt()} m vertically") {
                    Slider(airV, { airV = it; s.airspaceVertical = it }, valueRange = 30f..300f, steps = 26)
                }
            }

            // Some phones (Motorola, Xiaomi, Samsung, OnePlus …) close background apps to save battery: let the
            // pilot set SkyNav to "Unrestricted" so a minimised SkyNav keeps the vario and tracking going
            val pm = remember { ctx.getSystemService(android.os.PowerManager::class.java) }
            val unrestricted = remember(s) { pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true }
            NavRow(Icons.Filled.BatteryChargingFull, "Battery & background",
                if (unrestricted) "Battery use is unrestricted: SkyNav keeps running when minimised"
                else "Your phone may close SkyNav when minimised. Tap, then Battery → Unrestricted",
                onClick = {
                    runCatching {
                        ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:" + ctx.packageName)))
                    }
                })

            // ---- Calls & notifications (quiet in flight)
            Fold("Calls & notifications", if (s.quietFlight) "Quiet in flight: no calls or notifications while flying" else "Calls and notifications as usual in flight",
                open == "quiet", fold("quiet")) {
                QuietFlightSetup(s)
            }

            // ---- Competition
            var voice by remember { mutableStateOf(s.voiceAnnounce) }
            var window by remember { mutableFloatStateOf(s.startWindowMin.toFloat()) }
            var ceilM by remember { mutableFloatStateOf(s.ceiling) }
            var ceilText by remember { mutableStateOf(if (s.ceiling > 0) Fmt.alt(s.ceiling.toDouble()) else "") }
            var warnBand by remember { mutableFloatStateOf(s.ceilingWarn) }
            var compCode by remember { mutableStateOf(s.compCode) }
            var compAuto by remember { mutableStateOf(s.compAutoSend) }
            var compName by remember { mutableStateOf<String?>(null) }
            Fold("Competition",
                listOfNotNull(if (compCode.length == 6) "Comp $compCode" + (if (compAuto) " (auto-send)" else "") else null,
                    if (voice) "Voice on" else "Voice off",
                    if (ceilM > 0) "ceiling ${Fmt.alt(ceilM.toDouble())} ${Fmt.altU}" else "no ceiling").joinToString(" · "),
                open == "comp", fold("comp")) {
                OutlinedTextField(
                    ceilText,
                    { v ->
                        ceilText = v.filter { it.isDigit() }.take(5)
                        val n = ceilText.toDoubleOrNull()
                        // typed in the chosen altitude unit, stored in metres
                        ceilM = if (n == null || n <= 0) 0f else (n / Units.alt.factor).toFloat()
                        s.ceiling = ceilM
                    },
                    label = { Text("Altitude ceiling (${Fmt.altU} above sea level, empty = off)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (ceilM > 0) Labeled("Warn ${Fmt.alt(warnBand.toDouble())} ${Fmt.altU} before the ceiling") {
                    Slider(warnBand, { warnBand = it; s.ceilingWarn = it }, valueRange = 20f..300f, steps = 27)
                }
                // comp scoring on the SkyNav server: tracks go to the organiser after landing
                OutlinedTextField(
                    compCode,
                    { v -> compCode = com.skynav.data.CompClient.clean(v); s.compCode = compCode; compName = null },
                    label = { Text("Comp code from the organiser (empty = not in a comp)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                if (compCode.length == 6) {
                    LaunchedEffect(compCode) {
                        compName = "Checking…"
                        compName = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.skynav.data.CompClient.check(compCode) }
                            .fold({ "✓ $it" }, { "✗ ${it.message}" })
                    }
                    compName?.let { Text(it, color = if (it.startsWith("✗")) Sky.warn else Sky.dim, fontSize = 13.sp) }
                    Toggle("Send my track to the comp after landing", compAuto) { compAuto = it; s.compAutoSend = it }
                    Text("Your pilot name (${s.pilotName.ifBlank { "not set!" }}) and glider go with the track. You can also send or re-send a flight from Tracklogs.",
                        color = Sky.dim, fontSize = 12.sp)
                }
                Labeled("Start countdown ${window.toInt()} min before the gate") {
                    Slider(window, { window = it; s.startWindowMin = it.toInt() }, valueRange = 1f..30f, steps = 28)
                }
                Toggle("Voice: task started, end of speed section, goal", voice) { voice = it; s.voiceAnnounce = it }
                var tagged by remember { mutableStateOf(s.voiceTagged) }
                Toggle("Voice: turnpoint tagged (\"TP01 tagged\")", tagged) { tagged = it; s.voiceTagged = it }
            }

            // ---- Display & units
            var screenOn by remember { mutableStateOf(s.keepScreenOn) }
            var autoRot by remember { mutableStateOf(s.autoRotate) }
            var altU by remember { mutableStateOf(s.altUnit) }
            var speedU by remember { mutableStateOf(s.speedUnit) }
            var varioU by remember { mutableStateOf(s.varioUnit) }
            var distU by remember { mutableStateOf(s.distUnit) }
            Fold("Display & units", (if (screenOn) "Screen stays on" else "Screen may turn off") + " · " + (if (autoRot) "rotates" else "portrait") + " · " +
                    listOf(altU, speedU, varioU, distU).joinToString(" · ") { unitLabel(it) },
                open == "display", fold("display")) {
                Toggle("Keep screen on while flying screen is open", screenOn) { screenOn = it; s.keepScreenOn = it }
                var fullScr by remember { mutableStateOf(s.fullScreen) }
                Toggle("Full screen while flying", fullScr) { fullScr = it; s.fullScreen = it }
                Text("No status or navigation bar (swipe from the edge to see them), and the map and tiles to the very edges, under the camera cut-out too.",
                    color = Sky.dim, fontSize = 12.sp)
                var landSplit by remember { mutableStateOf(s.landSplit) }
                Toggle("Landscape split screen", landSplit) { landSplit = it; s.landSplit = it }
                Text(if (autoRot) "In landscape: the map with all its controls on the left half (the aircraft flight alert at its bottom); your tiles, as cards, and the side view below them on the right half (arrange the tiles there by holding one). For tablets and phones on a landscape mount."
                    else "In landscape: the map on the left half; the side view and your tiles on the right half. Needs Screen rotation: Automatic.",
                    color = Sky.dim, fontSize = 12.sp)
                var askPagesReset by remember { mutableStateOf(false) }
                if (askPagesReset) androidx.compose.material3.AlertDialog(
                    onDismissRequest = { askPagesReset = false },
                    title = { Text("Reset instrument pages?") },
                    text = { Text("All your pages (portrait, landscape and split screen) go back to the standard Task and XC layouts. This can't be undone.") },
                    confirmButton = { TextButton(onClick = {
                        askPagesReset = false
                        s.pagesStd = ""; s.pagesLand = ""; s.pagesSplit = ""
                        android.widget.Toast.makeText(ctx, "Instrument pages reset", android.widget.Toast.LENGTH_SHORT).show()
                    }) { Text("Reset", color = Sky.strongSink) } },
                    dismissButton = { TextButton(onClick = { askPagesReset = false }) { Text("Cancel") } },
                )
                OutlinedButton(onClick = { askPagesReset = true }) { Text("Reset Instrument pages") }
                Choice("Screen rotation", listOf("PORTRAIT" to "Portrait", "AUTO" to "Automatic"), if (autoRot) "AUTO" else "PORTRAIT") {
                    autoRot = it == "AUTO"; s.autoRotate = autoRot
                    (ctx as? com.skynav.ui.MainActivity)?.applyRotation()
                }
                var textSize by remember { mutableStateOf(s.textSize) }
                Choice("Text size (tile names, map labels and distance rings)", listOf("0" to "Small", "1" to "Medium", "2" to "Large", "3" to "Extra large"),
                    textSize.toString()) {
                    textSize = it.toInt(); s.textSize = textSize
                    com.skynav.ui.Sky.labelScale = com.skynav.ui.textScale(textSize)
                }
                // banners, alerts and the side view: the pilot can hold and drag them on the flight screen
                SubHead("Banners")
                Text("Hold a banner or alert about ½ s and drag it to where it hides the least (an aircraft on the map, your glider); " +
                    "it stays there. The side view moves the same way.", color = Sky.dim, fontSize = 12.sp)
                var movedBack by remember { mutableStateOf(false) }
                OutlinedButton(onClick = { s.resetMoves(); movedBack = true }) { Text(if (movedBack) "✓ Back in place" else "Put banners and side view back") }
                SubHead("Averaging of the numbers")
                var vAvg by remember { mutableFloatStateOf(s.varioAvgSec) }
                Choice("Vario number smoothed over", listOf(0.5f, 1f, 2f, 3f, 5f).map { "$it" to (if (it < 1f) "½ s" else "${it.toInt()} s") }, "$vAvg") {
                    vAvg = it.toFloat(); s.varioAvgSec = vAvg }
                var nAvg by remember { mutableStateOf(s.nettoAvgSec) }
                Choice("Netto averaged over (Vector Vario and SkyNav's estimate)", listOf(1, 2, 3, 5, 10).map { "$it" to "$it s" }, "$nAvg") {
                    nAvg = it.toInt(); s.nettoAvgSec = nAvg }
                var aAvg by remember { mutableStateOf(s.avgSec) }
                Choice("Average vario and Average netto over", listOf(10, 20, 30, 60).map { "$it" to "$it s" }, "$aAvg") {
                    aAvg = it.toInt(); s.avgSec = aAvg }
                Text("Short reacts at once but jumps around; long is steady. The vario sound always follows the climb at once. Best climb stays the best 30 s. The glide ratio's averaging is under Glide & landing.",
                    color = Sky.dim, fontSize = 12.sp)
                SubHead("Units")
                Choice("Altitude", AltUnit.entries.map { it.name to it.label }, altU) { altU = it; s.altUnit = it }
                Choice("Distance", DistUnit.entries.map { it.name to it.label }, distU) { distU = it; s.distUnit = it }
                Choice("Speed", SpeedUnit.entries.map { it.name to it.label }, speedU) { speedU = it; s.speedUnit = it }
                Choice("Vario", VarioUnit.entries.map { it.name to it.label }, varioU) { varioU = it; s.varioUnit = it }
            }

            // ---- Flight archive: My flights on a computer, Air buddies (FlightArchive.kt)
            Fold("Flight archive", when (s.flightArchive) { "pub" -> "Public · My flights, Air buddies"; "me" -> "Only me · My flights"; else -> "Off" },
                open == "arc", fold("arc")) {
                FlightArchiveSettings(s, open == "arc")
            }

            // ---- Glide & landing: every glide ratio in one place, the landing zone and the side view
            var arrGlide by remember { mutableFloatStateOf(s.arrivalGlide) }
            var glideAvg by remember { mutableStateOf(s.glideAvgSec) }
            var landAgl by remember { mutableFloatStateOf(s.landingAreaAgl) }
            var landLd by remember { mutableFloatStateOf(s.landingGlide) }
            var sideAuto by remember { mutableStateOf(s.sideViewAuto) }
            Fold("Glide & landing", "arrival glide ${fmt(arrGlide)}" + (if (landAgl > 0) " · landing zone below ${Fmt.alt(landAgl.toDouble())} ${Fmt.altU}" else " · no landing zone") +
                    " · side view " + (if (sideAuto) "near hills" else "always"),
                open == "glide", fold("glide")) {
                Choice("Glide ratio (L/D tile and touchdown dot) averaged over", listOf(5, 10, 20, 30, 60).map { "$it" to "$it s" }, "$glideAvg") {
                    glideAvg = it.toInt(); s.glideAvgSec = glideAvg
                }
                Text("Short reacts at once to the speed bar or sink but jumps around; long is steady.", color = Sky.dim, fontSize = 12.sp)
                Labeled("Glide ratio for arrival (takeoff line, goal, side view): ${fmt(arrGlide)}") {
                    Slider(arrGlide, { arrGlide = it; s.arrivalGlide = it }, valueRange = 4f..12f, steps = 15)
                }
                Choice("Landing zone: show below", listOf(0f, 100f, 150f, 200f, 300f, 400f, 500f).map {
                    "$it" to (if (it == 0f) "Off" else "${Fmt.alt(it.toDouble())} ${Fmt.altU}") }, "$landAgl") { landAgl = it.toFloat(); s.landingAreaAgl = landAgl }
                if (landAgl > 0) {
                    val pol = s.polar(); val wingLd = pol.trimKmh / pol.trimSink / 3.6
                    Choice("Landing zone glide (outer ring)", listOf(0f, 5f, 6f, 7f, 8f, 9f).map {
                        "$it" to (if (it == 0f) "My wing (${String.format(java.util.Locale.US, "%.1f", wingLd)})" else "${it.toInt()}") }, "$landLd") {
                        landLd = it.toFloat(); s.landingGlide = landLd }
                    Text("Two rings around you once you're this low above the ground: the outer one at the better of this glide and the one you're getting now, the inner at a glide 30% worse (sinking air, the turns of your approach). Both are worked out with the wind and the terrain, so they're short upwind and towards rising ground. Not on a hill (the ground within 500 m rising or falling 100 m or more): low there you're soaring the slope, so it stays off.",
                        color = Sky.dim, fontSize = 12.sp)
                    var landSat by remember { mutableStateOf(s.landingSatellite) }
                    Toggle("Satellite map when low", landSat) { landSat = it; s.landingSatellite = it }
                    Text(if (s.maptilerKey.isBlank()) "Needs a MapTiler key (Settings → Map)."
                        else "Below the landing zone height the map turns to satellite, so you see the real fields, trees and wires to pick your landing; back to your map once you're 50 m higher, or landed. Without signal only inside an area saved with its satellite map (Offline maps).",
                        color = Sky.dim, fontSize = 12.sp)
                }
                Choice("Side view (when on in Layers)", listOf("AUTO" to "Only near hills", "ALWAYS" to "Always"), if (sideAuto) "AUTO" else "ALWAYS") {
                    sideAuto = it == "AUTO"; s.sideViewAuto = sideAuto
                }
                Text("Only near hills: appears while you glide towards a hill within 5 km that you'd pass less than 50 m above (or not clear), hides when it's behind you or you circle. Its ✕ closes it until the next hill (or until you land, when set to Always).",
                    color = Sky.dim, fontSize = 12.sp)
            }

            // ---- GPS & altitude (were ☰ → Calibrate altitude and ☰ → Turn off GPS & vario)
            Fold("GPS & altitude", if (gpsOn) "GPS & vario on" else "GPS & vario off", open == "gps", fold("gps")) {
                OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = onCalibrate) { Text("Calibrate altitude") }
                OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = gpsOn && !flyingNow && !simOn, onClick = onStopGps) { Text("Turn off GPS & vario") }
            }

            // ---- Map
            var autoZoomXc by remember { mutableStateOf(s.autoZoomXc) }
            var zoomBtns by remember { mutableStateOf(s.zoomButtons) }
            var leeH by remember { mutableStateOf(s.leeWindHeight) }
            var maptilerKey by remember { mutableStateOf(s.maptilerKey) }
            var leeOp by remember { mutableFloatStateOf(s.leeOpacity) }
            var kk7Op by remember { mutableFloatStateOf(s.kk7Opacity) }
            var adaptive by remember { mutableStateOf(s.adaptiveColours) }
            var windFixed by remember { mutableStateOf(s.windFixed) }
            var calmAll by remember { mutableStateOf(s.convCalmAll) }
            Fold("Map", "lee wind ${leeLabel(leeH)}" + (if (autoZoomXc) " · auto zoom" else "") + if (maptilerKey.isBlank()) " · no satellite key" else " · satellite key set",
                open == "map", fold("map")) {
                // all the opacities on one scale: 10–100 % in 5 % steps
                @Composable fun Opacity(label: String, v: Float, set: (Float) -> Unit) =
                    Labeled("$label ${Math.round(v * 100)}%") { Slider(v, { set(Math.round(it * 20) / 20f) }, valueRange = 0.1f..1f, steps = 17) }
                Toggle("Auto zoom by height", autoZoomXc) { autoZoomXc = it; s.autoZoomXc = it }
                Toggle("Show +/− zoom buttons", zoomBtns) { zoomBtns = it; s.zoomButtons = it }
                Choice("Convergence calm shading", listOf("REL" to "Only where calmer than around", "ALL" to "All wind under 8 km/h (like Windy)"),
                    if (calmAll) "ALL" else "REL") { calmAll = it == "ALL"; s.convCalmAll = calmAll }
                Choice("Height colours (SkyNav map)", listOf("FIXED" to "Fixed", "REL" to "Relative to screen"),
                    if (adaptive) "REL" else "FIXED") { adaptive = it == "REL"; s.adaptiveColours = adaptive }
                Choice("Lee side: wind at", listOf("AUTO", "GROUND", "1200", "1500", "2000", "2500", "3000").map { it to leeLabel(it) }, leeH) {
                    leeH = it; s.leeWindHeight = it
                }
                OutlinedTextField(maptilerKey, { maptilerKey = it.trim(); s.maptilerKey = maptilerKey },
                    label = { Text("MapTiler key (satellite map, free)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Choice("Wind arrow", listOf("RING" to "Around the compass", "FIXED" to "Fixed (hold and drag to move)"),
                    if (windFixed) "FIXED" else "RING") { windFixed = it == "FIXED"; s.windFixed = windFixed }
                SubHead("Layer opacity")
                var convOp by remember { mutableFloatStateOf(s.convergenceOpacity) }
                var trigOp by remember { mutableFloatStateOf(s.triggersOpacity) }
                var landOp by remember { mutableFloatStateOf(s.landingOpacity) }
                Opacity("Convergence", convOp) { convOp = it; s.convergenceOpacity = it }
                Opacity("kk7 hotspots", kk7Op) { kk7Op = it; s.kk7Opacity = it }
                Opacity("Landing zone", landOp) { landOp = it; s.landingOpacity = it }
                Opacity("Lee side", leeOp) { leeOp = it; s.leeOpacity = it }
                Opacity("Thermal triggers", trigOp) { trigOp = it; s.triggersOpacity = it }
            }

            // ---- Live tracking & nearby pilots
            var shareLive by remember { mutableStateOf(s.shareLive) }
            var publicMap by remember { mutableStateOf(s.publicMap) }
            var showNearby by remember { mutableStateOf(s.showNearby) }
            var sky by remember { mutableStateOf(s.skylinesEnabled) }
            var skyKey by remember { mutableStateOf(s.skylinesKey) }
            var lt24 by remember { mutableStateOf(s.lt24Enabled) }
            Fold("Pilots nearby & live tracking",
                buildList {
                    add(if (shareLive) "Sharing on" else "Sharing off")
                    if (shareLive && publicMap) add("public map")
                    if (showNearby) add("showing nearby pilots")
                    if (sky) add("SkyLines")
                    if (lt24) add("LiveTrack24")
                }.joinToString(" · "),
                open == "live", fold("live")) {
                // SkyNav Buddies (was ☰ → SkyNav Buddies): who's flying around you, and which of them show on the map
                NavRow(Icons.Filled.Groups, "SkyNav Buddies", "Pilots around you: which ones show on your map", onClick = onBuddies)
                Toggle("LiveTrack24: also send my track there", lt24) { lt24 = it; s.lt24Enabled = it }
                if (lt24) {
                    var ltUser by remember { mutableStateOf(s.lt24User) }
                    var ltPass by remember { mutableStateOf(s.lt24Pass) }
                    OutlinedTextField(ltUser, { ltUser = it; s.lt24User = it }, label = { Text("LiveTrack24 username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(ltPass, { ltPass = it; s.lt24Pass = it }, label = { Text("LiveTrack24 password") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    Text("Your own LiveTrack24 account (livetrack24.com). The password stays on this phone: only a one-time token is sent.",
                        color = Sky.dim, fontSize = 12.sp)
                    var ltPriv by remember { mutableStateOf(s.lt24Privacy) }
                    Choice("Who sees my LiveTrack24 track", listOf("0" to "Everyone", "2" to "Friends only", "1" to "Only me"), "$ltPriv") {
                        ltPriv = it.toInt(); s.lt24Privacy = ltPriv
                    }
                    if (s.lt24AppKey.isBlank()) Text("This build has no LiveTrack24 app key: sending is off.", color = Sky.warn, fontSize = 12.sp)
                    val sessions = remember(open) { s.lt24Sessions }
                    if (sessions.isNotEmpty()) {
                        Text("Recent LiveTrack24 sessions:", color = Sky.dim, fontSize = 12.sp)
                        sessions.takeLast(6).forEach { Text(it, color = Sky.dim, fontSize = 11.sp) }
                        TextButton(onClick = {
                            val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("LiveTrack24 sessions", sessions.joinToString("\n")))
                            android.widget.Toast.makeText(ctx, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                        }) { Text("Copy session times") }
                    }
                }
                Text("Layers → Other pilots (OGN) shows paragliders and hang gliders on other apps and trackers (OGN) within 60 km, as nearby SkyNav pilots.",
                    color = Sky.dim, fontSize = 12.sp)
                Toggle("Show me on the Public SkyNav live tracking", publicMap) { publicMap = it; s.publicMap = it }
                Toggle("Share my position while flying", shareLive) { shareLive = it; s.shareLive = it }
                Toggle("Show nearby SkyNav pilots on my map", showNearby) { showNearby = it; s.showNearby = it }
                Toggle("SkyLines: send my position (shows you on FlyXC.app)", sky) { sky = it; s.skylinesEnabled = it }
                if (sky) {
                    OutlinedTextField(skyKey, { skyKey = it.filter { c -> c.isLetterOrDigit() }; s.skylinesKey = skyKey },
                        label = { Text("SkyLines live tracking key") }, placeholder = { Text("e.g. 1A2B3C4D") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                    val ok = com.skynav.core.SkyLines.parseKey(skyKey) != null
                    Text(if (ok) "✓ Key looks valid" else "Key from skylines.aero → Settings → Tracking",
                        color = if (ok) Sky.climb else Sky.dim, fontSize = 12.sp)
                }
            }

            // ---- Simulator (was ☰ → RealTime Flight Simulator)
            var mates by remember { mutableStateOf(s.demoPilots) }
            Fold("Simulator", if (simOn) "Running" else "RealTime Flight Simulator · $mates other pilots", open == "sim", fold("sim")) {
                Button(modifier = Modifier.fillMaxWidth(), enabled = simOn || !flyingNow, onClick = onDemo) {
                    Text(if (simOn) "Stop the flight simulator" else "RealTime Flight Simulator")
                }
                var hideSim by remember { mutableStateOf(s.demoHideButtons) }
                Toggle("Hide the simulator buttons (for screenshots)", hideSim) { hideSim = it; s.demoHideButtons = it }
                Choice("Other pilots in the simulator", listOf(0, 5, 10).map { "$it" to "$it" }, "$mates") { mates = it.toInt(); s.demoPilots = mates }
            }

            // ---- Sound & voice: the vario's sound, then voice commands
            var audio by remember { mutableStateOf(s.audioEnabled) }
            var volume by remember { mutableFloatStateOf(s.audioVolume) }
            var climb by remember { mutableFloatStateOf(s.climbThreshold) }
            var sink by remember { mutableFloatStateOf(s.sinkThreshold) }
            var resp by remember { mutableStateOf(s.varioResponse.toString()) }
            val respName = mapOf("0" to "Fast", "1" to "Normal", "2" to "Smooth")
            var micOk by remember { mutableStateOf(ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) }
            var speech by remember { mutableStateOf<Pair<Boolean?, String>>(null to "Checking…") }
            LaunchedEffect(open) { if (open == "sound") com.skynav.ui.fly.OfflineSpeech.status(ctx) { r, t -> speech = r to t } }
            val micLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { micOk = it }
            Fold("Sound & voice", (if (!audio) "Vario sound off" else "Vario ${(volume * 100).toInt()}% · ${respName[resp] ?: ""}") +
                    (if (micOk) " · microphone allowed" else " · microphone not allowed"),
                open == "sound", fold("sound")) {
                SubHead("Spoken readout (🔊)")
                ReadoutSetup(s)
                SubHead("Vario sound")
                Toggle("Audio vario", audio) { audio = it; s.audioEnabled = it }
                Labeled("Climb beep from ${fmt(climb)} m/s") {
                    Slider(climb, { climb = it; s.climbThreshold = it }, valueRange = 0f..1f, steps = 9)
                }
                var demoRunning by remember { mutableStateOf(false) }
                val demoScope = rememberCoroutineScope()
                OutlinedButton(enabled = !demoRunning, onClick = {
                    demoRunning = true
                    demoScope.launch {
                        // 10-second sweep from strong sink to strong climb, with your volume and thresholds
                        val a = com.skynav.audio.VarioAudio().apply {
                            volume = s.audioVolume; climbThreshold = s.climbThreshold.toDouble(); sinkThreshold = s.sinkThreshold.toDouble()
                        }
                        a.start()
                        for (i in 0..100) { a.vario = -4.0 + 9.0 * i / 100; kotlinx.coroutines.delay(100) }
                        a.stop(); demoRunning = false
                    }
                }) { Text(if (demoRunning) "Playing… sink → climb" else "Play test sound") }
                Choice("Response", respName.toList(), resp) {
                    resp = it; s.varioResponse = it.toInt()
                    FlightService.send(ctx, FlightService.ACTION_VARIO_RESPONSE) { putExtra(FlightService.EXTRA_LEVEL, it.toInt()) }
                }
                Labeled("Sink tone below ${fmt(sink)} m/s") {
                    Slider(sink, { sink = it; s.sinkThreshold = it }, valueRange = -5f..-1f, steps = 7)
                }
                Labeled("Volume ${(volume * 100).toInt()}%") {
                    Slider(volume, { volume = it; s.audioVolume = it }, valueRange = 0.1f..1f)
                }
                SubHead("Voice commands")
                Text("Tap the mic on the flying screen and say \"find Mangesh\", \"go to TP1\", \"show page 2\"…", color = Sky.dim, fontSize = 12.sp)
                BtButtonSetup(s)
                RemoteKeysSetup(s)
                var hsKeys by remember { mutableStateOf(s.headsetKeys) }
                Toggle("Headphone buttons as remote", hsKeys) { hsKeys = it; s.headsetKeys = it }
                Text("For Bluetooth headphones such as Shokz OpenRun, while the flying screen is open (also with the screen off). " +
                    "Press the play/pause button = voice command, double-press = talk on Zello (again to stop), triple-press = 🔊 readout. " +
                    "Holding it still calls the phone's assistant, and the volume buttons stay volume. If you play music in another app, " +
                    "that app gets the buttons until you open SkyNav again.", color = Sky.dim, fontSize = 12.sp)
                var zHold by remember { mutableStateOf(s.zelloHold) }
                val zelloPkg = remember { com.skynav.ui.fly.ZelloPtt.installed(ctx) }
                Toggle("Hold the mic to talk on Zello", zHold) { zHold = it; s.zelloHold = it }
                Text(if (zelloPkg != null) "Zello is installed: hold the mic button on the flying screen to talk on your current Zello channel, like a radio; let go to stop. A quick tap stays voice commands."
                    else "Zello isn't installed. With the free Zello app, holding the mic button talks on your Zello channel.",
                    color = Sky.dim, fontSize = 12.sp)
                NavRow(Icons.Filled.Mic, if (micOk) "Microphone: allowed" else "Microphone: tap to allow",
                    if (micOk) "SkyNav listens only after you tap the mic" else "Needed for voice commands") {
                    if (!micOk) micLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                    else runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:" + ctx.packageName))) }
                }
                NavRow(Icons.Filled.DownloadForOffline, "Offline speech (English)", speech.second +
                        if (speech.first == true) "" else " · tap to download (about 50 MB, use Wi-Fi)") {
                    com.skynav.ui.fly.OfflineSpeech.download(ctx)
                }
                NavRow(Icons.Filled.Tune, "Phone's voice input settings", "Languages and offline speech in Android / Google") {
                    com.skynav.ui.fly.OfflineSpeech.openSettings(ctx)
                }
            }

            // ---- Thermalling
            var thermalMode by remember { mutableStateOf(s.thermalMode) }
            var tzs by remember { mutableStateOf(s.thermalZoomScale) }
            var thermalSound by remember { mutableStateOf(s.thermalSound) }
            val modeName = mapOf("OFF" to "Off", "ZOOM" to "Zoom only", "BUBBLES" to "Bubbles")
            Fold("Thermalling", "Assistant: ${modeName[thermalMode]}" + (if (thermalMode != "OFF") " · ${x(tzs)} zoom" else "") + if (thermalSound) " · ding" else "",
                open == "thermal", fold("thermal")) {
                Choice("Assistant", modeName.toList(), thermalMode) { thermalMode = it; s.thermalMode = it }
                if (thermalMode != "OFF") Choice("Assistant zoom",
                    listOf(0.75f, 1f, 1.25f, 1.5f, 2f, 3f).map { "$it" to x(it) }, "$tzs") { tzs = it.toFloat(); s.thermalZoomScale = tzs }
                Toggle("Thermal ding when it's time to adjust your turn", thermalSound) { thermalSound = it; s.thermalSound = it }
            }
        }
    }
}

private fun fmt(v: Float) = String.format(Locale.US, "%.1f", v)
private fun x(v: Float) = v.toString().removeSuffix(".0") + "×"
private fun leeLabel(v: String) = when (v) {
    "AUTO" -> "Auto"
    "GROUND" -> "Ground"
    else -> v.toDoubleOrNull()?.let { "${Fmt.alt(it)} ${Fmt.altU}" } ?: v
}
private fun unitLabel(name: String) =
    (AltUnit.entries.firstOrNull { it.name == name }?.label ?: SpeedUnit.entries.firstOrNull { it.name == name }?.label
        ?: VarioUnit.entries.firstOrNull { it.name == name }?.label ?: DistUnit.entries.firstOrNull { it.name == name }?.label ?: name)

/** A heading over a group of sections in the settings menu. */
@Composable internal fun GroupHead(text: String) =
    Text(text, color = Sky.dim, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        modifier = Modifier.padding(start = 4.dp, top = 14.dp))

/** A small heading inside a settings section, grouping related settings. */
@Composable internal fun SubHead(text: String) =
    Text(text, color = Sky.accent, fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))

@Composable internal fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Sky.text, modifier = Modifier.weight(1f))
        Switch(value, onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Choice(label: String, options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    Column {
        Text(label, color = Sky.text)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { (key, text) -> FilterChip(selected == key, { onPick(key) }, { Text(text) }) }
        }
    }
}

@Composable private fun Labeled(label: String, content: @Composable () -> Unit) {
    Column { Text(label, color = Sky.text); content() }
}


/**
 * Settings → About: asks Google Play whether a newer SkyNav is published, and starts Play's update
 * screen if so. Sideloaded APKs (not installed from Play) can't use Play's check: they get a link to
 * the Play Store page instead.
 */
@Composable
private fun UpdateCheck() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val activity = ctx as? android.app.Activity
    var status by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<com.google.android.play.core.appupdate.AppUpdateInfo?>(null) }
    var showStore by remember { mutableStateOf(false) }
    val manager = remember { com.google.android.play.core.appupdate.AppUpdateManagerFactory.create(ctx) }
    fun openStore() = runCatching {
        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("market://details?id=" + ctx.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }.recoverCatching {
        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("https://play.google.com/store/apps/details?id=" + ctx.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val i = info
        if (i != null) OutlinedButton(onClick = {
            val ok = activity != null && runCatching {
                manager.startUpdateFlow(i, activity,
                    com.google.android.play.core.appupdate.AppUpdateOptions.defaultOptions(com.google.android.play.core.install.model.AppUpdateType.IMMEDIATE))
            }.isSuccess
            if (!ok) openStore()
        }) { Text("Update now") }
        else if (showStore) OutlinedButton(onClick = { openStore() }) { Text("Open Play Store") }
        else OutlinedButton(onClick = {
            status = "Checking…"
            manager.appUpdateInfo.addOnSuccessListener { u ->
                when (u.updateAvailability()) {
                    com.google.android.play.core.install.model.UpdateAvailability.UPDATE_AVAILABLE -> {
                        info = u; status = "A new version is on Google Play"
                    }
                    com.google.android.play.core.install.model.UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS -> {
                        info = u; status = "An update is in progress"
                    }
                    else -> status = "You have the latest version"
                }
            }.addOnFailureListener {
                // not installed from Play (APK), or no Play Store on this phone
                status = "Couldn't check with Google Play (installed as an APK?)"; showStore = true
            }
        }) { Text("Check for updates") }
        status?.let { Text(it, color = Sky.dim, fontSize = 12.sp, modifier = Modifier.weight(1f)) }
    }
}

/**
 * Settings → Sound & voice → Bluetooth button: learn a camera shutter remote (or any Bluetooth button that pairs as a
 * keyboard) as the mic button. Press it once, then hold it 2 s: SkyNav finds out whether holding works.
 */
@Composable
private fun BtButtonSetup(s: com.skynav.data.Settings) {
    var key by remember { mutableStateOf(s.btKey) }
    var hold by remember { mutableStateOf(s.btKeyHold) }
    var learn by remember { mutableStateOf<com.skynav.core.BtButton.Learn?>(null) }
    var learnDev by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(0) }   // redraws while learning
    val l = learn
    val how = if (hold) "tap: voice command · double-tap: 🔊 readout · hold: talk on Zello" else "tap: voice command · double-tap: 🔊 readout · triple-tap: talk on Zello, tap again to stop"
    NavRow(Icons.Filled.SettingsRemote, "Bluetooth button" + if (key != 0) ": " + com.skynav.ui.fly.BtKeys.name(key) else "",
        if (key != 0) how else "A camera shutter remote as the mic button · tap to set up") {
        learn = com.skynav.core.BtButton.Learn()
    }
    if (l != null) {
        androidx.compose.runtime.DisposableEffect(l) {
            com.skynav.ui.fly.BtKeys.learner = { e ->
                val isDown = e.action == android.view.KeyEvent.ACTION_DOWN
                if (l.step == com.skynav.core.BtButton.Learn.Step.PRESS && isDown) learnDev = e.device?.descriptor.orEmpty()
                val took = l.event(e.keyCode, isDown, e.repeatCount, android.os.SystemClock.uptimeMillis())
                // the remote's other keys (many send volume up and Enter together) are swallowed too
                val used = took || (learnDev.isNotEmpty() && e.device?.descriptor == learnDev)
                tick++
                used
            }
            onDispose { com.skynav.ui.fly.BtKeys.learner = null }
        }
        LaunchedEffect(l) {
            while (l.step != com.skynav.core.BtButton.Learn.Step.DONE) {
                kotlinx.coroutines.delay(200)
                if (l.tick(android.os.SystemClock.uptimeMillis())) tick++
            }
        }
        if (tick < 0) Text("")   // read: redraw on every key while learning
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).background(Sky.panelSolid, androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(12.dp)) {
            when (l.step) {
                com.skynav.core.BtButton.Learn.Step.PRESS -> Text("1. Pair the remote in Android's Bluetooth settings first. Then press its button once.",
                    color = Sky.text, fontSize = 14.sp)
                com.skynav.core.BtButton.Learn.Step.HOLD -> {
                    Text("Got it: " + com.skynav.ui.fly.BtKeys.name(l.key), color = Sky.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text("2. Now press and HOLD the button for about 2 seconds, then let go.", color = Sky.text, fontSize = 14.sp)
                    l.hint?.let { Text(it, color = Sky.warn, fontSize = 13.sp) }
                }
                com.skynav.core.BtButton.Learn.Step.DONE -> {
                    Text(com.skynav.ui.fly.BtKeys.name(l.key) + (if (l.hold) ": holding works." else ": this button can't be held (it sends nothing until you let go)."),
                        color = Sky.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(if (l.hold) "On the flying screen: tap = voice command, double-tap = 🔊 readout, hold = talk on Zello."
                        else "On the flying screen: tap = voice command, double-tap = 🔊 readout, triple-tap = talk on Zello, tap again to stop.",
                        color = Sky.dim, fontSize = 13.sp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                if (key != 0 && l.step != com.skynav.core.BtButton.Learn.Step.DONE)
                    TextButton(onClick = { s.btKey = 0; s.btDevice = ""; key = 0; learn = null }) { Text("Remove button") }
                TextButton(onClick = { learn = null }) { Text(if (l.step == com.skynav.core.BtButton.Learn.Step.DONE) "Cancel" else "Close") }
                if (l.step == com.skynav.core.BtButton.Learn.Step.DONE)
                    TextButton(onClick = { s.btKey = l.key; s.btKeyHold = l.hold; s.btDevice = learnDev; key = l.key; hold = l.hold; learn = null }) { Text("Save") }
            }
        }
    }
}

/**
 * Settings → Sound & voice → Remote keys: pick an action, then press the remote's key for it. Any remote and any key:
 * SkyNav records what the key really sends and which remote sent it, so key names don't matter. One key does one
 * thing (setting it again for another action moves it there).
 */
@Composable
private fun RemoteKeysSetup(s: com.skynav.data.Settings) {
    val RK = com.skynav.ui.fly.RemoteKeys
    var keys by remember { mutableStateOf(RK.read(s.remoteKeys)) }
    var open by remember { mutableStateOf(false) }
    var learning by remember { mutableStateOf<com.skynav.ui.fly.RemoteKeys.Act?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    NavRow(Icons.Filled.SettingsRemote, "Remote keys" + if (keys.isNotEmpty()) ": ${keys.size} set" else "",
        "Any Bluetooth remote: its keys to zoom, pan the map and change pages · tap to set") { open = !open; learning = null; note = null }
    val l = learning
    if (l != null) androidx.compose.runtime.DisposableEffect(l) {
        com.skynav.ui.fly.BtKeys.learner = { e ->
            if (e.action == android.view.KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
                val k = com.skynav.ui.fly.RemoteKeys.Key(e.keyCode, e.device?.descriptor.orEmpty())
                if (s.btKey != 0 && s.btKey == k.code && (s.btDevice.isEmpty() || s.btDevice == k.dev))
                    note = "That key is already the mic button (Bluetooth button, above). Press another key, or remove it there first."
                else {
                    val m = keys.filterValues { it != k }.toMutableMap(); m[l] = k
                    keys = m; s.remoteKeys = RK.write(m)
                    note = l.label + ": " + com.skynav.ui.fly.BtKeys.name(k.code); learning = null
                }
            }
            true   // everything from the remote while learning is ours
        }
        onDispose { com.skynav.ui.fly.BtKeys.learner = null }
    }
    if (open) Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).background(Sky.panelSolid, androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(12.dp)) {
        Text("Pair the remote in Android's Bluetooth settings first. Then tap an action and press the key you want for it.",
            color = Sky.dim, fontSize = 13.sp)
        com.skynav.ui.fly.RemoteKeys.Act.values().forEach { a ->
            val k = keys[a]
            Row(Modifier.fillMaxWidth().clickable { learning = if (learning == a) null else a; note = null }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(a.label, color = Sky.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(when { learning == a -> "Press the key now…"; k != null -> com.skynav.ui.fly.BtKeys.name(k.code); else -> "Not set" },
                    color = if (learning == a) Sky.accent else if (k != null) Sky.text else Sky.dim, fontSize = 14.sp)
                if (k != null && learning != a) TextButton(onClick = {
                    val m = keys.toMutableMap(); m.remove(a); keys = m; s.remoteKeys = RK.write(m) }) { Text("Clear") }
            }
        }
        note?.let { Text(it, color = Sky.text, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
        Text("On the flying screen: zoom works as the + / − buttons (an auto zoom becomes closer or wider). Panning leaves " +
            "follow mode; hold a pan key to keep moving. \"Back to my position\" follows you again (it also comes back by itself after a while in flight).",
            color = Sky.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) {
            if (keys.isNotEmpty()) TextButton(onClick = { keys = emptyMap(); s.remoteKeys = ""; learning = null; note = null }) { Text("Clear all") }
            TextButton(onClick = { open = false; learning = null }) { Text("Done") }
        }
    }
}

/** Quiet in flight: the switch, and the two Android permissions it needs (Do Not Disturb access; SkyNav as the call
 *  screening app), each with a button to grant it and a tick once granted. */
@Composable
private fun QuietFlightSetup(s: com.skynav.data.Settings) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var tick by remember { mutableStateOf(0) }
    var on by remember { mutableStateOf(s.quietFlight) }
    var repeat by remember { mutableStateOf(s.quietRepeat) }
    val dnd = remember(tick) { com.skynav.service.FlyQuiet.hasDndAccess(ctx) }
    val calls = remember(tick) { com.skynav.service.FlyQuiet.hasCallScreening(ctx) }
    // Android passes only calls from numbers NOT in your contacts to a call screening app, unless it may read
    // contacts: without this, calls from friends and family were only silenced, not rejected.
    val contacts = remember(tick) { androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED }
    val askContacts = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { tick++ }
    val back = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { tick++ }
    // coming back from Android's settings: look again
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) }
    }
    fun askDnd() = runCatching { back.launch(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
    fun askCalls() {
        if (android.os.Build.VERSION.SDK_INT < 29) return
        runCatching {
            val rm = ctx.getSystemService(android.app.role.RoleManager::class.java)
            back.launch(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_CALL_SCREENING))
        }
    }
    Toggle("No calls or notifications while flying", on) {
        on = it; s.quietFlight = it
        if (it) { if (!dnd) askDnd() else if (!calls) askCalls() }
    }
    Text("From takeoff to landing: incoming calls are rejected (they show as missed calls after landing) and no notifications pop up over SkyNav. The vario, SkyNav's voice and Zello still sound. Your own Do Not Disturb setting comes back on landing.",
        color = Sky.dim, fontSize = 12.sp)
    if (on) {
        Toggle("Let a second call from the same number within 3 minutes through", repeat) { repeat = it; s.quietRepeat = it }
        Text("Someone who really needs you can call twice.", color = Sky.dim, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Text((if (dnd) "✓ " else "✗ ") + "Notifications (Do Not Disturb access)", color = if (dnd) Sky.climb else Sky.warn, fontSize = 14.sp, modifier = Modifier.weight(1f))
            if (!dnd) androidx.compose.material3.TextButton(onClick = { askDnd() }) { Text("Allow") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text((if (calls) "✓ " else "✗ ") + "Calls (SkyNav as call screening app)", color = if (calls) Sky.climb else Sky.warn, fontSize = 14.sp, modifier = Modifier.weight(1f))
            if (!calls && android.os.Build.VERSION.SDK_INT >= 29) androidx.compose.material3.TextButton(onClick = { askCalls() }) { Text("Allow") }
        }
        if (calls) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (contacts) "✓ " else "✗ ") + "Calls from your contacts too (Contacts permission)", color = if (contacts) Sky.climb else Sky.warn, fontSize = 14.sp, modifier = Modifier.weight(1f))
                if (!contacts) androidx.compose.material3.TextButton(onClick = { askContacts.launch(android.Manifest.permission.READ_CONTACTS) }) { Text("Allow") }
            }
            if (!contacts) Text("Android lets a call screening app reject only calls from numbers not in your contacts, unless it may see contacts. SkyNav doesn't read, store or send them: Android only needs the permission to pass those calls on. Without it, calls from contacts are silenced but keep ringing for the caller.",
                color = Sky.dim, fontSize = 12.sp)
        }
        Text("Only one app can screen calls: if Truecaller (or another caller ID app) had this role, it stops screening spam while SkyNav has it. Change it back in Android Settings → Apps → Default apps → Caller ID & spam app.",
            color = Sky.dim, fontSize = 12.sp)
        if (android.os.Build.VERSION.SDK_INT < 29) Text("Rejecting calls needs Android 10 or newer; on this phone calls are only silenced.", color = Sky.dim, fontSize = 12.sp)
        if (!dnd) Text("In the list that opens, find SkyNav and switch on Do Not Disturb access.", color = Sky.dim, fontSize = 12.sp)
    }
}


/** Spoken readout: the pilot picks, from the tiles' list, what 🔊 on the flying screen reads aloud (in the order
 *  picked; nothing is chosen at first), and optionally every few minutes in flight. */
@Composable
private fun ReadoutSetup(s: com.skynav.data.Settings) {
    var every by remember { mutableStateOf(s.readoutEveryMin) }
    var picking by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(com.skynav.ui.fly.Readout.parse(s.readoutInsts)) }
    Text(if (picked.isEmpty()) "Nothing chosen yet." else "🔊 reads, in this order: " + picked.joinToString(", ") { it.title },
        color = Sky.text, fontSize = 14.sp)
    OutlinedButton(onClick = { picking = true }) { Text(if (picked.isEmpty()) "Choose what to hear…" else "Change what to hear…") }
    Text("Tap 🔊 (top right of the map, above the compass needle) to hear them; hold it to change them. Values not available yet are skipped.",
        color = Sky.dim, fontSize = 12.sp)
    Choice("Also read out in flight every", listOf(0, 1, 2, 5, 10).map { "$it" to (if (it == 0) "Off" else "$it min") }, "$every") {
        every = it.toInt(); s.readoutEveryMin = every
    }
    if (picking) ReadoutPicker(s) { picking = false; picked = com.skynav.ui.fly.Readout.parse(s.readoutInsts) }
}

/** What 🔊 reads out: the same list as Add tiles (grouped, A–Z, with what each shows), ticked in the order to hear
 *  them; the number on each ticked one is its place. Also opened by holding 🔊 on the flying screen. */
@Composable
internal fun ReadoutPicker(s: com.skynav.data.Settings, onClose: () -> Unit) {
    val picked = remember { androidx.compose.runtime.mutableStateListOf<com.skynav.ui.fly.Inst>().apply { addAll(com.skynav.ui.fly.Readout.parse(s.readoutInsts)) } }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text("🔊 What to hear") },
        text = {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 460.dp)) {
                item(key = "hint") {
                    Text("Tick what you want to hear, in the order to hear it (the number shows the order).", color = Sky.dim, fontSize = 12.sp)
                }
                com.skynav.ui.fly.InstGroup.entries.forEach { g ->
                    val items = com.skynav.ui.fly.Inst.entries.filter { it.group == g }.sortedBy { it.title }
                    if (items.isEmpty()) return@forEach
                    item(key = "group-" + g.name) {
                        Text(g.title.uppercase(), color = Sky.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
                    }
                    items.forEach { inst ->
                        item(key = "r-" + inst.name) {
                            val n = picked.indexOf(inst)
                            Column(Modifier.fillMaxWidth().clickable { if (n >= 0) picked.remove(inst) else picked.add(inst) }
                                .background(if (n >= 0) Sky.accent.copy(alpha = 0.15f) else androidx.compose.ui.graphics.Color.Transparent,
                                    androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 7.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (n >= 0) "☑ " else "☐ ", color = if (n >= 0) Sky.accent else Sky.dim, fontSize = 18.sp)
                                    Text(inst.title, color = Sky.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                                    if (n >= 0) Text("${n + 1}", color = Sky.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                                Text(inst.desc, color = Sky.dim, fontSize = 12.sp, lineHeight = 15.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { s.readoutInsts = picked.joinToString(",") { it.name }; onClose() }) {
                Text(if (picked.isEmpty()) "Save" else "Save ${picked.size}") }
        },
        dismissButton = {
            Row {
                if (picked.isNotEmpty()) TextButton(onClick = { picked.clear() }) { Text("Clear") }
                TextButton(onClick = onClose) { Text("Cancel") }
            }
        },
    )
}
