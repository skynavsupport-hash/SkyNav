import SwiftUI
import AVFoundation
import Speech
import CoreMotion
import SkyNavCore

/*
 * Settings, as Android's SettingsScreen: first what a new pilot sets up (Pilot & wing, Bluetooth vario, Task,
 * Offline maps), then every other section A–Z. Each section is folded (one open at a time) with a one-line summary of
 * its values; a search box finds a setting and opens its section. Same names, values and defaults as Android
 * (AppSettings keeps Android's keys). Where an iPhone can't do something (rejecting calls, classic Bluetooth, the
 * headphone buttons…) the section says so; parts not ported yet say "Coming to iPhone".
 */

// MARK: - building blocks (Android's Fold, NavRow, Toggle, Choice, Labeled, SubHead, GroupHead)

private var bg: Color { Sky.bg }

struct SettingsFold<Content: View>: View {
    let title: String
    let summary: String
    var summaryColor: Color = Sky.dim
    @Binding var open: String
    let id: String
    @ViewBuilder let content: () -> Content

    var body: some View {
        let isOpen = open == id
        VStack(alignment: .leading, spacing: 0) {
            Button {
                withAnimation(.easeInOut(duration: 0.2)) { open = isOpen ? "" : id }
            } label: {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(title).font(.system(size: 16, weight: .semibold)).foregroundStyle(isOpen ? Sky.accent : Sky.text)
                        if !summary.isEmpty && !isOpen {
                            Text(summary).font(.system(size: 12)).foregroundStyle(summaryColor).lineLimit(1)
                        }
                    }
                    Spacer()
                    Image(systemName: isOpen ? "chevron.up" : "chevron.down").foregroundStyle(Sky.dim)
                }
                .padding(.horizontal, 14).padding(.vertical, 12)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if isOpen {
                VStack(alignment: .leading, spacing: 12) { content() }
                    .padding(.horizontal, 14).padding(.bottom, 14)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Sky.panelSolid, in: RoundedRectangle(cornerRadius: 10))
        .id(id)
    }
}

struct SettingsNavRow<Dest: View>: View {
    let icon: String
    let title: String
    var summary: String = ""
    @ViewBuilder let destination: () -> Dest

    var body: some View {
        NavigationLink(destination: destination()) {
            NavRowLabel(icon: icon, title: title, summary: summary)
        }
        .buttonStyle(.plain)
    }
}

struct NavRowLabel: View {
    let icon: String
    let title: String
    var summary: String = ""
    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: icon).foregroundStyle(Sky.accent).frame(width: 24)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.system(size: 16, weight: .semibold)).foregroundStyle(Sky.text)
                if !summary.isEmpty { Text(summary).font(.system(size: 12)).foregroundStyle(Sky.dim).lineLimit(1) }
            }
            Spacer()
            Image(systemName: "chevron.right").foregroundStyle(Sky.dim)
        }
        .padding(.horizontal, 14).padding(.vertical, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Sky.panelSolid, in: RoundedRectangle(cornerRadius: 10))
        .contentShape(Rectangle())
    }
}

struct SToggle: View {
    let label: String
    @Binding var value: Bool
    init(_ label: String, _ value: Binding<Bool>) { self.label = label; self._value = value }
    var body: some View {
        Toggle(isOn: $value) { Text(label).foregroundStyle(Sky.text) }.tint(Sky.accent)
    }
}

/// A row of chips, one chosen (Android's FilterChip row).
struct SChoice<K: Hashable>: View {
    let label: String
    let options: [(K, String)]
    let selected: K
    let onPick: (K) -> Void
    init(_ label: String, _ options: [(K, String)], _ selected: K, onPick: @escaping (K) -> Void) {
        self.label = label; self.options = options; self.selected = selected; self.onPick = onPick
    }
    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label).foregroundStyle(Sky.text)
            FlowLayout(spacing: 6) {
                ForEach(Array(options.enumerated()), id: \.offset) { _, o in
                    SChip(text: o.1, on: o.0 == selected) { onPick(o.0) }
                }
            }
        }
    }
}

struct SChip: View {
    let text: String
    let on: Bool
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            HStack(spacing: 4) {
                if on { Image(systemName: "checkmark").font(.system(size: 12, weight: .bold)) }
                Text(text).font(.system(size: 14, weight: .medium))
            }
            .foregroundStyle(on ? Sky.text : Sky.dim)
            .padding(.horizontal, 12).frame(height: 32)
            .background(on ? Sky.accent.opacity(0.25) : .clear, in: RoundedRectangle(cornerRadius: 8))
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(on ? .clear : Sky.dim.opacity(0.6), lineWidth: 1))
        }
        .buttonStyle(.plain)
    }
}

/// Wraps its children onto as many lines as needed.
struct FlowLayout: Layout {
    var spacing: CGFloat = 6
    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxW = proposal.width ?? .infinity
        var x: CGFloat = 0, y: CGFloat = 0, rowH: CGFloat = 0, w: CGFloat = 0
        for v in subviews {
            let s = v.sizeThatFits(.unspecified)
            if x > 0 && x + s.width > maxW { x = 0; y += rowH + spacing; rowH = 0 }
            x += s.width + spacing; rowH = max(rowH, s.height); w = max(w, x - spacing)
        }
        return CGSize(width: proposal.width ?? w, height: y + rowH)
    }
    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX, y = bounds.minY, rowH: CGFloat = 0
        for v in subviews {
            let s = v.sizeThatFits(.unspecified)
            if x > bounds.minX && x + s.width > bounds.maxX { x = bounds.minX; y += rowH + spacing; rowH = 0 }
            v.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(s))
            x += s.width + spacing; rowH = max(rowH, s.height)
        }
    }
}

struct SLabeled<C: View>: View {
    let label: String
    @ViewBuilder let content: () -> C
    init(_ label: String, @ViewBuilder content: @escaping () -> C) { self.label = label; self.content = content }
    var body: some View { VStack(alignment: .leading, spacing: 2) { Text(label).foregroundStyle(Sky.text); content().tint(Sky.accent) } }
}

struct SSubHead: View {
    let text: String
    init(_ t: String) { text = t }
    var body: some View { Text(text).font(.system(size: 13, weight: .bold)).foregroundStyle(Sky.accent).padding(.top, 10).padding(.bottom, 2) }
}

struct SNote: View {
    let text: String
    var color: Color = Sky.dim
    init(_ t: String, color: Color = Sky.dim) { text = t; self.color = color }
    var body: some View { Text(text).font(.system(size: 12)).foregroundStyle(color).fixedSize(horizontal: false, vertical: true) }
}

/// A part Android has that isn't on the iPhone yet.
struct SoonNote: View {
    var text = "Coming to iPhone in a next update."
    var body: some View { SNote("iPhone: " + text, color: Sky.warn) }
}

struct SField: View {
    let label: String
    @Binding var text: String
    var placeholder = ""
    var keyboard: UIKeyboardType = .default
    var secure = false
    var caps: TextInputAutocapitalization = .sentences
    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(label).font(.system(size: 12)).foregroundStyle(Sky.dim)
            Group {
                if secure { SecureField(placeholder, text: $text) } else { TextField(placeholder, text: $text) }
            }
            .keyboardType(keyboard).textInputAutocapitalization(caps).autocorrectionDisabled()
            .foregroundStyle(Sky.text)
            .padding(.horizontal, 10).frame(height: 44)
            .overlay(RoundedRectangle(cornerRadius: 6).stroke(Sky.dim.opacity(0.6), lineWidth: 1))
        }
    }
}

struct SButton: View {
    let title: String
    var filled = false
    let action: () -> Void
    init(_ title: String, filled: Bool = false, action: @escaping () -> Void) { self.title = title; self.filled = filled; self.action = action }
    var body: some View {
        Button(action: action) {
            Text(title).font(.system(size: 15, weight: .medium))
                .foregroundStyle(filled ? .black : Sky.accent)
                .padding(.horizontal, 18).frame(minHeight: 40)
                .background(filled ? Sky.accent : .clear, in: Capsule())
                .overlay(Capsule().stroke(filled ? .clear : Sky.dim.opacity(0.6), lineWidth: 1))
        }
        .buttonStyle(.plain)
    }
}

// MARK: - search (Android's SETTING_HITS)

private struct Hit { let name: String; let where_: String; let words: String; let fold: String?; let nav: String? }
private let HITS: [Hit] = [
    Hit(name: "Pilot name, glider", where_: "Pilot & wing", words: "igc name wing", fold: "pilot", nav: nil),
    Hit(name: "Wing model (glide figures, netto)", where_: "Pilot & wing", words: "polar trim sink speed class en-b en-c", fold: "pilot", nav: nil),
    Hit(name: "Your code on live maps", where_: "Pilot & wing", words: "short name initials 3 letters label", fold: "pilot", nav: nil),
    Hit(name: "Bluetooth vario", where_: "Setup", words: "external vario gps xc tracer vector skytraxx bluefly connect", fold: nil, nav: "devices"),
    Hit(name: "Task, waypoints & airspace", where_: "Setup", words: "qr xctsk turnpoints cup wpt openair import", fold: nil, nav: "task"),
    Hit(name: "Offline maps & region packs", where_: "Setup", words: "download map offline satellite region pack terrain", fold: nil, nav: "offline"),
    Hit(name: "About (version, barometer)", where_: "About", words: "version barometer phone sensors privacy", fold: "about", nav: nil),
    Hit(name: "Flight alert and Flight Alert Radius", where_: "Air traffic", words: "aircraft airliner helicopter adsb traffic flight alert distance radius warning", fold: "traffic", nav: nil),
    Hit(name: "Red alert and Pilot Red Zone (200 or 500 m)", where_: "Air traffic", words: "red alert conflict collision aircraft helicopter 200 500 m sphere zone", fold: "traffic", nav: nil),
    Hit(name: "Amber alert and Pilot Amber Zone (500 m or 1 km)", where_: "Air traffic", words: "amber orange alert aircraft 500 1000 m 1 km", fold: "traffic", nav: nil),
    Hit(name: "Airspace warnings", where_: "Airspace warnings", words: "airspace class ctr tma distance vertical", fold: "air", nav: nil),
    Hit(name: "Quiet in flight (no calls, no notifications)", where_: "Calls & notifications", words: "calls reject notifications do not disturb dnd focus", fold: "quiet", nav: nil),
    Hit(name: "Altitude ceiling and its warning", where_: "Competition", words: "ceiling max height altitude limit warn", fold: "comp", nav: nil),
    Hit(name: "Comp code, start countdown, voice announcements", where_: "Competition", words: "comp code organiser start gate countdown window announcements task voice", fold: "comp", nav: nil),
    Hit(name: "Keep screen on, screen rotation, text size", where_: "Display & units", words: "portrait landscape automatic rotation font size reset pages", fold: "display", nav: nil),
    Hit(name: "Units", where_: "Display & units", words: "metres feet km/h mph knots m/s", fold: "display", nav: nil),
    Hit(name: "Averaging: vario, netto, average vario and netto", where_: "Display & units", words: "smoothing smooth average averaging vario netto damping filter seconds", fold: "display", nav: nil),
    Hit(name: "Put banners and side view back (they can be moved)", where_: "Display & units", words: "banner alert move drag position reset side view warning", fold: "display", nav: nil),
    Hit(name: "Arrival glide ratio", where_: "Glide & landing", words: "arrival glide ratio goal takeoff line reach", fold: "glide", nav: nil),
    Hit(name: "Glide ratio averaging", where_: "Glide & landing", words: "l/d glide average touchdown", fold: "glide", nav: nil),
    Hit(name: "Landing zone (height, glide, satellite when low)", where_: "Glide & landing", words: "landing rings low agl satellite", fold: "glide", nav: nil),
    Hit(name: "Side view", where_: "Glide & landing", words: "terrain ahead side view hills", fold: "glide", nav: nil),
    Hit(name: "Auto zoom, wind arrow, height colours", where_: "Map", words: "wind fixed badge zoom height colours shading", fold: "map", nav: nil),
    Hit(name: "MapTiler key (satellite map)", where_: "Map", words: "satellite maptiler key api", fold: "map", nav: nil),
    Hit(name: "Lee side wind height", where_: "Map", words: "lee red wind height shading", fold: "map", nav: nil),
    Hit(name: "Convergence shading", where_: "Map", words: "convergence calm windy", fold: "map", nav: nil),
    Hit(name: "Layer opacity", where_: "Map", words: "opacity transparency see through kk7 lee triggers landing convergence", fold: "map", nav: nil),
    Hit(name: "Live tracking, public map", where_: "Pilots nearby & live tracking", words: "share position live link nearby public map retrieve", fold: "live", nav: nil),
    Hit(name: "SkyLines / FlyXC, LiveTrack24", where_: "Pilots nearby & live tracking", words: "skylines flyxc livetrack24 lt24 tracking key", fold: "live", nav: nil),
    Hit(name: "Other pilots (OGN) everywhere (testing)", where_: "Pilots nearby & live tracking", words: "ogn other pilots worldwide", fold: "live", nav: nil),
    Hit(name: "Flight archive: public, only me or off", where_: "Flight archive", words: "archive keep flights history my flights air buddies replay server", fold: "arc", nav: nil),
    Hit(name: "RealTime Flight Simulator", where_: "Simulator", words: "simulator simulate demo test fast forward try pilots screenshot", fold: "sim", nav: nil),
    Hit(name: "Spoken readout (🔊 button)", where_: "Sound & voice", words: "speaker read out aloud audio alerts announce altitude values tiles speak", fold: "sound", nav: nil),
    Hit(name: "Vario sound, volume, response", where_: "Sound & voice", words: "beep sink tone audio smooth fast normal test sound", fold: "sound", nav: nil),
    Hit(name: "Voice commands, microphone, Zello", where_: "Sound & voice", words: "mic speech zello ptt push to talk offline speech", fold: "sound", nav: nil),
    Hit(name: "Thermal assistant, zoom, ding", where_: "Thermalling", words: "bubble core thermalling zoom circling ding assistant", fold: "thermal", nav: nil),
    Hit(name: "Calibrate altitude", where_: "GPS & altitude", words: "altitude elevation qnh launch calibrate", fold: "gps", nav: nil),
]

// MARK: - the screen

struct SettingsView: View {
    /// read and used, not observed: observing would redraw Settings with every GPS and vario reading (the flicker)
    private var engine: FlightEngine { FlightEngine.current! }
    @State private var tick = 0
    @ObservedObject private var s = AppSettings.shared
    @State private var open = ""
    @State private var query = ""
    @State private var navTo: String?

    var body: some View {
        let _ = tick
        let _ = Diag.on ? (Diag.settingsBodies += 1) : ()
        ScrollViewReader { proxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 8) {
                    searchBox
                    if !query.trimmingCharacters(in: .whitespaces).isEmpty { searchResults(proxy) } else { sections }
                }
                .padding(.horizontal, 12).padding(.vertical, 8)
            }
            .onChange(of: open) { id in
                guard !id.isEmpty else { return }
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { withAnimation { proxy.scrollTo(id, anchor: .top) } }
            }
        }
        .background(bg.ignoresSafeArea())
        .navigationTitle("Settings")
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                NavigationLink { HelpView() } label: { Image(systemName: "questionmark.circle") }
            }
        }
        .navigationDestination(isPresented: Binding(get: { navTo != nil }, set: { if !$0 { navTo = nil } })) {
            switch navTo {
            case "devices": DevicesView(bt: engine.bluetooth)
            case "task": TaskFilesView()
            default: PacksView()
            }
        }
        .preferredColorScheme(Sky.sun ? .light : .dark)
        .tint(Sky.accent)
    }

    private var searchBox: some View {
        HStack {
            Image(systemName: "magnifyingglass").foregroundStyle(Sky.dim)
            TextField("Search settings", text: $query).foregroundStyle(Sky.text).autocorrectionDisabled()
            if !query.isEmpty { Button { query = "" } label: { Image(systemName: "xmark").foregroundStyle(Sky.dim) } }
        }
        .padding(.horizontal, 12).frame(height: 48)
        .overlay(RoundedRectangle(cornerRadius: 6).stroke(Sky.dim.opacity(0.6), lineWidth: 1))
    }

    private func searchResults(_ proxy: ScrollViewProxy) -> some View {
        let words = query.lowercased().split(separator: " ").map(String.init)
        let hits = HITS.filter { h in let hay = (h.name + " " + h.where_ + " " + h.words).lowercased(); return words.allSatisfy { hay.contains($0) } }
        return VStack(alignment: .leading, spacing: 6) {
            if hits.isEmpty { SNote("No setting found for \"\(query)\". Help (?) explains every feature.") }
            ForEach(Array(hits.enumerated()), id: \.offset) { _, h in
                Button {
                    query = ""
                    if let n = h.nav { navTo = n } else { open = h.fold ?? "" }
                } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(h.name).font(.system(size: 16, weight: .semibold)).foregroundStyle(Sky.text)
                        Text(h.where_).font(.system(size: 12)).foregroundStyle(Sky.dim)
                    }
                    .padding(.horizontal, 14).padding(.vertical, 10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Sky.panelSolid, in: RoundedRectangle(cornerRadius: 10))
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func groupHead(_ t: String) -> some View {
        Text(t).font(.system(size: 12, weight: .bold)).foregroundStyle(Sky.dim).padding(.leading, 4).padding(.top, 14)
    }

    @ViewBuilder private var sections: some View {
        Group {
        groupHead("Setup")
        PilotSection(open: $open)
        SettingsNavRow(icon: "dot.radiowaves.left.and.right", title: "Bluetooth vario", summary: "Connect an external vario or GPS") { DevicesView(bt: engine.bluetooth) }
        SettingsNavRow(icon: "flag.fill", title: "Task, waypoints & airspace", summary: "Load tasks (QR, .xctsk), waypoint and airspace files") { TaskFilesView() }
        SettingsNavRow(icon: "arrow.down.circle.fill", title: "Offline maps & region packs", summary: "Maps, relief and contours without signal") { PacksView() }
        groupHead("All settings A–Z")
        }
        Group {
        AboutSection(open: $open)
        TrafficSection(open: $open)
        AirspaceSection(open: $open)
        QuietSection(open: $open)
        CompSection(open: $open)
        DisplaySection(open: $open)
        ArchiveSection(open: $open)
        GlideSection(open: $open)
        GpsSection(open: $open)
        MapSection(open: $open)
        LiveSection(open: $open)
        SettingsFold(title: "Simulator", summary: engine.isDemo ? "Running" : "RealTime Flight Simulator · \(s.demoPilots) other pilots", open: $open, id: "sim") {
            SButton(engine.isDemo ? "Stop the flight simulator" : "RealTime Flight Simulator", filled: true) {
                if engine.isDemo { engine.stopDemo() } else { engine.startDemo() }
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { tick += 1 }
            }
            .disabled(!engine.isDemo && engine.data.phase == FlightPhase.flying)
            SNote("Flies a simulated flight with thermals in real time: without a task a small FAI triangle, with a task selected it flies the task (start, turnpoints, ESS, goal); both end with a landing. Nothing is recorded or sent.")
            SToggle("Hide the simulator buttons (for screenshots)", $s.demoHideButtons)
            SChoice("Other pilots in the simulator", [0, 5, 10].map { ($0, "\($0)") }, s.demoPilots) { s.demoPilots = $0 }
        }
        SoundSection(open: $open)
        ThermalSection(open: $open)
        }
    }
}

private func f1(_ v: Double) -> String { String(format: "%.1f", v) }
private func altText(_ m: Double) -> String { SettingsInfo.shared.alt(m: m) + " " + SettingsInfo.shared.altLabel() }

// MARK: - Pilot & wing

private struct PilotSection: View {
    @ObservedObject private var s = AppSettings.shared
    @Binding var open: String
    @State private var rev = 0
    @State private var wingMenu = false

    var body: some View {
        SettingsFold(title: "Pilot & wing",
                     summary: s.pilotName.isEmpty ? "Not set – needed for your IGC files" : [s.pilotName, s.gliderType].filter { !$0.isEmpty }.joined(separator: " · "),
                     summaryColor: s.pilotName.isEmpty ? Sky.warn : Sky.dim, open: $open, id: "pilot") {
            SField(label: "Glider (e.g. Ozone Rush 6)", text: $s.gliderType)
            SField(label: "Pilot name", text: $s.pilotName, caps: .words)
            Button { wingMenu = true } label: {
                VStack(alignment: .leading, spacing: 3) {
                    Text("Wing model (tap to choose)").font(.system(size: 12)).foregroundStyle(Sky.dim)
                    HStack {
                        Text(s.polarWing.isEmpty ? "Other wing: \(SettingsInfo.shared.className(cls: s.polarClass))"
                             : "\(s.polarWing)  (\(SettingsInfo.shared.className(cls: s.polarClass)))").foregroundStyle(Sky.text).lineLimit(1)
                        Spacer(); Image(systemName: "chevron.down").foregroundStyle(Sky.text)
                    }
                    .padding(.horizontal, 10).frame(height: 44)
                    .overlay(RoundedRectangle(cornerRadius: 6).stroke(Sky.dim.opacity(0.6), lineWidth: 1))
                }
            }
            .buttonStyle(.plain)
            .sheet(isPresented: $wingMenu) { WingPicker { name, cls in pick(name, cls) } }
            let pd = SettingsInfo.shared.polar(cls: s.polarClass, wing: s.polarWing, trimKmh: 0, trimSink: 0, fullKmh: 0, fullSink: 0)
            HStack(spacing: 8) {
                PolarNum(label: "Trim km/h", stored: s.polarTrimKmh, dflt: pd.trimKmh, decimals: 0, rev: rev) { s.polarTrimKmh = $0 }
                PolarNum(label: "Trim sink m/s", stored: s.polarTrimSink, dflt: pd.trimSink, decimals: 2, rev: rev) { s.polarTrimSink = $0 }
            }
            HStack(spacing: 8) {
                PolarNum(label: "Full bar km/h", stored: s.polarFullKmh, dflt: pd.fullKmh, decimals: 0, rev: rev) { s.polarFullKmh = $0 }
                PolarNum(label: "Full bar sink m/s", stored: s.polarFullSink, dflt: pd.fullSink, decimals: 2, rev: rev) { s.polarFullSink = $0 }
            }
            SNote("XContest direct claim: off on iPhone for now · IGC signing: " + (Secrets.igcSignKey.isEmpty ? "off" : "on"))
            VStack(alignment: .leading, spacing: 3) {
                SField(label: "Your code on live maps (3 letters)", text: Binding(get: { s.mapName }, set: { s.mapName = String($0.trimmingCharacters(in: .whitespaces).uppercased().prefix(3)) }),
                       placeholder: codeOf(s.pilotName).isEmpty ? "e.g. ALT" : codeOf(s.pilotName), caps: .characters)
                SNote("Shown next to your glider on other pilots' maps. Empty: the first 3 letters of your name.")
            }
        }
    }

    private func codeOf(_ name: String) -> String { String(name.filter { $0.isLetter || $0.isNumber }.prefix(3)).uppercased() }

    private func pick(_ name: String, _ cls: String) {
        s.polarWing = name; s.polarClass = cls
        s.polarTrimKmh = 0; s.polarTrimSink = 0; s.polarFullKmh = 0; s.polarFullSink = 0   // back to this wing's figures
        let model = SettingsInfo.shared.gliderOf(wing: name)
        if s.gliderType.isEmpty && !model.isEmpty { s.gliderType = model }
        rev += 1
    }
}

private struct PolarNum: View {
    let label: String
    let stored: Double
    let dflt: Double
    let decimals: Int
    let rev: Int
    let save: (Double) -> Void
    @State private var t = ""
    @State private var shownRev = -1

    var body: some View {
        SField(label: label, text: Binding(get: { t }, set: { x in
            t = String(x.filter { $0.isNumber || $0 == "." }.prefix(5)); save(Double(t) ?? 0)
        }), keyboard: .decimalPad)
        .onAppear { refill() }
        .onChange(of: rev) { _ in refill() }
    }
    private func refill() {
        t = stored > 0 ? String(format: stored == stored.rounded() ? "%.0f" : "%g", stored) : String(format: "%.\(decimals)f", dflt)
    }
}

private struct WingPicker: View {
    let onPick: (String, String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var q = ""
    var body: some View {
        let names = SettingsInfo.shared.wingNames(), classes = SettingsInfo.shared.wingClasses()
        NavigationStack {
            List {
                ForEach(names.indices.filter { q.isEmpty || names[$0].localizedCaseInsensitiveContains(q) }, id: \.self) { i in
                    Button("\(names[i])  ·  \(SettingsInfo.shared.className(cls: classes[i]))") { onPick(names[i], classes[i]); dismiss() }
                        .foregroundStyle(Sky.text)
                }
                Section {
                    ForEach(SettingsInfo.shared.classKeys(), id: \.self) { c in
                        Button("Other wing: " + SettingsInfo.shared.className(cls: c)) { onPick("", c); dismiss() }.foregroundStyle(Sky.dim)
                    }
                }
            }
            .searchable(text: $q)
            .navigationTitle("Wing model").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
        .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
    }
}

// MARK: - About

private struct AboutSection: View {
    @Binding var open: String
    private let hasBaro = CMAltimeter.isRelativeAltitudeAvailable()
    private let hasMotion = CMMotionManager().isDeviceMotionAvailable
    var body: some View {
        SettingsFold(title: "About", summary: "SkyNav \(appVersion()) · \(deviceModel())" + (hasBaro ? "" : " · no barometer"),
                     summaryColor: hasBaro ? Sky.dim : Sky.warn, open: $open, id: "about") {
            Text("SkyNav \(appVersion()) – free paragliding flight computer").foregroundStyle(Sky.text)
            SNote("Updates: download the latest SkyNav.ipa (GitHub release or skynav.co.in/iphone) and install it with Sideloadly again; your settings and flights stay.")
            Text(deviceModel()).font(.system(size: 16, weight: .semibold)).foregroundStyle(Sky.text)
            Text((hasBaro ? "✓" : "✗") + " Barometer").foregroundStyle(hasBaro ? Sky.climb : Sky.strongSink)
            Text((hasMotion ? "✓" : "✗") + " Motion sensors").foregroundStyle(hasMotion ? Sky.climb : Sky.strongSink)
            if !hasBaro { SNote("Without a barometer the vario is slower – a Bluetooth vario is recommended (see Help).") }
            HStack(spacing: 8) {
                NavigationLink { HelpView() } label: { Text("Help").foregroundStyle(Sky.accent).padding(.horizontal, 18).frame(minHeight: 40).overlay(Capsule().stroke(Sky.dim.opacity(0.6), lineWidth: 1)) }
                SButton("Privacy policy") { UIApplication.shared.open(URL(string: "https://skynav.co.in/privacy")!) }
            }
            SNote("Maps © OpenStreetMap contributors, OpenFreeMap · Terrain: Mapzen / AWS Terrain Tiles · Forecast: Open-Meteo · Thermals & skyways: thermal.kk7.ch (Michael von Känel) · Live tracking via SkyLines / FlyXC.")
        }
    }
}

// MARK: - Air traffic

private struct TrafficSection: View {
    @ObservedObject private var s = AppSettings.shared
    @Binding var open: String
    var body: some View {
        SettingsFold(title: "Air traffic",
                     summary: (s.flightAlert ? "Flight alert \(s.flightAlertKm) km" : "Flight alert off") + " · " + (s.trafficRed ? "red \(s.trafficRedM) m" : "red off") + " · " + (s.trafficAmber ? "amber \(s.trafficAmberM) m" : "amber off"),
                     open: $open, id: "traffic") {
            SToggle("Flight alert", $s.flightAlert)
            if s.flightAlert { SChoice("Flight Alert Radius", [5, 10, 20, 30, 50].map { ($0, "\($0) km") }, s.flightAlertKm) { s.flightAlertKm = $0 } }
            SToggle("Red alert", $s.trafficRed)
            if s.trafficRed { SChoice("Pilot Red Zone", [200, 500].map { ($0, "\($0) m") }, s.trafficRedM) { s.trafficRedM = $0 } }
            SToggle("Amber alert", $s.trafficAmber)
            if s.trafficAmber { SChoice("Pilot Amber Zone", [500, 1000].map { ($0, $0 == 1000 ? "1 km" : "\($0) m") }, s.trafficAmberM) { s.trafficAmberM = $0 } }
        }
    }
}

// MARK: - Airspace warnings

private struct AirspaceSection: View {
    @ObservedObject private var s = AppSettings.shared
    @Binding var open: String
    var body: some View {
        SettingsFold(title: "Airspace warnings", summary: !s.airspaceWarn ? "Off" : "\(s.airspaceClasses.count) classes · \(Int(s.airspaceHorizontal)) m sideways · \(Int(s.airspaceVertical)) m vertically",
                     open: $open, id: "air") {
            SToggle("Airspace warnings (banner and sound)", $s.airspaceWarn)
            SNote("They also stay off while Layers → Airspace is off. Loading airspace turns that layer on.")
            Text("Classes to warn of").font(.system(size: 13)).foregroundStyle(Sky.dim)
            FlowLayout(spacing: 6) {
                ForEach(["A", "B", "C", "D", "E", "F", "G", "CTR", "TMA", "R", "P", "Q", "TMZ", "RMZ", "W", "GP"], id: \.self) { c in
                    SChip(text: c, on: s.airspaceClasses.contains(c)) {
                        var a = s.airspaceClasses
                        if let i = a.firstIndex(of: c) { a.remove(at: i) } else { a.append(c) }
                        s.airspaceClasses = a
                    }
                }
            }
            SLabeled("Warn within \(Int(s.airspaceHorizontal)) m sideways") { Slider(value: $s.airspaceHorizontal, in: 100...2000, step: 100) }
            SLabeled("Warn within \(Int(s.airspaceVertical)) m vertically") { Slider(value: $s.airspaceVertical, in: 30...300, step: 10) }
        }
    }
}

// MARK: - Calls & notifications

private struct QuietSection: View {
    @ObservedObject private var s = AppSettings.shared
    @Binding var open: String
    var body: some View {
        SettingsFold(title: "Calls & notifications", summary: "On iPhone: a Focus keeps calls and notifications away in flight", open: $open, id: "quiet") {
            SNote("An iPhone doesn't let apps reject calls or hide notifications. Do the same with a Focus:")
            Text("Settings → Focus → + → Custom → \"Flying\": allow no people and no apps except SkyNav (and Zello if you use it). Turn it on before takeoff in Control Centre. With \"Allow repeated calls\" on, a second call within 3 minutes still comes through, as on Android.")
                .font(.system(size: 14)).foregroundStyle(Sky.text).fixedSize(horizontal: false, vertical: true)
            SButton("Open iPhone Settings") { UIApplication.shared.open(URL(string: UIApplication.openSettingsURLString)!) }
            SNote("The vario, SkyNav's voice and Zello still sound under a Focus.")
        }
    }
}

// MARK: - Competition

private struct CompSection: View {
    @ObservedObject private var s = AppSettings.shared
    @Binding var open: String
    @State private var ceilText = ""
    var body: some View {
        SettingsFold(title: "Competition",
                     summary: [s.compCode.count == 6 ? "Comp \(s.compCode)" + (s.compAutoSend ? " (auto-send)" : "") : nil,
                               s.announcements ? "Voice on" : "Voice off",
                               s.ceiling > 0 ? "ceiling \(altText(s.ceiling))" : "no ceiling"].compactMap { $0 }.joined(separator: " · "),
                     open: $open, id: "comp") {
            SField(label: "Altitude ceiling (\(SettingsInfo.shared.altLabel()) above sea level, empty = off)", text: Binding(get: { ceilText }, set: { v in
                ceilText = String(v.filter { $0.isNumber }.prefix(5))
                let n = Double(ceilText) ?? 0
                s.ceiling = n <= 0 ? 0 : n / SettingsInfo.shared.altFactor()   // typed in the chosen unit, stored in metres
            }), keyboard: .numberPad)
            .onAppear { ceilText = s.ceiling > 0 ? SettingsInfo.shared.alt(m: s.ceiling) : "" }
            if s.ceiling > 0 {
                SLabeled("Warn \(altText(s.ceilingWarn)) before the ceiling") { Slider(value: $s.ceilingWarn, in: 20...300, step: 10) }
            }
            SField(label: "Comp code from the organiser (empty = not in a comp)", text: Binding(get: { s.compCode }, set: { s.compCode = String($0.uppercased().filter { $0.isLetter || $0.isNumber }.prefix(6)) }), caps: .characters)
            if s.compCode.count == 6 {
                SToggle("Send my track to the comp after landing", $s.compAutoSend)
                SNote("Your pilot name (\(s.pilotName.isEmpty ? "not set!" : s.pilotName)) and glider go with the track. You can also send or re-send a flight from Tracklogs.")
            }
            SLabeled("Start countdown \(s.startWindowMin) min before the gate") {
                Slider(value: Binding(get: { Double(s.startWindowMin) }, set: { s.startWindowMin = Int($0) }), in: 1...30, step: 1)
            }
            SToggle("Voice: task started, end of speed section, goal", $s.announcements)
            SToggle("Voice: turnpoint tagged (\"TP01 tagged\")", $s.voiceTagged)
        }
    }
}

// MARK: - Display & units

private struct DisplaySection: View {
    @ObservedObject private var s = AppSettings.shared
    @Binding var open: String
    @State private var pagesReset = false
    @State private var askPagesReset = false
    @State private var movedBack = false
    private func label(_ names: [String], _ labels: [String], _ v: String) -> String { names.firstIndex(of: v).map { labels[$0] } ?? v }
    var body: some View {
        let si = SettingsInfo.shared
        SettingsFold(title: "Display & units",
                     summary: (s.keepScreenOn ? "Screen stays on" : "Screen may turn off") + (s.autoRotate ? " · rotates · " : " · portrait · ") +
                        [label(si.altNames(), si.altLabels(), s.altUnit), label(si.speedNames(), si.speedLabels(), s.speedUnit),
                         label(si.varioNames(), si.varioLabels(), s.varioUnit), label(si.distNames(), si.distLabels(), s.distUnit)].joined(separator: " · "),
                     open: $open, id: "display") {
            SToggle("Keep screen on while flying screen is open", $s.keepScreenOn)
            SToggle("Full screen while flying", $s.fullScreen)
            SNote("No status bar, the home bar fades away, and the map and tiles go to the very edges of the screen.")
            SButton(pagesReset ? "✓ Instrument pages reset" : "Reset Instrument pages") {
                askPagesReset = true
            }
            .alert("Reset instrument pages?", isPresented: $askPagesReset) {
                Button("Reset", role: .destructive) { s.pages = Pages.shared.write(p: Pages.shared.standard()); pagesReset = true }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("All your pages go back to the standard Task and XC layouts. This can't be undone.")
            }
            if OrientationLock.isPad {
                SNote("Screen rotation: on iPad SkyNav always turns with the iPad, portrait or landscape.")
            } else {
                SChoice("Screen rotation", [("PORTRAIT", "Portrait"), ("AUTO", "Automatic")], s.autoRotate ? "AUTO" : "PORTRAIT") { s.autoRotate = $0 == "AUTO" }
            }
            SNote("Automatic: the flying screen turns with the phone; in landscape your tiles are fitted to the wide screen (edit them there to arrange landscape on its own). The landscape split screen is Android only.")
            SChoice("Text size (tile names, map labels and distance rings)", [(0, "Small"), (1, "Medium"), (2, "Large"), (3, "Extra large")], s.textSize) { s.textSize = $0 }
            SSubHead("Banners")
            SNote("Hold a banner or alert about ½ s and drag it to where it hides the least (an aircraft on the map, your glider); it stays there. The side view moves the same way.")
            SButton(movedBack ? "✓ Back in place" : "Put banners and side view back") { s.resetMoves(); movedBack = true }
            SSubHead("Averaging of the numbers")
            SChoice("Vario number smoothed over", [0.5, 1, 2, 3, 5].map { ($0, $0 < 1 ? "½ s" : "\(Int($0)) s") }, s.varioAvgSec) { s.varioAvgSec = $0 }
            SChoice("Netto averaged over (Vector Vario and SkyNav's estimate)", [1, 2, 3, 5, 10].map { ($0, "\($0) s") }, s.nettoAvgSec) { s.nettoAvgSec = $0 }
            SChoice("Average vario and Average netto over", [10, 20, 30, 60].map { ($0, "\($0) s") }, s.avgSec) { s.avgSec = $0 }
            SNote("Short reacts at once but jumps around; long is steady. The vario sound always follows the climb at once. Best climb stays the best 30 s. The glide ratio's averaging is under Glide & landing.")
            SSubHead("Units")
            SChoice("Altitude", Array(zip(si.altNames(), si.altLabels())), s.altUnit) { s.altUnit = $0 }
            SChoice("Distance", Array(zip(si.distNames(), si.distLabels())), s.distUnit) { s.distUnit = $0 }
            SChoice("Speed", Array(zip(si.speedNames(), si.speedLabels())), s.speedUnit) { s.speedUnit = $0 }
            SChoice("Vario", Array(zip(si.varioNames(), si.varioLabels())), s.varioUnit) { s.varioUnit = $0 }
        }
    }
}

// MARK: - Flight archive (Android's FlightArchiveSettings)

private struct ArchiveSection: View {
    @ObservedObject private var s = AppSettings.shared
    @Binding var open: String
    @State private var status: String?
    @State private var busy = false
    @State private var sendProg: String?
    @State private var sessions: Int?
    @State private var askDelete = false
    @State private var signIn = false
    @State private var scanning = false
    @State private var code = ""

    var body: some View {
        SettingsFold(title: "Flight archive", summary: s.flightArchive == "pub" ? "Public · My flights, Air buddies" : (s.flightArchive == "me" ? "Only me · My flights" : "Off"),
                     open: $open, id: "arc") {
            SChoice("Keep my flights", [("pub", "Public"), ("me", "Only me"), ("off", "Off")], s.flightArchive) { s.flightArchive = $0 }
            SNote("Public: in My flights on a computer and in other pilots' Air buddies lists. Only me: only in your My flights. Kept for 2 years.")
            SButton(sendProg ?? "Upload my tracklogs to server") { uploadAll() }.disabled(busy || sendProg != nil || s.flightArchive == "off")
            SButton("Delete all my flights from the server") { askDelete = true }.disabled(busy)
            SButton("Sign in on the computer", filled: true) { signIn = true }.disabled(busy)
            if let st = status { Text(st).font(.system(size: 13)).foregroundStyle(st.hasPrefix("✓") ? Sky.climb : Sky.warn) }
            if let n = sessions, n > 0 {
                SButton("Sign out all linked devices (\(n))") { go("/api/link/revoke", ["all": true]) { _ in loadSessions() } }.disabled(busy)
            }
        }
        .onChange(of: open) { o in if o == "arc" && sessions == nil { loadSessions() } }
        .alert("Delete all your flights from the server?", isPresented: $askDelete) {
            Button("Delete all", role: .destructive) {
                go("/api/arc/delall") { _ in ArchiveClient.forgetAll(); status = "✓ All your flights were deleted from the server"; sessions = 0 }
            }
            Button("Cancel", role: .cancel) {}
        } message: { Text("Every flight the SkyNav server kept for you is deleted for good, and all computers are signed out. The IGC files on this iPhone stay.") }
        .sheet(isPresented: $signIn) {
            NavigationStack {
                VStack(alignment: .leading, spacing: 14) {
                    Text("On the computer open skynav.co.in/flights, then scan its QR code or type its 6 digits.").foregroundStyle(Sky.text)
                    SButton("Scan QR code", filled: true) { scanning = true }
                    SField(label: "or 6 digits", text: Binding(get: { code }, set: { v in
                        code = String(v.filter(\.isNumber).prefix(6))
                        if code.count == 6 { signIn = false; link(code) }
                    }), keyboard: .numberPad)
                    Spacer()
                }
                .padding()
                .navigationTitle("Sign in on the computer").navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { signIn = false } } }
                .sheet(isPresented: $scanning) {
                    QRScannerView { t in scanning = false; signIn = false; link(t) }.ignoresSafeArea()
                }
            }
            .presentationDetents([.medium])
            .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
        }
    }

    private func go(_ path: String, _ extra: [String: Any] = [:], done: @escaping ([String: Any]) -> Void) {
        busy = true; status = nil
        _Concurrency.Task {
            do { let m = try await ArchiveClient.call(path, extra); await MainActor.run { busy = false; done(m) } }
            catch { await MainActor.run { busy = false; status = "⚠ " + error.localizedDescription } }
        }
    }
    private func loadSessions() { go("/api/link/list") { m in sessions = (m["sessions"] as? [Any])?.count ?? 0 } }
    private func link(_ c: String) {
        guard let digits = ArchiveClient.codeOf(c) else { status = "⚠ That isn't a SkyNav sign-in code (6 digits)"; return }
        go("/api/link/confirm", ["code": digits]) { _ in code = ""; loadSessions(); status = "✓ Your computer is signed in" }
    }
    private func uploadAll() {
        sendProg = "Uploading…"
        _Concurrency.Task {
            let r = await ArchiveClient.sendAll(recentDays: 0) { i, t in sendProg = "Uploading \(i) of \(t)…" }
            let there = await ArchiveClient.countOnServer().map { " · \($0) of your flights are on the server now" } ?? ""
            await MainActor.run {
                sendProg = nil
                status = r.total == 0 && r.error == nil ? "✓ Nothing new to upload\(there)"
                    : (r.error == nil ? "✓ \(r.sent) flights uploaded\(there)" : "⚠ \(r.sent) of \(r.total) uploaded. Last problem: \(r.error!)\(there)")
            }
        }
    }
}

// MARK: - Glide & landing

private struct GlideSection: View {
    @ObservedObject private var s = AppSettings.shared
    @Binding var open: String
    var body: some View {
        SettingsFold(title: "Glide & landing",
                     summary: "arrival glide \(f1(s.arrivalGlide))" + (s.landingAreaAgl > 0 ? " · landing zone below \(altText(s.landingAreaAgl))" : " · no landing zone") + " · side view " + (s.sideViewAuto ? "near hills" : "always"),
                     open: $open, id: "glide") {
            SChoice("Glide ratio (L/D tile and touchdown dot) averaged over", [5, 10, 20, 30, 60].map { ($0, "\($0) s") }, s.glideAvgSec) { s.glideAvgSec = $0 }
            SNote("Short reacts at once to the speed bar or sink but jumps around; long is steady.")
            SLabeled("Glide ratio for arrival (takeoff line, goal, side view): \(f1(s.arrivalGlide))") { Slider(value: $s.arrivalGlide, in: 4...12, step: 0.5) }
            SChoice("Landing zone: show below", [0.0, 100, 150, 200, 300, 400, 500].map { ($0, $0 == 0 ? "Off" : altText($0)) }, s.landingAreaAgl) { s.landingAreaAgl = $0 }
            if s.landingAreaAgl > 0 {
                let p = s.polar()
                SChoice("Landing zone glide (outer ring)", [0.0, 5, 6, 7, 8, 9].map { ($0, $0 == 0 ? "My wing (\(f1(p.trimKmh / p.trimSink / 3.6)))" : "\(Int($0))") }, s.landingGlide) { s.landingGlide = $0 }
                SNote("Two rings around you once you're this low above the ground: the outer one at the better of this glide and the one you're getting now, the inner at a glide 30% worse (sinking air, the turns of your approach). Both are worked out with the wind and the terrain, so they're short upwind and towards rising ground. Not on a hill (the ground within 500 m rising or falling 100 m or more): low there you're soaring the slope, so it stays off.")
                SToggle("Satellite map when low", $s.landingSatellite)
                SNote(s.maptilerKey.isEmpty ? "Needs a MapTiler key (Settings → Map)." : "Below the landing zone height the map turns to satellite, so you see the real fields, trees and wires to pick your landing; back to your map once you're 50 m higher, or landed.")
            }
            SChoice("Side view (when on in Layers)", [("AUTO", "Only near hills"), ("ALWAYS", "Always")], s.sideViewAuto ? "AUTO" : "ALWAYS") { s.sideViewAuto = $0 == "AUTO" }
            SNote("Only near hills: appears while you glide towards a hill within 5 km that you'd pass less than 50 m above (or not clear), hides when it's behind you or you circle. Its ✕ closes it until the next hill (or until you land, when set to Always).")
        }
    }
}

// MARK: - GPS & altitude

private struct GpsSection: View {
    /// read and used, not observed: observing would redraw Settings with every GPS and vario reading (the flicker)
    private var engine: FlightEngine { FlightEngine.current! }
    @State private var tick = 0
    @Binding var open: String
    @State private var calib = false
    @State private var elev = ""
    @State private var done = false
    var body: some View {
        let _ = tick
        SettingsFold(title: "GPS & altitude", summary: engine.isOff ? "GPS & vario off" : (engine.gpsOk ? "GPS & vario on" : "Waiting for GPS"), open: $open, id: "gps") {
            SButton(done ? "✓ Altitude set" : "Calibrate altitude") { elev = ""; calib = true }
            SButton("Turn off GPS & vario") { engine.turnOff() }
                .disabled(engine.data.phase == FlightPhase.flying)
        }
        .alert("Calibrate altitude", isPresented: $calib) {
            TextField("Elevation here (\(SettingsInfo.shared.altLabel()))", text: $elev).keyboardType(.numbersAndPunctuation)
            Button("Set") {
                if let n = Double(elev) { engine.setKnownAltitude(n / SettingsInfo.shared.altFactor()); done = true }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Without this the altitude is set from GPS. For the best accuracy, on launch type its known elevation" +
                 (engine.data.hasFix ? " (now \(altText(engine.data.altitude)))." : "."))
        }
        // the status line again every 2 s (not with every reading)
        .onReceive(Timer.publish(every: 2, on: .main, in: .common).autoconnect()) { _ in tick += 1 }
    }
}

// MARK: - Map

private struct MapSection: View {
    @ObservedObject private var s = AppSettings.shared
    @Binding var open: String
    private func lee(_ v: String) -> String { v == "AUTO" ? "Auto" : (v == "GROUND" ? "Ground" : (Double(v).map { altText($0) } ?? v)) }
    private func opacity(_ label: String, _ v: Binding<Double>) -> some View {
        SLabeled("\(label) \(Int((v.wrappedValue * 100).rounded()))%") {
            Slider(value: Binding(get: { v.wrappedValue }, set: { v.wrappedValue = ($0 * 20).rounded() / 20 }), in: 0.1...1)
        }
    }
    var body: some View {
        SettingsFold(title: "Map", summary: "lee wind \(lee(s.leeWindHeight))" + (s.autoZoomXc ? " · auto zoom" : "") + (s.maptilerKey.isEmpty ? " · no satellite key" : " · satellite key set"),
                     open: $open, id: "map") {
            SToggle("Auto zoom by height", $s.autoZoomXc)
            SToggle("Show +/− zoom buttons", $s.zoomButtons)
            SChoice("Convergence calm shading", [("REL", "Only where calmer than around"), ("ALL", "All wind under 8 km/h (like Windy)")], s.convCalmAll ? "ALL" : "REL") { s.convCalmAll = $0 == "ALL" }
            SChoice("Height colours (SkyNav map)", [("FIXED", "Fixed"), ("REL", "Relative to screen")], s.adaptiveColours ? "REL" : "FIXED") { s.adaptiveColours = $0 == "REL" }
            SChoice("Lee side: wind at", ["AUTO", "GROUND", "1200", "1500", "2000", "2500", "3000"].map { ($0, lee($0)) }, s.leeWindHeight) { s.leeWindHeight = $0 }
            SField(label: "MapTiler key (satellite map, free)", text: Binding(get: { s.maptilerKey }, set: { s.maptilerKey = $0.trimmingCharacters(in: .whitespaces) }), caps: .never)
            SChoice("Wind arrow", [("RING", "Around the compass"), ("FIXED", "Fixed (hold and drag to move)")], s.windFixed ? "FIXED" : "RING") { s.windFixed = $0 == "FIXED" }
            SSubHead("Layer opacity")
            opacity("Convergence", $s.convergenceOpacity)
            opacity("kk7 hotspots", $s.kk7Opacity)
            opacity("Landing zone", $s.landingOpacity)
            opacity("Lee side", $s.leeOpacity)
            opacity("Thermal triggers", $s.triggersOpacity)
        }
    }
}

// MARK: - Pilots nearby & live tracking

private struct LiveSection: View {
    @ObservedObject private var s = AppSettings.shared
    @Binding var open: String
    var body: some View {
        SettingsFold(title: "Pilots nearby & live tracking",
                     summary: ([s.shareLive ? "Sharing on" : "Sharing off"] + (s.shareLive && s.publicMap ? ["public map"] : []) + (s.showNearby ? ["showing nearby pilots"] : [])
                               + (s.skylinesEnabled ? ["SkyLines"] : []) + (s.lt24Enabled ? ["LiveTrack24"] : [])).joined(separator: " · "),
                     open: $open, id: "live") {
            SettingsNavRow(icon: "person.3.fill", title: "SkyNav Buddies", summary: "Pilots around you: which ones show on your map") { BuddiesView() }
            SToggle("LiveTrack24: also send my track there", $s.lt24Enabled)
            if s.lt24Enabled {
                SField(label: "LiveTrack24 username", text: $s.lt24User, caps: .never)
                SField(label: "LiveTrack24 password", text: $s.lt24Pass, secure: true)
                SNote("Your own LiveTrack24 account (livetrack24.com). The password stays on this iPhone (keychain): only a one-time token is sent.")
                SChoice("Who sees my LiveTrack24 track", [(0, "Everyone"), (2, "Friends only"), (1, "Only me")], s.lt24Privacy) { s.lt24Privacy = $0 }
                if Secrets.lt24AppKey.isEmpty { SNote("This build has no LiveTrack24 app key: sending is off.", color: Sky.warn) }
            }
            SNote("Layers → Other pilots (OGN) shows paragliders and hang gliders on other apps and trackers (OGN) within 60 km, as nearby SkyNav pilots.")
            SToggle("Show me on the Public SkyNav live tracking", $s.publicMap)
            SToggle("Share my position while flying", $s.shareLive)
            SToggle("Show nearby SkyNav pilots on my map", $s.showNearby)
            SToggle("SkyLines: send my position (shows you on FlyXC.app)", $s.skylinesEnabled)
            if s.skylinesEnabled {
                SField(label: "SkyLines live tracking key", text: Binding(get: { s.skylinesKey }, set: { s.skylinesKey = $0.filter { $0.isLetter || $0.isNumber } }), placeholder: "e.g. 1A2B3C4D", caps: .characters)
                let ok = SkyLines.shared.parseKey(s: s.skylinesKey) != nil
                SNote(ok ? "✓ Key looks valid" : "Key from skylines.aero → Settings → Tracking", color: ok ? Sky.climb : Sky.dim)
            }
        }
    }
}

// MARK: - Sound & voice

private struct SoundSection: View {
    /// read and used, not observed: observing would redraw Settings with every GPS and vario reading (the flicker)
    private var engine: FlightEngine { FlightEngine.current! }
    @State private var tick = 0
    @ObservedObject private var s = AppSettings.shared
    @Binding var open: String
    @State private var playing = false
    @State private var picking = false
    @State private var mic = AVAudioSession.sharedInstance().recordPermission
    @State private var speech = SFSpeechRecognizer.authorizationStatus()
    private let resp = [(0, "Fast"), (1, "Normal"), (2, "Smooth")]

    var body: some View {
        let picked = readout()
        SettingsFold(title: "Sound & voice",
                     summary: (s.audioEnabled ? "Vario \(Int(s.audioVolume * 100))% · \(resp.first { $0.0 == s.varioResponse }?.1 ?? "")" : "Vario sound off") +
                        (mic == .granted ? " · microphone allowed" : " · microphone not allowed"),
                     open: $open, id: "sound") {
            SSubHead("Spoken readout (🔊)")
            Text(picked.isEmpty ? "Nothing chosen yet." : "🔊 reads, in this order: " + picked.map { $0.title }.joined(separator: ", "))
                .font(.system(size: 14)).foregroundStyle(Sky.text)
            SButton(picked.isEmpty ? "Choose what to hear…" : "Change what to hear…") { picking = true }
            SNote("Tap 🔊 (top right of the map, above the compass needle) to hear them; hold it to change them. Values not available yet are skipped.")
            SChoice("Also read out in flight every", [0, 1, 2, 5, 10].map { ($0, $0 == 0 ? "Off" : "\($0) min") }, s.readoutEveryMin) { s.readoutEveryMin = $0 }
            SSubHead("Vario sound")
            SToggle("Audio vario", $s.audioEnabled)
            SLabeled("Climb beep from \(f1(s.climbThreshold)) m/s") { Slider(value: $s.climbThreshold, in: 0...1, step: 0.1) }
            SButton(playing ? "Playing… sink → climb" : "Play test sound") {
                guard !playing else { return }
                playing = true; engine.playTestSound { playing = false }
            }
            SChoice("Response", resp, s.varioResponse) { s.varioResponse = $0 }
            SLabeled("Sink tone below \(f1(s.sinkThreshold)) m/s") { Slider(value: $s.sinkThreshold, in: -5...(-1), step: 0.5) }
            SLabeled("Volume \(Int(s.audioVolume * 100))%") { Slider(value: $s.audioVolume, in: 0.1...1) }
            SSubHead("Voice commands")
            SNote("Tap the mic on the flying screen and say \"find Mangesh\", \"go to TP1\", \"show page 2\"…")
            SToggle("Bluetooth button (camera shutter remote)", $s.volumeKeyRemote)
            SNote("Pair the remote in the iPhone's Bluetooth settings. Most shutter remotes send \"volume up\": tap = voice command, double-tap = 🔊 readout, and SkyNav puts the volume back. While this is on, the phone's own volume-up button does the same (volume down stays volume).")
            RemoteKeysSetup()
            SToggle("Headphone buttons as remote", $s.headsetKeys)
            SNote("For Bluetooth headphones such as Shokz OpenRun, while SkyNav is open (also with the screen off): press play/pause = voice command, double- or triple-press = 🔊 readout. iOS gives these buttons only to an app whose sound doesn't mix with others, so with this on, music in other apps pauses while SkyNav runs (Zello and navigation voices still come through). Talking on Zello: use Zello's own button.")
            Button {
                if mic == .undetermined { AVAudioSession.sharedInstance().requestRecordPermission { ok in DispatchQueue.main.async { mic = ok ? .granted : .denied } } }
                else { UIApplication.shared.open(URL(string: UIApplication.openSettingsURLString)!) }
            } label: {
                NavRowLabel(icon: "mic.fill", title: mic == .granted ? "Microphone: allowed" : "Microphone: tap to allow",
                            summary: mic == .granted ? "SkyNav listens only after you tap the mic" : "Needed for voice commands")
            }.buttonStyle(.plain)
            Button {
                if speech == .notDetermined { SFSpeechRecognizer.requestAuthorization { st in DispatchQueue.main.async { speech = st } } }
                else { UIApplication.shared.open(URL(string: UIApplication.openSettingsURLString)!) }
            } label: {
                let onDevice = SFSpeechRecognizer(locale: Locale(identifier: "en-US"))?.supportsOnDeviceRecognition == true
                NavRowLabel(icon: "waveform", title: "Speech recognition: " + (speech == .authorized ? "allowed" : "tap to allow"),
                            summary: onDevice ? "English works offline on this iPhone" : "Offline English: Settings → General → Keyboard → Dictation")
            }.buttonStyle(.plain)
        }
        .sheet(isPresented: $picking) { ReadoutPicker() }
    }

    private func readout() -> [Inst] {
        let all = Pages.shared.instruments()
        return s.readoutInsts.split(separator: ",").compactMap { n in all.first { $0.name == String(n) } }
    }
}

/// What 🔊 reads out: the tiles' list, ticked in the order to hear them (the number shows the order).
struct ReadoutPicker: View {
    @ObservedObject private var s = AppSettings.shared
    @Environment(\.dismiss) private var dismiss
    @State private var picked: [String] = []
    var body: some View {
        NavigationStack {
            List {
                SNote("Tick what you want to hear, in the order to hear it (the number shows the order).")
                ForEach(Pages.shared.groups(), id: \.name) { g in
                    Section {
                        ForEach(Pages.shared.inGroup(g: g), id: \.name) { inst in
                            let n = picked.firstIndex(of: inst.name)
                            Button {
                                if let n { picked.remove(at: n) } else { picked.append(inst.name) }
                            } label: {
                                VStack(alignment: .leading, spacing: 2) {
                                    HStack {
                                        Text(n != nil ? "☑" : "☐").font(.system(size: 18)).foregroundStyle(n != nil ? Sky.accent : Sky.dim)
                                        Text(inst.title).foregroundStyle(Sky.text).frame(maxWidth: .infinity, alignment: .leading)
                                        if let n { Text("\(n + 1)").bold().foregroundStyle(Sky.accent) }
                                    }
                                    Text(inst.desc).font(.system(size: 12)).foregroundStyle(Sky.dim)
                                }
                            }
                            .listRowBackground(n != nil ? Sky.accent.opacity(0.15) : Color.clear)
                        }
                    } header: { Text(g.title.uppercased()).font(.system(size: 12, weight: .bold)).foregroundStyle(Sky.accent) }
                }
            }
            .listStyle(.plain)
            .navigationTitle("🔊 What to hear").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button(picked.isEmpty ? "Save" : "Save \(picked.count)") { s.readoutInsts = picked.joined(separator: ","); dismiss() } }
                ToolbarItem(placement: .bottomBar) { if !picked.isEmpty { Button("Clear") { picked = [] } } }
            }
            .onAppear { picked = s.readoutInsts.split(separator: ",").map(String.init) }
        }
        .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
    }
}

// MARK: - Thermalling

private struct ThermalSection: View {
    @ObservedObject private var s = AppSettings.shared
    @Binding var open: String
    private let modes = [("OFF", "Off"), ("ZOOM", "Zoom only"), ("BUBBLES", "Bubbles")]
    private func x(_ v: Double) -> String { (v == v.rounded() ? String(Int(v)) : String(v)) + "×" }
    var body: some View {
        SettingsFold(title: "Thermalling",
                     summary: "Assistant: \(modes.first { $0.0 == s.thermalMode }?.1 ?? "")" + (s.thermalMode != "OFF" ? " · \(x(s.thermalZoomScale)) zoom" : "") + (s.thermalSound ? " · ding" : ""),
                     open: $open, id: "thermal") {
            SChoice("Assistant", modes, s.thermalMode) { s.thermalMode = $0 }
            if s.thermalMode != "OFF" {
                SChoice("Assistant zoom", [0.75, 1, 1.25, 1.5, 2, 3].map { ($0, x($0)) }, s.thermalZoomScale) { s.thermalZoomScale = $0 }
            }
            SToggle("Thermal ding when it's time to adjust your turn", $s.thermalSound)
        }
    }
}



/// Settings → Sound & voice → Remote keys: tap an action, then press the remote's key for it (as Android's).
/// Whatever the key sends is recorded, so key names don't matter. One key does one thing.
struct RemoteKeysSetup: View {
    @State private var keys = RemoteKeys.saved
    @State private var open = false
    @State private var learning: RemoteKeys.Act?
    @State private var note: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Button { open.toggle(); stop() } label: {
                NavRowLabel(icon: "dot.radiowaves.left.and.right", title: "Remote keys" + (keys.isEmpty ? "" : ": \(keys.count) set"),
                            summary: "A Bluetooth remote's keys to zoom, pan the map and change pages · tap to set")
            }.buttonStyle(.plain)
            if open { panel }
        }
        .onDisappear { stop() }
    }

    private var panel: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Pair the remote in the iPhone's Bluetooth settings first. Then tap an action and press the key you want for it. " +
                 "An iPhone app sees only some keys: volume up/down, brightness up/down, play/pause, next, previous, and the keys of remotes that work as a keyboard (arrows, Enter…). Others do nothing here.")
                .font(.system(size: 13)).foregroundStyle(Sky.dim)
            ForEach(RemoteKeys.Act.allCases, id: \.self) { a in row(a) }
            if let n = note { Text(n).font(.system(size: 13)).foregroundStyle(Sky.text) }
            Text("On the flying screen: zoom works as the + / − buttons (an auto zoom becomes closer or wider). Panning leaves follow mode; " +
                 "\"Back to my position\" follows you again. A key set to volume up or down: the phone's own volume button does the same. " +
                 "Volume up not noticed? Turn the volume down a little first: at full volume it changes nothing. " +
                 "With a key set to brightness up or down, SkyNav keeps the screen one step below full brightness (otherwise \"brighter\" changes nothing) and puts it back after each press.")
                .font(.system(size: 12)).foregroundStyle(Sky.dim)
            HStack {
                Spacer()
                if !keys.isEmpty { Button("Clear all") { save([:]); stop(); note = nil } }
                Button("Done") { open = false; stop() }
            }
        }
        .padding(12)
        .background(Sky.panelSolid, in: RoundedRectangle(cornerRadius: 10))
        .padding(.vertical, 6)
    }

    private func row(_ a: RemoteKeys.Act) -> some View {
        let k = keys[a]
        let now = learning == a
        return HStack {
            Text(a.label).font(.system(size: 15, weight: .semibold)).foregroundStyle(Sky.text)
            Spacer()
            Text(now ? "Press the key now…" : k.map(RemoteKeys.name) ?? "Not set")
                .font(.system(size: 14)).foregroundStyle(now ? Sky.accent : (k != nil ? Sky.text : Sky.dim))
            if k != nil && !now {
                Button("Clear") { var m = keys; m[a] = nil; save(m) }.font(.system(size: 14))
            }
        }
        .padding(.vertical, 8)
        .contentShape(Rectangle())
        .onTapGesture { if now { stop() } else { learn(a) } }
    }

    private func learn(_ a: RemoteKeys.Act) {
        note = nil; learning = a
        RemoteKeys.learner = { k in
            let st = AppSettings.shared
            if k == "vol+" && st.volumeKeyRemote {
                note = "Volume up is the Bluetooth button (camera shutter) above. Press another key, or switch that off first."; return
            }
            if ["play", "next", "prev"].contains(k) && st.headsetKeys {
                note = "That key is a headphone button (voice and readout) while \"Headphone buttons as remote\" is on. Press another key, or switch that off first."; return
            }
            var m = keys.filter { $0.value != k }; m[a] = k
            save(m)
            note = a.label + ": " + RemoteKeys.name(k)
            stop()
        }
    }

    private func stop() { if RemoteKeys.learning { RemoteKeys.learner = nil }; learning = nil }
    private func save(_ m: [RemoteKeys.Act: String]) { keys = m; AppSettings.shared.remoteKeys = RemoteKeys.write(m) }
}
