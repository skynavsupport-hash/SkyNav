package com.skynav.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.withContext
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.skynav.SkyNavApp
import com.skynav.service.FlightService
import com.skynav.service.FlightRepository
import com.skynav.core.FlightPhase
import com.skynav.ui.flights.FlightsScreen
import com.skynav.ui.flights.FlightDetailScreen
import androidx.compose.runtime.remember
import com.skynav.ui.fly.FlyScreen
import com.skynav.ui.settings.SettingsScreen
import com.skynav.ui.task.TaskScreen
import com.skynav.ui.devices.DeviceScreen

/** A handful of screens and no navigation library: simpler and lighter. */
private enum class Screen { FLY, FLIGHTS, SETTINGS, TASK, DEVICES, FLIGHT, OFFLINE, HELP }

class MainActivity : ComponentActivity() {

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        // Check the permission itself, not the answer: only the permissions still missing are asked, so when
        // location was already allowed and only notifications were refused, the answer has no location entry
        // at all and the flight recorder never started (red GPS dot, while the map still showed a position).
        if (hasPrecise()) { needPrecise = false; startFlight() }
        else needPrecise = true   // a clear explanation with a way to fix it, not a toast that's gone in 3 s
    }

    /**
     * Precise location was refused (or only "Approximate" allowed). Without it SkyNav has no GPS, no vario
     * and no recording, and nothing keeps it running in the background – it looked as if minimising
     * closed it. Shown until it's allowed; re-checked when the pilot comes back from Android's settings.
     */
    private var needPrecise by mutableStateOf(false)

    private fun hasPrecise() = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun askPreciseAgain() {
        // Android asks again only if it hasn't been refused for good; otherwise the app's settings page
        if (shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION))
            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        else runCatching {
            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
    }

    /** A Bluetooth button (shutter remote) set as the mic button, or being learned in Settings, gets its keys first. */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        com.skynav.ui.fly.BtKeys.dispatch(event) || super.dispatchKeyEvent(event)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val btPrefs = com.skynav.data.Settings(applicationContext)
        com.skynav.ui.fly.BtKeys.savedDevice = { btPrefs.btDevice }
        com.skynav.ui.fly.RemoteKeys.saved = { com.skynav.ui.fly.RemoteKeys.read(btPrefs.remoteKeys) }
        applyRotation()   // portrait from the start (no longer fixed in the manifest, so Play doesn't require a portrait screen)
        enableEdgeToEdge()
        handleIncomingFile(intent)
        // Recording starts by itself: GPS + vario are ready as soon as the app opens, and
        // takeoff/landing are detected automatically (asks permissions the first time).
        if (!FlightRepository.running.value) requestStart()
        val crashReport = com.skynav.data.CrashLog.take(this)
        setContent {
            SkyNavTheme {
                // after a crash: the error, once, to copy or share with the developer
                var crash by rememberSaveable { mutableStateOf(crashReport) }
                crash?.let { text ->
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { },
                        title = { androidx.compose.material3.Text("SkyNav closed unexpectedly") },
                        text = {
                            androidx.compose.foundation.layout.Column {
                                androidx.compose.material3.Text("Please send this report to skynav.support@gmail.com so it can be fixed:",
                                    fontSize = 14.sp)
                                androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(8.dp))
                                androidx.compose.foundation.text.selection.SelectionContainer {
                                    androidx.compose.material3.Text(text, fontSize = 11.sp,
                                        modifier = androidx.compose.ui.Modifier.height(300.dp)
                                            .verticalScroll(androidx.compose.foundation.rememberScrollState()))
                                }
                            }
                        },
                        confirmButton = {
                            androidx.compose.material3.TextButton(onClick = {
                                val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf("skynav.support@gmail.com"))
                                    .putExtra(android.content.Intent.EXTRA_SUBJECT, "SkyNav crash report")
                                    .putExtra(android.content.Intent.EXTRA_TEXT, text)
                                runCatching { ctx.startActivity(android.content.Intent.createChooser(i, "Send the report")) }
                            }) { androidx.compose.material3.Text("Share") }
                        },
                        dismissButton = {
                            androidx.compose.foundation.layout.Row {
                                androidx.compose.material3.TextButton(onClick = {
                                    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("SkyNav crash report", text))
                                    android.widget.Toast.makeText(ctx, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                                }) { androidx.compose.material3.Text("Copy") }
                                androidx.compose.material3.TextButton(onClick = { crash = null }) { androidx.compose.material3.Text("Close") }
                            }
                        },
                    )
                }
                // nothing else until it's closed: a crash on starting would otherwise come straight back
                if (crash != null) return@SkyNavTheme
                if (needPrecise) androidx.compose.material3.AlertDialog(
                    onDismissRequest = { },
                    title = { androidx.compose.material3.Text("SkyNav needs your precise location") },
                    text = { androidx.compose.material3.Text("Without it SkyNav has no GPS: no vario, no map position, no flight recording " +
                        "and no live tracking, and it can't keep running when you switch to another app.\n\n" +
                        "Allow location \"While using the app\" and switch on \"Use precise location\".") },
                    confirmButton = { androidx.compose.material3.TextButton(onClick = { askPreciseAgain() }) { androidx.compose.material3.Text("Allow") } },
                    dismissButton = { androidx.compose.material3.TextButton(onClick = { needPrecise = false }) { androidx.compose.material3.Text("Not now") } },
                )
                var screen by rememberSaveable { mutableStateOf(Screen.FLY) }
                var openFlight by remember { mutableStateOf<com.skynav.data.FlightEntity?>(null) }
                var helpFrom by rememberSaveable { mutableStateOf(Screen.FLY) }
                // Task / offline maps / Bluetooth screens return to where they were opened from (now Settings)
                var subFrom by rememberSaveable { mutableStateOf(Screen.FLY) }
                // Back on the flying screen only minimises SkyNav (GPS, vario and tracking keep running);
                // ☰ → Exit SkyNav is the one way to switch it off
                BackHandler(enabled = screen == Screen.FLY) { moveTaskToBack(true) }
                BackHandler(enabled = screen != Screen.FLY) {
                    screen = when (screen) {
                        Screen.FLIGHT -> Screen.FLIGHTS; Screen.HELP -> helpFrom
                        Screen.TASK, Screen.OFFLINE, Screen.DEVICES -> subFrom
                        else -> Screen.FLY
                    }
                }
                when (screen) {
                    Screen.FLY -> FlyScreen(
                        onStart = ::requestStart,
                        onOpenFlights = { screen = Screen.FLIGHTS },
                        onOpenSettings = { screen = Screen.SETTINGS },
                        onOpenTask = { subFrom = Screen.FLY; screen = Screen.TASK },
                        onOpenDevices = { subFrom = Screen.FLY; screen = Screen.DEVICES },
                        onOpenOffline = { subFrom = Screen.FLY; screen = Screen.OFFLINE },
                        onOpenHelp = { helpFrom = Screen.FLY; screen = Screen.HELP },
                    )
                    Screen.FLIGHTS -> FlightsScreen(onBack = { screen = Screen.FLY }, onOpen = { openFlight = it; screen = Screen.FLIGHT })
                    Screen.FLIGHT -> openFlight?.let { FlightDetailScreen(it, onBack = { screen = Screen.FLIGHTS }) } ?: run { screen = Screen.FLIGHTS }
                    Screen.SETTINGS -> SettingsScreen(onBack = { screen = Screen.FLY },
                        onHelp = { helpFrom = Screen.SETTINGS; screen = Screen.HELP },
                        onOpenTask = { subFrom = Screen.SETTINGS; screen = Screen.TASK },
                        onOpenOffline = { subFrom = Screen.SETTINGS; screen = Screen.OFFLINE },
                        onOpenDevices = { subFrom = Screen.SETTINGS; screen = Screen.DEVICES },
                        onEditLayout = { com.skynav.ui.fly.FlyRequest.pending.value = com.skynav.ui.fly.FlyRequest.EDIT_LAYOUT; screen = Screen.FLY },
                        onDemo = { com.skynav.ui.fly.FlyRequest.pending.value = com.skynav.ui.fly.FlyRequest.DEMO; screen = Screen.FLY },
                        onStopGps = { com.skynav.ui.fly.FlyRequest.pending.value = com.skynav.ui.fly.FlyRequest.STOP_GPS; screen = Screen.FLY },
                        onCalibrate = { com.skynav.ui.fly.FlyRequest.pending.value = com.skynav.ui.fly.FlyRequest.CALIBRATE; screen = Screen.FLY },
                        onBuddies = { com.skynav.ui.fly.FlyRequest.pending.value = com.skynav.ui.fly.FlyRequest.BUDDIES; screen = Screen.FLY },
                    )
                    Screen.HELP -> com.skynav.ui.settings.HelpScreen(onBack = { screen = helpFrom })
                    Screen.TASK -> TaskScreen(onBack = { screen = subFrom })
                    Screen.DEVICES -> DeviceScreen(onBack = { screen = subFrom })
                    Screen.OFFLINE -> com.skynav.ui.offline.OfflineMapsScreen(
                        onBack = { screen = subFrom },
                        onShowOnMap = { com.skynav.ui.fly.OfflineMaps.focus.value = it; screen = Screen.FLY },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingFile(intent)
    }

    /** Import a task/waypoint/airspace file opened or shared from another app. */
    private fun handleIncomingFile(intent: Intent?) {
        val uri: Uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        } ?: return
        val app = application as SkyNavApp
        app.appScope.launch {
            val msg = runCatching {
                val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: uri.lastPathSegment.orEmpty()
                val text = contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                val r = app.nav.import(name, text)
                "Imported ${r.count} ${r.kind.name.lowercase()} item(s) from $name"
            }.getOrElse { "Couldn't import: ${it.message}" }
            withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show() }
        }
    }

    override fun onDestroy() {
        // The screen closing (minimised, swiped away, back) never switches SkyNav off: GPS, vario and live
        // tracking keep running in the background. Only ☰ → Exit SkyNav stops them.
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        // Back from Android's settings with precise location now allowed: start GPS and the vario right away
        if (needPrecise && hasPrecise()) { needPrecise = false; startFlight() }
        applyRotation()
        // India airspace downloaded earlier: a newer eAIP edition replaces it (once a day, never in flight, never over
        // a file of the pilot's)
        lifecycleScope.launch {
            val flying = com.skynav.service.FlightRepository.data.value.phase == com.skynav.core.FlightPhase.FLYING
            com.skynav.data.IndiaAirspace.autoUpdate(application as SkyNavApp, flying)?.let {
                android.widget.Toast.makeText(this@MainActivity, it, android.widget.Toast.LENGTH_LONG).show()
            }
        }
        if ((application as SkyNavApp).settings.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /** Portrait unless the pilot chose Automatic (Settings → Display & units → Screen rotation). */
    fun applyRotation() {
        requestedOrientation = if ((application as SkyNavApp).settings.autoRotate)
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    private fun requestStart() {
        val needed = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            // Microphone for voice commands: asked once, on the first start (Android never grants it at
            // install). Refused → asked again only when the mic button or Settings → Sound & voice is used.
            val prefs = getSharedPreferences("perm", MODE_PRIVATE)
            if (!prefs.getBoolean("micAsked", false)) { add(Manifest.permission.RECORD_AUDIO); prefs.edit().putBoolean("micAsked", true).apply() }
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isEmpty()) startFlight() else permissionLauncher.launch(needed.toTypedArray())
    }

    private fun startFlight() = FlightService.send(this, FlightService.ACTION_START)
}
