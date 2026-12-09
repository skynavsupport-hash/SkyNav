package com.skynav.core

import kotlin.concurrent.Volatile

/** Everything the flying screen shows, produced ~1 Hz (fix) and ~10 Hz (vario). */
data class FlightData(
    val timeMs: Long = 0,
    val hasFix: Boolean = false,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    /** Display altitude, MSL (baro calibrated when a barometer exists). */
    val altitude: Double = 0.0,
    val gpsAltitude: Double = 0.0,
    val vario: Double = 0.0,
    /** [vario] smoothed over ~1 s for the number on screen; the sound uses the instant [vario]. */
    val varioShown: Double = 0.0,
    val avgVario: Double = 0.0,
    /** Netto averaged over the same time as [avgVario]: the Vector Vario's, and SkyNav's estimate (null: none). */
    val avgNetto: Double? = null,
    val avgNettoEst: Double? = null,
    val groundSpeed: Double = 0.0,
    val track: Double = 0.0,
    /** Glide ratio over ground averaged over [glideAvgSec], null when climbing, circling or too slow. */
    val glideRatio: Double? = null,
    /** Averaging time of [glideRatio], seconds (Settings: 5 s quick … 60 s steady). */
    val glideAvgSec: Int = 20,
    /** Netto's averaging time, s (Settings), for the netto tiles' names. */
    val nettoAvgSec: Int = 5,
    val wind: Wind? = null,
    /** From the vario's air sensors (null when it has none or they stopped): °C, %, m/s, °C per minute. */
    val airTemp: Double? = null,
    /** Cloud base measured in your climbs from the vario's temperature and humidity (null: none yet), and when. */
    val cloudbaseMeasured: Double? = null,
    val cloudbaseAtMs: Long = 0L,
    val humidity: Double? = null,
    val airspeed: Double? = null,
    val tempTrend: Double? = null,
    /** From the Vector Vario (null without one): netto m/s (~2 s average), indicated airspeed m/s, its glide ratio
     *  averaged over [glideAvgSec] (null when climbing / level), heading ° true, load factor G. */
    val netto: Double? = null,
    val ias: Double? = null,
    val vvGlide: Double? = null,
    val vvHeading: Double? = null,
    val gLoad: Double? = null,
    /** SkyNav's own netto estimate for any vario (m/s, ~5 s average by default) and the airspeed it used (m/s): ground
     *  velocity minus the wind from circling, and the wing's polar. Null on the ground or before a wind is known. */
    val nettoEst: Double? = null,
    val airspeedEst: Double? = null,
    /** Direction the wing points by the same estimate (direction of the air velocity, ° true), and the wind
     *  from circling alone (what any vario has; [wind] uses the Vector Vario's measured wind when there is one). */
    val headingEst: Double? = null,
    val windCircles: Wind? = null,
    /** Takeoff thermal cue while on the ground: 1 warm air arriving, 2 warm air and wind picking up, null none. */
    val thermalCue: Int? = null,
    val thermal: ThermalState = ThermalState(),
    val phase: FlightPhase = FlightPhase.ON_GROUND,
    val flightSeconds: Long = 0,
    val takeoffLat: Double? = null,
    val takeoffLon: Double? = null,
    val distanceFromTakeoff: Double = 0.0,
    val trackLength: Double = 0.0,
    /** XC distance so far: free distance via up to 3 turnpoints (as XContest scores it), metres. */
    val xcDistance: Double = 0.0,
    val maxAltitude: Double = 0.0,
    val maxClimb: Double = 0.0,
    val hasBarometer: Boolean = false,
    val altitudeCalibrated: Boolean = false,
    val accuracy: Float = 999f,
    val task: TaskState = TaskState(),
    val airspaceWarnings: List<AirspaceWarning> = emptyList(),
    /** Ground elevation under the glider (terrain data), null when not available. */
    val groundElevation: Double? = null,
    /** Height above ground, null without terrain data. */
    val agl: Double? = null,
    /** Expected height above goal on arrival, flying the rest at [FlightComputer.arrivalGlide]. */
    val arrivalGoal: Double? = null,
    /** FAI triangle assistant (active in flight once you're 2 km from takeoff). */
    val fai: FaiState = FaiState(),
    /** "Go to" a single point (a waypoint or a spot picked on the map), null when not set. */
    val goTo: GoToState? = null,
    /** In flight: height above launch on arriving back at takeoff at [FlightComputer.arrivalGlide]
     *  (>= 0 means takeoff is within glide), null on the ground. */
    val takeoffArrival: Double? = null,
)

/** Navigation to a single point, independent of the task. */
data class GoToState(
    val name: String,
    val lat: Double,
    val lon: Double,
    val distance: Double,
    val bearing: Double,
    /** Ground elevation at the point (waypoint elevation or terrain), metres MSL, null if unknown. */
    val elevation: Double?,
    /** Glide ratio needed to reach the point at its elevation, null when above-glide is impossible to say. */
    val requiredGlide: Double?,
    /** Height above the point on arrival, flying there at [FlightComputer.arrivalGlide]. */
    val arrival: Double?,
    /** Within 200 m of the point. */
    val arrived: Boolean,
)

/**
 * The flight computer. Thread-confined: call all methods from one thread.
 * Pressure samples drive the vario; GPS fixes drive navigation, wind, thermal assistant
 * and takeoff/landing detection.
 */
class FlightComputer {
    private val baroVario = KalmanVario()
    private val gpsVario = KalmanVario(accelVariance = 0.6, measurementVariance = 9.0)
    private val calibrator = AltitudeCalibrator()
    private val detector = FlightDetector()
    private val windEst = WindEstimator()
    private val cbMeter = CloudbaseMeter()
    private val thermal = ThermalAssistant()
    private val avgVario = RollingAverage(30_000)
    /** Best climb: always 30 s, whatever the average vario's time. */
    private val climb30 = RollingAverage(30_000)
    private val avgNettoVV = RollingAverage(30_000)
    private val avgNettoEstAvg = RollingAverage(30_000)
    /** Average vario and average netto: averaging time, s (Settings). */
    var avgSec: Int = 30
        set(v) { field = v; avgVario.windowMs = v * 1000L; avgNettoVV.windowMs = v * 1000L; avgNettoEstAvg.windowMs = v * 1000L }
    private var glideSpeed = RollingAverage(20_000)
    private var glideSink = RollingAverage(20_000)
    /** Glide ratio averaging time, seconds: short reacts at once (speed bar, sink), long is steady. */
    var glideWindowSec: Int = 20
        set(v) {
            val n = v.coerceIn(3, 120)
            if (n != field) { field = n; glideSpeed = RollingAverage(n * 1000L); glideSink = RollingAverage(n * 1000L); vvInvGlide = RollingAverage(n * 1000L) }
        }
    /** Vario number on the tiles: smoothing time, s (Settings; the sound uses the instant value). */
    var varioAvgSec: Double = 1.0
    /** Netto (the Vector Vario's and SkyNav's estimate): averaging time, s (Settings). */
    // 5 s by default (it was 3): a test flight against a Vector Vario showed SkyNav's estimate within 0.3 m/s of the
    // vario's netto 63 % of the time at 5 s, 50 % at 3 s, for about a second more delay
    var nettoAvgSec: Int = 5
        set(v) { field = v; nettoAvg.windowMs = v * 1000L; nettoEstAvg.windowMs = v * 1000L }
    private val nettoAvg = RollingAverage(5_000)
    /** The wing's speed polar for the netto estimate (Settings → Wing). */
    var polar: Polar = Polar.of("B")
    private val nettoEstAvg = RollingAverage(5_000)
    private var prevTrack = Double.NaN; private var prevTrackMs = 0L
    private val turnRate = RollingAverage(3_000)

    /**
     * Netto without an airspeed sensor: airspeed = ground velocity − wind (from circling: what any vario has),
     * still-air sink from the polar (more in turns: load factor from the turn rate), netto = vario + that sink.
     */
    private var headingEstNow: Double? = null
    private fun estimateNetto(fix: Fix, vario: Double, wind: Wind?, flying: Boolean): Pair<Double?, Double?> {
        headingEstNow = null
        val trk = fix.track
        if (!prevTrack.isNaN() && fix.timeMs > prevTrackMs && fix.timeMs - prevTrackMs < 5000) {
            var dTrk = trk - prevTrack; if (dTrk > 180) dTrk -= 360; if (dTrk < -180) dTrk += 360
            turnRate.add(fix.timeMs, KMath.toRadians(dTrk) / ((fix.timeMs - prevTrackMs) / 1000.0))
        }
        prevTrack = trk; prevTrackMs = fix.timeMs
        // any wind will do: found in circles, or the Vector Vario's own (it used to switch off with a Vector Vario's wind,
        // leaving both netto tiles empty when the vario's own netto didn't arrive)
        if (!flying || wind == null) { nettoEstAvg.clear(); avgNettoEstAvg.clear(); return null to null }
        val gs = fix.groundSpeed
        val r = KMath.toRadians(trk)
        val ae = gs * kotlin.math.sin(r) - wind.east; val an = gs * kotlin.math.cos(r) - wind.north
        val air = kotlin.math.hypot(ae, an)
        if (air !in 4.0..30.0) { nettoEstAvg.clear(); return null to null }
        headingEstNow = (KMath.toDegrees(kotlin.math.atan2(ae, an)) + 360.0) % 360.0
        val nRaw = vario + polar.sinkTurning(air, turnRate.average)
        nettoEstAvg.add(fix.timeMs, nRaw); avgNettoEstAvg.add(fix.timeMs, nRaw)
        return nettoEstAvg.average to air
    }
    /** The vario's glide ratio averaged as its inverse (height lost per metre): averaging ratios themselves
     *  jumps wildly whenever the sink is near zero. */
    private var vvInvGlide = RollingAverage(20_000)

    private val fusion = FusionVario()
    private val noBaro = AccelGpsVario()
    private var lastAccelMs = 0L
    private var lastPressureAlt: Double? = null
    private var lastBaroMs = 0L
    private var lastFix: Fix? = null

    /**
     * Fixes carry GPS (satellite) time; the 1-second flight clock runs on the phone clock. The two can
     * differ by seconds to years (a tablet whose clock isn't set, GPS chips with the week-rollover bug),
     * so they are never compared directly: "now" in GPS time = the last fix's GPS time + phone time
     * elapsed since that fix arrived. [wallClock] is the phone clock (replaceable in tests).
     */
    var wallClock: () -> Long = { currentTimeMillis() }
    private var anchorFixMs = 0L
    private var anchorWallMs = 0L
    private fun gpsNow(wallMs: Long): Long =
        if (anchorFixMs == 0L) wallMs else anchorFixMs + (wallMs - anchorWallMs).coerceAtLeast(0)

    var data = FlightData()
        private set

    /** Active competition task, or null. Set from the flight thread only. */
    var taskNavigator: TaskNavigator? = null

    /** The task worked out again from the last fix: after a skip by hand it shows at once, not at the next GPS fix
     *  (which may be a while on the ground, or indoors). */
    fun refreshTask() {
        val f = lastFix ?: return; val nav = taskNavigator ?: return
        data = data.copy(task = nav.onFix(f, data.altitude))
    }
    /** Loaded airspace (already filtered to the flying region is best for speed). */
    var airspace: List<Airspace> = emptyList()
    private var launchElevation: Double? = null
    // FAI assistant: farthest point from takeoff, and its cached sectors
    private val faiOpt = FaiOptimizer()
    private var faiResult: FaiOptimizer.Result? = null
    private var faiLastRunMs = 0L
    private var faiRings: List<Pair<Int, List<Pair<Double, Double>>>>? = null
    private var faiSectorsFor: Pair<FaiOptimizer.P, FaiOptimizer.P>? = null
    private var faiSectors: List<List<Pair<Double, Double>>>? = null
    private var xcDistance = 0.0
    /** Terrain lookup (non-blocking). */
    var ground: GroundElevation? = null
    /** Airspace classes to warn about, and the warning distances (from Settings). */
    var airspaceClasses: Set<String> = AirspaceChecker.DEFAULT_WARN
    var airspaceHorizontalMargin = 500.0
    var airspaceVerticalMargin = 100.0
    /** Glide ratio used for arrival height (your glider's typical glide in moving air). */
    var arrivalGlide = 7.0

    /** Point to navigate to (null = none). Elevation <= 0 means "unknown": terrain is used instead. */
    var goTo: Waypoint? = null
        set(v) { field = v; if (v == null) data = data.copy(goTo = null) }

    /** An automatic takeoff still being checked that shows no sign of flying (see [FlightDetector.unconfirmed]). */
    val unconfirmedFlight: Boolean get() = detector.unconfirmed()

    /** Listener for phase transitions (takeoff / landing). */
    var onPhaseChange: ((FlightPhase, FlightData) -> Unit)? = null

    val hasBarometer: Boolean get() = lastPressureAlt != null && data.timeMs - lastBaroMs < 5_000

    /** ISA pressure altitude of the latest baro sample, used for IGC B records. */
    val pressureAltitude: Double? get() = if (hasBarometer) lastPressureAlt else null

    private var shownV = 0.0
    private var shownT = 0L
    /** ~1 s smoothing for the displayed vario, so the digits are readable in turbulence. */
    private fun shown(v: Double, t: Long): Double {
        val dt = if (shownT == 0L) 1.0 else ((t - shownT).coerceIn(0, 1000)) / 1000.0
        shownT = t
        // exponential smoothing; 1 s setting = a time constant of 0.8 s (as always), longer ones in proportion
        shownV += dt / (dt + 0.8 * varioAvgSec) * (v - shownV)
        return shownV
    }

    /** 0 = fast, 1 = normal, 2 = smooth. */
    fun setResponse(level: Int) {
        when (level) {
            0 -> { fusion.accelNoise = 0.6; fusion.baroNoise = 0.35; baroVario.accelVariance = 2.0 }
            2 -> { fusion.accelNoise = 0.2; fusion.baroNoise = 1.5; baroVario.accelVariance = 0.25 }
            else -> { fusion.accelNoise = 0.35; fusion.baroNoise = 0.6; baroVario.accelVariance = 0.8 }
        }
    }

    /** True while accelerometer data is arriving: the vario then reacts instantly. */
    val usingAccel: Boolean get() = data.timeMs - lastAccelMs in 0 until 1000 && fusion.isInitialised

    /**
     * Vertical acceleration (earth frame, up positive, gravity removed), ~100 Hz.
     * Returns the fused vertical speed for immediate use by the audio.
     */
    fun onAccel(a: Double, timeMs: Long): Double {
        lastAccelMs = timeMs
        if (hasBarometer) {
            fusion.onAccel(a, timeMs)
            if (fusion.isInitialised) data = data.copy(vario = fusion.verticalSpeed, varioShown = shown(fusion.verticalSpeed, timeMs), timeMs = maxOf(timeMs, data.timeMs))
        } else if (data.hasFix) {
            noBaro.onAccel(a, timeMs)
            data = data.copy(vario = noBaro.verticalSpeed, varioShown = shown(noBaro.verticalSpeed, timeMs), timeMs = maxOf(timeMs, data.timeMs))
        }
        return data.vario
    }

    fun onPressure(hPa: Double, timeMs: Long) {
        val pAlt = Barometer.altitude(hPa)
        lastPressureAlt = pAlt
        lastBaroMs = timeMs
        fusion.onBaro(pAlt)
        val baroOnly = baroVario.update(pAlt, timeMs)
        // the accelerometer fusion only while its samples are recent (0–1 s old: in the demo the pressure's clock
        // can be behind the phone's, which made old accelerometer samples look "recent" and froze the vario)
        val v = if (timeMs - lastAccelMs in 0 until 1000 && fusion.isInitialised) fusion.verticalSpeed else baroOnly
        val alt = calibrator.offset?.let { baroVario.altitude + it } ?: data.altitude
        data = data.copy(
            timeMs = maxOf(timeMs, data.timeMs),
            vario = v,
            varioShown = shown(v, timeMs),
            altitude = alt,
            hasBarometer = true,
            altitudeCalibrated = calibrator.offset != null,
        )
    }

    // ---- air sensors of the Bluetooth vario (Vector Vario sends wind, temperature, humidity, airspeed) ----
    private var extWind: Wind? = null
    private val temps = ArrayDeque<Pair<Long, Double>>()
    private var airAtMs = 0L
    private val winds = ArrayDeque<Pair<Long, Double>>()
    /** Takeoff thermal cue threshold, °C per minute; 0 = off. Set from Settings. */
    @Volatile var cueThreshold = AirTrend.CUE_DEFAULT

    /** The vario's own wind while it keeps coming (within the last minute: some varios only send it when it changes,
     *  and falling back to the circling wind in between made the shown direction flip between the two); otherwise
     *  the circling estimate is used. */
    private fun varioWind(now: Long): Wind? = extWind?.takeIf { now - it.atMs <= 60_000 }
    /** The vario's wind readings of the last [VV_WIND_AVG_MS], averaged as vectors: steady arrows and numbers. */
    private val vvWindRaw = ArrayDeque<Triple<Long, Double, Double>>()
    private val VV_WIND_AVG_MS = 10_000L

    fun onExternalAir(r: ExternalReading, timeMs: Long) {
        if (r.windMs != null && r.windFromDeg != null) {
            val rad = KMath.toRadians(r.windFromDeg)
            vvWindRaw.addLast(Triple(timeMs, -r.windMs * kotlin.math.sin(rad), -r.windMs * kotlin.math.cos(rad)))
            while (vvWindRaw.isNotEmpty() && timeMs - vvWindRaw.first().first > VV_WIND_AVG_MS) vvWindRaw.removeFirst()
            extWind = Wind(vvWindRaw.sumOf { it.second } / vvWindRaw.size, vvWindRaw.sumOf { it.third } / vvWindRaw.size, 5, timeMs, data.altitude, fromVario = true)
            winds.addLast(timeMs to r.windMs)
            while (winds.isNotEmpty() && timeMs - winds.first().first > 90_000) winds.removeFirst()
        }
        if (r.tempC != null) {
            temps.addLast(timeMs to r.tempC)
            while (temps.isNotEmpty() && timeMs - temps.first().first > 120_000) temps.removeFirst()
        }
        airAtMs = timeMs
        if (r.nettoMs != null) { nettoAvg.add(timeMs, r.nettoMs); avgNettoVV.add(timeMs, r.nettoMs) }
        if (r.vvGlide != null) vvInvGlide.add(timeMs, if (kotlin.math.abs(r.vvGlide) < 0.5) 2.0 * kotlin.math.sign(r.vvGlide + 1e-9) else 1.0 / r.vvGlide)
        val inv = vvInvGlide.average
        data = data.copy(
            netto = if (r.nettoMs != null) nettoAvg.average else data.netto,
            avgNetto = if (r.nettoMs != null) avgNettoVV.average else data.avgNetto,
            ias = r.iasMs ?: data.ias,
            vvGlide = if (r.vvGlide != null) (if (vvInvGlide.size > 0 && inv > 0.01) (1.0 / inv).coerceAtMost(99.0) else null) else data.vvGlide,
            vvHeading = r.headingDeg ?: data.vvHeading,
            gLoad = r.gLoad ?: data.gLoad,
            wind = varioWind(timeMs) ?: data.wind,
            airTemp = r.tempC ?: data.airTemp,
            humidity = r.humidity ?: data.humidity,
            airspeed = r.tasMs ?: data.airspeed,
            tempTrend = tempTrend(timeMs),
            thermalCue = takeoffCue(timeMs),
        )
    }

    private fun takeoffCue(now: Long): Int? {
        if (cueThreshold <= 0.0 || detector.phase == FlightPhase.FLYING) return null
        fun avg(from: Long, to: Long) = winds.filter { now - it.first in from..to }.map { it.second }.takeIf { it.size >= 3 }?.average()
        return AirTrend.cue(tempTrend(now), cueThreshold, avg(0, 10_000), avg(30_000, 60_000))
    }

    /** Air sensors silent for 15 s (vario disconnected): clear their values. */
    fun expireAir(now: Long) {
        if (airAtMs != 0L && now - airAtMs > 15_000) {
            airAtMs = 0L; temps.clear(); extWind = null; vvWindRaw.clear()
            winds.clear()
            nettoAvg.clear(); vvInvGlide.clear(); avgNettoVV.clear()
            data = data.copy(airTemp = null, humidity = null, airspeed = null, tempTrend = null, thermalCue = null,
                netto = null, avgNetto = null, ias = null, vvGlide = null, vvHeading = null, gLoad = null)
        }
    }

    /** Temperature change over the last minute, °C per minute (least-squares slope; null with under 30 s of data). */
    private fun tempTrend(now: Long): Double? = AirTrend.slopePerMinute(temps.filter { now - it.first <= 60_000 })

    /** Vario value from an external device that sends climb rate but no pressure. */
    fun onExternalVario(v: Double, timeMs: Long) {
        data = data.copy(vario = v, varioShown = shown(v, timeMs), timeMs = maxOf(timeMs, data.timeMs))
    }

    private fun gotoState(w: Waypoint, lat: Double, lon: Double, altitude: Double): GoToState {
        val dist = Geo.distance(lat, lon, w.lat, w.lon)
        val elev = w.elevation.takeIf { it > 0 } ?: ground?.at(w.lat, w.lon)
        val above = altitude - (elev ?: 0.0)
        return GoToState(
            name = w.name, lat = w.lat, lon = w.lon, distance = dist,
            bearing = Geo.bearing(lat, lon, w.lat, w.lon), elevation = elev,
            requiredGlide = if (above > 0 && dist > 50) (dist / above).coerceAtMost(99.0) else null,
            arrival = if (elev != null || w.elevation > 0) above - dist / arrivalGlide else null,
            arrived = dist < 200,
        )
    }

    fun onFix(raw: Fix) {
        val fix = raw.copy(pressureAlt = pressureAltitude)
        // sea level: from Android (14+), else corrected here with the geoid (≈ +70 m around Pune)
        val msl = fix.mslAltitude ?: Geoid.msl(fix.gpsAltitude, fix.lat, fix.lon)

        val baro = hasBarometer
        val vario: Double
        val altitude: Double
        if (baro) {
            fix.pressureAlt?.let { calibrator.addSample(msl, it, fix.accuracy) }
            vario = data.vario
            altitude = calibrator.offset?.let { baroVario.altitude + it } ?: msl
        } else if (fix.timeMs - lastAccelMs in 0 until 2000) {
            // No barometer: motion sensors for quick response, GPS altitude for the steady part
            noBaro.onGpsAltitude(msl, fix.timeMs)
            gpsVario.update(msl, fix.timeMs)
            vario = noBaro.verticalSpeed
            altitude = msl
        } else {
            vario = gpsVario.update(msl, fix.timeMs)
            altitude = msl
        }

        // GPS time ↔ phone clock anchor (see [wallClock]); a manual takeoff made before the very first
        // fix was on phone time: move it onto GPS time now
        val wallNow = wallClock()
        if (anchorFixMs == 0L && detector.phase == FlightPhase.FLYING) detector.shiftTakeoff(fix.timeMs - wallNow)
        anchorFixMs = fix.timeMs; anchorWallMs = wallNow

        // height above the terrain (when terrain heights are loaded): tells a flight from a drive or a walk
        val groundAtFix = ground?.at(fix.lat, fix.lon)
        val change = detector.onFix(fix, vario, altitude, baro, groundAtFix?.let { altitude - it })
        if (change == FlightPhase.FLYING) calibrator.freeze()

        windEst.circlingNow = data.thermal.thermalling
        cbMeter.onFix(fix.timeMs, altitude, data.airTemp, data.humidity, data.thermal.thermalling && detector.phase == FlightPhase.FLYING)
        windEst.onFix(fix, detector.phase == FlightPhase.FLYING, altitude)
        val (nEst, asEst) = estimateNetto(fix, vario, windEst.wind, detector.phase == FlightPhase.FLYING)
        val th = thermal.onFix(fix, vario, altitude, windEst.wind, detector.phase == FlightPhase.FLYING)
        avgVario.add(fix.timeMs, vario); climb30.add(fix.timeMs, vario)

        glideSpeed.add(fix.timeMs, fix.groundSpeed)
        glideSink.add(fix.timeMs, vario)
        fun glideOf(speed: RollingAverage, sinkAvg: RollingAverage): Double? {
            val sk = -sinkAvg.average
            return if (!th.circling && sk > 0.3 && speed.average > 3.0) (speed.average / sk).coerceAtMost(99.0) else null
        }
        val glide = glideOf(glideSpeed, glideSink)


        val prev = lastFix
        val flying = detector.phase == FlightPhase.FLYING
        if (!flying) launchElevation = altitude // while on the ground, our altitude is the ground
        val groundHere = groundAtFix
        // Task navigation runs from before takeoff too, so the pilot sees the start countdown on launch
        val taskState = taskNavigator?.onFix(fix, altitude) ?: TaskState()
        // Ground elevation is unknown without a terrain model; launch elevation is a usable stand-in for AGL limits
        // airspace warnings only in flight: none on the ground (driving to launch, at home)
        val warnings = if (airspace.isEmpty() || !flying) emptyList()
            else AirspaceChecker.check(
                airspace, fix.lat, fix.lon, altitude, groundHere ?: launchElevation ?: 0.0,
                airspaceHorizontalMargin, airspaceVerticalMargin, airspaceClasses,
            )
        val arrival = if (taskState.active && !taskState.goalReached) {
            val goalElev = taskNavigator?.task?.points?.lastOrNull()?.waypoint?.elevation ?: 0.0
            altitude - goalElev - taskState.distanceToGoal / arrivalGlide
        } else null
        val tLat = data.takeoffLat ?: if (change == FlightPhase.FLYING) fix.lat else null
        val tLon = data.takeoffLon ?: if (change == FlightPhase.FLYING) fix.lon else null
        val fai = faiUpdate(fix, flying, tLat, tLon)
        val step = if (flying && prev != null) Geo.distance(prev.lat, prev.lon, fix.lat, fix.lon) else 0.0
        lastFix = fix
        val goToState = goTo?.let { gotoState(it, fix.lat, fix.lon, altitude) }

        data = data.copy(
            cloudbaseMeasured = cbMeter.base, cloudbaseAtMs = cbMeter.atMs,
            timeMs = fix.timeMs,
            hasFix = true,
            lat = fix.lat, lon = fix.lon,
            altitude = altitude,
            gpsAltitude = msl,
            vario = vario,
            varioShown = if (baro || fix.timeMs - lastAccelMs in 0 until 2000) data.varioShown else vario,
            avgVario = avgVario.average,
            avgNettoEst = if (avgNettoEstAvg.size > 0) avgNettoEstAvg.average else null,
            groundSpeed = fix.groundSpeed,
            track = fix.track,
            glideRatio = glide,
            glideAvgSec = glideWindowSec, nettoAvgSec = nettoAvgSec,
            goTo = goToState,
            wind = varioWind(fix.timeMs) ?: windEst.wind,
            nettoEst = nEst, airspeedEst = asEst, headingEst = headingEstNow, windCircles = windEst.wind,
            thermal = th,
            phase = detector.phase,
            flightSeconds = detector.takeoffTimeMs?.let { if (flying) maxOf(data.flightSeconds, (fix.timeMs - it) / 1000) else data.flightSeconds } ?: 0,
            takeoffLat = tLat, takeoffLon = tLon,
            distanceFromTakeoff = if (tLat != null && tLon != null) Geo.distance(tLat, tLon, fix.lat, fix.lon) else 0.0,
            takeoffArrival = if (flying && tLat != null && tLon != null) {
                // takeoff's height: the terrain there first. The altitude recorded on the ground can be far off: after
                // a restart in the air, a manual takeoff or the demo (both start "on the ground" in the air), it's a
                // height in the air, and the line stayed red though takeoff was in easy reach.
                val launch = ground?.at(tLat, tLon) ?: launchElevation ?: altitude
                altitude - launch - Geo.distance(tLat, tLon, fix.lat, fix.lon) / arrivalGlide
            } else null,
            trackLength = data.trackLength + step,
            xcDistance = if (flying) maxOf(xcDistance, data.xcDistance) else data.xcDistance,
            maxAltitude = if (flying) maxOf(data.maxAltitude, altitude) else data.maxAltitude,
            maxClimb = if (flying) maxOf(data.maxClimb, climb30.average) else data.maxClimb,
            hasBarometer = baro,
            altitudeCalibrated = calibrator.offset != null,
            accuracy = fix.accuracy,
            task = taskState,
            airspaceWarnings = warnings,
            groundElevation = groundHere,
            agl = groundHere?.let { altitude - it },
            arrivalGoal = arrival,
            fai = fai,
        )
        if (change == FlightPhase.ON_GROUND) clearFlight() // false start: it wasn't a flight
        if (change != null) onPhaseChange?.invoke(change, data)
    }

    /**
     * Flight clock from the phone clock, called every second: keeps the flight time running even
     * when GPS fixes pause (tunnel of cloud, phone in a pocket, weak signal).
     */
    fun tick(nowMs: Long): Boolean {
        val now = gpsNow(nowMs)
        detector.onClock(now)?.let { ph ->
            data = data.copy(phase = ph)
            onPhaseChange?.invoke(ph, data)
            return true
        }
        val t0 = detector.takeoffTimeMs ?: return false
        if (detector.phase != FlightPhase.FLYING) return false
        val s = ((now - t0) / 1000).coerceAtLeast(0)
        if (s <= data.flightSeconds) return false // only ever forward
        data = data.copy(flightSeconds = s)
        return true
    }

    private fun clearFlight() {
        calibrator.reset()
        data = data.copy(
            phase = FlightPhase.ON_GROUND, flightSeconds = 0, takeoffLat = null, takeoffLon = null,
            distanceFromTakeoff = 0.0, trackLength = 0.0, xcDistance = 0.0, maxAltitude = 0.0, maxClimb = 0.0,
            fai = FaiState(), takeoffArrival = null, thermal = ThermalState(),
        )
        launchElevation = null
        faiOpt.reset(); faiResult = null; xcDistance = 0.0; faiSectorsFor = null; faiSectors = null
    }

    /**
     * FAI assistant: searches the whole track for the best triangle (every 10 s – it's a few
     * hundred thousand distance checks), and updates distances to you on every fix.
     */
    private fun faiUpdate(fix: Fix, flying: Boolean, aLat: Double?, aLon: Double?): FaiState {
        if (!flying || aLat == null || aLon == null) return FaiState()
        if (faiOpt.size == 0) faiOpt.add(aLat, aLon)
        faiOpt.add(fix.lat, fix.lon)
        if (fix.timeMs - faiLastRunMs >= 10_000 || faiResult == null) {
            faiResult = faiOpt.compute(fix.lat, fix.lon)
            xcDistance = faiOpt.freeDistance(fix.lat, fix.lon)
            faiLastRunMs = fix.timeMs
        }
        val r = faiResult ?: return FaiState()
        // FAI areas from a steady leg: A = where the flight started, B = the farthest point from it so far (XCTrack
        // style). B moves on only once you're 300 m farther out, so the areas don't jump about while you fly a task
        // or circle; with the best triangle's own leg (which always contains you) they followed you around.
        val far = r.pairForSectors ?: return FaiState()
        val prevPair = faiSectorsFor
        val pair = if (prevPair != null && prevPair.first == far.first &&
            Geo.distance(far.first.lat, far.first.lon, far.second.lat, far.second.lon) <
                Geo.distance(prevPair.first.lat, prevPair.first.lon, prevPair.second.lat, prevPair.second.lon) + 300) prevPair else far
        if (Geo.distance(pair.first.lat, pair.first.lon, pair.second.lat, pair.second.lon) < 2000) return FaiState()
        // FAI areas for the third corner, recomputed only when the base leg changes
        if (prevPair == null || prevPair.first != pair.first || prevPair.second != pair.second) { faiSectorsFor = pair; faiSectors = null; faiRings = null }
        val st = FaiAssistant.compute(pair.first.lat, pair.first.lon, pair.second.lat, pair.second.lon, fix.lat, fix.lon, faiSectors, faiRings)
        faiSectors = st.sectors; faiRings = st.rings
        val cand = r.ifClosedNow
        // candidate with *current* position (corners from the last search, you as the 3rd point)
        val candPer = cand?.let {
            Geo.distance(it.a.lat, it.a.lon, it.b.lat, it.b.lon) + Geo.distance(it.b.lat, it.b.lon, fix.lat, fix.lon) +
                Geo.distance(fix.lat, fix.lon, it.a.lat, it.a.lon)
        } ?: 0.0
        val gap = cand?.let { Geo.distance(fix.lat, fix.lon, it.start.lat, it.start.lon) } ?: 0.0
        return st.copy(
            inSector = cand != null && st.inSector,
            triangleIfClosed = if (cand != null) candPer else st.triangleIfClosed,
            closingDistance = if (cand != null) gap else st.closingDistance,
            best = r.best?.let { listOf(it.a.lat to it.a.lon, it.b.lat to it.b.lon, it.c.lat to it.c.lon) } ?: emptyList(),
            bestDistance = r.best?.perimeter ?: 0.0,
            faiScored = r.best?.let { it.perimeter - it.closingGap } ?: 0.0,
            flatScored = r.flat?.let { it.perimeter - it.closingGap } ?: 0.0,
            candidate = cand?.let { listOf(it.a.lat to it.a.lon, it.b.lat to it.b.lon, fix.lat to fix.lon) } ?: emptyList(),
            closeLat = cand?.start?.lat ?: 0.0, closeLon = cand?.start?.lon ?: 0.0,
            closedNow = cand != null && gap <= 0.2 * candPer,
        )
    }

    /** The fix as it should be written to IGC (with pressure altitude attached). */
    fun enrich(raw: Fix): Fix = raw.copy(pressureAlt = pressureAltitude)

    fun setKnownAltitude(meters: Double) {
        pressureAltitude?.let { calibrator.setManual(meters, it) }
    }

    fun forceLanded() {
        detector.forceLanded()
        data = data.copy(phase = FlightPhase.LANDED)
        onPhaseChange?.invoke(FlightPhase.LANDED, data)
    }

    fun resumeFlying() {
        detector.resumeFlying()
        data = data.copy(phase = FlightPhase.FLYING)
    }

    fun forceTakeoff(nowMs: Long) {
        detector.forceFlying(gpsNow(nowMs))
        calibrator.freeze()
        data = data.copy(phase = FlightPhase.FLYING, takeoffLat = data.lat, takeoffLon = data.lon)
        onPhaseChange?.invoke(FlightPhase.FLYING, data)
    }

    /** Start a fresh flight (after landing, keep sensors/calibration but clear stats). */
    /**
     * Back from the simulator at once: where you really were before it ([before]: the data then), no simulated wind,
     * thermal, climb or speed. The map comes back to you straight away, without waiting for the next GPS fix.
     */
    fun backFromDemo(before: FlightData?) {
        windEst.clear()
        data = data.copy(
            lat = before?.lat ?: data.lat, lon = before?.lon ?: data.lon, altitude = before?.altitude ?: data.altitude,
            hasFix = before?.hasFix ?: false, track = before?.track ?: 0.0,
            groundSpeed = 0.0, vario = 0.0, varioShown = 0.0, wind = null, windCircles = null, thermal = ThermalState(),
        )
    }

    /**
     * The sensors' height jumps (the simulator starts or stops: its pressure is for its own height, not yours): the
     * varios start again from the next reading, so the jump isn't read as a climb of hundreds of m/s, and the averages
     * (track colours, average climb) forget it.
     */
    fun restartVario() {
        baroVario.restart(); fusion.restart()
        avgVario.clear(); climb30.clear()
        shownV = 0.0; shownT = 0L
        data = data.copy(vario = 0.0, varioShown = 0.0, avgVario = 0.0)
    }

    fun resetForNextFlight() {
        detector.forceLanded()
        calibrator.reset()
        data = data.copy(
            phase = FlightPhase.ON_GROUND, flightSeconds = 0, takeoffLat = null, takeoffLon = null,
            distanceFromTakeoff = 0.0, trackLength = 0.0, xcDistance = 0.0, maxAltitude = 0.0, maxClimb = 0.0, fai = FaiState(),
        )
        faiOpt.reset(); faiResult = null; xcDistance = 0.0; faiSectorsFor = null; faiSectors = null
    }
}
