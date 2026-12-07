import AVFoundation
import GameController
import MediaPlayer
import UIKit

/*
 * Remote buttons for the voice command and the spoken readout (Settings → Sound & voice), as Android's:
 *  - Headphone buttons (Shokz OpenRun and other Bluetooth headsets): press = voice command, double-press = 🔊 readout,
 *    triple-press = 🔊 readout (Android's double-press talks on Zello, which an iPhone app can't do for Zello).
 *    iOS gives these buttons to the app that is playing sound and not mixing with others, so while this is on
 *    SkyNav's sound no longer mixes with music (Zello and navigation voices still come through).
 *  - Bluetooth button: a camera shutter remote sends "volume up"; SkyNav catches it and puts the volume back.
 *    Tap = voice command, double-tap = 🔊 readout. The phone's own volume-up button does the same while it's on.
 */
enum AudioMode {
    /// The audio session's options: mixed with other apps, unless the headphone buttons are SkyNav's.
    static var options: AVAudioSession.CategoryOptions {
        AppSettings.shared.headsetKeys || RemoteKeys.usesMedia || RemoteKeys.learning ? [] : [.mixWithOthers]
    }
}

/*
 * Remote keys (Settings → Sound & voice → Remote keys), as Android's: a remote's keys set to zoom, pan and pages by
 * pressing them. iOS lets an app see three kinds of remote keys, and all three are learned the same way:
 *  - keys of remotes that work as a keyboard (arrows, Enter, page up/down, letters…), through GameController;
 *  - volume up / down (SkyNav catches the change and puts the volume back);
 *  - play/pause, next, previous (media remotes and headphone buttons; SkyNav's sound then stops mixing with music);
 *  - brightness up / down (AeroRemote and other media remotes): iOS changes the screen brightness itself, SkyNav notices
 *    the one-step jump and puts the brightness back (so it keeps the screen a step below full, to see "brighter").
 * Other keys never reach an app on iPhone, so the learner simply doesn't see them.
 */
enum RemoteKeys {
    enum Act: String, CaseIterable {
        case ZOOM_IN, ZOOM_OUT, PAN_UP, PAN_DOWN, PAN_LEFT, PAN_RIGHT, PAGE_NEXT, PAGE_PREV, RECENTER
        var label: String {
            switch self {
            case .ZOOM_IN: return "Zoom in"
            case .ZOOM_OUT: return "Zoom out"
            case .PAN_UP: return "Pan up"
            case .PAN_DOWN: return "Pan down"
            case .PAN_LEFT: return "Pan left"
            case .PAN_RIGHT: return "Pan right"
            case .PAGE_NEXT: return "Next page"
            case .PAGE_PREV: return "Previous page"
            case .RECENTER: return "Back to my position"
            }
        }
        var repeats: Bool { [.PAN_UP, .PAN_DOWN, .PAN_LEFT, .PAN_RIGHT].contains(self) }
    }

    /// Saved as one line per action: ACTION, tab, key ("kb:<HID usage>", "vol+", "vol-", "play", "next", "prev").
    static func read(_ s: String) -> [Act: String] {
        var m = [Act: String]()
        for l in s.split(separator: "\n") {
            let f = l.split(separator: "\t").map(String.init)
            if f.count == 2, let a = Act(rawValue: f[0]) { m[a] = f[1] }
        }
        return m
    }
    static func write(_ m: [Act: String]) -> String {
        Act.allCases.compactMap { a in m[a].map { a.rawValue + "\t" + $0 } }.joined(separator: "\n")
    }
    static var saved: [Act: String] { read(AppSettings.shared.remoteKeys) }
    static var usesMedia: Bool { saved.values.contains { ["play", "next", "prev"].contains($0) } }
    static var usesVolume: Bool { saved.values.contains { $0 == "vol+" || $0 == "vol-" } }
    static var usesBrightness: Bool { saved.values.contains { $0 == "bri+" || $0 == "bri-" } }

    static func name(_ k: String) -> String {
        switch k {
        case "vol+": return "Volume up"
        case "vol-": return "Volume down"
        case "bri+": return "Brightness up"
        case "bri-": return "Brightness down"
        case "play": return "Play / pause"
        case "next": return "Next track"
        case "prev": return "Previous track"
        default:
            let u = Int(k.dropFirst(3)) ?? 0
            switch u {
            case 0x4F: return "Arrow right"
            case 0x50: return "Arrow left"
            case 0x51: return "Arrow down"
            case 0x52: return "Arrow up"
            case 0x28, 0x58: return "Enter"
            case 0x2C: return "Space"
            case 0x4B: return "Page up"
            case 0x4E: return "Page down"
            case 0x29: return "Escape"
            case 0x2A: return "Backspace"
            case 0x2B: return "Tab"
            case 0x04...0x1D: return "Key " + String(UnicodeScalar(UInt8(u - 0x04 + 65)))
            case 0x1E...0x26: return "Key \(u - 0x1D)"
            case 0x27: return "Key 0"
            default: return "Key \(u)"
            }
        }
    }

    /// Settings: while set, every remote key goes here (and does nothing else).
    static var learner: ((String) -> Void)? { didSet { RemoteButtons.shared.apply() } }
    static var learning: Bool { learner != nil }
    /// The flying screen: does the action set for a key. Called on the main thread.
    static var flying: ((Act) -> Void)?

    private static var held: [String: Timer] = [:]

    /// A key went down (pressed) or up. Returns true if it was taken (learned or set to an action).
    @discardableResult
    static func key(_ k: String, pressed: Bool = true) -> Bool {
        if let l = learner { if pressed { l(k) }; return true }
        guard let a = saved.first(where: { $0.value == k })?.key else { return false }
        held[k]?.invalidate(); held[k] = nil
        guard pressed else { return true }
        flying?(a)
        if a.repeats && k.hasPrefix("kb:") {   // held (keyboard remotes only: the others send no release): keep panning, about 3 steps a second
            held[k] = Timer.scheduledTimer(withTimeInterval: 0.35, repeats: true) { _ in flying?(a) }
        }
        return true
    }

    /// Keyboard remotes: every key of any connected keyboard (GameController sees them app-wide).
    static func watchKeyboards() {
        func hook() {
            GCKeyboard.coalesced?.keyboardInput?.keyChangedHandler = { _, _, code, pressed in
                let k = "kb:\(code.rawValue)"
                DispatchQueue.main.async { key(k, pressed: pressed) }
            }
        }
        hook()
        NotificationCenter.default.addObserver(forName: .GCKeyboardDidConnect, object: nil, queue: .main) { _ in hook() }
    }
}

final class RemoteButtons: NSObject {
    static let shared = RemoteButtons()
    weak var engine: FlightEngine?
    private var targets: [(MPRemoteCommand, Any)] = []
    private var volObs: NSKeyValueObservation?
    private var volView: MPVolumeView?
    private var keepVol: Float = 0.5
    private var resetting = false
    private var taps = 0
    private var tapWork: DispatchWorkItem?

    /// After start and after the settings changed.
    func apply() {
        let s = AppSettings.shared
        if !keyboardsWatched { keyboardsWatched = true; RemoteKeys.watchKeyboards() }
        headset(s.headsetKeys || RemoteKeys.usesMedia || RemoteKeys.learning)
        volumeButton(s.volumeKeyRemote || RemoteKeys.usesVolume || RemoteKeys.learning)
        brightnessKeys(RemoteKeys.usesBrightness || RemoteKeys.learning)
    }

    // MARK: brightness keys (AeroRemote "Brightness — brighter / darker")

    private var briTimer: Timer?
    private var keepBri: CGFloat = 0.5
    private var briResetting = false
    private var briLast: CGFloat = 0.5
    private var briFrom: CGFloat?        // brightness before a change started
    private var briSince = Date()

    /// iOS acts on brightness keys itself (one step is 1/16 of the range, faded in over a moment) and tells apps
    /// nothing about the key. SkyNav looks at the brightness 8 times a second: a change that starts from rest and
    /// ends within half a second, about one step in size, is taken as the key; slower or bigger changes (the Control
    /// Centre slider, auto brightness) are real and kept. The screen is kept a step below full and above dark, or a
    /// key would change nothing. (Dec 2026: watching only for "brightness changed" notices missed the key.)
    private func brightnessKeys(_ on: Bool) {
        briTimer?.invalidate(); briTimer = nil; briFrom = nil
        guard on else { return }
        keepBri = min(max(UIScreen.main.brightness, 0.07), 0.93)
        setBrightness(keepBri)
        briStill = 0
        briTimer = Timer.scheduledTimer(withTimeInterval: 0.125, repeats: true) { [weak self] _ in self?.briTick() }
    }

    private var briStill = 0

    private func briTick() {
        if briResetting { return }
        let n = UIScreen.main.brightness
        let before = briLast
        briLast = n
        if abs(n - before) > 0.002 {
            // measured from where the screen really was (not where SkyNav last put it: iOS may have finished its own
            // fade after SkyNav set it back, and then every other press was missed — iPad, Dec 2026)
            if briFrom == nil { briFrom = before; briSince = Date() }
            briStill = 0
            return
        }
        briStill += 1
        guard let from = briFrom, briStill >= 3 else { return }   // settled for ~0.4 s: iOS's fade is over
        briFrom = nil
        let d = n - from
        let quick = Date().timeIntervalSince(briSince) < 1.5
        if quick && d > 0.03 && d < 0.12, RemoteKeys.key("bri+") { setBrightness(keepBri) }
        else if quick && d < -0.03 && d > -0.12, RemoteKeys.key("bri-") { setBrightness(keepBri) }
        else { keepBri = min(max(n, 0.07), 0.93) }   // a real change (slider, auto brightness): kept
    }

    private func setBrightness(_ v: CGFloat) {
        briResetting = true
        UIScreen.main.brightness = v
        // set again a moment later, in case iOS was still fading towards the key's level
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { UIScreen.main.brightness = v }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.7) {
            self.briResetting = false; self.briLast = UIScreen.main.brightness; self.briFrom = nil; self.briStill = 0
        }
    }
    private var keyboardsWatched = false

    private func voice() { DispatchQueue.main.async { self.engine?.voice.toggle() } }
    private func readout() { DispatchQueue.main.async { _ = self.engine?.readOut() } }

    // MARK: headphone buttons

    private func headset(_ on: Bool) {
        let c = MPRemoteCommandCenter.shared()
        for (cmd, t) in targets { cmd.removeTarget(t) }
        targets = []
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .default, options: AudioMode.options)
        guard on else { MPNowPlayingInfoCenter.default().nowPlayingInfo = nil; return }
        func add(_ cmd: MPRemoteCommand, _ f: @escaping () -> Void) {
            cmd.isEnabled = true
            targets.append((cmd, cmd.addTarget { _ in f(); return .success }))
        }
        // a key set in Remote keys (or being learned) does that; otherwise the headphone buttons' voice and readout
        let hs = AppSettings.shared.headsetKeys
        func route(_ k: String, _ f: @escaping () -> Void) -> () -> Void {
            { DispatchQueue.main.async { if !RemoteKeys.key(k) && hs { f() } } }
        }
        add(c.togglePlayPauseCommand, route("play") { self.voice() })
        add(c.playCommand, route("play") { self.voice() })
        add(c.pauseCommand, route("play") { self.voice() })
        add(c.nextTrackCommand, route("next") { self.readout() })       // double-press
        add(c.previousTrackCommand, route("prev") { self.readout() })   // triple-press
        try? session.setActive(true)
        MPNowPlayingInfoCenter.default().nowPlayingInfo = [MPMediaItemPropertyTitle: "SkyNav vario", MPNowPlayingInfoPropertyPlaybackRate: 1.0]
        UIApplication.shared.beginReceivingRemoteControlEvents()
    }

    // MARK: Bluetooth shutter remote (volume up)

    private func volumeButton(_ on: Bool) {
        volObs = nil
        volView?.removeFromSuperview(); volView = nil
        guard on else { return }
        let session = AVAudioSession.sharedInstance()
        try? session.setActive(true)
        // a hidden volume view: lets SkyNav put the volume back (and hides the volume bubble)
        let v = MPVolumeView(frame: CGRect(x: -200, y: -200, width: 10, height: 10))
        v.alpha = 0.01
        if let w = UIApplication.shared.connectedScenes.compactMap({ ($0 as? UIWindowScene)?.keyWindow }).first { w.addSubview(v) }
        volView = v
        // room above and below it, or "volume up" / "volume down" changes nothing
        keepVol = min(max(session.outputVolume, 0.15), 0.85)
        if abs(session.outputVolume - keepVol) > 0.001 { setVolume(keepVol) }
        volObs = session.observe(\.outputVolume, options: [.new, .old]) { [weak self] _, ch in
            guard let self, let n = ch.newValue, let o = ch.oldValue else { return }
            DispatchQueue.main.async {
                if self.resetting { return }
                if n > o + 0.001 {
                    self.setVolume(self.keepVol)
                    if !RemoteKeys.key("vol+") && AppSettings.shared.volumeKeyRemote { self.tap() }
                } else if n < o - 0.001 {
                    if RemoteKeys.key("vol-") { self.setVolume(self.keepVol) }
                    else { self.keepVol = min(max(n, 0.15), 0.85) }   // volume down: a real change, kept
                }
            }
        }
    }

    private func setVolume(_ v: Float, retries: Int = 5) {
        // the volume view makes its slider only once laid out: right after it's added (when SkyNav starts listening)
        // there was none yet, so the volume stayed at maximum and "volume up" could never be noticed (iPad, Dec 2026)
        volView?.setNeedsLayout(); volView?.layoutIfNeeded()
        guard let slider = volView?.subviews.compactMap({ $0 as? UISlider }).first else {
            if retries > 0 { DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) { self.setVolume(v, retries: retries - 1) } }
            return
        }
        resetting = true
        slider.value = v
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { self.resetting = false }
    }

    private func tap() {
        taps += 1
        tapWork?.cancel()
        let w = DispatchWorkItem { [weak self] in
            guard let self else { return }
            let n = self.taps; self.taps = 0
            if n >= 2 { self.readout() } else { self.voice() }
        }
        tapWork = w
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.45, execute: w)
    }
}
