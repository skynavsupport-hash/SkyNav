import SwiftUI
import MapLibre
import SkyNavCore

/// The flying screen, laid out as Android's FlyScreen: the map; the compass ring around the glider; the instrument
/// pages; the top bar (☰ menu · clock and status · ☀ sunlight mode · mic · layers); under it the flight time, 🔊 and
/// the compass needle; the voice panel and the banners (movable); the re-centre button at the right edge.
struct FlyView: View {
    @EnvironmentObject var engine: FlightEngine
    @ObservedObject private var forecast = ForecastStore.shared
    @ObservedObject private var settings = AppSettings.shared
    @StateObject private var mapHandle = MapHandle()
    @State private var follow = true
    /// last time the pilot moved the map by hand: in flight, following comes back 10 s after it (as Android's)
    @State private var lastMapTouch: Date?
    @Environment(\.scenePhase) private var scenePhase
    @State private var sheet: Sheet?
    @State private var noReadout = false
    @State private var confirmExit = false
    @State private var menuOpen = false
    /// Landscape: 🔊 and the compass needle in the top row, +/− on the right below it (the corners stay free)
    @State private var wideTop = UIScreen.main.bounds.width > UIScreen.main.bounds.height
    /// Android's dialog cards opened from ☰
    @State private var card: Card?
    enum Card { case selectTask, gotoList }

    enum Sheet: String, Identifiable { case layers, settings, task, gotoList, tracklogs, readout, help, buddies; var id: String { rawValue } }

    var body: some View {
        let _ = Diag.on ? (Diag.flyBodies += 1) : ()
        let d = engine.data
        ZStack(alignment: .top) {
            SkyMapView(engine: engine, settings: settings, follow: $follow, handle: mapHandle)
                .ignoresSafeArea()

            // distance rings, thermal bubbles, core, compass ring with the heading line and wind, your glider: redrawn
            // every frame with the camera, on their own (the rest of the screen only when the flight data changes)
            AroundGliderLayer(cam: mapHandle.cam, map: mapHandle.map, d: d, settings: settings,
                              heading: engine.heading, compassHeading: engine.compassHeading, shownWind: ForecastStore.shared.windToShow(d),
                              landingSpot: engine.landingSpot)

            // the instrument pages (shared layouts, as on Android), over the whole screen edge to edge, the top bar's
            // strip and the safe-area margins too (its buttons stay on top); tile positions count from below that strip
            InstrumentPagesView(data: d, topRoom: 64, fullScreen: settings.fullScreen)
                .padding(.bottom, settings.fullScreen ? 0 : 4)
                .ignoresSafeArea(edges: settings.fullScreen ? .all : [])

            // the side view floats over the bottom of the screen, half see-through (Layers → Side view)
            if settings.layer(.sideView), engine.sideNeeded, !engine.sideClosed, let sv = engine.sideView {
                MovableSideView(calc: sv) { engine.sideClosed = true }
            }

            VStack(spacing: 6) {
                topBar(d)
                ZStack(alignment: .topTrailing) {
                    Color.clear.frame(height: 1)
                    if d.phase == FlightPhase.flying {
                        HStack(spacing: 3) {
                            Circle().fill(Sky.accent).frame(width: 9, height: 9).padding(1.5).background(Color.white, in: Circle())
                            OutlinedText(text: Fmt.shared.duration(sec: d.flightSeconds), size: 18, weight: .semibold)
                        }
                        .frame(maxWidth: .infinity).padding(.top, 4)
                    }
                    // + / − zoom (gloves, stylus): on the left edge below ☰, the same round buttons as the others
                    // (landscape: on the right edge, where 🔊 and the needle are in portrait)
                    if settings.zoomButtons && !wideTop {
                        VStack(spacing: 0) {
                            GlassButton(system: "plus") { MapZoomNudge.nudge(1) }.accessibilityLabel("Zoom in")
                            GlassButton(system: "minus") { MapZoomNudge.nudge(-1) }.accessibilityLabel("Zoom out")
                        }
                        .frame(maxWidth: .infinity, alignment: wideTop ? .topTrailing : .topLeading)
                    }
                    if !wideTop { VStack(alignment: .trailing, spacing: 8) {
                        // 🔊 spoken readout of the values chosen in Settings → Sound & voice → Spoken readout
                        SpeakerButton(onHold: { sheet = .readout }) {
                            if settings.readoutInsts.isEmpty { sheet = .readout } else if !engine.readOut() { noReadout = true }
                        }
                        NeedleLayer(cam: mapHandle.cam, northUp: settings.northUp) {
                            settings.northUp.toggle(); follow = true
                        }
                    } }
                }
                .frame(maxWidth: .infinity, alignment: .topTrailing)
                VoicePanel(voice: engine.voice)
                StatusBanners()
            }
            .padding(.horizontal, 6)
            // full screen: at the sides the buttons go to the edges as the tiles do (in landscape the notch sits
            // mid-side, away from the corner buttons); top and bottom keep the safe area
            .ignoresSafeArea(edges: settings.fullScreen ? .horizontal : [])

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
        .preferredColorScheme(Sky.sun ? .light : .dark)
        .environmentObject(mapHandle)
        .onAppear {
            Diag.start(engine) { sheet = .settings }
            RemoteKeys.flying = { a in remoteAction(a) }
        }
        .onDisappear { RemoteKeys.flying = nil }
        .onReceive(NotificationCenter.default.publisher(for: UIDevice.orientationDidChangeNotification)) { _ in
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { wideTop = UIScreen.main.bounds.width > UIScreen.main.bounds.height }
        }
        // full screen while flying, as XCTrack: no status bar, and the home indicator fades away
        .statusBarHidden(settings.fullScreen)
        .persistentSystemOverlays(settings.fullScreen ? .hidden : .automatic)
        .onChange(of: mapHandle.showBox) { b in
            guard let b, let m = mapHandle.map else { return }
            follow = false; sheet = nil; mapHandle.showBox = nil
            m.setVisibleCoordinateBounds(MLNCoordinateBounds(sw: CLLocationCoordinate2D(latitude: b.south, longitude: b.west),
                                                             ne: CLLocationCoordinate2D(latitude: b.north, longitude: b.east)),
                                         edgePadding: UIEdgeInsets(top: 80, left: 30, bottom: 80, right: 30), animated: true, completionHandler: nil)
        }
        .onChange(of: engine.followRequested) { req in if req { follow = true; engine.followRequested = false } }
        .modifier(AutoFollow(follow: $follow, lastMapTouch: $lastMapTouch, engine: engine, scenePhase: scenePhase))
        .modifier(AirspaceTapSheet(handle: mapHandle, engine: engine))
        .modifier(LandingPrompt(engine: engine))
        .alert("None of the chosen values is available yet", isPresented: $noReadout) { Button("OK") {} }
        .alert("Exit SkyNav?", isPresented: $confirmExit) {
            Button("Exit", role: .destructive) { engine.turnOff() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text(engine.data.phase == FlightPhase.flying ? "You are still flying. The flight will be saved, then GPS, vario and live tracking stop."
                 : "GPS, vario and live tracking stop. Open SkyNav again (or tap Start) whenever you need it.")
        }
        .overlay { if engine.isOff { OffScreen { engine.turnOn() } } }
        // a pilot, aircraft, thermal or point tapped: Android's card in the middle of the screen (not a sheet)
        .overlay {
            if let t = mapHandle.tapped {
                TappedCard(what: t, onClose: { mapHandle.tapped = nil }, onBuddies: { mapHandle.tapped = nil; sheet = .buddies })
            } else if let p = mapHandle.picked {
                PointCard(p: p, onClose: { mapHandle.picked = nil })
            } else if card == .selectTask {
                SelectTaskCard(onClose: { card = nil }, onEdit: { sheet = .task })
            } else if card == .gotoList {
                // a waypoint picked: its card with distance, arrival and Go to (as Android)
                GoToListCard(onClose: { card = nil }) { w in card = nil; mapHandle.picked = PickedPoint(lat: w.lat, lon: w.lon, waypoint: w) }
            }
        }
        // ☰ open: Android's dropdown, a solid card under the button (the system menu's see-through blur flickered
        // over the moving map)
        .overlay(alignment: .topLeading) {
            if menuOpen {
                ZStack(alignment: .topLeading) {
                    Color.black.opacity(0.001).ignoresSafeArea().onTapGesture { menuOpen = false }
                    MainMenuList(demo: engine.isDemo, flying: engine.data.phase == FlightPhase.flying,
                                 liveLink: settings.shareLive ? URL(string: settings.liveServer.trimmingCharacters(in: CharacterSet(charactersIn: "/ ")) + "/live/" + settings.deviceId) : nil,
                                 act: { a in menuOpen = false; menuDo(a) })
                        .equatable()
                        .padding(.leading, 8).padding(.top, 52).padding(.bottom, 8)
                }
            }
        }
        .sheet(item: $sheet) { which in
            Group {
                switch which {
                case .layers: LayersSheet()
                case .settings: NavigationStack { SettingsView().toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done") { sheet = nil } } } }
                case .task: NavigationStack { TaskFilesView().toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done") { sheet = nil } } } }
                case .gotoList: GoToList { w in engine.goTo(w); sheet = nil }
                case .tracklogs: NavigationStack { FlightsView().toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done") { sheet = nil } } } }
                case .readout: ReadoutPicker()
                case .help: NavigationStack { HelpView().toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done") { sheet = nil } } } }
                case .buddies: NavigationStack { BuddiesView().toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done") { sheet = nil } } } }
                }
            }
            .environmentObject(engine).environmentObject(mapHandle)
        }
    }

    // MARK: top bar, as Android's TopBar

    private func topBar(_ d: FlightData) -> some View {
        HStack(spacing: 4) {
            // ☰ on its own: redrawn only when its items change, not with every reading (an open menu flickered)
            Button { menuOpen.toggle() } label: {
                Image(systemName: "line.3.horizontal").font(.system(size: 19, weight: .semibold)).foregroundStyle(Sky.glassIcon)
                    .frame(width: 38, height: 38).background(Sky.glass, in: Circle()).overlay(Circle().stroke(Sky.glassEdge, lineWidth: 1))
                    .padding(3)
            }
            StatusItems(data: d, gpsOk: engine.gpsOk, baro: engine.baroAvailable,
                        btStatus: engine.bluetooth.status, btBattery: engine.bluetooth.battery)
                .lineLimit(1).minimumScaleFactor(0.6)
            Spacer(minLength: 4)
            GlassButton(system: Sky.sun ? "moon" : "sun.max") { settings.sunTheme.toggle() }
            if wideTop {
                SpeakerButton(onHold: { sheet = .readout }) {
                    if settings.readoutInsts.isEmpty { sheet = .readout } else if !engine.readOut() { noReadout = true }
                }
                NeedleLayer(cam: mapHandle.cam, northUp: settings.northUp) { settings.northUp.toggle(); follow = true }
                // landscape: + and − up here too (plenty of room)
                if settings.zoomButtons {
                    GlassButton(system: "plus") { MapZoomNudge.nudge(1) }.accessibilityLabel("Zoom in")
                    GlassButton(system: "minus") { MapZoomNudge.nudge(-1) }.accessibilityLabel("Zoom out")
                }
            }
            GlassButton(system: engine.voice.listening ? "mic.slash.fill" : "mic.fill",
                        background: engine.voice.listening ? Sky.c(0xD32F2F) : nil) { engine.voice.toggle() }
            GlassButton(system: "square.3.layers.3d") { sheet = .layers }
        }
    }

    /// Remote keys (Settings → Sound & voice → Remote keys)
    private func remoteAction(_ a: RemoteKeys.Act) {
        switch a {
        case .ZOOM_IN: MapZoomNudge.nudge(1)
        case .ZOOM_OUT: MapZoomNudge.nudge(-1)
        case .PAN_UP: pan(0, -1)
        case .PAN_DOWN: pan(0, 1)
        case .PAN_LEFT: pan(-1, 0)
        case .PAN_RIGHT: pan(1, 0)
        case .PAGE_NEXT: engine.pageRequest = (nil, 1)
        case .PAGE_PREV: engine.pageRequest = (nil, -1)
        case .RECENTER: follow = true
        }
    }

    /// a third of the screen that way; leaves follow mode, as a swipe does
    private func pan(_ fx: CGFloat, _ fy: CGFloat) {
        guard let m = mapHandle.map else { return }
        follow = false
        let c = m.convert(m.centerCoordinate, toPointTo: m)
        let p = CGPoint(x: c.x + fx * m.bounds.width / 3, y: c.y + fy * m.bounds.height / 3)
        m.setCenter(m.convert(p, toCoordinateFrom: m), animated: true)
    }

    private func menuDo(_ a: MainMenuList.Action) {
        switch a {
        case .stopDemo: engine.stopDemo()
        case .task: card = .selectTask
        case .gotoList: card = .gotoList
        case .endFlight: engine.endFlightNow()
        case .startFlight: engine.startFlightManually()
        case .liveOff: engine.status = "Switch on \"Share my position while flying\" in Settings → Pilots nearby & live tracking"
        case .sendLocation:
            let d = engine.data
            if d.hasFix { shareSheet(locationText(d)) } else { engine.status = "No GPS position yet" }
        case .tracklogs: sheet = .tracklogs
        case .editLayout: engine.editLayoutRequested = true
        case .settings: sheet = .settings
        case .help: sheet = .help
        case .exit: confirmExit = true
        }
    }

    /// The share sheet for text made now (the location when it's tapped, not when the menu was drawn).
    private func shareSheet(_ text: String) {
        let vc = UIActivityViewController(activityItems: [text], applicationActivities: nil)
        var top = UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first?.rootViewController
        while let p = top?.presentedViewController { top = p }
        vc.popoverPresentationController?.sourceView = top?.view
        top?.present(vc, animated: true)
    }

    private func locationText(_ d: FlightData) -> String {
        let ll = String(format: "%.5f,%.5f", d.lat, d.lon)
        let f = DateFormatter(); f.dateFormat = "HH:mm"
        let time = f.string(from: Date(timeIntervalSince1970: Double(d.timeMs) / 1000))
        let state = d.phase == FlightPhase.flying ? "Flying" : (d.phase == FlightPhase.landed ? "Landed" : "On the ground")
        return "My location (\(time)): \(ll)\n\(state) · \(Fmt.shared.altStr(m: d.altitude))\nhttps://maps.google.com/?q=\(ll)"
    }
}

/// ☰: actions (as Android's MainMenu, a dropdown card); preferences are in Settings.
struct MainMenuList: View, Equatable {
    enum Action { case stopDemo, task, gotoList, endFlight, startFlight, liveOff, sendLocation, tracklogs, editLayout, settings, help, exit }
    let demo: Bool
    let flying: Bool
    let liveLink: URL?
    var sun = Sky.sun
    let act: (Action) -> Void
    static func == (a: MainMenuList, b: MainMenuList) -> Bool { a.demo == b.demo && a.flying == b.flying && a.liveLink == b.liveLink && a.sun == b.sun }

    private func row(_ title: String, _ icon: String, _ a: Action, red: Bool = false) -> some View {
        Button { act(a) } label: { label(title, icon, red: red) }.buttonStyle(.plain)
    }
    private func label(_ title: String, _ icon: String, red: Bool = false) -> some View {
        HStack(spacing: 14) {
            Image(systemName: icon).font(.system(size: 18)).frame(width: 24)
            Text(title).font(.system(size: 16))
            Spacer(minLength: 0)
        }
        .foregroundStyle(red ? Sky.strongSink : Sky.text)
        .padding(.horizontal, 16).frame(height: 46).contentShape(Rectangle())
    }

    var body: some View {
        // scrolls when the screen is too short for it (iPhone in landscape cut off Settings, Help and Exit)
        ViewThatFits(in: .vertical) {
            items
            ScrollView { items }
        }
        .frame(width: 270)
        .background(RoundedRectangle(cornerRadius: 6).fill(Sky.sun ? Sky.c(0xF3EDF7) : Sky.c(0x2B2930)))
        .shadow(color: .black.opacity(0.35), radius: 10, y: 4)
    }

    private var items: some View {
        VStack(alignment: .leading, spacing: 0) {
            if demo { row("Stop the flight simulator", "stop.fill", .stopDemo) }
            row("Select task to fly", "list.bullet.rectangle", .task)
            row("Go to waypoint…", "location.north.line", .gotoList)
            if !demo {
                if flying { row("End flight now", "airplane.arrival", .endFlight) }
                else { row("Start flight manually", "airplane.departure", .startFlight) }
            }
            if let url = liveLink {
                ShareLink(item: url, message: Text("Follow my flight live: \(url.absoluteString)")) { label("Share live tracking link", "square.and.arrow.up") }
                    .buttonStyle(.plain)
            } else { row("Share live tracking link", "square.and.arrow.up", .liveOff) }
            row("Send my location", "location.fill", .sendLocation)
            row("View tracklogs", "clock.arrow.circlepath", .tracklogs)
            row("Edit instrument layout", "square.grid.3x3", .editLayout)
            row("Settings", "gearshape", .settings)
            row("Help", "questionmark.circle", .help)
            Divider().overlay(Sky.dim.opacity(0.4))
            row("Exit SkyNav", "power", .exit, red: true)
        }
        .padding(.vertical, 6)
    }
}

/// The overlays that move with the map every frame (Android draws them inside its CameraScope).
private struct AroundGliderLayer: View {
    @ObservedObject var cam: CameraState
    let map: MLNMapView?
    let d: FlightData
    let settings: AppSettings
    let heading: Double
    let compassHeading: Bool
    let shownWind: (Wind, Bool)?
    var landingSpot = false

    var body: some View {
        ZStack {
            AroundGlider(map: map, d: d, rings: settings.layer(.rings), thermalMode: settings.thermalMode, tick: cam.glider)
                .ignoresSafeArea()
            if settings.layer(.compass), let g = cam.glider {
                CompassRing(center: g, mapBearing: cam.bearing, track: heading, moving: compassHeading || d.groundSpeed > 1.5,
                            wind: settings.windFixed ? nil : shownWind?.0, windIsForecast: shownWind?.1 ?? false,
                            windAlpha: landingSpot ? 0.7 : 1, windOut: landingSpot)
                    .ignoresSafeArea()
            }
            if settings.windFixed, d.hasFix, let w = shownWind {
                FixedWindBadge(wind: w.0, forecast: w.1, mapBearing: cam.bearing)
                    .movable("wind")
                    .padding(.top, UIScreen.main.bounds.height * 0.32).padding(.leading, UIScreen.main.bounds.width * 0.2)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            }
            // your glider on top of the bubbles, core, ring and heading line
            if let g = cam.glider, d.hasFix {
                GliderMark(at: g, rotation: heading - cam.bearing).ignoresSafeArea()
            }
        }
    }
}

private struct NeedleLayer: View {
    @ObservedObject var cam: CameraState
    let northUp: Bool
    let onTap: () -> Void
    var body: some View { CompassNeedle(mapBearing: cam.bearing, northUp: northUp, action: onTap) }
}

/// After Exit SkyNav: everything is stopped; an iPhone app can't close itself, so this says so.
struct OffScreen: View {
    let onStart: () -> Void
    var body: some View {
        VStack(spacing: 16) {
            Image(systemName: "power").font(.system(size: 44)).foregroundStyle(Sky.dim)
            Text("SkyNav is off").font(.title2.bold()).foregroundStyle(Sky.text)
            Text("GPS, vario, sound and live tracking are stopped. Swipe SkyNav away, or start it again here.")
                .multilineTextAlignment(.center).foregroundStyle(Sky.dim).padding(.horizontal, 30)
            Button(action: onStart) { Text("Start SkyNav").bold().padding(.horizontal, 24).padding(.vertical, 10) }
                .buttonStyle(.borderedProminent).tint(Sky.accent).foregroundStyle(.black)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Sky.bg.ignoresSafeArea())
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
            // as Android: the answer goes away by itself 5 s after the last change (not while listening or choosing)
            .task(id: "\(voice.message ?? "")|\(voice.listening)|\(voice.choices.count)") {
                guard !voice.listening, voice.choices.isEmpty, voice.message != nil else { return }
                try? await _Concurrency.Task.sleep(nanoseconds: 5_000_000_000)
                if !_Concurrency.Task.isCancelled && !voice.listening && voice.choices.isEmpty { voice.message = nil }
            }
        }
    }
}



/// In flight, following comes back by itself (as Android's): 10 s after whatever switched it off (a pan, a stray touch
/// of a glove on a big iPad screen, Show area…), and at once when you come back to SkyNav from another app. On the
/// ground the map stays where you leave it. (Its own modifier: the flying screen's body is already long for the compiler.)
private struct AutoFollow: ViewModifier {
    @Binding var follow: Bool
    @Binding var lastMapTouch: Date?
    let engine: FlightEngine
    let scenePhase: ScenePhase

    func body(content: Content) -> some View {
        content
            .onReceive(NotificationCenter.default.publisher(for: .skyNavMapTouched)) { _ in lastMapTouch = Date() }
            .onChange(of: follow) { f in if !f { lastMapTouch = Date() } }   // counts from when it was switched off
            .task {
                while !_Concurrency.Task.isCancelled {
                    try? await _Concurrency.Task.sleep(nanoseconds: 2_000_000_000)
                    let quiet = lastMapTouch.map { Date().timeIntervalSince($0) >= 10 } ?? true
                    if !follow && quiet && engine.data.phase == FlightPhase.flying { follow = true }
                }
            }
            .onChange(of: scenePhase) { p in
                if p == .active && engine.data.phase == FlightPhase.flying { follow = true }
            }
    }
}


/// "Has your flight ended?" after a landing was detected, as Android: save, still flying, or discard (asked once more:
/// a real flight thrown away by a slip of the finger can't be brought back). Saved by itself after 2 minutes.
private struct LandingPrompt: ViewModifier {
    @ObservedObject var engine: FlightEngine
    @State private var confirmDiscard = false
    func body(content: Content) -> some View {
        content
            .alert("Has your flight ended?", isPresented: Binding(get: { engine.landingPrompt && !confirmDiscard }, set: { _ in })) {
                Button("Yes, save flight") { engine.answerLanding(save: true) }
                Button("No, still flying") { engine.answerLanding(save: nil) }
                Button("Discard: not a flight", role: .destructive) { confirmDiscard = true }
            } message: {
                Text("You seem to have landed. The flight will be saved automatically in 2 minutes if you don't answer.")
            }
            .alert("Discard this recording?", isPresented: $confirmDiscard) {
                Button("Discard", role: .destructive) { confirmDiscard = false; engine.answerLanding(save: false) }
                Button("Keep it", role: .cancel) { confirmDiscard = false }
            } message: {
                Text("It won't be saved in Tracklogs or sent anywhere. Use this for ground handling, drives or a false start, not for a real flight.")
            }
    }
}
