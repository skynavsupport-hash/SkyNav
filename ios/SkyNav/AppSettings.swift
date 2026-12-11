import Foundation
import Security
import SkyNavCore

/// The iPhone app's settings (UserDefaults; the LiveTrack24 password in the Keychain). Same meanings as Android's
/// Settings screen.
final class AppSettings: ObservableObject {
    static let shared = AppSettings()
    private let d = UserDefaults.standard

    // Pilot
    @Published var pilotName: String { didSet { d.set(pilotName, forKey: "pilotName") } }
    @Published var gliderType: String { didSet { d.set(gliderType, forKey: "gliderType") } }
    /// Up to 3 letters shown next to you on other pilots' maps (blank: first letters of your name).
    @Published var mapName: String { didSet { d.set(mapName, forKey: "mapName") } }

    // Map
    @Published var mapType: MapType { didSet { d.set(mapType.rawValue, forKey: "mapType") } }
    @Published var northUp: Bool { didSet { d.set(northUp, forKey: "northUp") } }
    @Published var maptilerKey: String { didSet { d.set(maptilerKey, forKey: "maptilerKey") } }

    // Live tracking
    @Published var liveServer: String { didSet { d.set(liveServer, forKey: "liveServer") } }
    @Published var shareLive: Bool { didSet { d.set(shareLive, forKey: "shareLive") } }
    @Published var showNearby: Bool { didSet { d.set(showNearby, forKey: "showNearby") } }
    @Published var publicMap: Bool { didSet { d.set(publicMap, forKey: "publicMap") } }
    @Published var skylinesEnabled: Bool { didSet { d.set(skylinesEnabled, forKey: "skylinesEnabled") } }
    @Published var skylinesKey: String { didSet { d.set(skylinesKey, forKey: "skylinesKey") } }
    @Published var lt24Enabled: Bool { didSet { d.set(lt24Enabled, forKey: "lt24Enabled") } }
    @Published var lt24User: String { didSet { d.set(lt24User, forKey: "lt24User") } }
    @Published var lt24Pass: String { didSet { Keychain.set(lt24Pass, for: "lt24Pass") } }
    /// 0 public, 1 private, 2 friends (fixed per LiveTrack24 session).
    @Published var lt24Privacy: Int { didSet { d.set(lt24Privacy, forKey: "lt24Privacy") } }

    // Sound and voice
    @Published var audioEnabled: Bool { didSet { d.set(audioEnabled, forKey: "audioEnabled") } }
    @Published var audioVolume: Double { didSet { d.set(audioVolume, forKey: "audioVolume") } }
    @Published var climbThreshold: Double { didSet { d.set(climbThreshold, forKey: "climbThreshold") } }
    @Published var sinkThreshold: Double { didSet { d.set(sinkThreshold, forKey: "sinkThreshold") } }
    /// Spoken task announcements (turnpoint tagged, start open, goal).
    @Published var announcements: Bool { didSet { d.set(announcements, forKey: "announcements") } }
    /// Spoken "TP01 tagged" when a turnpoint is tagged (the banner shows either way).
    @Published var voiceTagged: Bool { didSet { d.set(voiceTagged, forKey: "voiceTagged") } }

    /// Instrument pages (the shared layout text, as Android saves it).
    @Published var pages: String { didSet { d.set(pages, forKey: "pages") } }
    /// Air traffic (ADS-B) on the map and warnings, as Android's Air traffic layer and settings.
    /// Map layers on/off, in the Android app's format (Settings.layersOn), with its defaults.
    @Published var layersOn: String { didSet { d.set(layersOn, forKey: "layersOn") } }
    @Published var trafficRed: Bool { didSet { d.set(trafficRed, forKey: "trafficRed") } }
    @Published var trafficAmber: Bool { didSet { d.set(trafficAmber, forKey: "trafficAmber") } }
    @Published var flightAlert: Bool { didSet { d.set(flightAlert, forKey: "flightAlert") } }
    /// Where the region pack list is (built into the app, as on Android).
    let packsUrl = RegionPacks.shared.DEFAULT_INDEX_URL

    // Bluetooth vario remembered for automatic reconnection
    @Published var btId: String { didSet { d.set(btId, forKey: "btId") } }
    @Published var btName: String { didSet { d.set(btName, forKey: "btName") } }

    /// Random id of this phone for the live server (as Android's deviceId).
    let deviceId: String

    private init() {
        pilotName = d.string(forKey: "pilotName") ?? ""
        gliderType = d.string(forKey: "gliderType") ?? ""
        mapName = d.string(forKey: "mapName") ?? ""
        mapType = MapType(rawValue: d.string(forKey: "mapType") ?? "") ?? .skynav
        northUp = d.bool(forKey: "northUp")
        maptilerKey = d.string(forKey: "maptilerKey") ?? ""
        liveServer = d.string(forKey: "liveServer") ?? "https://skynav.co.in"   // the SkyNav live server, as on Android
        shareLive = d.bool(forKey: "shareLive")
        showNearby = d.object(forKey: "showNearby") as? Bool ?? true
        publicMap = d.bool(forKey: "publicMap")
        skylinesEnabled = d.bool(forKey: "skylinesEnabled")
        skylinesKey = d.string(forKey: "skylinesKey") ?? ""
        lt24Enabled = d.bool(forKey: "lt24Enabled")
        lt24User = d.string(forKey: "lt24User") ?? ""
        lt24Pass = Keychain.get("lt24Pass") ?? ""
        lt24Privacy = d.object(forKey: "lt24Privacy") as? Int ?? 1
        audioEnabled = d.object(forKey: "audioEnabled") as? Bool ?? true
        audioVolume = d.object(forKey: "audioVolume") as? Double ?? 0.8
        climbThreshold = d.object(forKey: "climbThreshold") as? Double ?? 0.1
        sinkThreshold = d.object(forKey: "sinkThreshold") as? Double ?? -2.5
        announcements = d.object(forKey: "announcements") as? Bool ?? true
        voiceTagged = d.object(forKey: "voiceTagged") as? Bool ?? true
        pages = d.string(forKey: "pages") ?? Pages.shared.write(p: Pages.shared.standard())
        layersOn = d.string(forKey: "layersOn") ?? "track,compass,nofai,nobuddies,nooffline,kk7th,nolth"
        trafficRed = d.object(forKey: "trafficRed") as? Bool ?? true
        trafficAmber = d.object(forKey: "trafficAmber") as? Bool ?? true
        flightAlert = d.object(forKey: "flightAlert") as? Bool ?? true
        btId = d.string(forKey: "btId") ?? ""
        btName = d.string(forKey: "btName") ?? ""
        if let id = d.string(forKey: "deviceId") { deviceId = id }
        else { let id = UUID().uuidString.lowercased(); d.set(id, forKey: "deviceId"); deviceId = id }
    }

    /// The live tracking settings for the shared LiveSession.
    func liveConfig(appVersion: String, deviceModel: String) -> LiveConfig {
        LiveConfig(
            server: liveServer, deviceId: deviceId, pilotName: pilotName, mapName: mapName, glider: gliderType,
            shareLive: shareLive, showNearby: showNearby, publicMap: publicMap,
            archive: flightArchive, archiveKey: archiveKey, polarClass: polarClass,
            skylinesEnabled: skylinesEnabled, skylinesKey: skylinesKey,
            lt24Enabled: lt24Enabled, lt24AppKey: Secrets.lt24AppKey, lt24AppSecret: Secrets.lt24AppSecret,
            lt24User: lt24User, lt24Pass: lt24Pass, lt24Privacy: Int32(lt24Privacy),
            appVersion: appVersion, deviceModel: deviceModel,
            tzOffsetMin: Int32(TimeZone.current.secondsFromGMT() / 60),
            wantTraffic: showTraffic,
            wantOthers: layer(.others), othersAll: othersAll
        )
    }

    // MARK: map layers (the same words as Android's LayerVisibility)

    private var layerSet: Set<String> { Set(layersOn.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }) }
    /// Is this layer on? Positive words ("track") or, for layers on by default, negative ones ("nofai").
    func layer(_ l: MapLayer) -> Bool {
        let on = layerSet
        switch l.kind {
        case .positive: return l == .triggers ? (on.contains("lthtrig") || on.contains("lthtrig2")) : on.contains(l.word)
        case .negative: return !on.contains("no" + l.word)
        case .fai: return on.contains("fai") || !on.contains("nofai")
        }
    }
    func setLayer(_ l: MapLayer, _ value: Bool) {
        var on = layerSet
        if l == .triggers { on.remove("lthtrig2") }
        on.remove(l.word); on.remove("no" + l.word)
        switch l.kind {
        case .positive: if value { on.insert(l.word) }
        case .negative, .fai: on.insert(value ? l.word : "no" + l.word)
        }
        layersOn = on.sorted().joined(separator: ",")
    }
    /// Thermal triggers (Layers → Thermal triggers): "simple" (the reporting pilot's wind), "height" (height by height
    /// with the forecast), "both" (to compare), or "" when off; Android's words "lthtrig" and "lthtrig2".
    var triggerMode: String {
        get { let a = layerSet.contains("lthtrig"), b = layerSet.contains("lthtrig2"); return a && b ? "both" : (b ? "height" : (a ? "simple" : "")) }
        set {
            var on = layerSet; on.remove("lthtrig"); on.remove("lthtrig2")
            if newValue == "simple" || newValue == "both" { on.insert("lthtrig") }
            if newValue == "height" || newValue == "both" { on.insert("lthtrig2") }
            layersOn = on.sorted().joined(separator: ",")
        }
    }
    /// Air traffic layer (ADS-B), as Android's "Air traffic" layer.
    var showTraffic: Bool { get { layer(.traffic) } set { setLayer(.traffic, newValue) } }

    /** Air traffic warning settings for the shared TrafficWatch. */
    func trafficSettings() -> TrafficWatch.Settings {
        TrafficWatch.Settings(flightAlert: flightAlert, flightAlertKm: Int32(flightAlertKm), red: trafficRed, amber: trafficAmber,
                              redM: Double(trafficRedM), amberM: Double(trafficAmberM))
    }

    // MARK: the rest of Android's settings, under Android's own names and defaults (Settings.kt)

    private func rd<T>(_ k: String, _ def: T) -> T { d.object(forKey: k) as? T ?? def }
    private func put(_ k: String, _ v: Any) { objectWillChange.send(); d.set(v, forKey: k) }

    // Pilot & wing
    var polarClass: String { get { rd("polarClass", "B") } set { put("polarClass", newValue) } }
    var polarWing: String { get { rd("polarWing", "") } set { put("polarWing", newValue) } }
    var polarTrimKmh: Double { get { rd("polarTrimKmh", 0.0) } set { put("polarTrimKmh", newValue) } }
    var polarTrimSink: Double { get { rd("polarTrimSink", 0.0) } set { put("polarTrimSink", newValue) } }
    var polarFullKmh: Double { get { rd("polarFullKmh", 0.0) } set { put("polarFullKmh", newValue) } }
    var polarFullSink: Double { get { rd("polarFullSink", 0.0) } set { put("polarFullSink", newValue) } }
    func polar() -> Polar { SettingsInfo.shared.polar(cls: polarClass, wing: polarWing, trimKmh: polarTrimKmh, trimSink: polarTrimSink, fullKmh: polarFullKmh, fullSink: polarFullSink) }

    // Air traffic
    var flightAlertKm: Int { get { rd("flightAlertKm", 5) } set { put("flightAlertKm", newValue) } }
    var trafficRedM: Int { get { rd("trafficRedM", 500) } set { put("trafficRedM", newValue) } }
    var trafficAmberM: Int { get { rd("trafficAmberM", 1000) } set { put("trafficAmberM", newValue) } }

    // Airspace warnings
    /// Full screen while flying (off by default): no status bar, the home bar fades, map and tiles to the very edges.
    var fullScreen: Bool { get { rd("fullScreen", false) } set { put("fullScreen", newValue) } }
    /// Where the loaded airspace came from: "india" (the India download, kept up to date by itself) or "" (a file),
    /// the effective date of the India eAIP edition loaded, and the day it was last checked for a newer one.
    var airspaceSource: String { get { rd("airSrc", "") } set { put("airSrc", newValue) } }
    var airspaceEdition: String { get { rd("airEd", "") } set { put("airEd", newValue) } }
    var airspaceChecked: String { get { rd("airChk", "") } set { put("airChk", newValue) } }
    /// Airspace warnings (banner and sound) at all; they also stay quiet while Layers → Airspace is off.
    var airspaceWarn: Bool { get { rd("airWarn", false) } set { put("airWarn", newValue) } }
    var airspaceClasses: [String] { get { rd("airClasses", SettingsInfo.shared.defaultAirspaceClasses()) } set { put("airClasses", newValue) } }
    var airspaceHorizontal: Double { get { rd("airH", 500.0) } set { put("airH", newValue) } }
    var airspaceVertical: Double { get { rd("airV", 100.0) } set { put("airV", newValue) } }

    // Calls & notifications (iPhone: a Focus does it)
    var quietFlight: Bool { get { rd("quietFlight", false) } set { put("quietFlight", newValue) } }

    // Competition
    var ceiling: Double { get { rd("ceiling", 0.0) } set { put("ceiling", newValue) } }
    var ceilingWarn: Double { get { rd("ceilingWarn", 100.0) } set { put("ceilingWarn", newValue) } }
    var compCode: String { get { rd("compCode", "") } set { put("compCode", newValue) } }
    var compAutoSend: Bool { get { rd("compAutoSend", true) } set { put("compAutoSend", newValue) } }
    var startWindowMin: Int { get { rd("startWindow", 2) } set { put("startWindow", newValue) } }

    // Display & units
    var keepScreenOn: Bool { get { rd("screenOn", true) } set { put("screenOn", newValue) } }
    var landSplit: Bool { get { rd("landSplit", false) } set { put("landSplit", newValue) } }
    var textSize: Int { get { rd("textSize", 1) } set { put("textSize", newValue) } }
    var varioAvgSec: Double { get { rd("varioAvg", 1.0) } set { put("varioAvg", newValue) } }
    var nettoAvgSec: Int { get { rd("nettoAvg", 5) } set { put("nettoAvg", newValue) } }
    var avgSec: Int { get { rd("avgSec", 30) } set { put("avgSec", newValue) } }
    var altUnit: String { get { rd("uAlt", "M") } set { put("uAlt", newValue) } }
    var speedUnit: String { get { rd("uSpeed", "KMH") } set { put("uSpeed", newValue) } }
    var varioUnit: String { get { rd("uVario", "MS") } set { put("uVario", newValue) } }
    var distUnit: String { get { rd("uDist", "KM") } set { put("uDist", newValue) } }
    /// Where banners and alerts were dragged to (Android: mv_<key>_x/y), and Put back.
    func moveX(_ key: String) -> Double { rd("mv_\(key)_x", 0.0) }
    func moveY(_ key: String) -> Double { rd("mv_\(key)_y", 0.0) }
    func setMove(_ key: String, _ x: Double, _ y: Double) { put("mv_\(key)_x", x); put("mv_\(key)_y", y) }
    func resetMoves() {
        for k in d.dictionaryRepresentation().keys where k.hasPrefix("mv_") || k == "sideViewDx" || k == "sideViewDy" { d.removeObject(forKey: k) }
        objectWillChange.send()
    }

    // Flight archive
    var flightArchive: String { get { rd("flightArchive", "off") } set { put("flightArchive", newValue) } }

    /// This phone's private key for the flight archive and signing in on a computer: random, made once, never shown
    /// (kept in the keychain). The phone's id isn't secret: it's in the live link.
    var archiveKey: String {
        if let k = Self.keyCache { return k }
        let (k, status) = Keychain.read("archiveKey")
        if let k, !k.isEmpty { Self.keyCache = k; if d.string(forKey: "archiveKeyCopy") != k { d.set(k, forKey: "archiveKeyCopy") }; return k }
        // a copy in the app's own settings (as Android keeps it): the keychain may be unreadable for a moment
        if let c = d.string(forKey: "archiveKeyCopy"), !c.isEmpty {
            Self.keyCache = c
            if status == errSecItemNotFound { Keychain.set(c, for: "archiveKey") }
            return c
        }
        // never replace a key that exists but can't be read right now (the server would refuse this phone for good)
        guard status == errSecItemNotFound else { return "" }
        let abc = Array("0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ")
        var g = SystemRandomNumberGenerator()
        let n = String((0..<40).map { _ in abc[Int(g.next() % UInt64(abc.count))] })
        Keychain.set(n, for: "archiveKey"); d.set(n, forKey: "archiveKeyCopy"); Self.keyCache = n
        return n
    }
    private static var keyCache: String?

    // Glide & landing
    var glideAvgSec: Int { get { rd("glideAvg", 20) } set { put("glideAvg", newValue) } }
    var arrivalGlide: Double { get { rd("arrGlide", 7.0) } set { put("arrGlide", newValue) } }
    var landingAreaAgl: Double { get { rd("landAgl", 100.0) } set { put("landAgl", newValue) } }
    var landingGlide: Double { get { rd("landGlide", 7.0) } set { put("landGlide", newValue) } }
    var landingSatellite: Bool { get { rd("landSat", false) } set { put("landSat", newValue) } }
    var sideViewAuto: Bool { get { rd("sideViewAuto", true) } set { put("sideViewAuto", newValue) } }

    // Map
    var autoZoomXc: Bool { get { rd("autoZoomXc", true) } set { put("autoZoomXc", newValue) } }
    /// + / − zoom buttons on the flying map (gloves: a tap instead of a pinch)
    var zoomButtons: Bool { get { rd("zoomButtons", true) } set { put("zoomButtons", newValue) } }
    var convCalmAll: Bool { get { rd("convCalmAll", false) } set { put("convCalmAll", newValue) } }
    var adaptiveColours: Bool { get { rd("adaptiveColours", false) } set { put("adaptiveColours", newValue) } }
    var leeWindHeight: String { get { rd("leeWindHeight", "AUTO") } set { put("leeWindHeight", newValue) } }
    var windFixed: Bool { get { rd("windFixed", false) } set { put("windFixed", newValue) } }
    var convergenceOpacity: Double { get { rd("convOp", 0.75) } set { put("convOp", newValue) } }
    var kk7Opacity: Double { get { rd("kk7Opacity", 0.4) } set { put("kk7Opacity", newValue) } }
    var landingOpacity: Double { get { rd("landOp", 0.75) } set { put("landOp", newValue) } }
    var leeOpacity: Double { get { rd("leeOpacity", 0.4) } set { put("leeOpacity", newValue) } }
    var triggersOpacity: Double { get { rd("trigOp", 0.75) } set { put("trigOp", newValue) } }

    // Pilots nearby & live tracking
    var othersAll: Bool { get { false } set { put("othersAll", newValue) } }   // the worldwide test view is gone

    // SkyNav Buddies (Android's BuddyFilter): only the ticked ones on the map, and what their labels show
    var buddyOnlyChosen: Bool { get { rd("buddyOnlyChosen", false) } set { put("buddyOnlyChosen", newValue) } }
    var buddyChosen: [String] { get { rd("buddyChosen", [String]()) } set { put("buddyChosen", newValue) } }
    var buddyShowAlt: Bool { get { rd("buddyShowAlt", true) } set { put("buddyShowAlt", newValue) } }
    var buddyShowVario: Bool { get { rd("buddyShowVario", false) } set { put("buddyShowVario", newValue) } }

    // Simulator
    var demoPilots: Int { get { rd("demoPilots", 5) } set { put("demoPilots", newValue) } }
    var demoHideButtons: Bool { get { rd("demoHideButtons", false) } set { put("demoHideButtons", newValue) } }

    // Sound & voice
    /// 0 fast, 1 normal, 2 smooth (FlightComputer.setResponse).
    var varioResponse: Int { get { rd("varioResp", 1) } set { put("varioResp", newValue) } }
    var readoutInsts: String { get { rd("readoutInsts", "") } set { put("readoutInsts", newValue) } }
    var readoutEveryMin: Int { get { rd("readoutEveryMin", 0) } set { put("readoutEveryMin", newValue) } }
    var zelloHold: Bool { get { rd("zelloHold", true) } set { put("zelloHold", newValue) } }

    /// kk7 thermals and skyways: season and time of day ("auto", "all", …), as Android.
    var kk7Season: String { get { rd("kk7Season", "all") } set { put("kk7Season", newValue) } }
    var kk7Time: String { get { rd("kk7Time", "all") } set { put("kk7Time", newValue) } }
    var sideViewDy: Double { get { rd("sideViewDy", 0.0) } set { put("sideViewDy", newValue) } }

    /// Sunlight mode (☀ on the flying screen).
    var sunTheme: Bool { get { rd("sunTheme", false) } set { put("sunTheme", newValue) } }

    /// Headphone buttons (Shokz OpenRun…) as the remote (Android's headsetKeys).
    var headsetKeys: Bool { get { rd("headsetKeys", false) } set { put("headsetKeys", newValue); DispatchQueue.main.async { RemoteButtons.shared.apply() } } }
    /// A camera shutter remote ("volume up") as the mic button (iPhone only: Android learns any Bluetooth button).
    var volumeKeyRemote: Bool { get { rd("volumeKeyRemote", false) } set { put("volumeKeyRemote", newValue); DispatchQueue.main.async { RemoteButtons.shared.apply() } } }
    /// Remote keys: a remote's keys set to zoom, pan and page actions (RemoteKeys, in RemoteButtons.swift).
    var remoteKeys: String { get { rd("remoteKeys", "") } set { put("remoteKeys", newValue); DispatchQueue.main.async { RemoteButtons.shared.apply() } } }
    /// Screen rotation: false = locked to portrait (default), true = follows the phone (Android's autoRotate).
    var autoRotate: Bool { get { rd("autoRotate", false) } set { put("autoRotate", newValue); OrientationLock.apply() } }
    /// The tile pages arranged in landscape ("" = the portrait ones fitted to the wide screen).
    var pagesLand: String { get { rd("pagesLand", "") } set { put("pagesLand", newValue) } }
    /// The portrait pages were arranged by hand: landscape changes no longer flow into them (as Android).
    var pagesStdCustom: Bool { get { rd("pagesStdCustom", false) } set { put("pagesStdCustom", newValue) } }
    var pagesCustomChecked: Bool { get { rd("pagesCustomChecked", false) } set { put("pagesCustomChecked", newValue) } }

    // Thermalling
    var thermalMode: String { get { rd("thermalMode", "BUBBLES") } set { put("thermalMode", newValue) } }
    var thermalZoomScale: Double { get { rd("thermalZoomScale", 2.0) } set { put("thermalZoomScale", newValue) } }
    var thermalSound: Bool { get { rd("thermalSound", false) } set { put("thermalSound", newValue) } }
}

/// The map layers the iPhone app has, with the words Android saves them under.
enum MapLayer: CaseIterable {
    case compass, rings, track, sideView
    case airspace, offline, task, waypoints
    case traffic, others, buddies
    case kk7Thermals, kk7Skyways, liveThermals, triggers
    case convergence, lee
    case fai, landing
    enum Kind { case positive, negative, fai }
    /// The word Android saves it under in Settings.layersOn (negative ones as "no" + word).
    var word: String {
        switch self {
        case .compass: return "compass"; case .rings: return "rings"; case .track: return "track"; case .sideView: return "side"
        case .airspace: return "airspace"; case .offline: return "offline"; case .task: return "task"; case .waypoints: return "waypoints"
        case .traffic: return "airtr"; case .others: return "othp"; case .buddies: return "buddies"
        case .kk7Thermals: return "kk7th"; case .kk7Skyways: return "kk7sky"; case .liveThermals: return "lth"; case .triggers: return "lthtrig"
        case .convergence: return "conv"; case .lee: return "lee"; case .fai: return "fai"; case .landing: return "land"
        }
    }
    var kind: Kind {
        switch self {
        case .buddies, .liveThermals, .rings, .lee, .landing, .offline: return .negative
        case .fai: return .fai
        default: return .positive
        }
    }
    var title: String {
        switch self {
        case .compass: return "Compass ring"; case .rings: return "Distance rings"; case .track: return "My track"; case .sideView: return "Side view"
        case .airspace: return "Airspace"; case .offline: return "Offline areas"; case .task: return "Task"; case .waypoints: return "Waypoints"
        case .traffic: return "Air traffic"; case .others: return "Other pilots (OGN)"; case .buddies: return "SkyNav Buddies"
        case .kk7Thermals: return "kk7 hotspots"; case .kk7Skyways: return "kk7 skyways"; case .liveThermals: return "Live thermals"; case .triggers: return "Thermal triggers"
        case .convergence: return "Convergence"; case .lee: return "Lee side"; case .fai: return "FAI areas"; case .landing: return "Landing zone"
        }
    }
    var icon: String {
        switch self {
        case .compass: return "safari"; case .rings: return "scope"; case .track: return "point.topleft.down.curvedto.point.bottomright.up"
        case .sideView: return "mountain.2.fill"; case .airspace: return "exclamationmark.triangle.fill"; case .offline: return "arrow.down.circle.fill"
        case .task: return "flag.fill"; case .waypoints: return "mappin"; case .traffic: return "airplane"; case .others: return "person.2"
        case .buddies: return "person.3.fill"; case .kk7Thermals: return "flame"; case .kk7Skyways: return "point.3.connected.trianglepath.dotted"
        case .liveThermals: return "sun.max.fill"; case .triggers: return "flame.fill"; case .convergence: return "arrow.triangle.merge"
        case .lee: return "wind"; case .fai: return "triangle"; case .landing: return "airplane.arrival"
        }
    }
    /// Not on the iPhone yet (shown greyed in Layers).
    var soon: Bool { false }
    /// The map's style layers it shows or hides.
    var styleLayers: [String] {
        switch self {
        case .track: return ["track"]
        case .airspace: return ["air-fill", "air-line"]
        case .task: return ["cyl-fill", "cyl-line", "start-band", "start-label", "route-line", "next-line"]
        case .waypoints: return ["wpt-dot", "wpt-label"]
        case .traffic: return ["traffic-icon", "traffic-label", "traffic-line", "conflict-zone", "conflict-zone-line",
                               "conflict-path", "conflict-cross", "conflict-line", "conflict-ring"]
        case .others: return ["other-dot", "other-label"]
        case .buddies: return ["buddy-dot", "buddy-label"]
        case .liveThermals: return ["lth-dot"]
        case .fai: return ["fai-fill", "fai-line", "fai-ring", "fai-ring-label", "fai-best", "fai-cand", "fai-close"]
        case .landing: return ["reach-fill", "reach-max", "reach-min", "reach-spotline", "reach-spot"]
        case .convergence: return ["conv-fc", "conv-fline", "conv-calm", "conv-arrow", "conv-pair", "conv-line"]
        case .offline: return ["offline-line", "offline-label"]
        default: return []
        }
    }
}

enum MapType: String, CaseIterable, Identifiable {
    case skynav, skynavDark, topo, satellite
    var id: String { rawValue }
    var title: String {
        switch self {
        case .skynav: return "SkyNav"
        case .skynavDark: return "SkyNav Dark"
        case .topo: return "OpenTopo"
        case .satellite: return "Satellite"
        }
    }
}

/// Minimal Keychain storage for one secret string per key.
enum Keychain {
    static func set(_ value: String, for key: String) {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrAccount as String: key,
                                kSecAttrService as String: "SkyNav"]
        SecItemDelete(q as CFDictionary)
        guard !value.isEmpty else { return }
        var add = q
        add[kSecValueData as String] = Data(value.utf8)
        add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlock   // readable in the background while flying
        SecItemAdd(add as CFDictionary, nil)
    }

    /// The value and the keychain's answer (errSecItemNotFound: there is none).
    static func read(_ key: String) -> (String?, OSStatus) {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrAccount as String: key,
                                kSecAttrService as String: "SkyNav", kSecReturnData as String: true,
                                kSecMatchLimit as String: kSecMatchLimitOne]
        var out: AnyObject?
        let st = SecItemCopyMatching(q as CFDictionary, &out)
        return (st == errSecSuccess ? (out as? Data).flatMap { String(data: $0, encoding: .utf8) } : nil, st)
    }

    static func get(_ key: String) -> String? {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrAccount as String: key,
                                kSecAttrService as String: "SkyNav", kSecReturnData as String: true,
                                kSecMatchLimit as String: kSecMatchLimitOne]
        var out: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let data = out as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }
}
