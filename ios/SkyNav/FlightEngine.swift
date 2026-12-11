import Foundation
import Combine
import UIKit
import AudioToolbox
import MapLibre
import SkyNavCore

/// SkyNav's task (Swift has its own `Task` for concurrency).
typealias SkyTask = SkyNavCore.Task

/// The iPhone counterpart of Android's FlightService: feeds the phone's sensors (and a Bluetooth vario) into the
/// shared FlightComputer (SkyNavCore, the same Kotlin code the Android app runs), records and signs the IGC, drives
/// the vario sound and live tracking, and publishes FlightData and the map overlays for the screens.
///
/// All FlightComputer calls happen on one serial queue (`flightQueue`), as on Android's flight thread.
final class FlightEngine: ObservableObject {
    /// The app's engine, for screens that only act on it or read it now and then (Settings): observing it would redraw
    /// them with every reading.
    static weak var current: FlightEngine?
    @Published private(set) var data: FlightData
    @Published private(set) var gpsOk = false
    @Published private(set) var baroAvailable = false
    @Published private(set) var lastSavedFlight: URL?
    @Published var status = ""
    /// Where the map is centred (set when it settles): the airspace is drawn around it
    var viewCentre: (Double, Double)?
    /// Make the vario audible before takeoff (ground test). Switch off before flying.
    @Published var varioOnGround = false {
        didSet { let g = varioOnGround; flightQueue.async { self.varioOnGroundFlag = g } }
    }
    /// Set by voice commands ("north up"): the map should follow the glider again.
    @Published var followRequested = false
    /// Voice: "show page 2" (n, 0) / "next page" (nil, +1) / "previous page" (nil, -1), for the instrument pages.
    @Published var pageRequest: (n: Int?, delta: Int)?
    /// ☰ → Edit instrument layout (also in flight, as Android).
    @Published var editLayoutRequested = false
    /// A task moment for the big banner (turnpoint tagged, start, ESS, goal), as Android's TaskEvent.
    @Published private(set) var taskEvent: TaskEventInfo?

    // what's loaded (main thread)
    @Published private(set) var task: SkyTask?
    @Published private(set) var waypointList: [Waypoint] = []
    @Published private(set) var airspaceList: [Airspace] = []
    @Published private(set) var livePilots: [LivePilot] = []
    /// Layers → Side view: the profile ahead (every 2 s) and whether it should show now (Settings → Side view: only
    /// near hills, or always).
    @Published private(set) var sideView: SideViewData?
    @Published private(set) var sideNeeded = false
    /// The side view's ✕: closed until this hill is behind you (auto), or until you land (always shown)
    @Published var sideClosed = false
    private var lastHillMs: Int64 = 0, sideTick = 0
    /// The landing zone is showing (you're low): the map zooms to it and hides the kk7 colours, as Android.
    @Published private(set) var landingShown = false
    /// The touchdown dot is on the map (the compass ring's wind fades so it shows).
    @Published private(set) var landingSpot = false
    /// SkyNav Buddies → Where?: the pilot you're going to (the Go to follows them as they fly).
    @Published var followBuddy: String?
    /// Other pilots (OGN) from the live server, when that layer is on.
    @Published private(set) var otherPilots: [LivePilot] = []
    @Published private(set) var goToPoint: Waypoint?
    @Published private(set) var liveThermals: [LiveThermals.Dot] = []
    @Published private(set) var traffic: [Traffic] = []
    /** Air traffic warning now (red / amber conflict), and the nearest aircraft of the flight alert. */
    @Published private(set) var conflict: TrafficAlert.Conflict?
    @Published private(set) var trafficNear: TrafficAlert.Alert?

    let computer: FlightComputer
    let settings = AppSettings.shared
    let bluetooth = BluetoothVario()
    let voice = Voice()
    private let flightQueue = DispatchQueue(label: "skynav.flight", qos: .userInteractive)
    private let location = LocationSource()
    private let baro = BaroSource()
    private let motion = MotionSource()
    private let audio = VarioPlayer()
    private let live = LiveTracking()
    private let track = MapOverlays.TrackLine()
    let terrain = TerrainLoader()
    private let trafficWatch = TrafficWatch()
    private var igc: IgcWriter?
    private var igcURL: URL?
    private var clock: Timer?
    private var lastPublishMs: Int64 = 0
    private var started = false
    private var settingsSub: AnyCancellable?

    // flight-queue state
    private var lastExternalMs: Int64 = 0        // last pressure from a Bluetooth vario
    private var lastVarioGpsMs: Int64 = 0        // last position from a vario's own GPS
    private var liveConfig: LiveConfig
    private var varioOnGroundFlag = false
    private var trafficNow: [Traffic] = []
    private var trafficCfg = AppSettings.shared.trafficSettings()
    private var ceilingM = 0.0, ceilingWarnM = 100.0
    private var ceilingState = 0, lastCeilingToneMs: Int64 = 0
    private var lastAirspaceAlert: Int32 = -1, lastAirspaceToneMs: Int64 = 0, lastAirspaceSaidMs: Int64 = 0, lastCeilingSaidMs: Int64 = 0
    private var responseLevel: Int32 = -1
    private var testUntilMs: Int64 = 0
    private var lastReadoutMs: Int64 = 0

    // overlay versions (main thread): the map redraws a source only when its version changes
    private var taskVersion = 0, wptVersion = 0, airVersion = 0, pilotsVersion = 0, goToVersion = 0, fixCount = 0
    private var thermalsVersion = 0, trafficVersion = 0, othersVersion = 0, landingVersion = 0
    private var landingJson = MapOverlays.shared.EMPTY
    private var lastLandingMs: Int64 = 0
    private var lastTaskState: TaskState?

    init() {
        // Kotlin default arguments aren't visible from Swift, so the first FlightData comes from the computer itself
        let c = FlightComputer()
        computer = c
        data = c.data
        liveConfig = AppSettings.shared.liveConfig(appVersion: appVersion(), deviceModel: deviceModel())
    }

    func start() {
        FlightEngine.current = self
        RemoteButtons.shared.engine = self
        DispatchQueue.main.asyncAfter(deadline: .now() + 1) { RemoteButtons.shared.apply() }
        guard !started else { return }
        started = true
        voice.engine = self
        loadNavFiles()
        applySettings()
        // flights not sent yet (no signal at the landing): to the archive now
        if settings.flightArchive != "off" { _Concurrency.Task { _ = await ArchiveClient.sendAll() } }
        settingsSub = settings.objectWillChange.sink { [weak self] _ in
            DispatchQueue.main.async { self?.applySettings() }   // objectWillChange fires before the new value is set
        }

        computer.onPhaseChange = { [weak self] phase, d in self?.phaseChanged(phase, d) }   // on flightQueue

        location.onFix = { [weak self] fix in
            guard let self else { return }
            self.flightQueue.async {
                // a vario with its own GPS (XC Tracer, Skytraxx…) is used instead of the phone's while it sends
                if nowMs() - self.lastVarioGpsMs < 3000 { return }
                self.handleFix(fix)
            }
        }
        location.onStatus = { [weak self] ok in DispatchQueue.main.async { self?.gpsOk = ok } }
        location.onHeading = { [weak self] deg in
            guard let self else { return }
            if let c = self.compass, abs(((deg - c + 540).truncatingRemainder(dividingBy: 360)) - 180) < 2 { return }
            self.compass = deg
        }
        location.start()

        baroAvailable = baro.start { [weak self] hPa, timeMs in
            guard let self else { return }
            self.flightQueue.async {
                if timeMs - self.lastExternalMs < 2000 { return }   // a Bluetooth vario's barometer is in charge
                self.feedPressure(hPa, timeMs)
            }
        }
        motion.start { [weak self] up, timeMs in
            guard let self else { return }
            self.flightQueue.async {
                if timeMs - self.lastExternalMs < 2000 { return }
                self.updateSound(self.computer.onAccel(a: up, timeMs: timeMs))
            }
        }

        // a Bluetooth vario: ignored while the simulator flies (its real position and pressure would fight the simulated ones)
        bluetooth.onReading = { [weak self] r, t in self?.flightQueue.async { if self?.demo == nil { self?.onExternal(r, t) } } }
        bluetooth.onGps = { [weak self] f in
            guard let self, f.accuracy <= 30 else { return }
            self.flightQueue.async { guard self.demo == nil else { return }; self.lastVarioGpsMs = nowMs(); self.handleFix(f) }
        }
        if !settings.btId.isEmpty { bluetooth.reconnect(id: settings.btId, name: settings.btName) }

        live.session.onPilots = { [weak self] list in
            DispatchQueue.main.async {
                guard let self else { return }
                self.livePilots = list; self.pilotsVersion += 1
                // going to a buddy: the Go to point moves with them
                if let id = self.followBuddy, let b = list.first(where: { $0.id == id }), self.goToPoint != nil {
                    self.goTo(Waypoint.companion.point(name: b.name.isEmpty ? b.mapName : b.name, lat: b.lat, lon: b.lon, elevation: 0, code: ""), keepFollow: true)
                }
            }
        }
        live.session.onOthers = { [weak self] list in
            DispatchQueue.main.async { self?.otherPilots = list; self?.othersVersion += 1 }
        }
        live.session.onThermals = { [weak self] list in
            DispatchQueue.main.async { self?.liveThermals = list; self?.thermalsVersion += 1 }
        }
        // no aircraft from the server (the networks sometimes refuse it): ask adsb.fi and adsb.lol from this iPhone
        live.session.onNoTraffic = { [weak self] lat, lon in
            DispatchQueue.main.async { self?.directTraffic(lat: Double(truncating: lat), lon: Double(truncating: lon)) }
        }
        live.session.onTraffic = { [weak self] list in
            guard let self else { return }
            self.flightQueue.async { self.trafficNow = list }
            DispatchQueue.main.async { self.traffic = list; self.trafficVersion += 1 }
        }
        // terrain heights for AGL, clearance and AGL airspace (region packs, cached tiles or online)
        flightQueue.async { self.computer.ground = self.terrain.cache }
        PackStore.shared.loadInstalled()

        audio.start()
        applySettings()

        // flight time from the phone clock, once a second (GPS fixes can pause)
        clock = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            guard let self else { return }
            self.flightQueue.async { if self.computer.tick(nowMs: nowMs()) { self.publish(force: true) } }
            self.readoutTick()
            self.sideTick += 1
            if self.sideTick % 2 == 0 { self.updateSideView() }
        }
    }

    /// Outlines of the areas saved for offline use and the installed region packs.
    func offlineJson() -> String {
        var s = [Double](), w = [Double](), n = [Double](), e = [Double](), names = [String]()
        for p in MLNOfflineStorage.shared.packs ?? [] {
            guard let r = p.region as? MLNTilePyramidOfflineRegion, let name = OfflineStore.label(p) else { continue }
            s.append(r.bounds.sw.latitude); w.append(r.bounds.sw.longitude); n.append(r.bounds.ne.latitude); e.append(r.bounds.ne.longitude)
            names.append(name)
        }
        for p in PackStore.shared.installed {
            s.append(p.box.south); w.append(p.box.west); n.append(p.box.north); e.append(p.box.east); names.append(p.name)
        }
        return ConvergenceMap.shared.offlineJson(south: s.map { KotlinDouble(value: $0) }, west: w.map { KotlinDouble(value: $0) },
                                                 north: n.map { KotlinDouble(value: $0) }, east: e.map { KotlinDouble(value: $0) }, names: names)
    }

    // MARK: - Air traffic straight from the networks (shared DirectTraffic), when the server has none

    private var directAskMs: Int64 = 0
    /** At most every 15 s; found aircraft go on the map like the server's. Main thread. */
    func directTraffic(lat: Double, lon: Double) {
        let now = nowMs()
        guard now - directAskMs >= DirectTraffic.shared.EVERY_MS else { return }
        directAskMs = now
        let urls = DirectTraffic.shared.urls(lat: lat, lon: lon).compactMap { URL(string: $0) }
        var lists: [[Traffic]] = []
        let group = DispatchGroup(), lock = NSLock()
        for u in urls {
            group.enter()
            var req = URLRequest(url: u, timeoutInterval: 8)
            req.setValue("SkyNav-app (paragliding; skynav.support@gmail.com)", forHTTPHeaderField: "User-Agent")
            URLSession.shared.dataTask(with: req) { data, resp, _ in
                defer { group.leave() }
                guard (resp as? HTTPURLResponse)?.statusCode == 200, let data, let text = String(data: data, encoding: .utf8),
                      let l = DirectTraffic.shared.parse(text: text, nowS: nowMs() / 1000) else { return }
                lock.lock(); lists.append(l); lock.unlock()
            }.resume()
        }
        group.notify(queue: .main) { [weak self] in
            guard let self else { return }
            let list = DirectTraffic.shared.merge(lists: lists, lat: lat, lon: lon)
            guard !list.isEmpty else { return }
            self.live.session.directFound(list: list)
            self.live.session.onTraffic?(list)
        }
    }

    // MARK: - Heading (Android's): the phone's compass when slow, the GPS track when flying

    /// The phone's compass (degrees true), nil if it has none. Main thread.
    @Published private(set) var compass: Double?
    private var movedTrack: Double?
    /// The compass is in charge (slower than 3 m/s): the map and the heading line turn as you turn the phone.
    var compassHeading: Bool { compass != nil && data.groundSpeed < 3 && !isDemo }
    /// Where you're heading: compass when slow; standing still the last direction you moved in; else the GPS track.
    var heading: Double {
        if data.groundSpeed >= 1.5 { movedTrack = data.track }
        if compassHeading, let c = compass { return c }
        return data.groundSpeed < 1.5 ? (movedTrack ?? 0) : data.track
    }

    private func startOpen(_ st: TaskState) -> KotlinBoolean? {
        guard let t = task, t.sssIndex >= 0, !st.started else { return nil }
        return t.startWindowOpen(nowSecUtc: TaskClock.shared.secOfDay())
    }
    private func startOpenKey(_ st: TaskState) -> Int {
        guard task != nil else { return -1 }
        let o = startOpen(st)
        return taskVersion * 10 + (o == nil ? 0 : (o!.boolValue ? 2 : 1))
    }

    // MARK: - RealTime Flight Simulator (as Android's FlightService demo)

    /// The simulator is running (main thread), and its fast forward (1×, 4×, 16×).
    @Published private(set) var isDemo = false
    @Published private(set) var demoSpeedShown = 1
    // flight-queue state
    private var demo: DemoFlight?
    private var demoSpeed = 1, demoTicks = 0
    private var demoBaseMs: Int64 = 0, demoSimMs: Int64 = 0
    private var beforeDemo: FlightData?
    private var demoTimer: DispatchSourceTimer?
    private var demoTrafficMs: Int64 = 0

    func startDemo() {
        guard !isDemo, data.phase != FlightPhase.flying else { return }   // never replace a real flight
        location.stop(); baro.stop(); motion.stop()
        let t = task, pilots = settings.demoPilots
        isDemo = true; demoSpeedShown = 1
        livePilots = []; liveThermals = []; pilotsVersion += 1; thermalsVersion += 1
        track.clear()
        flightQueue.async {
            let d = self.computer.data
            self.beforeDemo = d
            let df = DemoFlight(task: t, hereLat: d.hasFix ? KotlinDouble(value: d.lat) : nil, hereLon: d.hasFix ? KotlinDouble(value: d.lon) : nil,
                                hereAlt: d.hasFix ? KotlinDouble(value: d.altitude) : nil, ground: self.computer.ground, pilots: Int32(pilots))
            self.demo = df
            self.computer.restartVario()   // its pressure is for its own height: no huge climb from the jump
            self.demoSpeed = 1; self.demoSimMs = 0; self.demoTicks = 0
            self.demoBaseMs = df.baseMs(task: t, nowMs: nowMs())
            TaskClock.shared.offsetMs = self.demoBaseMs - nowMs()
            self.computer.taskNavigator = t.map { TaskNavigator(task: $0) }   // the task from the beginning
            let first = df.sim.step(dt: 0.1)
            self.handleFix(df.fix(st: first, timeMs: self.demoBaseMs))
            self.computer.forceTakeoff(nowMs: self.demoBaseMs)
            let timer = DispatchSource.makeTimerSource(queue: self.flightQueue)
            timer.schedule(deadline: .now() + .milliseconds(100), repeating: .milliseconds(100))
            timer.setEventHandler { [weak self] in self?.demoTick() }
            self.demoTimer = timer
            timer.resume()
        }
    }

    /// In steps of 0.1 simulated seconds, a fix each simulated second; fast forward only between thermals.
    private func demoTick() {
        guard let df = demo else { return }
        let n = df.sim.isCircling ? 1 : max(demoSpeed, 1)
        for _ in 0..<n {
            guard demo != nil else { return }
            let st = df.sim.step(dt: 0.1)
            demoSimMs += 100
            let now = demoBaseMs + demoSimMs
            feedPressure(df.pressure(altitude: st.altitude), now)
            demoTicks += 1
            if demoTicks % 10 == 0 {
                handleFix(df.fix(st: st, timeMs: now))
                df.stepPilots(nowMs: now)
                let p = df.pilots(), th = df.liveThermals(nowMs: now)
                DispatchQueue.main.async { self.livePilots = p; self.pilotsVersion += 1; self.liveThermals = th; self.thermalsVersion += 1 }
                if df.hasTestPlane { let list = df.withTestPlane(list: trafficNow, d: computer.data); setDemoTraffic(list) }
            }
        }
        demoTraffic()
        if demoSpeed <= 1 { df.sim.glideAhead(dt: 0.3) }   // long glides 4× faster (no height lost for the extra part)
    }

    private func setDemoTraffic(_ list: [Traffic]) {
        trafficNow = list
        DispatchQueue.main.async { self.traffic = list; self.trafficVersion += 1 }
    }

    /// With Layers → Air traffic on: real aircraft near the simulated glider every 10 s (the position isn't stored).
    private func demoTraffic() {
        let now = nowMs()
        guard now - demoTrafficMs >= 10_000 else { return }
        demoTrafficMs = now
        let d = computer.data
        guard settings.layer(.traffic), d.hasFix,
              let url = URL(string: String(format: "%@/api/traffic?lat=%.4f&lon=%.4f", settings.liveServer.trimmingCharacters(in: CharacterSet(charactersIn: "/ ")), d.lat, d.lon)) else { return }
        URLSession.shared.dataTask(with: url) { data, _, _ in
            guard let data, let text = String(data: data, encoding: .utf8),
                  let list = LiveSession.companion.parseTrafficText(text: text, nowS: nowMs() / 1000) else { return }
            self.flightQueue.async {
                guard let df = self.demo else { return }
                self.setDemoTraffic(df.withTestPlane(list: list, d: self.computer.data))
            }
        }.resume()
    }

    /// ⏩: 1× → 4× → 16× → 1×.
    func demoFaster() {
        let next = demoSpeedShown == 1 ? 4 : (demoSpeedShown == 4 ? 16 : 1)
        demoSpeedShown = next
        flightQueue.async { self.demoSpeed = next }
    }

    /// ✈ test: the next test aircraft for the conflict warning.
    func demoTestPlane() {
        flightQueue.async {
            guard let df = self.demo, self.computer.data.hasFix else { return }
            let msg = df.spawnTestPlane(d: self.computer.data)
            self.setDemoTraffic(df.withTestPlane(list: self.trafficNow, d: self.computer.data))
            DispatchQueue.main.async { self.status = msg }
        }
    }

    /// Back from the simulator: where you really were, the task from the beginning, the real sensors again.
    func stopDemo() {
        guard isDemo else { return }
        let t = task
        flightQueue.async {
            self.demoTimer?.cancel(); self.demoTimer = nil
            self.demo = nil
            TaskClock.shared.offsetMs = 0
            self.trafficNow = []
            self.computer.resetForNextFlight()
            self.computer.backFromDemo(before: self.beforeDemo); self.beforeDemo = nil
            self.computer.restartVario()
            self.computer.taskNavigator = t.map { TaskNavigator(task: $0) }
            self.publish(force: true)
            DispatchQueue.main.async {
                self.isDemo = false; self.track.clear()
                self.livePilots = []; self.liveThermals = []; self.traffic = []; self.conflict = nil; self.trafficNear = nil
                self.pilotsVersion += 1; self.thermalsVersion += 1; self.trafficVersion += 1
                self.audio.tone.vario = 0
                self.location.start()
                self.baroAvailable = self.baro.start { [weak self] hPa, timeMs in
                    guard let self else { return }
                    self.flightQueue.async { if timeMs - self.lastExternalMs < 2000 { return }; self.feedPressure(hPa, timeMs) }
                }
                self.motion.start { [weak self] up, timeMs in
                    guard let self else { return }
                    self.flightQueue.async { if timeMs - self.lastExternalMs < 2000 { return }; self.updateSound(self.computer.onAccel(a: up, timeMs: timeMs)) }
                }
            }
        }
    }

    /// ☰ → Exit SkyNav, or Settings → GPS & altitude → Turn off GPS & vario: a flight in progress is saved, then GPS,
    /// vario, sound, Bluetooth and live tracking stop and SkyNav stays off (an iPhone app can't close itself: the screen
    /// says so, with a button to start again). Opening it after swiping it away starts everything again.
    @Published private(set) var isOff = false
    func turnOff() {
        guard started else { return }
        if isDemo { stopDemo() }
        flightQueue.async {
            if self.computer.data.phase == FlightPhase.flying { self.endingByHand = true; self.computer.forceLanded() }   // saves the flight
            self.autoEnd?.cancel(); self.autoEnd = nil
            self.closeIgc()
            DispatchQueue.main.async { self.landingPrompt = false }
        }
        location.stop(); baro.stop(); motion.stop(); audio.stop(); live.stop()
        bluetooth.disconnect(forget: false)
        clock?.invalidate(); clock = nil
        settingsSub = nil
        started = false
        UIApplication.shared.isIdleTimerDisabled = false
        isOff = true
    }
    func turnOn() { isOff = false; start() }

    /// Settings → the parts that use them (main thread).
    private func applySettings() {
        let s = settings
        audio.tone.enabled = s.audioEnabled
        audio.tone.volume = Float(s.audioVolume)
        audio.tone.climbThreshold = s.climbThreshold
        audio.tone.sinkThreshold = s.sinkThreshold
        let cfg = s.liveConfig(appVersion: appVersion(), deviceModel: deviceModel())
        let ground = varioOnGround
        let tc = s.trafficSettings()
        // Display & units: the same names as Android
        SettingsInfo.shared.applyUnits(alt: s.altUnit, speed: s.speedUnit, vario: s.varioUnit, dist: s.distUnit)
        UIApplication.shared.isIdleTimerDisabled = s.keepScreenOn
        Sky.sun = s.sunTheme
        Sky.labelScale = SettingsInfo.shared.textScale(setting: Int32(s.textSize))
        let polar = s.polar(), glideAvg = Int32(s.glideAvgSec), varioAvg = s.varioAvgSec, nettoAvg = Int32(s.nettoAvgSec)
        let avg = Int32(s.avgSec), resp = Int32(s.varioResponse), arr = max(s.arrivalGlide, 2)
        // off (toggle or Layers → Airspace off) = no banner and no sound
        let classes = s.airspaceWarn && s.layer(.airspace) ? Set(s.airspaceClasses) : Set<String>(), airH = s.airspaceHorizontal, airV = s.airspaceVertical
        let ceil = s.ceiling, ceilWarn = s.ceilingWarn
        let trim = polar.trimKmh / 3.6
        let landing = LandingCfg(on: s.layer(.landing), agl: s.landingAreaAgl, trimSpeed: trim,
                                 glide: s.landingGlide >= 2 ? s.landingGlide : trim / polar.trimSink)
        flightQueue.async {
            self.liveConfig = cfg; self.varioOnGroundFlag = ground; self.trafficCfg = tc
            let c = self.computer
            c.polar = polar
            c.glideWindowSec = glideAvg
            c.varioAvgSec = varioAvg
            if c.nettoAvgSec != nettoAvg { c.nettoAvgSec = nettoAvg }
            if c.avgSec != avg { c.avgSec = avg }
            if self.responseLevel != resp { self.responseLevel = resp; c.setResponse(level: resp) }
            c.arrivalGlide = arr
            c.airspaceClasses = classes
            c.airspaceHorizontalMargin = airH
            c.airspaceVerticalMargin = airV
            self.ceilingM = ceil; self.ceilingWarnM = ceilWarn
            self.landingCfg = landing
        }
    }

    // MARK: - sensors (flightQueue)

    /// With a Vector Vario, as Android's: its netto and SkyNav's own estimate side by side every second, for the replay
    /// page's comparison: LSKYNETTO,hhmmss,estimated netto,vario netto,estimated airspeed,TAS,IAS (m/s),estimated
    /// heading,vario heading (°) (empty = none); LSKYWIND,hhmmss,SkyNav's own wind (circles): speed m/s,from °,
    /// the vario's wind (10 s average): speed,from. One pair a second (the IGC writer keeps one fix a second too).
    private var lastNettoSec: Int64 = -1
    private func writeNettoComparison(_ d: FlightData, _ timeMs: Int64) {
        guard let igc, d.netto != nil || d.vvHeading != nil else { return }
        let sec = timeMs / 1000
        guard sec != lastNettoSec else { return }
        lastNettoSec = sec
        let daySec = Int((sec % 86_400 + 86_400) % 86_400)
        let hms = String(format: "%02d%02d%02d", daySec / 3600, daySec / 60 % 60, daySec % 60)
        func v(_ x: KotlinDouble?) -> String { x.map { String(format: "%.2f", $0.doubleValue) } ?? "" }
        func v(_ x: Double?) -> String { x.map { String(format: "%.2f", $0) } ?? "" }
        func a(_ x: KotlinDouble?) -> String { x.map { String(format: "%.0f", $0.doubleValue) } ?? "" }
        func a(_ x: Double?) -> String { x.map { String(format: "%.0f", $0) } ?? "" }
        igc.writeComment(text: "SKYNETTO,\(hms),\(v(d.nettoEst)),\(v(d.netto)),\(v(d.airspeedEst)),\(v(d.airspeed)),\(v(d.ias)),\(a(d.headingEst)),\(a(d.vvHeading))")
        if let vw = d.wind, vw.fromVario {
            let cw = d.windCircles
            igc.writeComment(text: "SKYWIND,\(hms),\(v(cw?.speed)),\(a(cw?.fromDeg)),\(v(vw.speed)),\(a(vw.fromDeg))")
        }
    }

    private func handleFix(_ raw: Fix) {
        computer.onFix(raw: raw)
        igc?.writeFix(fix: computer.enrich(raw: raw))
        let d = computer.data
        writeNettoComparison(d, raw.timeMs)
        if demo == nil { live.onFix(d, config: liveConfig) }   // never send the simulator's made-up positions
        if let idx = d.task.justTagged?.intValue { onTagged(idx, d) }
        updateLanding(d)
        checkTraffic(d)
        checkCeilingAndAirspace(d)
        let flying = d.phase == FlightPhase.flying
        DispatchQueue.main.async {
            ForecastStore.shared.maybeFetch(lat: d.lat, lon: d.lon)
            self.fixCount += 1
            if flying { self.track.add(lat: d.lat, lon: d.lon, climb: d.avgVario) }
        }
        publish(force: true)
    }

    /// Air traffic warnings (shared TrafficWatch, as Android's trafficCheck): alarm, beep and spoken words.
    private func checkTraffic(_ d: FlightData) {
        let r = trafficWatch.check(list: trafficNow, d: d, s: trafficCfg, nowMs: nowMs())
        if r.alarm {
            AlertTones.alarm()                                     // heard with the ringer on silent too
            AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
        } else if r.beep {
            AlertTones.beep()
        }
        let say = r.say
        DispatchQueue.main.async {
            if self.conflict != r.conflict || self.trafficNear != r.near { self.trafficVersion += 1 }
            self.conflict = r.conflict; self.trafficNear = r.near
            if let say { self.voice.say(say) }
        }
    }

    /// Landing zone (Layers → Landing zone), about once a second while low: below Settings → Glide & landing → Landing
    /// zone height, flying, with the terrain known (flightQueue).
    private func updateLanding(_ d: FlightData) {
        let s = landingCfg
        var on = s.on && s.agl > 0 && d.phase == FlightPhase.flying && d.hasFix && (d.agl?.doubleValue ?? .infinity) <= s.agl
        // on a hill (the ground within 500 m rises or falls 100 m or more): no landing zone, as Android's; low there
        // you're soaring the slope or working a thermal off it. Checked every ~50 m of movement.
        if on, let ground = computer.ground {
            let key = "\(Int(d.lat * 2000))/\(Int(d.lon * 2000))"
            if key != landHillsKey {
                landHillsKey = key
                landHills = SideProfile.shared.onHills(ground: ground, lat: d.lat, lon: d.lon, wasHills: landHills,
                                                       radius: 500, relief: 100)?.boolValue ?? false
            }
            if landHills { on = false }
        }
        if !on {
            if landingJson != MapOverlays.shared.EMPTY { landingJson = MapOverlays.shared.EMPTY; DispatchQueue.main.async { self.landingVersion += 1; self.landingShown = false; self.landingSpot = false } }
            return
        }
        let now = nowMs()
        guard now - lastLandingMs >= 1000, let g0 = d.groundElevation?.doubleValue, let ground = computer.ground else { return }
        lastLandingMs = now
        let glide = (d.thermal.circling ? nil : d.glideRatio?.doubleValue).map { KotlinDouble(value: $0) }
        landingJson = MapOverlays.shared.landingJson(lat: d.lat, lon: d.lon, alt: d.altitude, trimSpeed: s.trimSpeed, landingGlide: s.glide,
                                                     wind: d.wind, groundSpeed: d.groundSpeed, track: d.track, glideNow: glide,
                                                     ground: ground, groundHere: g0)
        let spot = landingJson.contains("\"k\":\"spot\"")
        DispatchQueue.main.async { self.landingVersion += 1; self.landingShown = true; if self.landingSpot != spot { self.landingSpot = spot } }
    }
    private struct LandingCfg { var on = false; var agl = 0.0; var trimSpeed = 10.0; var glide = 7.0 }
    private var landingCfg = LandingCfg()
    private var landHills = false, landHillsKey = ""

    /// Altitude ceiling (Competition) and airspace warnings, as Android's FlightService: one beep entering the
    /// warning band or a nearer airspace alert, a repeating alarm while above the ceiling or inside an airspace.
    private func checkCeilingAndAirspace(_ d: FlightData) {
        let now = nowMs()
        // (only in flight; softer sounds than the alarm, Dec 2026)
        if ceilingM > 0 && d.hasFix && d.phase == FlightPhase.flying {
            let margin = ceilingM - d.altitude
            let state = margin < 0 ? 2 : (margin <= ceilingWarnM ? 1 : 0)
            if state > ceilingState || (state == 2 && now - lastCeilingToneMs > 5_000) {
                if state == 2 { AlertTones.double() } else { AlertTones.beep() }
                if state == 2 { AudioServicesPlaySystemSound(kSystemSoundID_Vibrate) }
                lastCeilingToneMs = now
            }
            // above it: spoken too, as for airspace (when it's crossed, then once a minute)
            if state == 2 && (ceilingState < 2 || now - lastCeilingSaidMs > 60_000) {
                let t = "Above the ceiling, \(Fmt.shared.alt(m: -margin)) \(Fmt.shared.altU == "ft" ? "feet" : "metres") over."
                DispatchQueue.main.async { self.voice.say(t) }
                lastCeilingSaidMs = now
            }
            ceilingState = state
        }
        let alert = d.airspaceWarnings.first?.alert
        let ord: Int32 = alert.map { $0.ordinal } ?? -1
        let inside = alert == AirspaceAlert.inside
        let worse = alert != nil && (lastAirspaceAlert < 0 || ord < lastAirspaceAlert)
        // the double beep every 4 s while inside (the voice once a minute)
        if worse || (inside && now - lastAirspaceToneMs > 4_000) {
            if inside { AlertTones.double() } else { AlertTones.beep() }
            lastAirspaceToneMs = now
            // spoken too (system sounds stay silent with the ringer switch off): when it gets worse, once a minute inside
            if worse || now - lastAirspaceSaidMs > 60_000, let w = d.airspaceWarnings.first {
                let t = AirspaceInfo.shared.spoken(w: w)
                DispatchQueue.main.async { self.voice.say(t) }
                lastAirspaceSaidMs = now
            }
        }
        lastAirspaceAlert = ord
    }

    /// Settings → Sound & voice → Play test sound: 10 s from strong sink to strong climb, with your volume and thresholds.
    func playTestSound(done: @escaping () -> Void) {
        let until = nowMs() + 10_500
        flightQueue.async { self.testUntilMs = until }
        let tone = audio.tone
        let wasOn = tone.enabled
        tone.enabled = true
        var i = 0
        Timer.scheduledTimer(withTimeInterval: 0.1, repeats: true) { t in
            tone.vario = -4.0 + 9.0 * Double(i) / 100
            i += 1
            if i > 100 { t.invalidate(); tone.vario = 0; tone.enabled = wasOn && self.settings.audioEnabled; done() }
        }
    }

    /// Settings → GPS & altitude → Calibrate altitude: the known elevation where you stand (metres).
    func setKnownAltitude(_ m: Double) { flightQueue.async { self.computer.setKnownAltitude(meters: m); self.publish(force: true) } }

    private func feedPressure(_ hPa: Double, _ timeMs: Int64) {
        computer.onPressure(hPa: hPa, timeMs: timeMs)
        updateSound(computer.data.vario)
        publish(force: false)
    }

    /// A Bluetooth vario's reading, as Android's FlightService.onExternal.
    private func onExternal(_ r: ExternalReading, _ timeMs: Int64) {
        if r.isAir {
            computer.onExternalAir(r: r, timeMs: timeMs)
            publish(force: true)
            return
        }
        if let p = r.pressureHpa?.doubleValue {
            lastExternalMs = timeMs
            feedPressure(p, timeMs)
        } else if let v = r.vario?.doubleValue, timeMs - lastExternalMs > 2000 {
            computer.onExternalVario(v: v, timeMs: timeMs)
            updateSound(computer.data.vario)
        }
    }

    private func updateSound(_ v: Double) {
        if nowMs() < testUntilMs { return }       // the test sound is playing
        let flying = computer.data.phase == FlightPhase.flying
        audio.tone.vario = (flying || varioOnGroundFlag) ? v : 0.0
    }

    private func publish(force: Bool) {
        let d = computer.data
        let now = nowMs()
        if !force && now - lastPublishMs < 100 { return }   // 10 Hz screen updates are plenty
        lastPublishMs = now
        DispatchQueue.main.async {
            self.data = d
            // the Heading (°) tile shows the same as the heading line (nil until there's a compass or you've moved)
            let h = self.heading
            HeadingLine.shared.deg = (self.compassHeading || d.groundSpeed >= 1.5 || self.movedTrack != nil) ? KotlinDouble(value: h) : nil
        }
    }

    // MARK: - task moments (as Android's FlightService.onTagged)

    /// A turnpoint was tagged (flightQueue): the big banner, beeps and buzz, and the spoken words.
    private func onTagged(_ idx: Int, _ d: FlightData) {
        guard let task = computer.taskNavigator?.task, idx >= 0, idx < task.points.count else { return }
        let kind: TaskEventInfo.Kind = idx == Int(task.goalIndex) ? .goal : (idx == Int(task.sssIndex) ? .started : (idx == Int(task.essIndex) ? .ess : .tagged))
        let goal = kind == .goal
        let ev = TaskEventInfo(kind: kind, name: task.points[idx].waypoint.name,
                               nextName: goal ? nil : d.task.nextName, nextDistance: goal ? nil : d.task.distanceToNext,
                               speedSectionSec: d.task.speedSectionSeconds?.int64Value, atMs: nowMs())
        let words: String? = kind == .started ? "Task started" : (kind == .ess ? "End of speed section"
            : (goal ? "Goal. Task completed" : "\(task.points[idx].waypoint.name) tagged"))
        DispatchQueue.main.async {
            self.taskEvent = ev
            if goal {
                AlertTones.goal()
                UINotificationFeedbackGenerator().notificationOccurred(.success)
            } else {
                AlertTones.tagged()
                UIImpactFeedbackGenerator(style: .heavy).impactOccurred()
            }
            if let w = words, self.settings.announcements, kind != .tagged || self.settings.voiceTagged {
                DispatchQueue.main.asyncAfter(deadline: .now() + (goal ? 2.7 : 0.9)) { self.voice.say(w) }
            }
        }
    }

    // MARK: - flying screen actions (☰ menu, 🔊)

    /// ☰ → Start flight manually / End flight now.
    func startFlightManually() { flightQueue.async { self.computer.forceTakeoff(nowMs: nowMs()); self.publish(force: true) } }
    /// ☰ End flight now: as Android, the same question as after a detected landing (save / still flying / discard).
    func endFlightNow() { flightQueue.async { self.computer.forceLanded(); self.publish(force: true) } }
    /// ✕ on the flight alert: not this aircraft again while it stays within the alert distance.
    func dismissFlight(_ id: String) { flightQueue.async { self.trafficWatch.dismiss(id: id); if self.computer.data.hasFix { self.checkTraffic(self.computer.data) } } }

    /// 🔊: the chosen values read aloud; false when nothing is chosen or none has a value yet.
    @discardableResult func readOut() -> Bool {
        // not again while it's still being read (and a moment after): some Bluetooth headsets and car kits send a
        // play / next of their own when sound starts, which would start it again and again (as on Android)
        if nowMs() < readoutGuardUntil { return true }
        guard let t = Readout.shared.text(names: settings.readoutInsts, d: data, tzOffsetMin: Int32(TimeZone.current.secondsFromGMT() / 60)) else { return false }
        voice.say(t); lastReadoutMs = nowMs()
        readoutGuardUntil = nowMs() + Int64(t.count) * 80 + 2_000
        return true
    }
    private var readoutGuardUntil: Int64 = 0

    /// The side view's profile, worked out off the main thread every 2 s while its layer is on.
    private func updateSideView() {
        guard settings.layer(.sideView) else { if sideView != nil { sideView = nil }; return }
        // the airspace the map shows: none with the Airspace layer off, only the classes ticked
        let shownClasses = Set(settings.airspaceClasses)
        let d = data, air = settings.layer(.airspace) ? airspaceList.filter { shownClasses.contains($0.cls) } : [], glide = max(settings.arrivalGlide, 2), auto = settings.sideViewAuto
        flightQueue.async {
            let r = SideViewData.companion.compute(d: d, airspace: air, ground: self.computer.ground, airGlide: glide)
            DispatchQueue.main.async {
                self.sideView = r
                let gliding = d.phase == FlightPhase.flying && !d.thermal.circling && !d.thermal.thermalling
                let hill = gliding && (r?.hillAhead() ?? false)
                if hill { self.lastHillMs = nowMs() }
                let near = hill || (gliding && nowMs() - self.lastHillMs < 15_000)
                self.sideNeeded = r != nil && (!auto || near)
                if (auto && !near) || d.phase == FlightPhase.landed { if self.sideClosed { self.sideClosed = false } }
            }
        }
    }

    /// Settings → Sound & voice → "Also read out in flight every …" (main, once a second).
    private func readoutTick() {
        let every = settings.readoutEveryMin
        guard every > 0, data.phase == FlightPhase.flying, !settings.readoutInsts.isEmpty else { return }
        if nowMs() - lastReadoutMs >= Int64(every) * 60_000 { readOut(); lastReadoutMs = nowMs() }
    }

    // MARK: - flight recording

    private func phaseChanged(_ phase: FlightPhase, _ d: FlightData) {
        if phase == FlightPhase.flying {
            if demo == nil { openIgc() }      // the simulator's flight isn't recorded
            DispatchQueue.main.async { self.track.clear() }
        } else if phase == FlightPhase.onGround {
            // a false start (a GPS jump, a drive), as Android: the recording is thrown away, nothing saved
            if demo != nil || igc == nil { return }
            discardRecording()
        } else if phase == FlightPhase.landed {
            if demo != nil { return }
            if endingByHand { endingByHand = false; finishLanding(save: true); return }
            // as Android: ask "Has your flight ended?", and save by itself after 2 minutes without an answer
            DispatchQueue.main.async { self.landingPrompt = true }
            autoEnd?.cancel()
            let w = DispatchWorkItem { [weak self] in self?.finishLanding(save: true) }
            autoEnd = w
            flightQueue.asyncAfter(deadline: .now() + 120, execute: w)
        }
    }

    /// "Has your flight ended?" (after a landing was detected): shown until answered or saved after 2 minutes.
    @Published var landingPrompt = false
    private var autoEnd: DispatchWorkItem?
    /// Turning SkyNav off (Exit) in flight: the landing that follows is saved without asking (as Android).
    private var endingByHand = false

    /// The pilot's answer: save the flight, throw it away (not a flight), or still flying.
    func answerLanding(save: Bool? ) {
        flightQueue.async {
            if let save { self.finishLanding(save: save) }
            else {
                self.autoEnd?.cancel(); self.autoEnd = nil
                self.computer.resumeFlying()
                DispatchQueue.main.async { self.landingPrompt = false }
            }
        }
    }

    /// flightQueue: close the recording without saving it: moved to igc/discarded (the last 20 kept, as Android), not in
    /// Tracklogs and not sent anywhere.
    private func discardRecording() {
        guard let w = igc else { return }
        w.close(); igc = nil
        guard let u = igcURL else { return }
        let dir = u.deletingLastPathComponent().appendingPathComponent("discarded", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let dest = dir.appendingPathComponent(u.lastPathComponent)
        if (try? FileManager.default.moveItem(at: u, to: dest)) == nil { try? FileManager.default.removeItem(at: u) }
        let old = ((try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.contentModificationDateKey])) ?? [])
            .sorted { ((try? $0.resourceValues(forKeys: [.contentModificationDateKey]))?.contentModificationDate ?? .distantPast) >
                      ((try? $1.resourceValues(forKeys: [.contentModificationDateKey]))?.contentModificationDate ?? .distantPast) }
        for f in old.dropFirst(20) { try? FileManager.default.removeItem(at: f) }
        DispatchQueue.main.async { self.status = "Recording discarded" }
    }

    /// flightQueue: close the recording (kept or thrown away) and get ready for the next flight.
    private func finishLanding(save: Bool) {
        autoEnd?.cancel(); autoEnd = nil
        if save { closeIgc() } else { discardRecording() }
        computer.resetForNextFlight()
        DispatchQueue.main.async { self.landingPrompt = false; self.track.clear() }
    }

    private func openIgc() {
        guard igc == nil else { return }
        do {
            let dir = try documents("igc")
            let f = DateFormatter()
            f.dateFormat = "yyyy-MM-dd-HHmmss"
            f.timeZone = TimeZone(identifier: "UTC")
            let url = dir.appendingPathComponent(f.string(from: Date()) + ".igc")
            let header = IgcHeader(
                pilot: settings.pilotName.isEmpty ? "Unknown" : settings.pilotName,
                gliderType: settings.gliderType, gliderId: "",
                appVersion: appVersion(), device: deviceModel(),
                hasBarometer: baroAvailable || bluetooth.status == .connected, platform: "iOS"
            )
            // G record with SkyNav's key (from local.properties at build time, as on Android); unsigned without it
            let signer = IgcEcdsaSigner.Companion.shared.fromBase64(b64: Secrets.igcSignKey)
            igc = IgcWriter(out: PlatformIosKt.fileTextSink(path: url.path, append: false), header: header, signer: signer)
            igcURL = url
        } catch {
            DispatchQueue.main.async { self.status = "Can't create the IGC file: \(error.localizedDescription)" }
        }
    }

    private func closeIgc() {
        guard let w = igc else { return }
        w.close()
        igc = nil
        let url = igcURL
        DispatchQueue.main.async { self.lastSavedFlight = url; self.status = "Flight saved" }
        // Flight archive on: the flight's own IGC file goes to the server (My flights, Air buddies)
        if settings.flightArchive != "off" { _Concurrency.Task { _ = await ArchiveClient.sendAll() } }
        // in a comp: the track goes to the organiser after landing (Settings → Competition)
        let code = CompClient.clean(settings.compCode)
        if code.count == 6 && settings.compAutoSend, let u = url {
            _Concurrency.Task {
                let m: String
                do { m = try await CompClient.send(code, u) } catch { m = "Not sent to the comp: \(error.localizedDescription)" }
                await MainActor.run { self.status = m }
            }
        }
    }

    // MARK: - navigation (main)

    func goTo(_ w: Waypoint?, keepFollow: Bool = false) {
        if !keepFollow { followBuddy = nil }
        goToPoint = w; goToVersion += 1
        flightQueue.async { self.computer.goTo = w }
    }

    /// Skips the current target (or on to point [to]) by hand, as Android's TaskSkip.
    func skip(to: Int?) {
        flightQueue.async {
            _ = self.computer.taskNavigator?.skip(nowMs: nowMs(), to: to.map { KotlinInt(value: Int32($0)) })
            self.computer.refreshTask(); self.publish(force: true)
        }
    }

    func back() {
        flightQueue.async { _ = self.computer.taskNavigator?.back(); self.computer.refreshTask(); self.publish(force: true) }
    }

    func setTask(_ t: SkyTask?, save: Bool = true) {
        task = t; taskVersion += 1
        flightQueue.async {
            self.computer.taskNavigator = t.map { TaskNavigator(task: $0) }
            self.computer.refreshTask(); self.publish(force: true)
        }
        if save, let t { try? Xctsk.shared.write(task: t).write(to: navFile("task.xctsk"), atomically: true, encoding: .utf8) }
        if save, t == nil { try? FileManager.default.removeItem(at: navFile("task.xctsk")) }
    }

    // MARK: - files (tasks, waypoints, airspace)

    /// "Open in SkyNav" from Files / WhatsApp, or the file picker.
    func importFile(_ url: URL) {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let text: String
        if let t = try? String(contentsOf: url, encoding: .utf8) { text = t }
        else if let t = try? String(contentsOf: url, encoding: .isoLatin1) { text = t }   // older .cup / .wpt files
        else { status = "Can't read \(url.lastPathComponent)"; return }
        status = importText(text, name: url.lastPathComponent)
    }

    /// A task QR code (XCTSK: / XCTSKZ:), from the scanner.
    func importQr(_ text: String) {
        guard let t = NavFiles.shared.qrTask(text: text) else { status = "Not a task QR code"; return }
        setTask(t); TaskLibrary.save(t, name: TaskLibrary.autoName("QR task"))
        status = "Task loaded: \(t.points.count) points"
    }

    /// The task as an XCTrack QR string (for the QR screen).
    func taskQr() -> String? { task.flatMap { NavFiles.shared.taskQr(task: $0) } }

    private func importText(_ text: String, name: String) -> String {
        let ext = (name as NSString).pathExtension.lowercased()
        switch ext {
        case "xctsk":
            guard let t = NavFiles.shared.task(text: text) else { return "Can't read the task in \(name)" }
            setTask(t); TaskLibrary.save(t, name: (name as NSString).deletingPathExtension)
            return "Task loaded: \(t.points.count) points"
        case "cup", "wpt", "gpx":
            guard let wps = NavFiles.shared.waypoints(fileName: name, text: text), !wps.isEmpty else { return "No waypoints found in \(name)" }
            // merged into one list; a waypoint with the same name is replaced (as on Android)
            var byName = Dictionary(waypointList.map { ($0.name, $0) }, uniquingKeysWith: { _, b in b })
            for w in wps { byName[w.name] = w }
            waypointList = Array(byName.values).sorted { $0.name < $1.name }
            wptVersion += 1
            try? text.write(to: navFile("waypoints-\(name)"), atomically: true, encoding: .utf8)
            return "\(wps.count) waypoints read"
        default:
            if text.contains("AC ") || text.contains("DP ") {
                guard let air = NavFiles.shared.airspace(text: text) else { return "Can't read the airspace in \(name)" }
                airspaceList = air; airVersion += 1
                AppSettings.shared.setLayer(.airspace, true)   // loading airspace shows it (and so warns) at once
                AppSettings.shared.airspaceSource = ""   // a file of the pilot's: no automatic India updates over it (the India download sets it back)
                flightQueue.async { self.computer.airspace = air }
                try? text.write(to: navFile("airspace.txt"), atomically: true, encoding: .utf8)
                return "\(air.count) airspaces loaded"
            }
            return "Unknown file: \(name)"
        }
    }

    /// Task screen → India airspace: the official eAIP (Airports Authority of India), converted every week on the
    /// SkyNav server; replaces the airspace loaded now, and is then kept up to date by itself ([autoUpdateIndiaAirspace]).
    @MainActor func downloadIndiaAirspace() async -> String {
        guard let url = URL(string: "https://skynav.co.in/airspace/india.txt") else { return "" }
        do {
            let (data, resp) = try await URLSession.shared.data(from: url)
            guard (resp as? HTTPURLResponse)?.statusCode == 200, let text = String(data: data, encoding: .utf8) else {
                return "Couldn't download the India airspace: server answered \((resp as? HTTPURLResponse)?.statusCode ?? 0)"
            }
            let r = importText(text, name: "india.txt")
            guard r.hasSuffix("airspaces loaded") else { return r }
            let ed = text.range(of: #"effective \d{4}-\d{2}-\d{2}"#, options: .regularExpression).map { String(text[$0].dropFirst(10)) } ?? ""
            AppSettings.shared.airspaceSource = "india"; AppSettings.shared.airspaceEdition = ed
            return "India airspace loaded: " + r.replacingOccurrences(of: " airspaces loaded", with: " areas") + (ed.isEmpty ? "" : " (eAIP of \(ed))")
        } catch {
            return "Couldn't download the India airspace: no connection"
        }
    }

    /// On opening SkyNav: a newer eAIP edition replaces the India airspace, only if that's what's loaded (not a file of
    /// the pilot's), not in flight, at most once a day; it asks the server for the edition first (a few bytes).
    @MainActor func autoUpdateIndiaAirspace() async {
        let s = AppSettings.shared
        guard s.airspaceSource == "india", data.phase != FlightPhase.flying else { return }
        let f = DateFormatter(); f.dateFormat = "yyyy-MM-dd"; let today = f.string(from: Date())
        guard s.airspaceChecked != today, let url = URL(string: "https://skynav.co.in/airspace/india-edition"),
              let got = try? await URLSession.shared.data(from: url), (got.1 as? HTTPURLResponse)?.statusCode == 200,
              let j = try? JSONSerialization.jsonObject(with: got.0) as? [String: Any], let ed = j["effective"] as? String else { return }
        s.airspaceChecked = today
        guard ed != s.airspaceEdition else { return }
        let msg = await downloadIndiaAirspace()
        if msg.hasPrefix("India airspace loaded") { status = "India airspace updated to the eAIP of \(ed)" }
    }

    /// Task screen → Clear waypoints / airspace.
    func clearWaypoints() {
        waypointList = []; wptVersion += 1
        for f in (try? FileManager.default.contentsOfDirectory(at: navFile("x").deletingLastPathComponent(), includingPropertiesForKeys: nil)) ?? []
            where f.lastPathComponent.hasPrefix("waypoints-") { try? FileManager.default.removeItem(at: f) }
    }
    func clearAirspace() {
        airspaceList = []; airVersion += 1
        flightQueue.async { self.computer.airspace = [] }
        try? FileManager.default.removeItem(at: navFile("airspace.txt"))
        AppSettings.shared.airspaceSource = ""
    }
    /// Task screen → XContest task code: the task the organiser published under that code.
    func downloadTaskCode(_ code: String) async -> String {
        let clean = code.trimmingCharacters(in: .whitespaces).filter { $0.isLetter || $0.isNumber || $0 == "-" || $0 == "_" }
        guard !clean.isEmpty, let url = URL(string: "https://tools.xcontest.org/api/xctsk/load/\(clean)") else { return "Enter a task code." }
        do {
            let (data, resp) = try await URLSession.shared.data(from: url)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            if code == 404 { return "No task found for code \"\(clean)\" (codes expire after a while)." }
            guard code == 200, let text = String(data: data, encoding: .utf8), let t = NavFiles.shared.task(text: text) ?? NavFiles.shared.qrTask(text: text)
            else { return "XContest answered \(code). Try again." }
            await MainActor.run { self.setTask(t); TaskLibrary.save(t, name: "XContest \(clean)") }
            return "Task loaded: \(t.points.count) points"
        } catch { return "No connection: \(error.localizedDescription)" }
    }

    /// Task, waypoints and airspace from the last session.
    private func loadNavFiles() {
        guard let dir = try? documents("nav"), let files = try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil) else { return }
        for f in files.sorted(by: { $0.lastPathComponent < $1.lastPathComponent }) {
            guard let text = try? String(contentsOf: f, encoding: .utf8) else { continue }
            let name = f.lastPathComponent
            if name == "task.xctsk" { if let t = NavFiles.shared.task(text: text) { setTask(t, save: false) } }
            else if name.hasPrefix("waypoints-") { _ = importText(text, name: String(name.dropFirst("waypoints-".count))) }
            else if name == "airspace.txt" { _ = importText(text, name: name) }
        }
        status = ""
    }

    private func navFile(_ name: String) -> URL { ((try? documents("nav")) ?? FileManager.default.temporaryDirectory).appendingPathComponent(name) }

    private func documents(_ sub: String) throws -> URL {
        let dir = try FileManager.default.url(for: .documentDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
            .appendingPathComponent(sub, isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    // MARK: - map overlays (main)

    /// Each overlay source with its version and how to make its GeoJSON (only called when the version changed).
    func overlays() -> [(String, Int, () -> String)] {
        let m = MapOverlays.shared
        let d = data
        let st = d.task
        // airspace and waypoints are drawn within 150 / 100 km: redrawn after moving ~20 km
        let area = d.hasFix ? Int((d.lat * 5).rounded()) * 10_000 + Int((d.lon * 5).rounded()) : 0
        let lat = d.lat, lon = d.lon
        // airspace: around what the map shows (the pilot, or where it was panned to), only the classes that warn
        let vc = viewCentre ?? (d.hasFix ? (d.lat, d.lon) : nil)
        let airArea = vc.map { Int(($0.0 * 5).rounded()) * 10_000 + Int(($0.1 * 5).rounded()) } ?? 0
        let classes = AppSettings.shared.airspaceClasses
        let airClassKey = Set(classes).sorted().joined().hashValue % 1000
        let airClasses = Set(classes)
        var out: [(String, Int, () -> String)] = [
            (m.SRC_TRACK, Int(track.size), { self.track.json() }),
            (m.SRC_AIR, airVersion * 1_000_003 + airArea * 1000 + airClassKey, {
                vc.map { m.airspaceJson(list: self.airspaceList, lat: $0.0, lon: $0.1, radiusM: 150_000, classes: airClasses) }
                    ?? m.airspaceJson(list: self.airspaceList, lat: 0, lon: 0, radiusM: 1e9, classes: airClasses) }),
            (m.SRC_WPT, wptVersion * 1_000_003 + area, { m.waypointsJson(list: self.waypointList, lat: lat, lon: lon, radiusM: 100_000) }),
            (m.SRC_CYL, taskVersion * 100_000 + Int(st.nextIndex) * 100 + (st.active ? 10 : 0) + (st.goalReached ? 5 : 0) + st.skipped.count,
                { m.cylindersJson(task: self.task, state: st) }),
            (m.SRC_ROUTE, taskVersion * 1000 + Int(st.nextIndex) + (st.active ? 500 : 0),
                { m.routeJson(task: self.task, ahead: st.active ? st.route : nil) }),
            (m.SRC_NEXT, st.active ? fixCount : -1,
                { m.nextLegJson(state: st, lat: d.hasFix ? KotlinDouble(value: lat) : nil, lon: d.hasFix ? KotlinDouble(value: lon) : nil) }),
            (m.SRC_FAI, d.fai.active ? fixCount / 5 : -1, { m.faiJson(f: d.fai) }),
            // start cylinder until you've started: red "CLOSED" before the start gate and after the deadline, green "OPEN" in between
            (m.SRC_START, startOpenKey(st), { m.startJson(task: self.task, open: self.startOpen(st)) }),
            (m.SRC_PILOTS, pilotsVersion * 100_000 + (settings.buddyOnlyChosen ? 1 : 0) + (settings.buddyShowAlt ? 2 : 0) + (settings.buddyShowVario ? 4 : 0) + settings.buddyChosen.count * 64, {
                // only the ticked ones when that is chosen (the one you're going to always shows); code, height, climb as chosen
                let s = self.settings
                let chosen = Set(s.buddyChosen)
                return m.pilotsJson(list: self.livePilots.filter { !s.buddyOnlyChosen || chosen.contains($0.id) || $0.id == self.followBuddy }.map { p in
                    MapOverlays.PilotDot(id: p.id, label: ([p.mapName] + (s.buddyShowAlt ? [Fmt.shared.alt(m: Double(p.alt))] : []) + (s.buddyShowVario ? [Fmt.shared.vario(v: p.vario)] : [])).joined(separator: " "),
                                         lat: p.lat, lon: p.lon, ageS: Int32(clamping: p.ageS)) }) }),
            (m.SRC_GOTO, goToPoint == nil ? -1 : goToVersion * 1_000_003 + fixCount, {
                guard let g = self.goToPoint else { return m.EMPTY }
                return m.gotoJson(name: g.name, lat: g.lat, lon: g.lon, fromLat: lat, fromLon: lon, hasFix: d.hasFix) }),
        ]
        // live thermals, drawn where the core is at your height (the column leans with the wind), as on Android
        let alt = d.altitude, wind = d.wind
        out.append((m.SRC_LIVE_TH, thermalsVersion * 100_000 + (d.hasFix ? Int(alt / 25) : -1), {
            d.hasFix ? m.liveThermalsJsonAtHeight(list: self.liveThermals, ground: self.terrain.cache, wind: wind, myAlt: alt)
                     : m.liveThermalsJson(list: self.liveThermals, at: nil)
        }))
        out.append((m.SRC_OTHERS, othersVersion, { m.othersJson(list: self.otherPilots.map { p in
            MapOverlays.PilotDot(id: p.id, label: [p.typeCode.isEmpty ? "PG" : p.typeCode, Fmt.shared.alt(m: Double(p.alt))].joined(separator: " "),
                                 lat: p.lat, lon: p.lon, ageS: Int32(clamping: p.ageS)) }) }))
        out.append((m.SRC_REACH, landingVersion, { self.landingJson }))
        // Convergence: the forecast grid (redrawn every 5 minutes) and where measured winds meet
        let s = settings
        let conv = s.layer(.convergence)
        let cm = ConvergenceMap.shared
        out.append((m.SRC_CONV_FC, conv ? ConvergenceStore.shared.version * 1000 + Int(nowMs() / 300_000) % 1000 + (s.convCalmAll ? 500_000 : 0) : -1, {
            guard conv, let g = ConvergenceStore.shared.grid else { return m.EMPTY }
            return g.json(nowMs: nowMs(), calmAll: s.convCalmAll)
        }))
        out.append((m.SRC_CONV, conv ? thermalsVersion * 10_000 + fixCount / 10 : -1, {
            conv ? cm.pilotLinesJson(d: d, thermals: self.liveThermals, ground: self.terrain.cache) : m.EMPTY
        }))
        // Thermal triggers: where each live thermal starts on the ground (simple and / or height by height)
        let mode = s.layer(.liveThermals) ? s.triggerMode : ""
        let trigV = thermalsVersion * 100_000 + (d.hasFix ? Int(alt / 25) : -1)
        out.append((m.SRC_TRIG, mode == "simple" || mode == "both" ? trigV : -1, {
            (mode == "simple" || mode == "both") ? cm.triggersJson(list: self.liveThermals, d: d, ground: self.terrain.cache, byHeight: false, forecast: nil, nowMs: nowMs()) : m.EMPTY
        }))
        out.append((m.SRC_TRIG2, mode == "height" || mode == "both" ? trigV : -1, {
            (mode == "height" || mode == "both") ? cm.triggersJson(list: self.liveThermals, d: d, ground: self.terrain.cache, byHeight: true,
                                                               forecast: ForecastStore.shared.current, nowMs: nowMs()) : m.EMPTY
        }))
        // Offline areas: the areas saved on this iPhone and the region packs
        out.append((m.SRC_OFFLINE, s.layer(.offline) ? (MLNOfflineStorage.shared.packs?.count ?? 0) * 100 + PackStore.shared.installed.count : -1, { s.layer(.offline) ? self.offlineJson() : m.EMPTY }))
        // air traffic, the flight alert line and the conflict zone
        out.append((m.SRC_TRAFFIC, trafficVersion * 1000 + fixCount % 1000, { m.trafficJson(list: self.traffic, lat: lat, lon: lon, alt: alt) }))
        out.append((m.SRC_TRAFFIC_LINE, trafficVersion * 1000 + fixCount % 1000, { m.trafficLineJson(near: self.trafficNear, lat: lat, lon: lon, hasFix: d.hasFix) }))
        out.append((m.SRC_CONFLICT, conflict == nil ? -1 : trafficVersion * 1000 + fixCount % 1000, {
            m.conflictJsonNow(c: self.conflict, latest: self.traffic, lat: lat, lon: lon, hasFix: d.hasFix)
        }))
        if d.phase == FlightPhase.flying, let tl = d.takeoffLat?.doubleValue, let to = d.takeoffLon?.doubleValue, d.distanceFromTakeoff > 300 {
            let ok = (d.takeoffArrival?.doubleValue ?? -1) > 0
            out.append((m.SRC_HOME, fixCount, { m.homeJson(toLat: tl, toLon: to, lat: lat, lon: lon, reachable: ok) }))
        } else {
            out.append((m.SRC_HOME, -1, { m.EMPTY }))
        }
        return out
    }
}

/// Wall clock in milliseconds since 1970 (what the shared code expects).
/// A task moment for the banner (Android's service.TaskEvent).
struct TaskEventInfo: Equatable {
    enum Kind { case tagged, started, ess, goal }
    let kind: Kind
    let name: String
    let nextName: String?
    let nextDistance: Double?
    let speedSectionSec: Int64?
    let atMs: Int64
}

func nowMs() -> Int64 { Int64(Date().timeIntervalSince1970 * 1000) }

func appVersion() -> String { Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.1" }

func deviceModel() -> String {
    var sys = utsname()
    uname(&sys)
    let model = withUnsafeBytes(of: &sys.machine) { buf in
        String(decoding: buf.prefix(while: { $0 != 0 }), as: UTF8.self)
    }
    return "Apple \(model)"   // e.g. "Apple iPhone15,3"
}
