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
            archive: "off", archiveKey: "", polarClass: "",
            skylinesEnabled: skylinesEnabled, skylinesKey: skylinesKey,
            lt24Enabled: lt24Enabled, lt24AppKey: Secrets.lt24AppKey, lt24AppSecret: Secrets.lt24AppSecret,
            lt24User: lt24User, lt24Pass: lt24Pass, lt24Privacy: Int32(lt24Privacy),
            appVersion: appVersion, deviceModel: deviceModel,
            tzOffsetMin: Int32(TimeZone.current.secondsFromGMT() / 60),
            wantTraffic: showTraffic
        )
    }

    // MARK: map layers (the same words as Android's LayerVisibility)

    private var layerSet: Set<String> { Set(layersOn.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }) }
    /// Is this layer on? Positive words ("track") or, for layers on by default, negative ones ("nofai").
    func layer(_ l: MapLayer) -> Bool {
        let on = layerSet
        switch l.kind {
        case .positive: return on.contains(l.word)
        case .negative: return !on.contains("no" + l.word)
        case .fai: return on.contains("fai") || !on.contains("nofai")
        }
    }
    func setLayer(_ l: MapLayer, _ value: Bool) {
        var on = layerSet
        on.remove(l.word); on.remove("no" + l.word)
        switch l.kind {
        case .positive: if value { on.insert(l.word) }
        case .negative, .fai: on.insert(value ? l.word : "no" + l.word)
        }
        layersOn = on.sorted().joined(separator: ",")
    }
    /// Air traffic layer (ADS-B), as Android's "Air traffic" layer.
    var showTraffic: Bool { get { layer(.traffic) } set { setLayer(.traffic, newValue) } }

    /** Air traffic warning settings for the shared TrafficWatch. */
    func trafficSettings() -> TrafficWatch.Settings {
        TrafficWatch.Settings(flightAlert: flightAlert, flightAlertKm: 5, red: trafficRed, amber: trafficAmber, redM: 500, amberM: 1000)
    }
}

/// The map layers the iPhone app has, with the words Android saves them under.
enum MapLayer: CaseIterable {
    case compass, track, airspace, task, waypoints, traffic, buddies, liveThermals, fai
    enum Kind { case positive, negative, fai }
    var word: String {
        switch self {
        case .compass: return "compass"; case .track: return "track"; case .airspace: return "airspace"
        case .task: return "task"; case .waypoints: return "waypoints"; case .traffic: return "airtr"
        case .buddies: return "buddies"; case .liveThermals: return "lth"; case .fai: return "fai"
        }
    }
    var kind: Kind {
        switch self {
        case .buddies, .liveThermals: return .negative
        case .fai: return .fai
        default: return .positive
        }
    }
    var title: String {
        switch self {
        case .compass: return "Compass ring"; case .track: return "My track"; case .airspace: return "Airspace"
        case .task: return "Task"; case .waypoints: return "Waypoints"; case .traffic: return "Air traffic"
        case .buddies: return "SkyNav Buddies"; case .liveThermals: return "Live thermals"; case .fai: return "FAI areas"
        }
    }
    var icon: String {
        switch self {
        case .compass: return "safari"; case .track: return "point.topleft.down.curvedto.point.bottomright.up"
        case .airspace: return "exclamationmark.triangle.fill"; case .task: return "flag.fill"; case .waypoints: return "mappin"
        case .traffic: return "airplane"; case .buddies: return "person.3.fill"; case .liveThermals: return "sun.max.fill"
        case .fai: return "triangle"
        }
    }
    /// The map's style layers it shows or hides.
    var styleLayers: [String] {
        switch self {
        case .compass: return []
        case .track: return ["track"]
        case .airspace: return ["air-fill", "air-line"]
        case .task: return ["cyl-fill", "cyl-line", "start-band", "start-label", "route-line", "next-line"]
        case .waypoints: return ["wpt-dot", "wpt-label"]
        case .traffic: return ["traffic-icon", "traffic-label", "traffic-line", "conflict-zone", "conflict-zone-line",
                               "conflict-path", "conflict-cross", "conflict-line", "conflict-ring"]
        case .buddies: return ["buddy-dot", "buddy-label"]
        case .liveThermals: return ["lth-dot"]
        case .fai: return ["fai-fill", "fai-line", "fai-ring", "fai-ring-label", "fai-best", "fai-cand", "fai-close"]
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

    static func get(_ key: String) -> String? {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrAccount as String: key,
                                kSecAttrService as String: "SkyNav", kSecReturnData as String: true,
                                kSecMatchLimit as String: kSecMatchLimitOne]
        var out: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let data = out as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }
}
