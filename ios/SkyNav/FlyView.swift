import SwiftUI
import SkyNavCore

/// The flying screen, laid out as Android's FlyScreen: the map; the compass ring around the glider; the instrument
/// pages; the top bar (☰ menu · clock and status · ☀ sunlight mode · mic · layers); under it the flight time, 🔊 and
/// the compass needle; the voice panel and the banners (movable); the re-centre button at the right edge.
struct FlyView: View {
    @EnvironmentObject var engine: FlightEngine
    @ObservedObject private var settings = AppSettings.shared
    @StateObject private var mapHandle = MapHandle()
    @State private var follow = true
    @State private var sheet: Sheet?
    @State private var noReadout = false

    enum Sheet: String, Identifiable { case layers, settings, task, gotoList, tracklogs, readout; var id: String { rawValue } }

    var body: some View {
        let d = engine.data
        ZStack(alignment: .top) {
            SkyMapView(engine: engine, settings: settings, follow: $follow, handle: mapHandle)
                .ignoresSafeArea()

            // distance rings, thermal bubbles and the core: under the compass ring
            AroundGlider(map: mapHandle.map, d: d, rings: settings.layer(.rings), thermalMode: settings.thermalMode, tick: mapHandle.glider)
                .ignoresSafeArea()

            // compass ring around the glider (Layers → Compass ring), turning with the map
            if settings.layer(.compass), let g = mapHandle.glider {
                CompassRing(center: g, mapBearing: mapHandle.bearing, track: d.track, moving: d.groundSpeed > 1.5, wind: d.wind)
                    .ignoresSafeArea()
            }

            // the instrument pages (shared layouts, as on Android), over the whole screen
            InstrumentPagesView(data: d)
                .padding(.top, 64).padding(.bottom, 4)

            // the side view floats over the bottom of the screen, half see-through (Layers → Side view)
            if settings.layer(.sideView), engine.sideNeeded, let sv = engine.sideView {
                MovableSideView(calc: sv)
            }

            VStack(spacing: 6) {
                topBar(d)
                ZStack(alignment: .topTrailing) {
                    if d.phase == FlightPhase.flying {
                        HStack(spacing: 3) {
                            Circle().fill(Sky.accent).frame(width: 9, height: 9).padding(1.5).background(Color.white, in: Circle())
                            OutlinedText(text: Fmt.shared.duration(sec: d.flightSeconds), size: 18, weight: .semibold)
                        }
                        .frame(maxWidth: .infinity).padding(.top, 4)
                    }
                    VStack(alignment: .trailing, spacing: 8) {
                        // 🔊 spoken readout of the values chosen in Settings → Sound & voice → Spoken readout
                        SpeakerButton(onHold: { sheet = .readout }) {
                            if settings.readoutInsts.isEmpty { sheet = .readout } else if !engine.readOut() { noReadout = true }
                        }
                        CompassNeedle(mapBearing: mapHandle.bearing, northUp: settings.northUp) {
                            settings.northUp.toggle(); follow = true
                        }
                    }
                }
                VoicePanel(voice: engine.voice)
                StatusBanners()
            }
            .padding(.horizontal, 6)

            // re-centre: appears when you've panned away from the glider (right edge, as on Android)
            if !follow {
                HStack {
                    Spacer()
                    Button { follow = true } label: {
                        Image(systemName: "location.north.fill").font(.system(size: 26, weight: .bold)).foregroundStyle(.white)
                            .frame(width: 54, height: 54).background(Sky.c(0x1F4FD1), in: Circle())
                    }
                    .padding(.trailing, 10)
                }
                .frame(maxHeight: .infinity).offset(y: -60)
            }
        }
        .preferredColorScheme(.dark)
        .environmentObject(mapHandle)
        .onChange(of: engine.followRequested) { req in if req { follow = true; engine.followRequested = false } }
        .alert("None of the chosen values is available yet", isPresented: $noReadout) { Button("OK") {} }
        .sheet(item: $mapHandle.picked) { p in GoToDialog(p: p).environmentObject(engine) }
        .sheet(item: $sheet) { which in
            Group {
                switch which {
                case .layers: LayersSheet()
                case .settings: NavigationStack { SettingsView().toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done") { sheet = nil } } } }
                case .task: NavigationStack { TaskFilesView().toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done") { sheet = nil } } } }
                case .gotoList: GoToList { w in engine.goTo(w); sheet = nil }
                case .tracklogs: NavigationStack { TracklogsView().toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done") { sheet = nil } } } }
                case .readout: ReadoutPicker()
                }
            }
            .environmentObject(engine).environmentObject(mapHandle)
        }
    }

    // MARK: top bar, as Android's TopBar

    private func topBar(_ d: FlightData) -> some View {
        HStack(spacing: 4) {
            Menu {
                mainMenu(d)
            } label: {
                Image(systemName: "line.3.horizontal").font(.system(size: 19, weight: .semibold)).foregroundStyle(Sky.glassIcon)
                    .frame(width: 38, height: 38).background(Sky.glass, in: Circle()).overlay(Circle().stroke(Sky.glassEdge, lineWidth: 1))
                    .padding(3)
            }
            StatusItems(data: d, gpsOk: engine.gpsOk, baro: engine.baroAvailable,
                        btStatus: engine.bluetooth.status, btBattery: engine.bluetooth.battery)
                .lineLimit(1).minimumScaleFactor(0.6)
            Spacer(minLength: 4)
            GlassButton(system: Sky.sun ? "moon" : "sun.max") { settings.sunTheme.toggle() }
            GlassButton(system: engine.voice.listening ? "mic.slash.fill" : "mic.fill",
                        background: engine.voice.listening ? Sky.c(0xD32F2F) : nil) { engine.voice.toggle() }
            GlassButton(system: "square.3.layers.3d") { sheet = .layers }
        }
    }

    /// ☰: actions (as Android's MainMenu); preferences are in Settings.
    @ViewBuilder private func mainMenu(_ d: FlightData) -> some View {
        Button { sheet = .task } label: { Label("Select task to fly", systemImage: "list.bullet.rectangle") }
        Button { sheet = .gotoList } label: { Label("Go to waypoint…", systemImage: "location.north.line") }
        if d.phase == FlightPhase.flying {
            Button { engine.endFlightNow() } label: { Label("End flight now", systemImage: "airplane.arrival") }
        } else {
            Button { engine.startFlightManually() } label: { Label("Start flight manually", systemImage: "airplane.departure") }
        }
        if settings.shareLive, let url = URL(string: settings.liveServer.trimmingCharacters(in: CharacterSet(charactersIn: "/ ")) + "/live/" + settings.deviceId) {
            ShareLink(item: url, message: Text("Follow my flight live: \(url.absoluteString)")) { Label("Share live tracking link", systemImage: "square.and.arrow.up") }
        } else {
            Button { engine.status = "Switch on \"Share my position while flying\" in Settings → Pilots nearby & live tracking" } label: {
                Label("Share live tracking link", systemImage: "square.and.arrow.up")
            }
        }
        if d.hasFix {
            ShareLink(item: locationText(d)) { Label("Send my location", systemImage: "location.fill") }
        } else {
            Button { engine.status = "No GPS position yet" } label: { Label("Send my location", systemImage: "location.fill") }
        }
        Button { sheet = .tracklogs } label: { Label("View tracklogs", systemImage: "clock.arrow.circlepath") }
        Button { engine.editLayoutRequested = true } label: { Label("Edit instrument layout", systemImage: "square.grid.3x3") }
        Button { sheet = .settings } label: { Label("Settings", systemImage: "gearshape") }
        Link(destination: URL(string: "https://skynav.co.in/guide")!) { Label("Help", systemImage: "questionmark.circle") }
    }

    private func locationText(_ d: FlightData) -> String {
        let ll = String(format: "%.5f,%.5f", d.lat, d.lon)
        let f = DateFormatter(); f.dateFormat = "HH:mm"
        let time = f.string(from: Date(timeIntervalSince1970: Double(d.timeMs) / 1000))
        let state = d.phase == FlightPhase.flying ? "Flying" : (d.phase == FlightPhase.landed ? "Landed" : "On the ground")
        return "My location (\(time)): \(ll)\n\(state) · \(Fmt.shared.altStr(m: d.altitude))\nhttps://maps.google.com/?q=\(ll)"
    }
}

/// 🔊 spoken readout: the same round see-through button as the compass needle; hold to choose what it reads.
struct SpeakerButton: View {
    let onHold: () -> Void
    let onTap: () -> Void
    var body: some View {
        Image(systemName: "speaker.wave.2.fill").font(.system(size: 18, weight: .semibold)).foregroundStyle(Sky.glassIcon)
            .frame(width: 38, height: 38).background(Sky.glass, in: Circle()).overlay(Circle().stroke(Sky.glassEdge, lineWidth: 1))
            .padding(3)
            .contentShape(Circle())
            .onTapGesture(perform: onTap)
            .onLongPressGesture(minimumDuration: 0.5, perform: onHold)
    }
}

/// ☰ → Go to waypoint…: the waypoints, nearest first, with distance, bearing and elevation.
struct GoToList: View {
    @EnvironmentObject var engine: FlightEngine
    @Environment(\.dismiss) private var dismiss
    let onPick: (Waypoint) -> Void
    @State private var q = ""
    var body: some View {
        let d = engine.data
        let list = engine.waypointList
            .filter { q.isEmpty || $0.name.localizedCaseInsensitiveContains(q) || $0.code.localizedCaseInsensitiveContains(q) }
            .sorted { a, b in !d.hasFix ? a.name < b.name :
                Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: a.lat, lon2: a.lon) < Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: b.lat, lon2: b.lon) }
        NavigationStack {
            List(list, id: \.self) { w in
                Button { onPick(w) } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(w.name).foregroundStyle(Sky.text)
                        if d.hasFix {
                            Text("\(Fmt.shared.distStr(m: Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: w.lat, lon2: w.lon))) · \(Int(Geo.shared.bearing(lat1: d.lat, lon1: d.lon, lat2: w.lat, lon2: w.lon)))° · \(Int(w.elevation)) m")
                                .font(.system(size: 12)).foregroundStyle(Sky.dim)
                        }
                    }
                }
            }
            .overlay { if engine.waypointList.isEmpty { Text("No waypoints loaded: Settings → Task, waypoints & airspace").foregroundStyle(Sky.dim).padding() } }
            .searchable(text: $q)
            .navigationTitle("Go to").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
        .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
    }
}

/// ☰ → View tracklogs: the recorded flights (IGC files), newest first, to share.
struct TracklogsView: View {
    @State private var files: [URL] = []
    var body: some View {
        List {
            if files.isEmpty { Text("No flights recorded yet.").foregroundStyle(.secondary) }
            ForEach(files, id: \.self) { f in
                ShareLink(item: f) {
                    VStack(alignment: .leading) {
                        Text(f.deletingPathExtension().lastPathComponent).foregroundStyle(Sky.text)
                        Text(((try? f.resourceValues(forKeys: [.fileSizeKey]).fileSize).map { ByteCountFormatter.string(fromByteCount: Int64($0), countStyle: .file) }) ?? "")
                            .font(.caption).foregroundStyle(Sky.dim)
                    }
                }
            }
            Section { Text("Also in the Files app → On My iPhone → SkyNav → igc.").font(.footnote).foregroundStyle(.secondary) }
        }
        .navigationTitle("Tracklogs")
        .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
        .onAppear {
            let dir = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("igc")
            files = ((try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.contentModificationDateKey])) ?? [])
                .filter { $0.pathExtension.lowercased() == "igc" }
                .sorted { ((try? $0.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast) >
                          ((try? $1.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast) }
        }
    }
}

/// What the voice heard, its answer, and a numbered list to choose from.
struct VoicePanel: View {
    @ObservedObject var voice: Voice
    var body: some View {
        if voice.listening || voice.message != nil || !voice.choices.isEmpty {
            VStack(alignment: .leading, spacing: 4) {
                if voice.listening { Text(voice.heard.isEmpty ? "Listening…" : voice.heard).italic() }
                if let m = voice.message { Text(m).bold() }
                ForEach(Array(voice.choices.enumerated()), id: \.offset) { i, c in
                    Button("\(i + 1). \(c.label)  \(c.detail)") { voice.pick(i + 1) }
                }
            }
            .padding(10).frame(maxWidth: .infinity, alignment: .leading)
            .background(.black.opacity(0.7), in: RoundedRectangle(cornerRadius: 12))
            .padding(.horizontal, 12)
            .onTapGesture { voice.message = nil }
        }
    }
}

