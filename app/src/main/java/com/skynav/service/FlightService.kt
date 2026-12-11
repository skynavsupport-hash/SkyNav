package com.skynav.service

import com.skynav.ui.fly.layerVisibility
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import com.skynav.R
import com.skynav.SkyNavApp
import com.skynav.audio.VarioAudio
import com.skynav.ble.BtDevice
import com.skynav.ble.BtKind
import com.skynav.ble.BtStatus
import com.skynav.ble.ExternalVario
import com.skynav.core.Barometer
import com.skynav.core.Fix
import com.skynav.core.FlightComputer
import com.skynav.core.FlightData
import com.skynav.core.FlightPhase
import com.skynav.core.IgcHeader
import com.skynav.core.IgcWriter
import com.skynav.core.AirspaceAlert
import com.skynav.core.TaskNavigator
import com.skynav.data.FlightEntity
import com.skynav.sensors.BaroSource
import com.skynav.sensors.AccelSource
import com.skynav.sensors.GpsSource
import com.skynav.ui.MainActivity
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import android.media.AudioManager
import android.media.ToneGenerator
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Foreground service that owns the sensors, the flight computer, the audio vario and the IGC
 * recorder. Everything sensor-related runs on one dedicated thread, so the flight computer needs
 * no locking. The UI only observes [FlightRepository].
 */
class FlightService : LifecycleService() {

    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private lateinit var gps: GpsSource
    private lateinit var baro: BaroSource
    private lateinit var accel: AccelSource
    private val computer = FlightComputer()
    private val audio = VarioAudio()
    private var wakeLock: PowerManager.WakeLock? = null

    private var igc: IgcWriter? = null
    private var igcFile: File? = null
    /** Fixes from before takeoff detection, so the IGC includes the launch itself. */
    private val preTakeoff = ArrayDeque<Fix>()
    private var lastPublishMs = 0L
    private var live: LiveTracker? = null
    private val tones by lazy { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 100) }.getOrNull() }
    private var lastAirspaceAlert: AirspaceAlert? = null
    private var thermalSound = false
    @Volatile private var varioOnGround = false
    private var liftWasWeak = true
    private var lastDingMs = 0L
    private var lastCountdownBeep: Int? = null
    private var ceilingState = 0
    private var lastCeilingTone = 0L
    private var lastAirspaceToneMs = 0L
    private var lastAirspaceSaidMs = 0L
    private var lastCeilingSaid = 0L

    private val app get() = application as SkyNavApp

    // Spoken task announcements (the phone's own text-to-speech: offline, no downloads)
    private var tts: android.speech.tts.TextToSpeech? = null
    @Volatile private var ttsReady = false

    /** Two clear beeps with a gap between them (Android's own double beep ran them together, Dec 2026). */
    private fun doubleBeep(tg: ToneGenerator) {
        tg.startTone(ToneGenerator.TONE_PROP_BEEP, 220)
        handler.postDelayed({ tg.startTone(ToneGenerator.TONE_PROP_BEEP, 220) }, 480L)
    }

    private fun speak(text: String, always: Boolean = false) {
        val t = tts ?: return
        if (!ttsReady || (!always && !app.settings.voiceAnnounce)) return
        t.speak(text, android.speech.tts.TextToSpeech.QUEUE_ADD, android.os.Bundle().apply {
            putFloat(android.speech.tts.TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f)
        }, "skynav-${System.nanoTime()}")
    }

    override fun onCreate() {
        super.onCreate()
        FlyQuiet.restoreIfLeft(applicationContext)   // the app was stopped in flight: the pilot's own setting back
        tts = android.speech.tts.TextToSpeech(applicationContext) { status ->
            val t = tts
            if (status == android.speech.tts.TextToSpeech.SUCCESS && t != null) {
                // English (India) if installed, else the phone's English voice
                val ok = t.setLanguage(java.util.Locale("en", "IN"))
                if (ok < 0) t.setLanguage(java.util.Locale.ENGLISH)
                t.setSpeechRate(0.95f)
                ttsReady = true
            }
        }
        thread = HandlerThread("flight").also { it.start() }
        handler = Handler(thread.looper)
        // Phone GPS, unless a connected vario with its own GPS gave a position in the last 3 s
        gps = GpsSource(this, handler) { f ->
            if (android.os.SystemClock.elapsedRealtime() - lastVarioGps < 3000) return@GpsSource
            onFix(f)
        }
        baro = BaroSource(this, handler, ::onPressure)
        accel = AccelSource(this, handler, ::onAccel)
        computer.onPhaseChange = ::onPhase
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> { keepOn = false; handler.post { FlightRepository.setLandingPrompt(false); finishFlight(); stopSelf() } }
            ACTION_TAKEOFF -> handler.post { if (demo == null) computer.forceTakeoff(System.currentTimeMillis()) }
            ACTION_LAND -> handler.post { if (demo != null) stopDemo() else computer.forceLanded() }
            ACTION_CONFIRM_LANDED -> handler.post { endFlight() }
            // The pilot said "not a flight" (and confirmed): close the recording without saving it
            ACTION_DISCARD -> handler.post { endFlight(discard = true) }
            ACTION_STOP_DISCARD -> { keepOn = false; handler.post { FlightRepository.setLandingPrompt(false); finishFlight(discard = true); stopSelf() } }
            ACTION_NOT_LANDED -> handler.post {
                handler.removeCallbacks(autoEnd)
                FlightRepository.setLandingPrompt(false)
                computer.resumeFlying()
                audio.start()
                FlyQuiet.start(applicationContext)   // still flying: quiet again
                updateNotification(getString(R.string.notif_flying))
            }
            ACTION_VARIO_RESPONSE -> {
                val lvl = intent.getIntExtra(EXTRA_LEVEL, 0)
                handler.post { computer.setResponse(lvl) }
            }
            ACTION_VARIO_GROUND -> {
                varioOnGround = intent.getBooleanExtra(EXTRA_ON, false)
                if (varioOnGround) audio.start() else if (computer.data.phase != FlightPhase.FLYING) audio.stop()
            }
            ACTION_GOTO -> {
                val i = intent!!
                val w = com.skynav.core.Waypoint(
                    i.getStringExtra(EXTRA_NAME) ?: "Point",
                    i.getDoubleExtra(EXTRA_LAT, 0.0), i.getDoubleExtra(EXTRA_LON, 0.0),
                    elevation = i.getDoubleExtra(EXTRA_ELEV, 0.0),
                )
                handler.post { computer.goTo = w }
            }
            ACTION_GOTO_CLEAR -> handler.post {
                FlightRepository.setBuddyFilter(FlightRepository.buddyFilter.value.copy(follow = null))
                computer.goTo = null; FlightRepository.publish(computer.data)
            }
            // task: skip the target turnpoint (on to EXTRA_TO, -1 = the next one) or go back one; noted in the IGC
            ACTION_TASK_SKIP, ACTION_TASK_BACK -> {
                val to = intent.getIntExtra(EXTRA_TO, -1)
                val skip = intent.action == ACTION_TASK_SKIP
                handler.post {
                    val nav = computer.taskNavigator ?: return@post
                    val now = System.currentTimeMillis()
                    val i = if (skip) nav.skip(now, to.takeIf { it >= 0 }) else nav.back()
                    if (i != null) {
                        val c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = now }
                        val hms = String.format(java.util.Locale.US, "%02d%02d%02d", c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE), c.get(java.util.Calendar.SECOND))
                        val name = nav.task.points.getOrNull(i)?.waypoint?.name.orEmpty().replace(",", " ")
                        igc?.writeComment("SKYTASK,$hms,${if (skip) "SKIP" else "BACK"},${i + 1},$name")
                    }
                    // shown now (the map highlights the new target at once, even without a new GPS fix)
                    computer.refreshTask(); FlightRepository.publish(computer.data)
                }
            }
            // answer to a voice command, spoken whatever the announcement setting
            ACTION_SAY -> intent.getStringExtra(EXTRA_NAME)?.let { t -> handler.post { speak(t, always = true) } }
            ACTION_DEMO -> handler.post { startDemo() }
            ACTION_DEMO_STOP -> handler.post { stopDemo() }
            ACTION_DEMO_PLANE -> handler.post { spawnTestPlane() }
            ACTION_DEMO_SPEED -> { val v = intent.getIntExtra(EXTRA_TO, 1); handler.post { demoSpeed = v.coerceIn(1, 32).toDouble() } }
            ACTION_SET_ALT -> {
                val alt = intent.getDoubleExtra(EXTRA_ALT, Double.NaN)
                if (!alt.isNaN()) handler.post { computer.setKnownAltitude(alt) }
            }
            null -> {
                // Restarted by Android after it killed the app (low memory, a phone maker's battery saver)
                // or a crash: carry on if SkyNav was on – it is switched off only by ☰ → Exit SkyNav
                if (wasFlying || keepOn) {
                    if (!runCatching { startRecording() }.isSuccess) { stopSelf(); return START_NOT_STICKY }
                } else { stopSelf(); return START_NOT_STICKY }
            }
            else -> { keepOn = true; startRecording() }
        }
        // Sticky: if Android kills SkyNav while it's on, it restarts it (flight log and tracking go on)
        return if (wasFlying || keepOn) START_STICKY else START_NOT_STICKY
    }

    /** SkyNav is on (until ☰ → Exit SkyNav), kept on disk so a restart by Android knows to carry on. */
    private var keepOn: Boolean
        get() = getSharedPreferences("service", MODE_PRIVATE).getBoolean("on", false)
        set(v) = getSharedPreferences("service", MODE_PRIVATE).edit().putBoolean("on", v).apply()

    /** "A flight is being recorded", kept on disk so a restart after a crash knows whether to resume. */
    private var wasFlying: Boolean
        get() = getSharedPreferences("service", MODE_PRIVATE).getBoolean("flying", false)
        set(v) = getSharedPreferences("service", MODE_PRIVATE).edit().putBoolean("flying", v).apply()

    /** App swiped away from Recents: SkyNav keeps running (an accidental swipe mustn't end a flight or
     *  tracking). ☰ → Exit SkyNav, or the Stop button in the notification, switches it off. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
    }

    private fun startRecording() {
        if (FlightRepository.running.value) return
        ServiceCompat.startForeground(
            this, NOTIF_ID, notification(getString(R.string.notif_ready)),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        )
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "skynav:flight")
            .apply { acquire(12 * 60 * 60 * 1000L) }

        val s = app.settings
        thermalSound = s.thermalSound
        varioOnGround = s.varioOnGround
        if (varioOnGround) audio.start()
        audio.enabled = s.audioEnabled
        audio.volume = s.audioVolume
        audio.climbThreshold = s.climbThreshold.toDouble()
        audio.sinkThreshold = s.sinkThreshold.toDouble()
        // and again whenever they're changed, also mid-flight (they used to wait for the next start; the iPhone app
        // always applied them at once)
        stopAudioListen?.invoke()
        stopAudioListen = s.listen { k ->
            if (k in setOf("audio", "volume", "climbThr", "sinkThr")) handler.post {
                audio.enabled = s.audioEnabled
                audio.volume = s.audioVolume
                audio.climbThreshold = s.climbThreshold.toDouble()
                audio.sinkThreshold = s.sinkThreshold.toDouble()
            }
        }

        handler.post {
            computer.ground = app.terrain
            computer.airspaceClasses = s.airspaceClasses
            computer.airspaceHorizontalMargin = s.airspaceHorizontal.toDouble()
            computer.airspaceVerticalMargin = s.airspaceVertical.toDouble()
            computer.arrivalGlide = s.arrivalGlide.toDouble().coerceAtLeast(2.0)
        }
        live = LiveTracker(s, runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "0.1")
        FlightRepository.setBarometer(baro.available)

        // External Bluetooth vario: listen, and reconnect the remembered one
        ExternalVario.listener = { r, t -> handler.post { onExternal(r, t) } }
        // A vario with its own GPS (XC Tracer, Skytraxx …): its positions are used instead of the phone's
        ExternalVario.gpsListener = { f -> handler.post {
            if (demo == null && f.accuracy <= 30f) { lastVarioGps = android.os.SystemClock.elapsedRealtime(); onFix(f) }
        } }
        if (s.btAddress.isNotEmpty() && ExternalVario.state.value.status == BtStatus.OFF) {
            runCatching {
                ExternalVario.connect(this, BtDevice(s.btName, s.btAddress, if (s.btClassic) BtKind.CLASSIC else BtKind.BLE))
            }.onFailure { ExternalVario.disconnect() } // e.g. Bluetooth permission not granted
        }
        FlightRepository.clearTrack()
        FlightRepository.setRunning(true)
        handler.post { computer.setResponse(s.varioResponse) }
        baro.start()
        handler.post(countdownTicker)
        handler.post(flightClock)
        accel.start() // with barometer: instant vario; without: motion sensors corrected by GPS altitude
        gps.start()

        // Keep the flight computer's task and airspace in sync with what the pilot loaded
        lifecycleScope.launch {
            app.nav.task.collect { t -> handler.post { computer.taskNavigator = t?.let(::TaskNavigator) } }
        }
        lifecycleScope.launch {
            app.nav.airspace.collect { a -> handler.post { computer.airspace = a } }
        }
    }

    // ---- sensor callbacks (flight thread) ----

    /** ~100 Hz vertical acceleration → instant vario (only when the phone's own barometer is used). */
    private fun onAccel(a: Double, timeMs: Long) {
        if (timeMs - lastExternalMs < 2000) return // an external vario is in charge
        val v = computer.onAccel(a, timeMs)
        audio.vario = if (computer.data.phase == FlightPhase.FLYING || varioOnGround) v else 0.0
    }

    /** Phone barometer: ignored while an external vario is sending pressure (it's usually better). */
    private fun onPressure(hPa: Double, timeMs: Long) {
        if (timeMs - lastExternalMs < 2000) return
        feedPressure(hPa, timeMs)
    }

    /**
     * Detailed vario log (Bluetooth vario page, off by default): every value the vario sends, as it arrives, in the IGC
     * while flying: LSKYVV,hhmmss.sss,name=value,... (wind=m/s/from°, ias, tas, netto, vario m/s; hdg °; g; glide;
     * temp °C; hum %). One line per Bluetooth message, so the file shows how often and what the vario really sends.
     */
    private fun vvDetail(r: com.skynav.core.ExternalReading, timeMs: Long) {
        val w = igc ?: return
        if (!app.settings.vvDetailLog) return
        if (computer.data.phase != FlightPhase.FLYING && !FlightRepository.landingPrompt.value) return
        val c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = timeMs }
        val L = java.util.Locale.US
        val f = ArrayList<String>(4)
        fun v(n: String, x: Double?, fmt: String = "%.2f") { if (x != null) f += n + "=" + String.format(L, fmt, x) }
        if (r.windMs != null && r.windFromDeg != null) f += String.format(L, "wind=%.2f/%.1f", r.windMs, r.windFromDeg)
        v("ias", r.iasMs); v("tas", r.tasMs); v("netto", r.nettoMs); v("vario", r.vario)
        v("hdg", r.headingDeg, "%.1f"); v("g", r.gLoad); v("glide", r.vvGlide, "%.1f"); v("temp", r.tempC); v("hum", r.humidity, "%.1f")
        if (f.isEmpty()) return
        w.writeComment(String.format(L, "SKYVV,%02d%02d%02d.%03d,", c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE),
            c.get(java.util.Calendar.SECOND), c.get(java.util.Calendar.MILLISECOND)) + f.joinToString(","))
    }

    private var lastExternalMs = 0L
    /** elapsedRealtime of the last position from the vario's own GPS. */
    private var lastVarioGps = 0L

    private fun onExternal(r: com.skynav.core.ExternalReading, timeMs: Long) {
        if (demo != null) return
        if (r.isAir || r.vario != null) vvDetail(r, timeMs)
        if (r.isAir) {
            computer.cueThreshold = app.settings.thermalCue.toDouble()
            val before = computer.data.thermalCue
            computer.onExternalAir(r, timeMs)
            val cue = computer.data.thermalCue
            if (cue != null && before == null && app.settings.thermalCueSound) cueSound()
            FlightRepository.publish(computer.data)
            return
        }
        val p = r.pressureHpa
        if (p != null) { lastExternalMs = timeMs; feedPressure(p, timeMs) }
        else if (r.vario != null && timeMs - lastExternalMs > 2000) {
            computer.onExternalVario(r.vario!!, timeMs)
            val d = computer.data
            audio.vario = if (d.phase == FlightPhase.FLYING) d.vario else 0.0
        }
    }

    private var lastCueSoundMs = 0L
    /** Two soft rising tones when warm air reaches takeoff; at most once a minute. */
    private fun cueSound() {
        val now = System.currentTimeMillis()
        if (now - lastCueSoundMs < 60_000) return
        lastCueSoundMs = now
        runCatching {
            val tg = android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 60)
            tg.startTone(android.media.ToneGenerator.TONE_PROP_ACK, 400)
            handler.postDelayed({ runCatching { tg.release() } }, 800)
        }
    }

    /**
     * Detailed vario log, SkyNav's side at every pressure reading (as fast as the barometer delivers them: the
     * phone's is asked for 50 Hz, a Bluetooth vario sends at its own rate; at most 100 Hz): LSKY10,hhmmss.sss,hPa,height m,vario m/s,netto m/s (SkyNav's estimate:
     * this vario plus the wing's sink at the estimated airspeed),airspeed m/s (estimated; changes with each GPS fix).
     */
    private var lastSky10Ms = 0L
    private fun sky10(hPa: Double, timeMs: Long, d: FlightData) {
        if (timeMs - lastSky10Ms < 10) return
        val w = igc ?: return
        if (!app.settings.vvDetailLog || (d.phase != FlightPhase.FLYING && !FlightRepository.landingPrompt.value)) return
        lastSky10Ms = timeMs
        val c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = timeMs }
        val asEst = d.airspeedEst
        w.writeComment(String.format(java.util.Locale.US, "SKY10,%02d%02d%02d.%03d,%.2f,%.1f,%.2f,%s,%s",
            c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE), c.get(java.util.Calendar.SECOND), c.get(java.util.Calendar.MILLISECOND),
            hPa, d.altitude, d.vario,
            asEst?.let { String.format(java.util.Locale.US, "%.2f", d.vario + computer.polar.sink(it)) } ?: "",
            asEst?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: ""))
    }

    private fun feedPressure(hPa: Double, timeMs: Long) {
        computer.onPressure(hPa, timeMs)
        val d = computer.data
        sky10(hPa, timeMs, d)
        audio.vario = if (d.phase == FlightPhase.FLYING || varioOnGround) d.vario else 0.0
        if (timeMs - lastPublishMs >= 100) { // 10 Hz UI updates are plenty
            lastPublishMs = timeMs
            FlightRepository.publish(d)
        }
    }

    private fun onFix(raw: Fix) {
        computer.glideWindowSec = app.settings.glideAvgSec   // changed in Settings: takes effect at once
        computer.varioAvgSec = app.settings.varioAvgSec.toDouble()
        if (computer.nettoAvgSec != app.settings.nettoAvgSec) computer.nettoAvgSec = app.settings.nettoAvgSec
        if (computer.avgSec != app.settings.avgSec) computer.avgSec = app.settings.avgSec
        computer.polar = app.settings.polar()
        // airspace warnings follow Settings at once: off (toggle or Layers → Airspace off) = no banner and no sound
        app.settings.let { s ->
            computer.airspaceClasses = if (s.airspaceWarn && s.airspaceLayerOn) s.airspaceClasses else emptySet()
            computer.airspaceHorizontalMargin = s.airspaceHorizontal.toDouble()
            computer.airspaceVerticalMargin = s.airspaceVertical.toDouble()
        }
        computer.onFix(raw)
        computer.expireAir(System.currentTimeMillis())
        ownThermals(computer.data)
        followBuddy()
        trafficCheck(computer.data)
        timedReadout(computer.data)
        val fix = computer.enrich(raw)
        val d = computer.data
        com.skynav.data.ForecastStore.maybeFetch(applicationContext, d.lat, d.lon)
        if (!d.hasBarometer) audio.vario = if (d.phase == FlightPhase.FLYING || varioOnGround) d.vario else 0.0

        // keep writing while we wait for the pilot to confirm a landing
        if (d.phase == FlightPhase.FLYING || FlightRepository.landingPrompt.value) {
            igc?.writeFix(fix)
            // With a Vector Vario: its netto and SkyNav's estimate side by side every second, for the replay page's
            // comparison: LSKYNETTO,hhmmss,estimated netto,vario netto,estimated airspeed,TAS,IAS (m/s),estimated heading,
            // vario heading (°) (empty = none); LSKYWIND,hhmmss,SkyNav's own wind (circles / landing pattern): speed m/s,
            // from °,vario's wind (as shown, 10 s average): speed,from — also every second
            if (d.netto != null || d.vvHeading != null) {
                val c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = fix.timeMs }
                val hms = String.format(java.util.Locale.US, "%02d%02d%02d", c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE), c.get(java.util.Calendar.SECOND))
                fun v(x: Double?) = x?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: ""
                fun a(x: Double?) = x?.let { String.format(java.util.Locale.US, "%.0f", it) } ?: ""
                igc?.writeComment("SKYNETTO,$hms,${v(d.nettoEst)},${v(d.netto)},${v(d.airspeedEst)},${v(d.airspeed)},${v(d.ias)},${a(d.headingEst)},${a(d.vvHeading)}")
                val vw = d.wind?.takeIf { it.fromVario }; val cw = d.windCircles
                if (vw != null)
                    igc?.writeComment("SKYWIND,$hms,${v(cw?.speed)},${a(cw?.fromDeg)},${v(vw.speed)},${a(vw.fromDeg)}")
            }
            // a vario with air sensors: temperature and humidity every 5 s, and the cloudbase measured from them, for the
            // replay (LSKYAIR,hhmmss,°C,% relative humidity,measured cloudbase m or empty)
            val at = d.airTemp; val rh = d.humidity
            if (at != null && rh != null && (igc?.fixCount ?: 0) % 5 == 0) {
                val c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = fix.timeMs }
                igc?.writeComment(String.format(java.util.Locale.US, "SKYAIR,%02d%02d%02d,%.1f,%.1f,%s", c.get(java.util.Calendar.HOUR_OF_DAY),
                    c.get(java.util.Calendar.MINUTE), c.get(java.util.Calendar.SECOND), at, rh, d.cloudbaseMeasured?.let { String.format(java.util.Locale.US, "%.0f", it) } ?: ""))
            }
            if ((igc?.fixCount ?: 0) % 30 == 0) igc?.flush()
            FlightRepository.addTrackPoint(TrackPoint(fix.lat, fix.lon, d.vario))
        } else {
            preTakeoff.addLast(fix)
            while (preTakeoff.size > 60) preTakeoff.removeFirst()
        }
        alerts(d)
        // Never send the demo flight's made-up positions to live tracking (SkyNav, SkyLines, LiveTrack24)
        if (demo == null) live?.onFix(d)
        FlightRepository.publish(d)
    }

    /** Short audio cues: cylinder tagged, start, airspace near/inside (repeats while inside). */
    private fun alerts(d: FlightData) {
        val tg = tones ?: return
        // Thermal "ding": lift has just become clearly stronger than this thermal's average,
        // i.e. you're in the better side of the circle – the moment to adjust the turn.
        if (thermalSound && d.thermal.thermalling && d.thermal.thermalSeconds > 20) {
            val strong = d.vario > d.thermal.thermalAverage + 0.6
            val now = System.currentTimeMillis()
            if (strong && liftWasWeak && now - lastDingMs > 4000) { tg.startTone(ToneGenerator.TONE_PROP_BEEP, 150); lastDingMs = now }
            liftWasWeak = d.vario < d.thermal.thermalAverage + 0.2
        }
        d.task.justTagged?.let { idx -> onTagged(idx, d, tg) }
        // Altitude ceiling: one beep when entering the warning band, repeating alarm while above it
        val ceil = app.settings.ceiling.toDouble()
        // (only in flight; a softer double beep, not the harsh alarm, Dec 2026)
        if (ceil > 0 && d.hasFix && d.phase == FlightPhase.FLYING) {
            val margin = ceil - d.altitude
            val nowMs = System.currentTimeMillis()
            val state = when { margin < 0 -> 2; margin <= app.settings.ceilingWarn -> 1; else -> 0 }
            if (state > ceilingState || (state == 2 && nowMs - lastCeilingTone > 5_000)) {
                if (state == 2) doubleBeep(tg) else tg.startTone(ToneGenerator.TONE_PROP_BEEP, 200)
                lastCeilingTone = nowMs
            }
            // above it: spoken too, as for airspace (when it's crossed, then once a minute)
            if (state == 2 && (ceilingState < 2 || nowMs - lastCeilingSaid > 60_000)) {
                speak("Above the ceiling, ${com.skynav.core.Units.alt(-margin)} ${if (com.skynav.core.Units.alt.label == "ft") "feet" else "metres"} over.", always = true)
                lastCeilingSaid = nowMs
            }
            ceilingState = state
        }
        val alert = d.airspaceWarnings.firstOrNull()?.alert
        val now = System.currentTimeMillis()
        val worse = alert != null && (lastAirspaceAlert == null || alert.ordinal < lastAirspaceAlert!!.ordinal)
        // the double beep every 4 s while inside (the voice once a minute)
        val repeat = alert == AirspaceAlert.INSIDE && now - lastAirspaceToneMs > 4_000
        if (worse || repeat) {
            // a soft double beep inside, one beep near (the harsh alarm was too much; the words say the rest)
            if (alert == AirspaceAlert.INSIDE) doubleBeep(tg) else tg.startTone(ToneGenerator.TONE_PROP_BEEP, 200)
            lastAirspaceToneMs = now
            // spoken too: when it gets worse, and once a minute while inside
            if (worse || now - lastAirspaceSaidMs > 60_000) {
                d.airspaceWarnings.firstOrNull()?.let { speak(com.skynav.core.AirspaceInfo.spoken(it), always = true) }
                lastAirspaceSaidMs = now
            }
        }
        lastAirspaceAlert = alert
    }

    // ---- Demo flight: simulated glide + thermals, so the thermal screen can be tried on the ground.
    // Real sensors and live tracking are paused, and nothing is saved to the logbook.
    private var demo: com.skynav.core.ThermalSim? = null
    private var demoTicks = 0L
    /** Demo clock (fixes stamped with the simulated time, from [demoBaseMs]); [demoSpeed] 1 = real time. */
    private var demoSpeed = 1.0
    private var demoBaseMs = 0L
    private var demoSimMs = 0.0

    // ---- Demo: simulated pilots flying around you, shown as flying buddies, and the thermals they find
    // shown as live thermals, exactly as real SkyNav pilots nearby would appear.
    private class DemoMate(val id: String, val name: String, val short: String, val glider: String, val sim: com.skynav.core.ThermalSim) {
        var st: com.skynav.core.ThermalSim.State? = null
        var circleFrom = 0L; var circleAlt = 0.0
    }
    private data class DemoThermal(var lat: Double, var lon: Double, var avg: Double, var alt: Int, var top: Int, var last: Long, val who: MutableSet<String>)
    private var mates = emptyList<DemoMate>()
    private val demoThermals = mutableListOf<DemoThermal>()

    // ---- Your own thermals on your map (the server sends you only other pilots' ones)
    private var ownReporter = com.skynav.core.LiveThermals.Reporter()
    /** The simulator's thermals are its own: they don't stay on the map after it, nor real ones in it. */
    private fun clearOwnThermals() {
        ownReporter = com.skynav.core.LiveThermals.Reporter(); ownDots.clear(); FlightRepository.setOwnThermals(emptyList())
    }
    private val ownDots = LinkedHashMap<Long, com.skynav.core.LiveThermals.Report>()
    private fun ownThermals(d: FlightData) {
        val r = ownReporter.onFix(d)
        val now = d.timeMs
        if (r != null) ownDots[r.key] = r
        if (r != null || ownDots.isNotEmpty() && now / 1000 % 30 == 0L) {
            ownDots.values.removeAll { now - it.endMs > com.skynav.core.LiveThermals.MAX_AGE_S * 1000L }
            FlightRepository.setOwnThermals(ownDots.values.map { t ->
                com.skynav.core.LiveThermals.Dot(t.lat, t.lon, t.avg, t.alt, t.top, (now - t.endMs) / 1000, 1, t.windE, t.windN) })
        }
    }

    // ---- "Where is …": Go to follows a pilot nearby, moving with them
    private fun followBuddy() {
        val id = FlightRepository.buddyFilter.value.follow ?: return
        val b = (FlightRepository.buddies.value + FlightRepository.others.value).firstOrNull { it.id == id } ?: return   // Other Pilots too
        computer.goTo = com.skynav.core.Waypoint(b.name.ifBlank { b.mapName }, b.lat, b.lon, elevation = 0.0)
    }

    private fun startMates(lat: Double, lon: Double, alt: Double, n: Int) {
        val names = listOf("Rohit Kawalay" to "", "Mangesh Rao" to "", "Priya Shah" to "", "Arjun Mehta" to "",
            "Sameer Joshi" to "", "Neha Kulkarni" to "", "Vikram Patil" to "", "Anita Desai" to "",
            "Karan Singh" to "", "Tenzin Dorje" to "")
        val gliders = listOf("Ozone Alpina 5", "Advance Sigma 11", "Gin Bonanza 3", "Niviuk Artik R", "Ozone Rush 6")
        val r = java.util.Random(11)
        mates = (0 until n).map { i ->
            val dE = (r.nextDouble() - 0.5) * 4000; val dN = (r.nextDouble() - 0.5) * 4000
            val la = lat + dN / 111320.0; val lo = lon + dE / (111320.0 * Math.cos(Math.toRadians(lat)))
            DemoMate("demo$i", names[i % names.size].first, names[i % names.size].second, gliders[i % gliders.size],
                com.skynav.core.ThermalSim(la, lo, alt + (r.nextDouble() - 0.5) * 500, seed = 100L + i))
        }
        demoThermals.clear()
    }

    /** Once a second: move the simulated pilots, report their thermals (45 s or more of climbing), publish both. */
    private fun stepMates(now: Long) {
        if (mates.isEmpty()) return
        for (m in mates) {
            var st = m.st
            repeat(10) { st = m.sim.step(0.1) }
            val s = st ?: continue
            m.st = s
            if (s.circling) {
                if (m.circleFrom == 0L) { m.circleFrom = now; m.circleAlt = s.altitude }
                val secs = (now - m.circleFrom) / 1000.0
                val avg = (s.altitude - m.circleAlt) / secs.coerceAtLeast(1.0)
                if (secs >= 45 && avg >= 0.5) {
                    val near = demoThermals.firstOrNull { com.skynav.core.Geo.distance(it.lat, it.lon, s.lat, s.lon) < 300 }
                    if (near == null) demoThermals.add(DemoThermal(s.lat, s.lon, avg, s.altitude.toInt(), s.altitude.toInt(), now, mutableSetOf(m.id)))
                    else { near.avg = avg; near.top = maxOf(near.top, s.altitude.toInt()); near.last = now; near.who.add(m.id) }
                }
            } else m.circleFrom = 0L
        }
        FlightRepository.setBuddies(mates.mapNotNull { m -> m.st?.let { s ->
            Buddy(m.id, m.name, m.glider, s.lat, s.lon, s.altitude.toInt(), Math.round(s.vario * 10) / 10.0, s.track.toInt(), 0, m.short) } })
        FlightRepository.setLiveThermals(demoThermals.map { t ->
            com.skynav.core.LiveThermals.Dot(t.lat, t.lon, Math.round(t.avg * 10) / 10.0, t.alt, t.top, (now - t.last) / 1000, t.who.size) })
    }

    private val demoTick = object : Runnable {
        override fun run() {
            val sim = demo ?: return
            // in steps of 0.1 simulated seconds, a fix each simulated second (a 4× task demo: four steps per tick,
            // so the thermal assistant still gets a fix every second of the circle, just sooner)
            // fast forward (4×, 16×) only between thermals: in a thermal it's real time, so the thermal assistant
            // (zoom, bubbles, core) looks as in flight; it speeds up again once the glider leaves the thermal
            repeat(if (sim.isCircling) 1 else demoSpeed.toInt().coerceAtLeast(1)) {
                if (demo == null) return
                val st = sim.step(0.1)
                demoSimMs += 100.0
                val now = demoBaseMs + demoSimMs.toLong()
                feedPressure(Barometer.ISA_HPA * Math.pow(1 - st.altitude / 44330.0, 5.255), now)
                if (++demoTicks % 10 == 0L) { onFix(Fix(now, st.lat, st.lon, st.altitude, st.altitude, null, st.groundSpeed, st.track, 3f)); stepMates(now) }
            }
            demoTraffic()
            // task demo: long glides 4× faster (no height lost for the extra part), everything else real time
            if (demoSpeed <= 1.0) sim.glideAhead(0.3)
            handler.postDelayed(this, 100)
        }
    }

    /** Spoken readout every few minutes in flight (Settings → Sound & voice → Spoken readout), as 🔊 does on a tap. */
    private var readoutMs = 0L
    private fun timedReadout(d: FlightData) {
        val every = app.settings.readoutEveryMin
        if (every <= 0 || d.phase != com.skynav.core.FlightPhase.FLYING) { readoutMs = 0L; return }
        val now = System.currentTimeMillis()
        if (readoutMs == 0L) { readoutMs = now; return }   // the first one a full interval after takeoff
        if (now - readoutMs < every * 60_000L) return
        readoutMs = now
        com.skynav.ui.fly.Readout.text(com.skynav.ui.fly.Readout.parse(app.settings.readoutInsts), d)?.let { speak(it, always = true) }
    }

    /** Demo with Layers → Air traffic on: real aircraft near the demo glider, every 10 s, from the server's
     *  traffic-only request (the demo position isn't stored or shared), so the flight alert and warnings can be tried. */
    private var demoTrafficMs = 0L
    private fun demoTraffic() {
        val now = System.currentTimeMillis()
        if (now - demoTrafficMs < 10_000) return
        demoTrafficMs = now
        val s = app.settings
        val base = s.liveServer.trim().trimEnd('/')
        if (base.isEmpty() || !runCatching { s.layerVisibility.traffic }.getOrDefault(false)) { FlightRepository.setTraffic(emptyList()); return }
        val d = computer.data
        if (!d.hasFix) return
        val url = String.format(java.util.Locale.US, "%s/api/traffic?lat=%.4f&lon=%.4f", base, d.lat, d.lon)
        Thread {
            runCatching {
                val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 8000
                val body = c.inputStream.bufferedReader().use { it.readText() }
                LiveTracker.parseTraffic(body, System.currentTimeMillis() / 1000)?.let { list ->
                    if (demo != null) FlightRepository.setTraffic(list)
                }
            }
        }.start()
    }

    /**
     * Test aircraft in the RealTime Flight Simulator, to try the conflict warning: each tap of ✈ the next case.
     * 1 head-on at your height, 4 km ahead (red, turn right); 2 passing 800 m to your right (amber);
     * 3 from your left, 600 m above and coming down to cross your path at your height (red). Gone after 4 minutes
     * (simulator time) or when the simulator stops; only on your screen.
     */
    private class TestPlane(val lat: Double, val lon: Double, val alt: Double, val trk: Double, val ms: Double,
                            val vr: Double, val t0: Long)
    private var testPlane: TestPlane? = null
    private var testCase = 0
    private fun spawnTestPlane() {
        val d = computer.data
        if (demo == null || !d.hasFix) return
        val tr = Math.toRadians(d.track); val cosLat = kotlin.math.cos(Math.toRadians(d.lat))
        fun at(fwd: Double, right: Double): Pair<Double, Double> {
            val n = fwd * kotlin.math.cos(tr) - right * kotlin.math.sin(tr); val e = fwd * kotlin.math.sin(tr) + right * kotlin.math.cos(tr)
            return (d.lat + n / 111_320.0) to (d.lon + e / (111_320.0 * cosLat))
        }
        val back = (d.track + 180) % 360
        testCase = testCase % 3 + 1
        testPlane = when (testCase) {
            1 -> at(4000.0, 0.0).let { (la, lo) -> TestPlane(la, lo, d.altitude, back, 50.0, 0.0, d.timeMs) }
            2 -> at(4000.0, 800.0).let { (la, lo) -> TestPlane(la, lo, d.altitude, back, 50.0, 0.0, d.timeMs) }
            else -> {
                // aimed at where you'll be in 80 s, arriving at your height then
                val ahead = d.groundSpeed * 80
                at(ahead, -5000.0).let { (la, lo) -> TestPlane(la, lo, d.altitude + 600, (d.track + 90) % 360, 5000.0 / 80, -600.0 / 80, d.timeMs) }
            }
        }
        android.widget.Toast.makeText(this, when (testCase) { 1 -> "Test aircraft: head-on"; 2 -> "Test aircraft: passing 800 m to your right"
            else -> "Test aircraft: from the left, coming down" }, android.widget.Toast.LENGTH_SHORT).show()
    }
    /** The real aircraft plus the test one (where it is now, simulator time), also for the map. */
    private fun withTestPlane(list: List<com.skynav.core.Traffic>, d: FlightData): List<com.skynav.core.Traffic> {
        val p = testPlane ?: return list
        val s = (d.timeMs - p.t0) / 1000.0
        if (demo == null || s > 240 || s < 0) { testPlane = null; return list.filter { it.id != "test" }.also { FlightRepository.setTraffic(it) } }
        val r = Math.toRadians(p.trk); val dist = p.ms * s
        val t = com.skynav.core.Traffic("test", "TEST", "C172", 'A',
            p.lat + dist * kotlin.math.cos(r) / 111_320.0, p.lon + dist * kotlin.math.sin(r) / (111_320.0 * kotlin.math.cos(Math.toRadians(p.lat))),
            (p.alt + p.vr * s).toInt(), p.vr, (p.ms * 3.6).toInt(), p.trk.toInt(), 0)
        return (list.filter { it.id != "test" } + t).also { FlightRepository.setTraffic(it) }
    }

    /** Where you really were when the simulator started: the map comes straight back there when it stops. */
    private var beforeDemo: FlightData? = null
    private fun startDemo() {
        if (demo != null) return
        val d = computer.data
        if (d.phase == FlightPhase.FLYING) return // never replace a real flight
        beforeDemo = d
        gps.stop(); baro.stop(); accel.stop()
        live?.stop(); live = null
        clearOwnThermals()
        FlightRepository.setBuddies(emptyList())
        // With a task selected: fly it (from its takeoff, through the start, turnpoints, ESS and goal),
        // else a small FAI triangle from here; both end with a landing (the landing zone shows in the last 100 m)
        val task = app.nav.task.value?.takeIf { it.points.size >= 2 }
        val from = task?.points?.first()?.waypoint
        val lat = from?.lat ?: if (d.hasFix) d.lat else 32.0527   // Bir-Billing launch if we have no position yet
        val lon = from?.lon ?: if (d.hasFix) d.lon else 76.7166
        val ground = runCatching { app.terrain.at(lat, lon) }.getOrNull()
            ?: from?.elevation?.takeIf { it > 0 } ?: if (d.hasFix && from == null) d.altitude else 2400.0
        val alt = ground + 600.0
        val route = task?.let { t ->
            t.points.mapIndexedNotNull { i, p ->
                when {
                    i == 0 && p.type == com.skynav.core.TpType.TAKEOFF -> null
                    // a start you leave: just head on (leaving it is the start); one you enter: into it
                    i == t.sssIndex && t.sssDirection == com.skynav.core.SssDirection.EXIT &&
                        com.skynav.core.Geo.distance(lat, lon, p.waypoint.lat, p.waypoint.lon) < p.radius -> null
                    else -> Triple(p.waypoint.lat, p.waypoint.lon, (p.radius * 0.7).coerceAtLeast(150.0))
                }
            }
        }
        // real time: the map's smooth following, the glider-centred drawing and the thermal assistant all assume
        // one fix a second in real time (at 4× the arrow, bubbles, track and heading line fell out of step)
        demoSpeed = 1.0
        demoSimMs = 0.0
        // a task with a start gate: the demo clock starts 30 s before it, so you see the countdown, the start
        // opening (green, OPEN) and the start
        val nowMs = System.currentTimeMillis()
        // (the next time that comes: today's gate if it's still ahead, else tomorrow's; the demo clock never runs
        // behind the phone's, which upset the vario and other timing)
        val gateMs = task?.startGates?.firstOrNull()?.let { g ->
            val today = nowMs - nowMs % 86_400_000L + g * 1000L
            if (today - 30_000 >= nowMs) today else today + 86_400_000L }
        demoBaseMs = if (gateMs != null) gateMs - 30_000 else nowMs
        com.skynav.core.TaskClock.offsetMs = demoBaseMs - nowMs
        // the task from the beginning (a demo flown before, or a flight, left it started or part flown)
        computer.taskNavigator = task?.let(::TaskNavigator)
        demo = com.skynav.core.ThermalSim(lat, lon, alt, tour = true, ground0 = ground,
            groundAt = { la, lo -> runCatching { app.terrain.at(la, lo) }.getOrNull() }, route = route)
        startMates(lat, lon, alt, app.settings.demoPilots.coerceIn(0, 10))
        demoTicks = 0
        FlightRepository.clearTrack()
        FlightRepository.setDemo(true)
        val first = demo!!.step(0.1)
        onFix(Fix(demoBaseMs, first.lat, first.lon, first.altitude, first.altitude, null, first.groundSpeed, first.track, 3f))
        computer.forceTakeoff(demoBaseMs)
        handler.post(demoTick)
        updateNotification("RealTime Flight Simulator")
    }

    private fun stopDemo() {
        if (demo == null) return
        handler.removeCallbacks(demoTick)
        demo = null
        FlyQuiet.stop(applicationContext)
        mates = emptyList(); demoThermals.clear(); testPlane = null; testCase = 0
        FlightRepository.setTraffic(emptyList()); FlightRepository.setFlightNear(null); FlightRepository.setTrafficAlert(null)
        com.skynav.core.TaskClock.offsetMs = 0
        FlightRepository.setBuddies(emptyList()); FlightRepository.setLiveThermals(emptyList())
        clearOwnThermals()
        audio.stop()
        computer.resetForNextFlight()
        computer.backFromDemo(beforeDemo); beforeDemo = null
        computer.taskNavigator = app.nav.task.value?.let(::TaskNavigator)   // the task from the beginning again
        FlightRepository.clearTrack()
        FlightRepository.setDemo(false)
        FlightRepository.publish(computer.data)   // at once: the map and tiles leave the simulation now, not at the next fix
        live = LiveTracker(app.settings, runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "0.1")
        baro.start(); accel.start(); gps.start()
        updateNotification(getString(R.string.notif_ready))
    }

    private fun onPhase(phase: FlightPhase, d: FlightData) {
        when (phase) {
            FlightPhase.FLYING -> {
                if (demo == null) { openIgc(); wasFlying = true }
                // quiet in flight: in the RealTime simulator too, as in a real flight (it ends on landing or stop)
                FlyQuiet.start(applicationContext)
                // Write the buffered launch run, then start the audio
                preTakeoff.forEach { f ->
                    igc?.writeFix(f)
                    FlightRepository.addTrackPoint(TrackPoint(f.lat, f.lon, 0.0))
                }
                preTakeoff.clear()
                audio.start()
                updateNotification(getString(R.string.notif_flying))
            }
            FlightPhase.LANDED -> {
                if (demo != null) return
                // quiet stays on until the flight is over (finishFlight: answered, or saved after 2 min): a suspected
                // landing while still in the air (or on the ground with a manual start) let a silenced call ring
                // Don't close the flight yet: ask the pilot, and end it automatically after 2 minutes
                audio.stop()
                FlightRepository.setLandingPrompt(true)
                handler.removeCallbacks(autoEnd)
                handler.postDelayed(autoEnd, 120_000)
            }
            FlightPhase.ON_GROUND -> {
                // False start (GPS jump on the ground): throw the "flight" away, nothing is saved
                wasFlying = false
                audio.stop()
                val f = igcFile
                runCatching { igc?.close() }
                igc = null; igcFile = null
                f?.let { keepDiscarded(it) }
                FlightRepository.clearTrack()
                updateNotification(getString(R.string.notif_ready))
            }
        }
    }

    private val autoEnd = Runnable { endFlight() }

    /**
     * Turnpoint / start / goal tagged: a banner on screen, a clear beep pattern and a vibration you
     * feel through the harness (a single short tone is easy to miss in the wind).
     */
    /**
     * Aircraft conflict (layer on, flying, Settings → Air traffic → Red alert / Amber alert): an aircraft within
     * 10 km whose path comes into the zone around you in the next 3 minutes (TrafficAlert.conflict). Red (into the
     * 500 m sphere): an alarm every 4 s with a buzz, spoken with the way out (turn right / left, go down) at first,
     * when the advice changes and every 20 s. Amber (within 1 km): a beep and spoken once a minute. "Clear" when a
     * red one is over: checked at every fix, so it goes as soon as either of you turns, climbs or sinks out of it.
     */
    private val trafficSaid = HashMap<String, Long>()
    private var conflictId: String? = null
    private var conflictLevel = 0
    private var conflictAdvice: com.skynav.core.TrafficAlert.Advice? = null
    private var conflictToneMs = 0L
    private fun trafficCheck(d: FlightData) {
        val list = withTestPlane(FlightRepository.traffic.value, d)
        // flight alert: the nearest aircraft within the chosen distance (5 km by default), any height
        val nearM = app.settings.flightAlertKm * 1000.0
        if (list.isEmpty() || !app.settings.flightAlert || !d.hasFix) FlightRepository.setFlightNear(null)
        else {
            // closed ones come back once they've been more than 5 km away
            FlightRepository.flightDismissed.retainAll { id -> list.any { t -> t.id == id &&
                com.skynav.core.TrafficAlert.movedOn(t).let { (la, lo) -> com.skynav.core.Geo.distance(d.lat, d.lon, la, lo) } <= nearM } }
            FlightRepository.setFlightNear(com.skynav.core.TrafficAlert.nearest(list, d.lat, d.lon, d.altitude, d.track,
                FlightRepository.flightDismissed.toSet(), nearM))
        }
        val wantRed = app.settings.trafficRed; val wantAmber = app.settings.trafficAmber
        if (list.isEmpty() || d.phase != FlightPhase.FLYING || (!wantRed && !wantAmber)) { conflictOver(false); return }
        // red off: a red one is shown as amber (no alarm); amber off: only red ones
        val c = com.skynav.core.TrafficAlert.conflict(list, d.lat, d.lon, d.altitude, d.track, d.groundSpeed, d.varioShown,
            app.settings.trafficRedM.toDouble(), app.settings.trafficAmberM.toDouble())
            ?.let { if (it.level == 2 && !wantRed) it.copy(level = 1, cross = emptyList()) else it }
            ?.takeIf { it.level == 2 || wantAmber }
        FlightRepository.setTrafficAlert(c)
        if (c == null) { conflictOver(conflictLevel == 2); return }
        val a = c.alert
        val now = System.currentTimeMillis()
        val isNew = a.t.id != conflictId || c.level > conflictLevel
        val newAdvice = c.advice != conflictAdvice
        conflictId = a.t.id; conflictLevel = c.level; conflictAdvice = c.advice
        val what = if (a.t.kind == 'H') "Helicopter" else "Aircraft"
        val word = if (com.skynav.core.Units.alt == com.skynav.core.AltUnit.M) "metres" else "feet"
        val h = { m: Double -> (Math.round(m * com.skynav.core.Units.alt.factor / 10.0) * 10).toString() }
        val height = when { a.dz > 50 -> "${h(a.dz.toDouble())} $word above"; a.dz < -50 -> "${h(-a.dz.toDouble())} $word below"; else -> "same height" }
        val dist = if (a.distM < 1000) "${(Math.round(a.distM / 100.0) * 100)} metres" else String.format(java.util.Locale.US, "%.1f kilometres", a.distM / 1000)
        val say = "$what, ${a.clock} o'clock, $dist, $height." + (c.advice?.let { " ${it.say}." } ?: "")
        if (c.level == 2) {
            if (now - conflictToneMs >= 4000) {
                conflictToneMs = now
                tones?.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 900)
                vibrate(longArrayOf(0, 400, 150, 400, 150, 400))
            }
            if (isNew || newAdvice || now - (trafficSaid[a.t.id] ?: 0L) >= 20_000) { trafficSaid[a.t.id] = now; speak(say, always = true) }
        } else if (isNew && now - (trafficSaid[a.t.id] ?: 0L) >= 60_000) {
            trafficSaid[a.t.id] = now
            tones?.startTone(ToneGenerator.TONE_PROP_BEEP2, 300)
            speak("Traffic. $say", always = true)
        }
    }

    /** The conflict is over (turned away, climbed or sank out of it, or gone): "Clear" after a red one. */
    private fun conflictOver(sayClear: Boolean) {
        FlightRepository.setTrafficAlert(null)
        if (sayClear) speak("Clear of traffic.", always = true)
        conflictId = null; conflictLevel = 0; conflictAdvice = null
    }

    private fun onTagged(idx: Int, d: FlightData, tg: ToneGenerator) {
        val task = computer.taskNavigator?.task ?: return
        val kind = when {
            idx == task.goalIndex -> com.skynav.service.TaskEvent.Kind.GOAL
            idx == task.sssIndex -> com.skynav.service.TaskEvent.Kind.STARTED
            idx == task.essIndex -> com.skynav.service.TaskEvent.Kind.ESS
            else -> com.skynav.service.TaskEvent.Kind.TAGGED
        }
        val goal = kind == com.skynav.service.TaskEvent.Kind.GOAL
        FlightRepository.taskEvent(com.skynav.service.TaskEvent(
            kind, task.points[idx].waypoint.name, idx,
            nextName = if (goal) null else d.task.nextName, nextDistance = if (goal) null else d.task.distanceToNext,
            speedSectionSec = d.task.speedSectionSeconds, atMs = System.currentTimeMillis(),
        ))
        // Spoken announcement after the beeps
        val words = when (kind) {
            com.skynav.service.TaskEvent.Kind.STARTED -> "Task started"
            com.skynav.service.TaskEvent.Kind.ESS -> "End of speed section"
            com.skynav.service.TaskEvent.Kind.GOAL -> "Goal. Task completed"
            com.skynav.service.TaskEvent.Kind.TAGGED -> if (app.settings.voiceTagged) "${task.points[idx].waypoint.name} tagged" else null
        }
        words?.let { w -> handler.postDelayed({ speak(w) }, if (goal) 2700L else 900L) }
        if (goal) {
            tg.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 2500)
            vibrate(longArrayOf(0, 600, 200, 600, 200, 1200))
        } else {
            // three rising-feel beeps
            for (k in 0 until 3) handler.postDelayed({ tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 180) }, k * 260L)
            vibrate(longArrayOf(0, 250, 120, 250, 120, 250))
        }
    }

    private fun vibrate(pattern: LongArray) {
        runCatching {
            val v = if (Build.VERSION.SDK_INT >= 31)
                getSystemService(android.os.VibratorManager::class.java).defaultVibrator
            else @Suppress("DEPRECATION") getSystemService(android.os.Vibrator::class.java)
            v.vibrate(android.os.VibrationEffect.createWaveform(pattern, -1))
        }
    }

    /** Flight time from the phone clock, once a second (GPS fixes can pause). */
    private val flightClock = object : Runnable {
        override fun run() {
            if (computer.tick(System.currentTimeMillis())) FlightRepository.publish(computer.data)
            handler.postDelayed(this, 1000)
        }
    }

    /**
     * Start gate beeps from the phone clock (not from GPS fixes, which can pause):
     * 60, 30, 20 s, every second from 10, and a long tone when the gate opens.
     */
    private val countdownTicker = object : Runnable {
        override fun run() {
            val task = computer.taskNavigator?.task
            val tg = tones
            if (task != null && tg != null && task.startGates.isNotEmpty() && !computer.data.task.started) {
                val sec = com.skynav.core.TaskClock.secOfDay()
                val gate = task.startGates.firstOrNull { it >= sec } ?: task.startGates.last()
                val c = gate - sec
                if (c != lastCountdownBeep) {
                    when {
                        c == 0 -> tg.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1500)
                        c in 1..10 || c == 20 || c == 30 || c == 60 -> tg.startTone(ToneGenerator.TONE_PROP_BEEP, 200)
                    }
                    lastCountdownBeep = c
                }
            }
            handler.postDelayed(this, 250)
        }
    }

    /** Close and save the flight, then wait for the next takeoff. */
    private fun endFlight(discard: Boolean = false) {
        handler.removeCallbacks(autoEnd)
        FlightRepository.setLandingPrompt(false)
        finishFlight(discard)
        computer.resetForNextFlight(); computer.taskNavigator = app.nav.task.value?.let(::TaskNavigator)
        // The flight is saved in the logbook: clear its track and banners from the map
        FlightRepository.clearTrack()
        FlightRepository.taskEvent(null)
        updateNotification(getString(R.string.notif_ready))
    }

    /**
     * A recording that turned out not to be a flight (drive, walk, GPS jump) leaves the logbook, but the
     * file is kept for a while in igc/discarded (newest 20) in case the detector was ever wrong.
     */
    private fun keepDiscarded(f: File) {
        // the flight archive: the live track of this time (saved from position sharing) goes too
        val t0 = runCatching { SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            .parse(f.nameWithoutExtension)?.time }.getOrNull()
        if (t0 != null && app.settings.archiveUploads) {
            val ctx = applicationContext
            app.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                if (com.skynav.data.ArchiveClient.discard(ctx, t0, System.currentTimeMillis()).isFailure) {
                    kotlinx.coroutines.delay(60_000); com.skynav.data.ArchiveClient.discard(ctx, t0, System.currentTimeMillis())
                }
            }
        }
        runCatching {
            val dir = File(f.parentFile, "discarded").apply { mkdirs() }
            if (!f.renameTo(File(dir, f.name))) f.delete()
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(20)?.forEach { it.delete() }
        }.onFailure { f.delete() }
    }

    private fun openIgc() {
        val dir = File(filesDir, "igc").apply { mkdirs() }
        val name = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date()) + ".igc"
        val f = File(dir, name)
        igcFile = f
        val s = app.settings
        igc = IgcWriter(
            f.bufferedWriter(Charsets.US_ASCII),
            IgcHeader(
                pilot = s.pilotName.ifBlank { "Unknown" },
                gliderType = s.gliderType,
                appVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: "0.1",
                device = "${Build.MANUFACTURER} ${Build.MODEL}",
                hasBarometer = baro.available,
            ),
            // G record: signed with SkyNav's key (from local.properties at build time), if the build has it
            com.skynav.core.IgcSigner.fromBase64(com.skynav.BuildConfig.IGC_SIGN_KEY),
        )
    }

    /** Close the IGC file and save the flight to the logbook. Safe to call when not flying. */
    private fun finishFlight(discard: Boolean = false) {
        wasFlying = false
        FlyQuiet.stop(applicationContext)
        audio.stop()
        // Saved (or discarded): the flight's track leaves the map either way
        FlightRepository.clearTrack()
        FlightRepository.taskEvent(null)
        val writer = igc ?: return
        val file = igcFile ?: return
        val d = computer.data
        val count = writer.fixCount
        writer.close()
        igc = null
        igcFile = null
        if (count < 30) { file.delete(); return } // ignore false triggers / ground handling
        // Recording stopped (or "landed") while the takeoff was still being checked and nothing looked
        // like flying – height never changed, never above the ground: a walk or a drive, not a flight
        if (computer.unconfirmedFlight) { keepDiscarded(file); return }
        // Discarded by the pilot (End flight / Stop → Discard, confirmed)
        if (discard) { keepDiscarded(file); android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(applicationContext, "Recording discarded, not saved in Tracklogs", android.widget.Toast.LENGTH_SHORT).show() }; return }
        // Never got anywhere: under 100 m from takeoff, under 500 m of track and under 10 min. A flight
        // leaves takeoff within seconds; this is a pressure or GPS jump on the ground (e.g. a vario
        // connecting, a gust on the phone's barometer) that looked like a takeoff.
        if (d.distanceFromTakeoff < 100.0 && d.trackLength < 500.0 && d.flightSeconds < 600) { keepDiscarded(file); return }
        val takeoffMs = file.nameWithoutExtension.let {
            runCatching {
                SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US)
                    .apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(it)?.time
            }.getOrNull()
        } ?: System.currentTimeMillis()
        val entity = FlightEntity(
            takeoffTimeMs = takeoffMs,
            durationSec = d.flightSeconds,
            takeoffLat = d.takeoffLat ?: d.lat,
            takeoffLon = d.takeoffLon ?: d.lon,
            maxAltitude = d.maxAltitude,
            maxClimb = d.maxClimb,
            maxDistanceKm = d.distanceFromTakeoff / 1000.0,
            trackLengthKm = d.trackLength / 1000.0,
            igcFile = file.name,
        )
        // App-wide scope: must survive the service being destroyed right after landing/stop.
        app.appScope.launch {
            app.db.flights().insert(entity)
            // Flight archive: the IGC file to the server (My flights, Air buddies); no signal now: again in a minute, then
            // when the app next starts
            if (app.settings.archiveUploads) {
                if (com.skynav.data.ArchiveClient.upload(applicationContext, file, takeoffMs).isFailure) {
                    kotlinx.coroutines.delay(60_000)
                    com.skynav.data.ArchiveClient.sendPending(applicationContext)
                }
            }
        }
        // In a competition: send the track to the scorer (retried from Tracklogs if there's no signal)
        val st = app.settings
        val code = com.skynav.data.CompClient.clean(st.compCode)
        if (code.length == 6 && st.compAutoSend) {
            val ctx = applicationContext
            app.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                var r = com.skynav.data.CompClient.send(ctx, code, file)
                if (r.isFailure) { kotlinx.coroutines.delay(60_000); r = com.skynav.data.CompClient.send(ctx, code, file) }
                val text = r.fold({ "Comp $code · $it" }, { "Comp $code: not sent (${it.message}). Send it from Tracklogs." })
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(ctx, text, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, SkyNavApp.CHANNEL_FLIGHT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open)
            // SkyNav keeps running when it's swiped away: this switches it off from the notification too
            .addAction(R.drawable.ic_notification, "Exit SkyNav", PendingIntent.getService(this, 1,
                Intent(this, FlightService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE))
            .build()
    }

    private fun updateNotification(text: String) {
        getSystemService(android.app.NotificationManager::class.java).notify(NOTIF_ID, notification(text))
    }

    private var stopAudioListen: (() -> Unit)? = null

    override fun onDestroy() {
        stopAudioListen?.invoke(); stopAudioListen = null
        FlyQuiet.stop(applicationContext)
        handler.removeCallbacks(demoTick)
        demo = null
        FlyQuiet.stop(applicationContext)
        FlightRepository.setDemo(false)
        gps.stop()
        baro.stop()
        accel.stop()
        audio.stop()
        handler.post { finishFlight() }
        thread.quitSafely()
        wakeLock?.let { if (it.isHeld) it.release() }
        handler.removeCallbacks(countdownTicker)
        handler.removeCallbacks(flightClock)
        live?.stop()
        FlightRepository.setBuddies(emptyList())
        tones?.release()
        runCatching { tts?.stop(); tts?.shutdown() }
        tts = null; ttsReady = false
        ExternalVario.listener = null
        ExternalVario.disconnect()
        FlightRepository.setRunning(false)
        FlightRepository.setLandingPrompt(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder? { super.onBind(intent); return null }

    companion object {
        private const val NOTIF_ID = 1
        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
        const val ACTION_TAKEOFF = "takeoff"
        const val ACTION_LAND = "land"
        const val ACTION_SET_ALT = "setAlt"
        const val ACTION_CONFIRM_LANDED = "landedYes"
        const val ACTION_DISCARD = "discard"
        const val ACTION_STOP_DISCARD = "stopDiscard"
        const val ACTION_VARIO_GROUND = "varioGround"
        const val ACTION_VARIO_RESPONSE = "varioResponse"
        const val EXTRA_LEVEL = "level"
        const val EXTRA_ON = "on"
        const val ACTION_NOT_LANDED = "landedNo"
        const val EXTRA_ALT = "alt"
        const val ACTION_DEMO = "demo"
        const val ACTION_DEMO_STOP = "demoStop"
        /** RealTime Flight Simulator: a test aircraft for the conflict warning (each tap the next case). */
        const val ACTION_DEMO_PLANE = "demoPlane"
        const val ACTION_GOTO = "goto"
        const val ACTION_GOTO_CLEAR = "gotoClear"
        const val ACTION_SAY = "say"
        const val ACTION_TASK_SKIP = "taskSkip"
        const val ACTION_DEMO_SPEED = "demoSpeed"
        const val ACTION_TASK_BACK = "taskBack"
        const val EXTRA_TO = "to"
        const val EXTRA_NAME = "name"
        const val EXTRA_LAT = "lat"
        const val EXTRA_LON = "lon"
        const val EXTRA_ELEV = "elev"

        fun send(ctx: Context, action: String, block: Intent.() -> Unit = {}) {
            // Commands other than START only make sense while recording
            if (action != ACTION_START && !FlightRepository.running.value) return
            val i = Intent(ctx, FlightService::class.java).setAction(action).apply(block)
            if (action == ACTION_START) ctx.startForegroundService(i) else ctx.startService(i)
        }
    }
}
