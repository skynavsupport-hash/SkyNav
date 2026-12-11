package com.skynav.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.skynav.core.AirspaceChecker
import com.skynav.core.AltUnit
import com.skynav.core.DistUnit
import com.skynav.core.SpeedUnit
import com.skynav.core.Units
import com.skynav.core.VarioUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

data class FlightEntity(
    val id: Long = 0,
    val takeoffTimeMs: Long,
    val durationSec: Long,
    val takeoffLat: Double,
    val takeoffLon: Double,
    val maxAltitude: Double,
    val maxClimb: Double,
    val maxDistanceKm: Double,
    val trackLengthKm: Double,
    val igcFile: String,
    val uploaded: Boolean = false,
)

/**
 * Flight logbook on Android's built-in SQLite. A logbook is one small table, so a database
 * library (and its code generator) would only add size and build complexity.
 */
class AppDatabase private constructor(ctx: Context) :
    SQLiteOpenHelper(ctx, "skynav.db", null, 2) {

    private val flightsFlow = MutableStateFlow<List<FlightEntity>?>(null)
    private val dao = FlightDao()

    fun flights() = dao

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE flights (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                takeoffTimeMs INTEGER NOT NULL, durationSec INTEGER NOT NULL,
                takeoffLat REAL NOT NULL, takeoffLon REAL NOT NULL,
                maxAltitude REAL NOT NULL, maxClimb REAL NOT NULL,
                maxDistanceKm REAL NOT NULL, trackLengthKm REAL NOT NULL,
                igcFile TEXT NOT NULL, uploaded INTEGER NOT NULL DEFAULT 0)"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 was the earlier Room build; same table layout, so keep the data.
        val exists = db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name='flights'", null
        ).use { it.moveToFirst() }
        if (!exists) onCreate(db)
    }

    inner class FlightDao {
        /** Live list of flights, newest first. */
        fun all(): Flow<List<FlightEntity>> = flow {
            if (flightsFlow.value == null) refresh()
            emitAll(flightsFlow.filterNotNull())
        }

        suspend fun insert(f: FlightEntity): Long = withContext(Dispatchers.IO) {
            val id = writableDatabase.insert("flights", null, f.toValues())
            refresh()
            id
        }

        suspend fun delete(f: FlightEntity) = withContext(Dispatchers.IO) {
            writableDatabase.delete("flights", "id = ?", arrayOf(f.id.toString()))
            refresh()
        }

        /** Every flight, newest first. */
        suspend fun list(): List<FlightEntity> = withContext(Dispatchers.IO) { query(null, null) }

        suspend fun get(id: Long): FlightEntity? = withContext(Dispatchers.IO) {
            query("id = ?", arrayOf(id.toString())).firstOrNull()
        }

        private suspend fun refresh() = withContext(Dispatchers.IO) {
            flightsFlow.value = query(null, null)
        }

        private fun query(where: String?, args: Array<String>?): List<FlightEntity> =
            readableDatabase.query("flights", null, where, args, null, null, "takeoffTimeMs DESC").use { c ->
                val out = ArrayList<FlightEntity>(c.count)
                while (c.moveToNext()) {
                    out += FlightEntity(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        takeoffTimeMs = c.getLong(c.getColumnIndexOrThrow("takeoffTimeMs")),
                        durationSec = c.getLong(c.getColumnIndexOrThrow("durationSec")),
                        takeoffLat = c.getDouble(c.getColumnIndexOrThrow("takeoffLat")),
                        takeoffLon = c.getDouble(c.getColumnIndexOrThrow("takeoffLon")),
                        maxAltitude = c.getDouble(c.getColumnIndexOrThrow("maxAltitude")),
                        maxClimb = c.getDouble(c.getColumnIndexOrThrow("maxClimb")),
                        maxDistanceKm = c.getDouble(c.getColumnIndexOrThrow("maxDistanceKm")),
                        trackLengthKm = c.getDouble(c.getColumnIndexOrThrow("trackLengthKm")),
                        igcFile = c.getString(c.getColumnIndexOrThrow("igcFile")),
                        uploaded = c.getInt(c.getColumnIndexOrThrow("uploaded")) != 0,
                    )
                }
                out
            }
    }

    private fun FlightEntity.toValues() = ContentValues().apply {
        put("takeoffTimeMs", takeoffTimeMs); put("durationSec", durationSec)
        put("takeoffLat", takeoffLat); put("takeoffLon", takeoffLon)
        put("maxAltitude", maxAltitude); put("maxClimb", maxClimb)
        put("maxDistanceKm", maxDistanceKm); put("trackLengthKm", trackLengthKm)
        put("igcFile", igcFile); put("uploaded", if (uploaded) 1 else 0)
    }

    companion object {
        fun create(ctx: Context) = AppDatabase(ctx.applicationContext)
    }
}

/** Small key-value settings. SharedPreferences is plenty and adds no dependency. */
class Settings(ctx: Context) {
    private val p = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    /** [onChange] with the key of each setting changed from now on; call the result to stop. */
    fun listen(onChange: (String) -> Unit): () -> Unit {
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k != null) onChange(k) }
        p.registerOnSharedPreferenceChangeListener(l)
        return { p.unregisterOnSharedPreferenceChangeListener(l) }
    }

    var pilotName: String
        get() = p.getString("pilot", "") ?: ""
        set(v) = p.edit().putString("pilot", v).apply()
    /** Simulated pilots flying around you in the demo flight (0, 5 or 10). */
    var demoPilots: Int
        get() = p.getInt("demoPilots", 5)
        set(v) = p.edit().putInt("demoPilots", v).apply()
    /** Simulator without its ■ stop, ⏩ and ✈ test buttons, so screenshots look like a real flight (stop it from
     *  ☰ → Stop the flight simulator or Settings → Simulator). */
    var demoHideButtons: Boolean
        get() = p.getBoolean("demoHideButtons", false)
        set(v) = p.edit().putBoolean("demoHideButtons", v).apply()

    /** Your code on live maps, up to 3 letters (e.g. ALT); empty = the first three letters of your name. */
    var shortName: String
        get() = p.getString("shortName", "") ?: ""
        set(v) = p.edit().putString("shortName", v.trim().uppercase().take(3)).apply()
    /** What maps show next to you: your code, else the first three letters of your name. */
    val mapName: String get() = shortName.ifBlank { com.skynav.service.Buddy.codeOf(pilotName) }.ifBlank { "P" }

    /** SkyNav Buddies: show only the ones ticked in "SkyNav Buddies" (else all). */
    var buddyOnlyChosen: Boolean
        get() = p.getBoolean("buddyOnlyChosen", false)
        set(v) = p.edit().putBoolean("buddyOnlyChosen", v).apply()
    /** What the map shows next to each pilot besides their code (always shown): height, climb. */
    var buddyShowAlt: Boolean
        get() = p.getBoolean("buddyShowAlt", true)
        set(v) = p.edit().putBoolean("buddyShowAlt", v).apply()
    var buddyShowVario: Boolean
        get() = p.getBoolean("buddyShowVario", false)
        set(v) = p.edit().putBoolean("buddyShowVario", v).apply()
    var buddyChosen: Set<String>
        get() = p.getStringSet("buddyChosen", emptySet()) ?: emptySet()
        set(v) = p.edit().putStringSet("buddyChosen", v).apply()
    var gliderType: String
        get() = p.getString("glider", "") ?: ""
        set(v) = p.edit().putString("glider", v).apply()
    /** Also show me on the public SkyNav live map (only while sharing and flying). Off by default. */
    var publicMap: Boolean
        get() = p.getBoolean("publicMap", false)
        set(v) = p.edit().putBoolean("publicMap", v).apply()
    /** XC flying without a task: zoom by height above ground (out when high, in when low). */
    /** Height of the wind used for the red lee shading: "AUTO", "GROUND" or metres above sea level ("1500"). */
    var leeWindHeight: String
        get() = p.getString("leeWindHeight", "AUTO") ?: "AUTO"
        set(v) = p.edit().putString("leeWindHeight", v).apply()
    /** Thermal-mode zoom relative to the standard close-up (zoom 15.6): 1.5 = 1.5× bigger. */
    var thermalZoomScale: Float
        get() = p.getFloat("thermalZoomScale", 2f)
        set(v) = p.edit().putFloat("thermalZoomScale", v).apply()
    /** Red lee shading strength: opacity of the deepest red, 0.1–0.9 (0.7 = the original look). */
    var leeOpacity: Float
        get() = p.getFloat("leeOpacity", 0.4f)
        set(v) = p.edit().putFloat("leeOpacity", v).apply()
    /** Text size for tile names and map labels: 0 small, 1 medium (default), 2 large, 3 extra large. */
    var textSize: Int
        get() = p.getInt("textSize", 1)
        set(v) = p.edit().putInt("textSize", v).apply()
    /** Screen rotation: false = locked to portrait (default), true = follows the phone. */
    var autoRotate: Boolean
        get() = p.getBoolean("autoRotate", false)
        set(v) = p.edit().putBoolean("autoRotate", v).apply()
    /** thermal.kk7.ch overlays: opacity 0.1–1.0 (thermals; skyways a little lighter). */
    var kk7Opacity: Float
        get() = p.getFloat("kk7Opacity", 0.4f)
        set(v) = p.edit().putFloat("kk7Opacity", v).apply()
    /** Height colours of the SkyNav maps: false = fixed (a colour = a height), true = relative to the screen. */
    var adaptiveColours: Boolean
        get() = p.getBoolean("adaptiveColours", false)
        set(v) = p.edit().putBoolean("adaptiveColours", v).apply()
    /** Wind arrow: false = moves around the compass ring (upwind side), true = fixed above the ring. */
    var windFixed: Boolean
        get() = p.getBoolean("windFixed", false)
        set(v) = p.edit().putBoolean("windFixed", v).apply()
    /** Where the fixed wind indicator sits, as fractions of the screen (centre of the badge). */
    /** Side view panel moved up from the bottom (hold and drag it): fraction of the screen height, 0 = at the bottom. */
    /** The in-app replay's wind arrow: its size (pinched; 1 = normal). Its place is stored with setMove("replay_wind"). */
    var replayWindScale: Float
        get() = p.getFloat("replayWindScale", 1f)
        set(v) = p.edit().putFloat("replayWindScale", v).apply()
    /** Where the pilot moved a banner stack or alert (ui/fly/Movable.kt): fractions of the screen's width and height. */
    fun moveX(key: String): Float = p.getFloat("mv_${key}_x", 0f)
    fun moveY(key: String): Float = p.getFloat("mv_${key}_y", 0f)
    fun setMove(key: String, x: Float, y: Float) = p.edit().putFloat("mv_${key}_x", x).putFloat("mv_${key}_y", y).apply()
    /** Settings → Display & units → Put banners back: the banners, alerts and the side view where they started. */
    fun resetMoves() {
        val e = p.edit()
        p.all.keys.filter { it.startsWith("mv_") }.forEach { e.remove(it) }
        e.remove("sideViewDy").remove("sideViewDx").apply()
    }
    var sideViewDy: Float
        get() = p.getFloat("sideViewDy", 0f)
        set(v) = p.edit().putFloat("sideViewDy", v).apply()

    /** Landscape: side view moved sideways from the centre, fraction of the screen width (0 = centred). */
    var sideViewDx: Float
        get() = p.getFloat("sideViewDx", 0f)
        set(v) = p.edit().putFloat("sideViewDx", v).apply()

    var windPosX: Float
        get() = p.getFloat("windPosX", 0.3f)
        set(v) = p.edit().putFloat("windPosX", v).apply()
    var windPosY: Float
        get() = p.getFloat("windPosY", 0.32f)
        set(v) = p.edit().putFloat("windPosY", v).apply()
    /** + / − zoom buttons on the flying map (gloves: a tap instead of a pinch). */
    var zoomButtons: Boolean
        get() = p.getBoolean("zoomButtons", true)
        set(v) = p.edit().putBoolean("zoomButtons", v).apply()
    var autoZoomXc: Boolean
        get() = p.getBoolean("autoZoomXc", true)
        set(v) = p.edit().putBoolean("autoZoomXc", v).apply()
    /** Spoken task announcements: "Task started", "End of speed section", "Goal, task completed". */
    var voiceAnnounce: Boolean
        get() = p.getBoolean("voiceAnnounce", true)
        set(v) = p.edit().putBoolean("voiceAnnounce", v).apply()
    /** Spoken "TP01 tagged" when a turnpoint is tagged (the banner shows either way). */
    var voiceTagged: Boolean
        get() = p.getBoolean("voiceTagged", true)
        set(v) = p.edit().putBoolean("voiceTagged", v).apply()
    var audioEnabled: Boolean
        get() = p.getBoolean("audio", true)
        set(v) = p.edit().putBoolean("audio", v).apply()
    var audioVolume: Float
        get() = p.getFloat("volume", 0.8f)
        set(v) = p.edit().putFloat("volume", v).apply()
    /** Vario starts beeping above this climb rate (m/s). */
    var climbThreshold: Float
        get() = p.getFloat("climbThr", 0.1f)
        set(v) = p.edit().putFloat("climbThr", v).apply()
    /** Sink tone below this value (m/s, negative). */
    var sinkThreshold: Float
        get() = p.getFloat("sinkThr", -2.5f)
        set(v) = p.edit().putFloat("sinkThr", v).apply()
    /** MapTiler API key, pasted by the user in Settings (never hardcoded in the source). */
    /** Offline maps: save the satellite map too (needs a MapTiler key); remembered from the download dialog. */
    var offlineSatellite: Boolean
        get() = p.getBoolean("offlineSatellite", false)
        set(v) = p.edit().putBoolean("offlineSatellite", v).apply()

    var maptilerKey: String
        get() = p.getString("maptilerKey", "") ?: ""
        set(v) = p.edit().putString("maptilerKey", v.trim()).apply()
    var mapType: String
        get() = p.getString("mapType", "TERRAIN") ?: "TERRAIN"
        set(v) = p.edit().putString("mapType", v).apply()
    var keepScreenOn: Boolean
        get() = p.getBoolean("screenOn", true)
        set(v) = p.edit().putBoolean("screenOn", v).apply()

    // ---- Units (stored by enum name; pushed into core.Units by applyUnits)
    var altUnit: String
        get() = p.getString("uAlt", "M") ?: "M"
        set(v) { p.edit().putString("uAlt", v).apply(); applyUnits() }
    var speedUnit: String
        get() = p.getString("uSpeed", "KMH") ?: "KMH"
        set(v) { p.edit().putString("uSpeed", v).apply(); applyUnits() }
    var varioUnit: String
        get() = p.getString("uVario", "MS") ?: "MS"
        set(v) { p.edit().putString("uVario", v).apply(); applyUnits() }
    var distUnit: String
        get() = p.getString("uDist", "KM") ?: "KM"
        set(v) { p.edit().putString("uDist", v).apply(); applyUnits() }

    fun applyUnits() {
        Units.alt = runCatching { AltUnit.valueOf(altUnit) }.getOrDefault(AltUnit.M)
        Units.speed = runCatching { SpeedUnit.valueOf(speedUnit) }.getOrDefault(SpeedUnit.KMH)
        Units.vario = runCatching { VarioUnit.valueOf(varioUnit) }.getOrDefault(VarioUnit.MS)
        Units.dist = runCatching { DistUnit.valueOf(distUnit) }.getOrDefault(DistUnit.KM)
    }

    // ---- Airspace warnings
    /** Where the loaded airspace came from: "india" (the India download, kept up to date by itself) or "" (a file). */
    var airspaceSource: String
        get() = p.getString("airSrc", "") ?: ""
        set(v) = p.edit().putString("airSrc", v).apply()
    /** Effective date of the India eAIP edition loaded, and the day it was last checked for a newer one. */
    var airspaceEdition: String
        get() = p.getString("airEd", "") ?: ""
        set(v) = p.edit().putString("airEd", v).apply()
    var airspaceChecked: String
        get() = p.getString("airChk", "") ?: ""
        set(v) = p.edit().putString("airChk", v).apply()
    /** Full screen while flying (off by default): no status or navigation bar, map and tiles to the very edges. */
    var fullScreen: Boolean
        get() = p.getBoolean("fullScreen", false)
        set(v) = p.edit().putBoolean("fullScreen", v).apply()
    /** Airspace warnings (banner and sound) at all; they also stay quiet while Layers → Airspace is off. */
    var airspaceWarn: Boolean
        get() = p.getBoolean("airWarn", false)   // off until the pilot turns them on
        set(v) = p.edit().putBoolean("airWarn", v).apply()
    /** Layers → Airspace is on (the warnings follow it: what isn't shown doesn't warn). */
    val airspaceLayerOn: Boolean get() = layersOn.split(',').any { it.trim() == "airspace" }
    /** Loading airspace turns its layer on, so it shows and warns at once. */
    fun showAirspaceLayer() { if (!airspaceLayerOn) layersOn = (layersOn.split(',').map { it.trim() }.filter { it.isNotEmpty() } + "airspace").joinToString(",") }
    var airspaceClasses: Set<String>
        get() = p.getStringSet("airClasses", null)?.toSet() ?: AirspaceChecker.DEFAULT_WARN
        set(v) = p.edit().putStringSet("airClasses", v).apply()
    var airspaceHorizontal: Float
        get() = p.getFloat("airH", 500f)
        set(v) = p.edit().putFloat("airH", v).apply()
    var airspaceVertical: Float
        get() = p.getFloat("airV", 100f)
        set(v) = p.edit().putFloat("airV", v).apply()

    /** Side view only while gliding towards a hill you'd pass less than 200 m above (else always shown). */
    var sideViewAuto: Boolean
        get() = p.getBoolean("sideViewAuto", true)
        set(v) = p.edit().putBoolean("sideViewAuto", v).apply()

    /** Heading up while slow: turn the map with the phone's compass (else hold the last GPS track). */
    var useCompass: Boolean
        get() = true   // heading up when slow: always on (it switches itself off without a usable compass)
        set(v) = p.edit().putBoolean("useCompass", v).apply()

    /** Smoothing of the vario number on the tiles, seconds (the sound always uses the instant value). 1 = as before. */
    var varioAvgSec: Float
        get() = p.getFloat("varioAvg", 1f)
        set(v) = p.edit().putFloat("varioAvg", v).apply()

    /** Averaging time of the Average vario and Average netto tiles, seconds. */
    var avgSec: Int
        get() = p.getInt("avgSec", 30)
        set(v) = p.edit().putInt("avgSec", v).apply()

    /** Averaging time of netto: the Vector Vario's and SkyNav's estimate alike, seconds. */
    var nettoAvgSec: Int
        get() = p.getInt("nettoAvg", 5)
        set(v) = p.edit().putInt("nettoAvg", v).apply()

    /** Averaging time of the L/D tile, seconds. */
    var glideAvgSec: Int
        get() = p.getInt("glideAvg", 20)
        set(v) = p.edit().putInt("glideAvg", v).apply()

    /** Wing for the estimated netto: class (A, B, C, D, CCC) and, optionally, its own trim and full-bar figures (0 = class value). */
    var polarClass: String
        get() = p.getString("polarClass", "B") ?: "B"
        set(v) = p.edit().putString("polarClass", v).apply()
    /** Wing picked by name in Settings → Pilot (empty: chosen by class). Sets [polarClass]. */
    var polarWing: String
        get() = (p.getString("polarWing", "") ?: "").let { com.skynav.core.Polar.RENAMED[it] ?: it }
        set(v) = p.edit().putString("polarWing", v).apply()
    var polarTrimKmh: Float
        get() = p.getFloat("polarTrimKmh", 0f)
        set(v) = p.edit().putFloat("polarTrimKmh", v).apply()
    var polarTrimSink: Float
        get() = p.getFloat("polarTrimSink", 0f)
        set(v) = p.edit().putFloat("polarTrimSink", v).apply()
    var polarFullKmh: Float
        get() = p.getFloat("polarFullKmh", 0f)
        set(v) = p.edit().putFloat("polarFullKmh", v).apply()
    var polarFullSink: Float
        get() = p.getFloat("polarFullSink", 0f)
        set(v) = p.edit().putFloat("polarFullSink", v).apply()
    fun polar() = com.skynav.core.Polar.of(polarClass, polarTrimKmh.toDouble(), polarTrimSink.toDouble(), polarFullKmh.toDouble(), polarFullSink.toDouble(), polarWing)

    /**
     * The Flying Assistance defaults of 0.9.50, applied once to installs that had earlier versions (a changed default
     * only reaches pilots who never touched the setting); after that everyone's own changes are kept.
     */
    fun applyFlyingDefaultsOnce() {
        // Map layers on by default: track, compass, distance rings, lee side shade, landing zone, kk7 thermals.
        if (!p.getBoolean("layerDefaults50", false))
            p.edit().putString("layersOn", "track,compass,nofai,nobuddies,nooffline,kk7th,nolth").putBoolean("layerDefaults50", true).apply()
        if (p.getBoolean("flyDefaults50", false)) return
        p.edit().putString("thermalMode", "BUBBLES").putFloat("thermalZoomScale", 2f).putBoolean("sideViewAuto", true)
            .putBoolean("autoZoomXc", true).putString("leeWindHeight", "AUTO").putBoolean("windFixed", false)
            .putBoolean("adaptiveColours", false).putFloat("leeOpacity", 0.4f).putFloat("kk7Opacity", 0.4f)
            .putFloat("convOp", 0.75f).putFloat("trigOp", 0.75f).putFloat("landOp", 0.75f)
            .putFloat("landAgl", 100f).putFloat("landGlide", 7f).putBoolean("flyDefaults50", true).apply()
    }

    /** Landing area: shown below this height above the ground (m, 0 = off). */
    var landingAreaAgl: Float
        get() = p.getFloat("landAgl", 100f)
        set(v) = p.edit().putFloat("landAgl", v).apply()
    /** Hold the mic button on the flying screen to talk on Zello (when Zello is installed); a tap stays voice commands. */
    var zelloHold: Boolean
        get() = p.getBoolean("zelloHold", true)
        set(v) = p.edit().putBoolean("zelloHold", v).apply()
    /** Other Pilots layer: every paraglider / hang glider OGN hears worldwide (testing) instead of within 60 km (removed: always off). */
    var othersAll: Boolean
        get() = false   // the worldwide test view is gone: OGN pilots within the same 60 km as SkyNav pilots
        set(v) = p.edit().putBoolean("othersAll", v).apply()
    /** Bluetooth button (shutter remote…) as the mic button: its Android key code, 0 = none. */
    var btKey: Int
        get() = p.getInt("btKey", 0)
        set(v) = p.edit().putInt("btKey", v).apply()
    /** It reports press and release: tap = voice command, hold = Zello. False: double-tap = Zello, tap again stops. */
    /** The button's device (Android's descriptor): its other keys are swallowed while flying (many remotes send
     *  volume up and Enter together; a stray Enter must not press a button on screen). */
    var btDevice: String
        get() = p.getString("btDevice", "") ?: ""
        set(v) = p.edit().putString("btDevice", v).apply()
    /** Remote keys: Bluetooth remote keys set to zoom, pan and page actions ([com.skynav.ui.fly.RemoteKeys]). */
    var remoteKeys: String
        get() = p.getString("remoteKeys", "") ?: ""
        set(v) = p.edit().putString("remoteKeys", v).apply()
    var btKeyHold: Boolean
        get() = p.getBoolean("btKeyHold", true)
        set(v) = p.edit().putBoolean("btKeyHold", v).apply()
    /** Headphone buttons (Shokz OpenRun and other Bluetooth headsets) as the remote: press = voice command,
     *  double-press = talk on Zello (again to stop), triple-press = 🔊 readout. Off by default. */
    var headsetKeys: Boolean
        get() = p.getBoolean("headsetKeys", false)
        set(v) = p.edit().putBoolean("headsetKeys", v).apply()
    /** Convergence layer opacity (0.2–1, 1 = as designed). */
    var convergenceOpacity: Float
        get() = p.getFloat("convOp", 0.75f)
        set(v) = p.edit().putFloat("convOp", v).apply()
    /** Calm shading of the convergence layer: false = only where calmer than the wind around (default), true = all
     *  forecast wind under ~8 km/h (as Windy's purple). */
    var convCalmAll: Boolean
        get() = p.getBoolean("convCalmAll", false)
        set(v) = p.edit().putBoolean("convCalmAll", v).apply()
    /** Thermal trigger layers opacity (0.2–1, 1 = as designed). */
    var triggersOpacity: Float
        get() = p.getFloat("trigOp", 0.75f)
        set(v) = p.edit().putFloat("trigOp", v).apply()
    /** Landing area opacity (0.2–1, 1 = as designed). */
    var landingOpacity: Float
        get() = p.getFloat("landOp", 0.75f)
        set(v) = p.edit().putFloat("landOp", v).apply()
    /** Quiet in flight: no calls and no notifications from takeoff to landing (see FlyQuiet). */
    var quietFlight: Boolean
        get() = p.getBoolean("quietFlight", false)
        set(v) = p.edit().putBoolean("quietFlight", v).apply()
    /** …but a second call from the same number within 3 minutes rings through. */
    var quietRepeat: Boolean
        get() = p.getBoolean("quietRepeat", true)
        set(v) = p.edit().putBoolean("quietRepeat", v).apply()
    /** The pilot's own Do Not Disturb setting while SkyNav has changed it ("" = nothing to put back). */
    var quietSaved: String
        get() = p.getString("quietSaved", "") ?: ""
        set(v) = p.edit().putString("quietSaved", v).apply()
    /** Air traffic layer: a flight alert (symbol, distance, dashed line to it) for any aircraft within 5 km. */
    var flightAlert: Boolean
        get() = p.getBoolean("flightAlert", true)
        set(v) = p.edit().putBoolean("flightAlert", v).apply()
    /** Flight alert distance, km (5, 10, 20, 30, 50). */
    var flightAlertKm: Int
        get() = p.getInt("flightAlertKm", 5)
        set(v) = p.edit().putInt("flightAlertKm", v).apply()
    /** Air traffic layer: warn (voice, buzz, banner) when an aircraft comes within 2 km and 300 m of your height. */
    /** Bluetooth vario page: every value the vario sends goes into the IGC as it arrives (LSKYVV lines), to see what
     *  it really sends and compare second by second. Off by default: it makes the file several times bigger. */
    var vvDetailLog: Boolean
        get() = p.getBoolean("vvDetailLog", false)
        set(v) = p.edit().putBoolean("vvDetailLog", v).apply()

    var trafficWarn: Boolean
        get() = p.getBoolean("trafficWarn", true)
        set(v) = p.edit().putBoolean("trafficWarn", v).apply()

    /** Aircraft conflict, red: its path enters the 500 m sphere around you (alarm). Off at first if the old
     *  "Warn of aircraft close by" was off. */
    var trafficRed: Boolean
        get() = p.getBoolean("trafficRed", trafficWarn)
        set(v) = p.edit().putBoolean("trafficRed", v).apply()

    /** Aircraft conflict, amber: its path comes within 1 km of you (a beep). */
    /** Pilot Red Zone: the sphere around you an aircraft's path must enter for a red alert (200 or 500 m). */
    var trafficRedM: Int
        get() = p.getInt("trafficRedM", 500)
        set(v) = p.edit().putInt("trafficRedM", v).apply()
    /** Pilot Amber Zone: an aircraft's path within this of you gives an amber alert (500 or 1000 m). */
    var trafficAmberM: Int
        get() = p.getInt("trafficAmberM", 1000)
        set(v) = p.edit().putInt("trafficAmberM", v).apply()
    var trafficAmber: Boolean
        get() = p.getBoolean("trafficAmber", trafficWarn)
        set(v) = p.edit().putBoolean("trafficAmber", v).apply()
    /** Switch the map to satellite while the landing zone shows (needs a MapTiler key; offline: a saved satellite area). */
    var landingSatellite: Boolean
        get() = p.getBoolean("landSat", false)
        set(v) = p.edit().putBoolean("landSat", v).apply()
    /** Glide ratio for the landing area's outer ring (0 = the wing's, at trim speed). */
    var landingGlide: Float
        get() = p.getFloat("landGlide", 7f)
        set(v) = p.edit().putFloat("landGlide", v).apply()

    /** Glide ratio used for arrival height at goal. */
    var arrivalGlide: Float
        get() = p.getFloat("arrGlide", 7f)
        set(v) = p.edit().putFloat("arrGlide", v).apply()

    /** Remembered Bluetooth vario ("" = none), reconnected automatically when you press Fly. */
    var btAddress: String
        get() = p.getString("btAddr", "") ?: ""
        set(v) = p.edit().putString("btAddr", v).apply()
    var btName: String
        get() = p.getString("btName", "") ?: ""
        set(v) = p.edit().putString("btName", v).apply()
    var btClassic: Boolean
        get() = p.getBoolean("btClassic", false)
        set(v) = p.edit().putBoolean("btClassic", v).apply()

    /** Thermal assistant on the map: "OFF", "ZOOM" or "BUBBLES" (SeeYou-style). */
    var thermalMode: String
        get() = p.getString("thermalMode", "BUBBLES") ?: "BUBBLES"
        set(v) = p.edit().putString("thermalMode", v).apply()
    /** "Ding" when the lift gets stronger in the circle: the moment to tighten/flatten the turn. */
    var thermalSound: Boolean
        get() = p.getBoolean("thermalSound", false)
        set(v) = p.edit().putBoolean("thermalSound", v).apply()

    /** Takeoff thermal cue (vario with a temperature sensor): temperature rise that counts, °C/min; 0 = off. */
    var thermalCue: Float
        get() = p.getFloat("thermalCue", 0.3f)
        set(v) = p.edit().putFloat("thermalCue", v).apply()
    /** Soft sound with the takeoff thermal cue. */
    var thermalCueSound: Boolean
        get() = p.getBoolean("thermalCueSound", true)
        set(v) = p.edit().putBoolean("thermalCueSound", v).apply()

    /** Play the vario sound before takeoff too (for testing by lifting/lowering the phone). */
    var varioOnGround: Boolean
        get() = false // test switch removed from Settings; Demo flight / "Play demo sound" replace it
        set(v) = p.edit().putBoolean("varioGround", v).apply()

    /** Altitude ceiling in metres MSL (0 = off) and how early to warn before reaching it. */
    var ceiling: Float
        get() = p.getFloat("ceiling", 0f)
        set(v) = p.edit().putFloat("ceiling", v).apply()
    var ceilingWarn: Float
        get() = p.getFloat("ceilingWarn", 100f)
        set(v) = p.edit().putFloat("ceilingWarn", v).apply()

    /** Vario response: 0 fast, 1 normal, 2 smooth. */
    var varioResponse: Int
        get() = p.getInt("varioResp", 1)
        set(v) = p.edit().putInt("varioResp", v).apply()

    // ---- Competition
    /** Comp code from the organiser (6 letters/digits); empty = not in a comp. */
    var compCode: String
        get() = p.getString("compCode", "") ?: ""
        set(v) = p.edit().putString("compCode", v).apply()
    /** Send each flight to the comp automatically after landing. */
    var compAutoSend: Boolean
        get() = p.getBoolean("compAutoSend", true)
        set(v) = p.edit().putBoolean("compAutoSend", v).apply()

    /** Start countdown banner appears this many minutes before the gate. */
    var startWindowMin: Int
        get() = p.getInt("startWindow", 2)
        set(v) = p.edit().putInt("startWindow", v).apply()

    // ---- Live tracking
    /** Random id for this phone (live server / LiveTrack24 device id). */
    val deviceId: String
        get() = p.getString("deviceId", null) ?: java.util.UUID.randomUUID().toString().also { p.edit().putString("deviceId", it).apply() }
    /** Flight archive on the SkyNav server (My flights, Air buddies): "pub" public, "me" only me, "off". Off until the
     *  pilot chooses: nothing is kept on the server without it. */
    var flightArchive: String
        get() = p.getString("flightArchive", null) ?: "off"
        set(v) = p.edit().putString("flightArchive", v).apply()
    /** IGC files go to the archive by themselves only if you chose Public or Only me. */
    val archiveUploads: Boolean
        get() = flightArchive != "off"
    /** This phone's private key for the flight archive and signing in on a computer: random, made once, never shown.
     *  (The phone's id isn't secret: it's in the live link.) */
    val archiveKey: String
        get() = p.getString("archiveKey", null) ?: run {
            val abc = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
            val r = java.security.SecureRandom()
            String(CharArray(40) { abc[r.nextInt(abc.length)] }).also { p.edit().putString("archiveKey", it).apply() }
        }
    /** Share my position with nearby SkyNav pilots and on my live link (only while flying). */
    var shareLive: Boolean
        get() = p.getBoolean("shareLive", false)
        set(v) = p.edit().putBoolean("shareLive", v).apply()
    /** Show other SkyNav pilots near me (sends my position to the live server to look them up; not stored unless sharing). */
    var showNearby: Boolean
        get() = p.getBoolean("showNearby", true)
        set(v) = p.edit().putBoolean("showNearby", v).apply()
    /** URL of the SkyNav live server (the Cloudflare Worker you deployed). */
    var liveServer: String
        get() = com.skynav.AppConfig.liveBase() // built in: skynav.co.in, or the old address when that isn't reachable
        set(v) = p.edit().putString("liveServer", v.trim()).apply()
    /** Where the offline region packs are (packs.json or its folder). Empty = <live server>/packs/. */
    var packsUrl: String
        get() = p.getString("packsUrl", "") ?: ""
        set(v) = p.edit().putString("packsUrl", v.trim()).apply()
    /** SkyLines live tracking (also shown on FlyXC.app): personal tracking key in hex. */
    var skylinesEnabled: Boolean
        get() = p.getBoolean("skylines", false)
        set(v) = p.edit().putBoolean("skylines", v).apply()
    var skylinesKey: String
        get() = p.getString("skylinesKey", "") ?: ""
        set(v) = p.edit().putString("skylinesKey", v.trim()).apply()

    var lt24Enabled: Boolean
        get() = p.getBoolean("lt24", false)
        set(v) = p.edit().putBoolean("lt24", v).apply()
    /** Spoken readout (🔊 on the flying screen): the tiles' values to read, in order, and every how many minutes in
     *  flight (0 = only when tapped). */
    /** Landscape split screen: the map on the left half, side view and tiles on the right (tablets, phones on a
     *  landscape mount); [pagesSplit] its own pages once arranged there. */
    var landSplit: Boolean
        get() = p.getBoolean("landSplit", false)
        set(v) = p.edit().putBoolean("landSplit", v).apply()
    var pagesSplit: String
        get() = p.getString("pagesSplit", "") ?: ""
        set(v) = p.edit().putString("pagesSplit", v).apply()
    var readoutInsts: String
        get() = p.getString("readoutInsts", com.skynav.ui.fly.Readout.DEFAULT) ?: com.skynav.ui.fly.Readout.DEFAULT
        set(v) = p.edit().putString("readoutInsts", v).apply()
    var readoutEveryMin: Int
        get() = p.getInt("readoutEveryMin", 0)
        set(v) = p.edit().putInt("readoutEveryMin", v).apply()
    var lt24User: String
        get() = p.getString("lt24User", "") ?: ""
        set(v) = p.edit().putString("lt24User", v.trim()).apply()
    var lt24Pass: String
        get() = p.getString("lt24Pass", "") ?: ""
        set(v) = p.edit().putString("lt24Pass", v).apply()
    /** SkyNav's LiveTrack24 app key and secret, built in (local.properties → BuildConfig). */
    val lt24AppKey: String get() = com.skynav.BuildConfig.LT24_APP_KEY
    val lt24AppSecret: String get() = com.skynav.BuildConfig.LT24_APP_SECRET
    /** Who sees your LiveTrack24 track: 0 public, 1 private, 2 friends only (LiveTrack24's own values). */
    var lt24Privacy: Int
        get() = p.getInt("lt24Privacy", 1)
        set(v) = p.edit().putInt("lt24Privacy", v.coerceIn(0, 2)).apply()
    /** Start and end times of LiveTrack24 sessions (newest last, 20 kept): LiveTrack24 asks for them when testing. */
    var lt24Sessions: List<String>
        get() = (p.getString("lt24Sessions", "") ?: "").split('\n').filter { it.isNotBlank() }
        set(v) = p.edit().putString("lt24Sessions", v.takeLast(20).joinToString("\n")).apply()

    var northUp: Boolean
        get() = p.getBoolean("northUp", true)
        set(v) = p.edit().putBoolean("northUp", v).apply()
    /** Map layer switches, comma-separated names of the layers that are ON. */
    /** thermal.kk7.ch layers: season ("auto", "all", "jan", "apr", "jul", "oct") and time ("auto", "all", "04", "07", "10"). */
    var kk7Season: String
        get() = p.getString("kk7Season", "all") ?: "all"
        set(v) = p.edit().putString("kk7Season", v).apply()
    var kk7Time: String
        get() = p.getString("kk7Time", "all") ?: "all"
        set(v) = p.edit().putString("kk7Time", v).apply()

    var layersOn: String
        get() = p.getString("layersOn", "track,compass,nofai,nobuddies,nooffline,kk7th,nolth") ?: ""
        set(v) = p.edit().putString("layersOn", v).apply()

    /** High-contrast theme for bright sunlight. */
    /** Sunlight (light) theme; dark is the default on a fresh install, the pilot's choice is kept on updates. */
    var sunTheme: Boolean
        get() = p.getBoolean("sun", false)
        set(v) = p.edit().putBoolean("sun", v).apply()

    /** Instrument pages (empty = the standard Task + XC pages). */
    var pagesStd: String
        get() = p.getString("pagesStd", null) ?: migratedPages().also { if (it.isNotEmpty()) p.edit().putString("pagesStd", it).apply() }
        set(v) = p.edit().putString("pagesStd", v).apply()
    /** Tile pages arranged in landscape ("" = made from the portrait ones automatically, see adaptPages). */
    var pagesLand: String
        get() = p.getString("pagesLand", "") ?: ""
        set(v) = p.edit().putString("pagesLand", v).apply()
    /** The portrait pages were arranged by the pilot (not made from the landscape ones). */
    var pagesStdCustom: Boolean
        get() = p.getBoolean("pagesStdCustom", false)
        set(v) = p.edit().putBoolean("pagesStdCustom", v).apply()
    /** The one-time check above was done (portrait pages from before the rule are the pilot's own). */
    var pagesCustomChecked: Boolean
        get() = p.getBoolean("pagesCustomChecked", false)
        set(v) = p.edit().putBoolean("pagesCustomChecked", v).apply()
    /**
     * A layout saved by an earlier version (it's kept on update; the standard pages are only for a fresh
     * install). Earlier test builds kept separate Task and XC layouts: their first pages become pages 1 and 2.
     */
    private fun migratedPages(): String {
        fun saved(vararg keys: String) = keys.firstNotNullOfOrNull { k -> p.getString(k, null)?.takeIf { it.contains('@') } }
        val task = saved("pagesTask3", "pagesTask2", "pagesTask")?.substringBefore('|')
        val xc = saved("pagesXc3", "pagesXc2", "pagesXc")?.substringBefore('|')
        return when {
            task != null && xc != null -> "$task|$xc"
            task != null || xc != null -> task ?: xc!!
            else -> saved("pages") ?: ""
        }
    }
    /** Old single layout (no longer used). */
    var pages: String
        get() = p.getString("pages", DEFAULT_PAGES) ?: DEFAULT_PAGES
        set(v) = p.edit().putString("pages", v).apply()

    companion object {
        /** Empty = use the built-in SeeYou-style layout. */
        const val DEFAULT_PAGES = ""
    }
}
