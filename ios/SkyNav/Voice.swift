import Foundation
import AVFoundation
import Speech
import SkyNavCore

/// Spoken commands and announcements. Speech → text is Apple's recogniser (on the phone itself when it supports
/// that, so it works without signal); text → command is the shared VoiceParser, and names are matched with the
/// shared NameMatch, exactly as on Android ("go to Kamshet", "find Rohit", "skip turnpoint", "north up"…).
final class Voice: NSObject, ObservableObject {
    @Published private(set) var listening = false
    @Published private(set) var heard = ""
    @Published var message: String?
    /// A numbered list on screen ("3 found. Say a number."), each with what to do when chosen.
    @Published private(set) var choices: [(label: String, detail: String, act: () -> Void)] = []

    private let synth = AVSpeechSynthesizer()
    private let audio = AVAudioEngine()
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var partials: [String] = []
    private var gen = 0
    private var task: SFSpeechRecognitionTask?
    private let recognizer = SFSpeechRecognizer(locale: Locale(identifier: "en-US"))
    weak var engine: FlightEngine?

    // MARK: speaking

    /// Says [text] over the vario (which keeps beeping, mixed).
    func say(_ text: String) {
        let u = AVSpeechUtterance(string: text)
        u.voice = AVSpeechSynthesisVoice(language: "en-US")
        u.rate = AVSpeechUtteranceDefaultSpeechRate * 1.05
        synth.speak(u)
    }

    private func reply(_ text: String) { DispatchQueue.main.async { self.message = text }; say(text) }

    // MARK: listening

    func toggle() { listening ? stop() : start() }

    func start() {
        SFSpeechRecognizer.requestAuthorization { status in
            DispatchQueue.main.async {
                guard status == .authorized else { self.message = "Allow speech recognition for SkyNav in Settings"; return }
                AVAudioSession.sharedInstance().requestRecordPermission { ok in
                    DispatchQueue.main.async { ok ? self.begin() : (self.message = "Allow the microphone for SkyNav in Settings") }
                }
            }
        }
    }

    private func begin() {
        guard let recognizer, recognizer.isAvailable else { message = "Speech recognition isn't available right now"; return }
        stop()
        let session = AVAudioSession.sharedInstance()
        // record while the vario keeps playing (mixed); back to playback only when done
        try? session.setCategory(.playAndRecord, mode: .default, options: [.mixWithOthers, .defaultToSpeaker, .allowBluetoothA2DP])
        try? session.setActive(true)
        let req = SFSpeechAudioBufferRecognitionRequest()
        req.shouldReportPartialResults = true
        if recognizer.supportsOnDeviceRecognition { req.requiresOnDeviceRecognition = true }   // works in the air without signal
        req.contextualStrings = hints()
        request = req
        let input = audio.inputNode
        let fmt = input.outputFormat(forBus: 0)
        input.removeTap(onBus: 0)
        input.installTap(onBus: 0, bufferSize: 1024, format: fmt) { buf, _ in req.append(buf) }
        audio.prepare()
        do { try audio.start() } catch { message = "Microphone busy"; return }
        listening = true; heard = ""
        if choices.isEmpty { message = nil }
        task = recognizer.recognitionTask(with: req) { [weak self] result, error in
            guard let self else { return }
            if let r = result {
                let text = r.bestTranscription.formattedString
                DispatchQueue.main.async {
                    self.heard = text
                    if !text.isEmpty && !self.partials.contains(text) { self.partials.append(text) }
                    // done when you've stopped talking for 1.2 s (as Android's recogniser), not at a fixed time
                    self.gen += 1
                    let g = self.gen
                    DispatchQueue.main.asyncAfter(deadline: .now() + 1.2) { if self.gen == g { self.request?.endAudio() } }
                }
                if r.isFinal {
                    let alts = r.transcriptions.map { $0.formattedString }
                    DispatchQueue.main.async {
                        // the final words first, then what was heard on the way (iPhone gives few alternatives)
                        let all = alts + self.partials.reversed().filter { !alts.contains($0) }
                        self.stop(); self.handle(all)
                    }
                }
            }
            if error != nil { DispatchQueue.main.async { if self.listening { self.stop() } } }
        }
        // a command is short: stop listening after 8 s at most (the final result then arrives)
        partials = []; gen += 1
        DispatchQueue.main.asyncAfter(deadline: .now() + 8) { [weak self] in self?.request?.endAudio() }
    }

    func stop() {
        if audio.isRunning { audio.stop(); audio.inputNode.removeTap(onBus: 0) }
        request?.endAudio(); request = nil
        task?.cancel(); task = nil
        listening = false
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default, options: AudioMode.options)
    }

    /// Names the recogniser should expect: waypoints, turnpoints and pilots.
    private func hints() -> [String] {
        guard let e = engine else { return [] }
        return Array((e.waypointList.map { $0.name } + e.livePilots.map { $0.name }).prefix(100))
    }

    // MARK: commands (as Android's FlyScreen.handle)

    private struct Target { let label: String; let detail: String; let code: String; let act: () -> Void }

    private func offer(_ query: String, _ targets: [Target], none: String) {
        let idx = NameMatch.shared.rank(query: query, names: targets.map { $0.label }, codes: targets.map { $0.code })
        var seen = Set<String>()
        let uniq = idx.map { targets[Int($0.int32Value)] }.filter { seen.insert($0.label.lowercased()).inserted }.prefix(6)
        switch uniq.count {
        case 0: reply(none)
        case 1: choices = []; uniq[uniq.startIndex].act()
        default:
            choices = uniq.map { (label: $0.label, detail: $0.detail, act: $0.act) }
            reply("\(uniq.count) found. Say a number.")
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { self.start() }
        }
    }

    func pick(_ n: Int) {
        guard n >= 1, n <= choices.count else { return }
        let c = choices[n - 1]; choices = []; c.act()
    }

    func handle(_ alts: [String]) {
        guard let e = engine else { return }
        let cmds = alts.map { VoiceParser.shared.parse(text: $0) }
        if !choices.isEmpty, let p = cmds.compactMap({ $0 as? VoiceCommand.Pick }).first {
            let n = Int(p.n)
            if n < 1 || n > choices.count { reply("Say a number from 1 to \(choices.count)"); start() } else { pick(n) }
            return
        }
        choices = []
        let d = e.data
        func km(_ lat: Double, _ lon: Double) -> String {
            d.hasFix ? String(format: "%.1f km", Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: lat, lon2: lon) / 1000) : ""
        }
        func goTarget(_ w: Waypoint) -> Target {
            Target(label: w.name, detail: km(w.lat, w.lon), code: w.code) { e.goTo(w); self.reply("Going to \(w.name)") }
        }
        let pilots = e.livePilots
        let taskPoints = e.task?.points.map { $0.waypoint } ?? []
        guard var c = cmds.first(where: { !($0 is VoiceCommand.Unknown) }) ?? cmds.first else { return }
        // only a name ("Rohit"): where is that pilot or waypoint
        if c is VoiceCommand.Unknown, let words = alts.first, !words.isEmpty, words.split(separator: " ").count <= 3,
           !NameMatch.shared.rank(query: words, names: e.livePilots.map { $0.name.isEmpty ? $0.mapName : $0.name } + e.waypointList.map { $0.name },
                                  codes: e.livePilots.map { $0.mapName } + e.waypointList.map { $0.code }).isEmpty {
            c = VoiceCommand.Find(name: words)
        }
        switch c {
        case let f as VoiceCommand.Find:
            offer(f.name, pilots.map { p in Target(label: p.name.isEmpty ? p.mapName : p.name, detail: km(p.lat, p.lon), code: p.mapName) {
                    self.reply("\(p.name.isEmpty ? p.mapName : p.name), \(km(p.lat, p.lon)), \(p.alt) metres") } }
                  + e.waypointList.map { w in Target(label: w.name, detail: "waypoint", code: w.code) { self.reply("\(w.name), \(km(w.lat, w.lon))") } },
                  none: "No pilot or waypoint called \(f.name)")
        case let g as VoiceCommand.GoTo:
            offer(g.target, pilots.map { p in Target(label: p.name.isEmpty ? p.mapName : p.name, detail: km(p.lat, p.lon), code: p.mapName) {
                    e.goTo(Waypoint.Companion.shared.at(name: p.name.isEmpty ? p.mapName : p.name, lat: p.lat, lon: p.lon, code: p.mapName))
                    self.reply("Going to \(p.name.isEmpty ? p.mapName : p.name)") } }
                  + taskPoints.map(goTarget) + e.waypointList.map(goTarget),
                  none: "Can't find \(g.target)")
        case let t as VoiceCommand.GoToTurnpoint:
            let pts = e.task?.points ?? []
            let i = pts.first?.type == TpType.takeoff ? Int(t.n) : Int(t.n) - 1
            if i >= 0, i < pts.count { let w = pts[i].waypoint; e.goTo(w); reply("Going to turnpoint \(t.n), \(w.name)") }
            else { reply(pts.isEmpty ? "No task selected" : "The task has no turnpoint \(t.n)") }
        case is VoiceCommand.GoToTakeoff:
            if let la = d.takeoffLat?.doubleValue, let lo = d.takeoffLon?.doubleValue {
                e.goTo(Waypoint.Companion.shared.at(name: "Takeoff", lat: la, lon: lo, code: "")); reply("Going to takeoff")
            } else { reply("Takeoff isn't known yet") }
        case is VoiceCommand.GoToGoal:
            if let w = e.task?.points.last?.waypoint { e.goTo(w); reply("Going to goal, \(w.name)") } else { reply("No task selected") }
        case is VoiceCommand.Cancel:
            e.goTo(nil); reply("Go to stopped")
        case is VoiceCommand.SkipTurnpoint:
            let tk = d.task
            if tk.active && !tk.goalReached && tk.nextType != TpType.goal { reply("Skipped \(tk.nextName)"); e.skip(to: nil) }
            else { reply("Nothing to skip") }
        case let s as VoiceCommand.SkipTo:
            let pts = e.task?.points ?? []
            let tk = d.task
            var i: Int?
            if let n = s.n?.intValue { i = pts.first?.type == TpType.takeoff ? n : n - 1 }
            else { i = NameMatch.shared.rank(query: s.name ?? "", names: pts.map { $0.waypoint.name }, codes: pts.map { $0.waypoint.code }).first.map { Int($0.int32Value) } }
            if !tk.active { reply("No task being flown") }
            else if let i, i >= 0, i < pts.count {
                if pts[i].type == TpType.goal { reply("Goal can't be skipped") }
                else if i < Int(tk.nextIndex) { reply("\(pts[i].waypoint.name) is already behind you") }
                else { reply("Skipped \(pts[i].waypoint.name)"); e.skip(to: i + 1) }
            } else { reply(s.n != nil ? "The task has no turnpoint \(s.n!)" : "No turnpoint \(s.name ?? "")") }
        case is VoiceCommand.PrevTurnpoint:
            if d.task.active, let b = d.task.backTo?.intValue { reply("Back to \(e.task?.points[b].waypoint.name ?? "turnpoint \(b + 1)")"); e.back() }
            else { reply("No turnpoint before") }
        case is VoiceCommand.NorthUp:
            AppSettings.shared.northUp = true; e.followRequested = true; message = "North up"
        case is VoiceCommand.TrackUp:
            AppSettings.shared.northUp = false; e.followRequested = true; message = "Track up"
        case let p as VoiceCommand.Page:
            e.pageRequest = (Int(p.n), 0); message = "Page \(p.n)"
        case is VoiceCommand.NextPage:
            e.pageRequest = (nil, 1); message = "Next page"
        case is VoiceCommand.PrevPage:
            e.pageRequest = (nil, -1); message = "Previous page"
        case is VoiceCommand.Pick:
            reply("Nothing to choose. Say find, where is, go to, or page.")
        default:
            reply("Sorry, I heard \"\(alts.first ?? "")\". Say find, where is, go to, or page.")
        }
    }
}
