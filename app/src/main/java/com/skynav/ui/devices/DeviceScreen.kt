package com.skynav.ui.devices

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skynav.SkyNavApp
import com.skynav.ble.BtDevice
import com.skynav.ble.BtKind
import com.skynav.ble.BtStatus
import com.skynav.ble.ExternalVario
import com.skynav.ui.Fmt
import com.skynav.ui.Sky
import java.util.Locale

/**
 * Pair an external Bluetooth vario. BLE varios (XCTracer, FlyBeeper, GoFly, most new ones) show up
 * in the scan; classic ones (BlueFly, SkyDrop, older Flytec) must first be paired in Android's
 * Bluetooth settings and then appear under "Paired devices". The choice is remembered and
 * reconnected automatically when you press Fly.
 */
@Composable
fun DeviceScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val settings = (ctx.applicationContext as SkyNavApp).settings
    val state by ExternalVario.state.collectAsStateWithLifecycle()
    val found by ExternalVario.found.collectAsStateWithLifecycle()
    val fd by com.skynav.service.FlightRepository.data.collectAsStateWithLifecycle()

    val perms = if (Build.VERSION.SDK_INT >= 31)
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    fun granted() = perms.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    var hasPerm by remember { mutableStateOf(granted()) }
    var paired by remember { mutableStateOf(if (hasPerm) runCatching { ExternalVario.paired(ctx) }.getOrDefault(emptyList()) else emptyList()) }
    val askPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPerm = granted()
        if (hasPerm) {
            paired = runCatching { ExternalVario.paired(ctx) }.getOrDefault(emptyList())
            ExternalVario.startScan(ctx)
        }
    }

    fun connect(d: BtDevice) {
        settings.btAddress = d.address; settings.btName = d.name; settings.btClassic = d.kind == BtKind.CLASSIC
        ExternalVario.connect(ctx, d)
    }

    Column(Modifier.fillMaxSize().background(Sky.bg).safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = { ExternalVario.stopScan(ctx); onBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Sky.text) }
            Text("Bluetooth vario", color = Sky.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { StatusCard(state.status, state.device?.name ?: settings.btName.ifEmpty { null }, state.error, state.lastSentence,
                state.lastReading?.pressureHpa, state.lastReading?.vario, state.lastReading?.batteryPercent) }
            // A vario with its own GPS: its positions are used (the phone's GPS takes over if they stop)
            // shown from the first GPS position on, so the page doesn't jump when the vario's fix comes and goes
            if (state.status == BtStatus.CONNECTED && state.lastGpsMs > 0) item {
                val now = System.currentTimeMillis() - state.lastGpsMs < 5000
                Text(if (now) "📍 Position from the vario's own GPS. The phone's GPS takes over if it stops."
                    else "📍 Vario GPS has no position: using the phone's GPS.",
                    color = Sky.climb, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth().background(Sky.panelSolid, RoundedCornerShape(14.dp)).padding(14.dp))
            }
            // What this vario sends and the air values SkyNav is using now (wind, temperature … only some varios have them)
            if (state.status == BtStatus.CONNECTED && state.sends.isNotEmpty()) item {
                Column(Modifier.fillMaxWidth().background(Sky.panelSolid, RoundedCornerShape(14.dp)).padding(14.dp)) {
                    Text("Sends: ${state.sends}", color = Sky.text, fontWeight = FontWeight.SemiBold)
                    val air = listOfNotNull(
                        fd.wind?.takeIf { it.fromVario }?.let { "wind ${Fmt.kmh(it.speed)} ${Fmt.speedU} from ${it.fromDeg.toInt()}°" },
                        fd.airTemp?.let { String.format(Locale.US, "%.1f °C", it) },
                        fd.tempTrend?.let { String.format(Locale.US, "%+.1f °C/min", it) },
                        fd.humidity?.let { String.format(Locale.US, "%.0f %%", it) },
                        fd.airspeed?.let { "airspeed ${Fmt.kmh(it)} ${Fmt.speedU}" },
                        fd.ias?.let { "IAS ${Fmt.kmh(it)} ${Fmt.speedU}" },
                        fd.netto?.let { "netto ${Fmt.vario(it)} ${Fmt.varioU}" + (fd.nettoEst?.let { e -> " (SkyNav est. ${Fmt.vario(e)})" } ?: "") },
                        fd.vvGlide?.let { "L/D ${Fmt.glide(it)}" },
                        fd.vvHeading?.let { "heading ${it.toInt()}°" },
                        fd.gLoad?.let { String.format(Locale.US, "%.1f G", it) },
                    )
                    if (air.isNotEmpty()) Text(air.joinToString("  ·  "), color = Sky.text, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    if (fd.wind?.fromVario == true) Text("Wind from the vario is used for the wind arrow and tiles (marked VV).", color = Sky.dim, fontSize = 12.sp)
                }
            }
            // Detailed vario log: always shown here, so it can be switched on before the vario is connected
            item {
                var detail by remember { mutableStateOf(settings.vvDetailLog) }
                Row(Modifier.fillMaxWidth().background(Sky.panelSolid, RoundedCornerShape(14.dp)).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Detailed vario log", color = Sky.text, fontWeight = FontWeight.SemiBold)
                        Text("Every value the vario sends goes into the flight's IGC as it arrives, and SkyNav's vario, netto and airspeed at every pressure reading (up to 100 a second), to see what it really sends and compare in fine detail. Makes the IGC several times bigger.",
                            color = Sky.dim, fontSize = 12.sp)
                    }
                    androidx.compose.material3.Switch(detail, { detail = it; settings.vvDetailLog = it })
                }
            }
            item {
                Column(Modifier.fillMaxWidth().background(Sky.panelSolid, RoundedCornerShape(14.dp)).padding(14.dp)) {
                    var cue by remember { mutableStateOf(settings.thermalCue) }
                    var cueSound by remember { mutableStateOf(settings.thermalCueSound) }
                    Text("Takeoff thermal cue", color = Sky.text, fontWeight = FontWeight.SemiBold)
                    Text("With a vario that has a temperature sensor (e.g. Vector Vario): on launch, a banner shows when the air " +
                        "warms up quickly, a sign of a thermal arriving. It says \"wind picking up\" too when the vario also measures wind.",
                        color = Sky.dim, fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Rise of", color = Sky.text, fontSize = 14.sp)
                        listOf(0f to "Off", 0.2f to "0.2", 0.3f to "0.3", 0.5f to "0.5").forEach { (v, l) ->
                            TextButton(onClick = { cue = v; settings.thermalCue = v }) {
                                Text(l, color = if (cue == v) Sky.accent else Sky.text, fontWeight = if (cue == v) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                        Text("°C/min", color = Sky.dim, fontSize = 12.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { cueSound = !cueSound; settings.thermalCueSound = cueSound }) {
                        androidx.compose.material3.Checkbox(checked = cueSound, onCheckedChange = { cueSound = it; settings.thermalCueSound = it })
                        Text("Soft sound with the cue", color = Sky.text, fontSize = 14.sp)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.status == BtStatus.CONNECTED || state.status == BtStatus.CONNECTING) {
                        OutlinedButton(onClick = { ExternalVario.disconnect() }) { Text("Disconnect") }
                    }
                    if (settings.btAddress.isNotEmpty()) TextButton(onClick = {
                        ExternalVario.disconnect(); settings.btAddress = ""; settings.btName = ""
                    }) { Text("Forget device") }
                }
            }
            item {
                when {
                    !hasPerm -> Button(onClick = { askPerm.launch(perms) }) { Text("Allow Bluetooth access") }
                    !ExternalVario.isBluetoothOn(ctx) -> Button(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) { Text("Turn on Bluetooth") }
                    else -> Button(onClick = { ExternalVario.startScan(ctx) }, enabled = state.status != BtStatus.SCANNING) {
                        Icon(Icons.Filled.Bluetooth, null); Text(if (state.status == BtStatus.SCANNING) " Scanning…" else " Scan for varios")
                    }
                }
            }
            if (found.isNotEmpty()) item { Section("Nearby (Bluetooth LE)") }
            items(found, key = { "le-" + it.address }) { d -> DeviceRow(d, state.device?.address == d.address) { connect(d) } }
            if (paired.isNotEmpty()) item { Section("Paired devices") }
            items(paired, key = { "p-" + it.address }) { d -> DeviceRow(d, state.device?.address == d.address) { connect(d) } }
            item { Section("Phone compass (heading up when slow)") }
            item { CompassCard() }
            item {
                Text(
                    "Supported: varios sending LK8EX1 (XCTracer, SkyDrop, FlyBeeper, GoFly and most others), BlueFly PRS, " +
                        "OpenVario POV, LXWP0, PTAS1 and XCTracer's own XCTRC. Set your vario to one of these outputs. " +
                        "When it sends pressure, SkyNav uses it instead of the phone's barometer. " +
                        "Varios with Bluetooth air sensors (Vector Vario, and others with the standard environmental service) also " +
                        "give wind, temperature, humidity and airspeed; wind from the vario replaces the circling estimate while it keeps coming.",
                    color = Sky.dim, fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun StatusCard(status: BtStatus, name: String?, error: String?, last: String, p: Double?, v: Double?, bat: Int?) {
    Column(Modifier.fillMaxWidth().background(Sky.panelSolid, RoundedCornerShape(14.dp)).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (status == BtStatus.CONNECTED) Icons.Filled.BluetoothConnected else Icons.Filled.Bluetooth, null,
                tint = if (status == BtStatus.CONNECTED) Sky.climb else Sky.dim)
            Text(
                when (status) {
                    BtStatus.CONNECTED -> "  Connected to ${name ?: "vario"}"
                    BtStatus.CONNECTING -> "  Connecting to ${name ?: "vario"}…"
                    BtStatus.SCANNING -> "  Scanning…"
                    BtStatus.OFF -> if (name != null) "  $name (connects when you press Fly)" else "  No vario connected"
                },
                color = Sky.text, fontWeight = FontWeight.SemiBold,
            )
        }
        error?.let { Text(it, color = Sky.warn, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
        // Varios mix sentence types (pressure in one, battery in another): keep the last value of each so
        // the card keeps the same size and lines don't come and go (the page jumped several times a second)
        var lp by remember { mutableStateOf<Double?>(null) }; var lv by remember { mutableStateOf<Double?>(null) }
        var lb by remember { mutableStateOf<Int?>(null) }
        if (p != null) lp = p; if (v != null) lv = v; if (bat != null) lb = bat
        if (status == BtStatus.CONNECTED) {
            Text(
                (lp?.let { String.format(Locale.US, "%.2f hPa", it) } ?: "– hPa") + "  ·  " +
                    (lv?.let { "${Fmt.vario(it)} ${Fmt.varioU}" } ?: "– ${Fmt.varioU}") + "  ·  " +
                    "battery " + (lb?.let { "$it%" } ?: "–"),
                color = Sky.text, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 6.dp), maxLines = 1,
            )
            Text(last.ifEmpty { " " }, color = Sky.dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Clip)
        }
    }
}

@Composable
private fun DeviceRow(d: BtDevice, current: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(if (current) Sky.accent.copy(alpha = 0.15f) else Sky.panelSolid, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(d.name, color = Sky.text)
            Text("${d.address} · ${if (d.kind == BtKind.BLE) "BLE" else "Classic"}", color = Sky.dim, fontSize = 12.sp)
        }
        d.rssi?.let { Text("$it dBm", color = Sky.dim, fontSize = 12.sp) }
    }
}

@Composable
private fun Section(t: String) =
    Text(t.uppercase(), color = Sky.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        modifier = Modifier.padding(top = 8.dp))

/** Live compass check: which sensors the device has, what heading it reads, and whether to trust it. */
@Composable
private fun CompassCard() {
    val ctx = LocalContext.current
    val sm = remember { ctx.getSystemService(android.content.Context.SENSOR_SERVICE) as android.hardware.SensorManager }
    fun has(t: Int) = sm.getDefaultSensor(t) != null
    val mag = remember { has(android.hardware.Sensor.TYPE_MAGNETIC_FIELD) }
    val rv = remember { has(android.hardware.Sensor.TYPE_ROTATION_VECTOR) }
    val gyro = remember { has(android.hardware.Sensor.TYPE_GYROSCOPE) }
    val heading by com.skynav.ui.fly.rememberDeviceHeading(0.0, 0.0, 0.0)
    val trust by com.skynav.ui.fly.CompassStatus.state
    var field by remember { mutableStateOf<Float?>(null) }
    var acc by remember { mutableStateOf(-1) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val l = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(e: android.hardware.SensorEvent) {
                val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
                field = kotlin.math.sqrt(x * x + y * y + z * z); acc = e.accuracy
            }
            override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) { acc = a }
        }
        sm.getDefaultSensor(android.hardware.Sensor.TYPE_MAGNETIC_FIELD)?.let {
            sm.registerListener(l, it, android.hardware.SensorManager.SENSOR_DELAY_UI) }
        onDispose { sm.unregisterListener(l) }
    }
    fun yn(b: Boolean) = if (b) "yes" else "NO"
    val accTxt = when (acc) { 3 -> "high"; 2 -> "medium"; 1 -> "low"; 0 -> "unreliable"; else -> "–" }
    val f = field
    val disturbed = f != null && (f < 20f || f > 70f)
    Column(Modifier.fillMaxWidth().background(Sky.panelSolid, RoundedCornerShape(14.dp)).padding(14.dp)) {
        Text("Magnetometer ${yn(mag)}  ·  gyro ${yn(gyro)}  ·  rotation sensor ${yn(rv)}",
            color = if (mag) Sky.text else Sky.warn, fontSize = 13.sp)
        Text(
            "Heading " + (heading?.let { "${it.toInt()}°  ${com.skynav.ui.fly.compassPoint(it.toDouble())}" } ?: "–") +
                "   field " + (f?.let { "${it.toInt()} µT" } ?: "–") + "   accuracy $accTxt",
            color = Sky.text, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 6.dp), maxLines = 1,
        )
        val msg = when {
            !mag -> "This device has no compass: heading up turns the map with the GPS direction only (once you move)."
            disturbed -> "Magnetic field ${f!!.toInt()} µT is not normal (25–65): metal, a magnet or the vario is too close."
            trust == com.skynav.ui.fly.CompassState.NEEDS_CAL || acc in 0..1 -> "Not calibrated: move the device in a figure 8 a few times."
            else -> "Turn around slowly: the heading should follow you (true north, without declination here)."
        }
        Text(msg, color = if (!mag || disturbed || acc in 0..1) Sky.warn else Sky.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
}
