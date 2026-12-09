import SwiftUI
import CoreLocation
import SkyNavCore

/*
 * The banners under the top bar, as Android's StatusBannersList (FlyScreen.kt, TaskInstruments.kt): GPS help, the
 * takeoff thermal cue, an aircraft conflict (red/amber with the way out), the flight alert (nearest aircraft), Go to,
 * task moments, the start countdown, the altitude ceiling and the most urgent airspace. The whole stack can be held
 * ~½ s and dragged to where it hides the least; it stays there (Settings → Display & units → Put banners back).
 */

// MARK: - movable (Android's Modifier.movable)

private struct Movable: ViewModifier {
    let key: String
    @ObservedObject private var s = AppSettings.shared
    @State private var drag: CGSize = .zero
    @State private var dragging = false
    /// Where it is without the move (and its size), on the screen: to keep it whole on the screen.
    @State private var base: CGRect = .zero

    private func offset() -> CGSize {
        let W = UIScreen.main.bounds.width, H = UIScreen.main.bounds.height
        let fx = CGFloat(s.moveX(key)) * W + drag.width, fy = CGFloat(s.moveY(key)) * H + drag.height
        let x = base.width >= W ? 0 : min(max(fx, -base.minX), W - base.maxX)
        let y = base.height >= H ? 0 : min(max(fy, -base.minY), H - base.maxY)
        return CGSize(width: x, height: y)
    }

    func body(content: Content) -> some View {
        let o = offset()
        content
            .background(GeometryReader { g in
                let f = g.frame(in: .global)
                Color.clear
                    .onAppear { base = f.offsetBy(dx: -o.width, dy: -o.height) }
                    .onChange(of: f) { nf in if !dragging { base = nf.offsetBy(dx: -o.width, dy: -o.height) } }
            })
            .overlay(RoundedRectangle(cornerRadius: 12).stroke(dragging ? Sky.c(0xFFA000) : .clear, lineWidth: 2))
            .offset(o)
            .gesture(LongPressGesture(minimumDuration: 0.5)
                .onEnded { _ in dragging = true; UIImpactFeedbackGenerator(style: .medium).impactOccurred() }
                .sequenced(before: DragGesture())
                .onChanged { v in if case .second(true, let d?) = v { drag = d.translation } }
                .onEnded { _ in
                    let o = offset()
                    s.setMove(key, Double(o.width / UIScreen.main.bounds.width), Double(o.height / UIScreen.main.bounds.height))
                    drag = .zero; dragging = false
                })
    }
}

extension View {
    /// Hold ~½ s and drag to move it; it stays there (one place per [key]).
    func movable(_ key: String) -> some View { modifier(Movable(key: key)) }
}

// MARK: - the stack

struct StatusBanners: View {
    @EnvironmentObject var engine: FlightEngine
    @EnvironmentObject var mapHandle: MapHandle
    @ObservedObject private var s = AppSettings.shared

    var body: some View {
        let d = engine.data
        VStack(spacing: 6) {
            if !engine.isDemo { GpsHelpBanner(hasFix: d.hasFix) }
            if engine.isDemo && !s.demoHideButtons { DemoBanner() }
            if let cue = d.thermalCue?.intValue, d.phase != FlightPhase.flying { ThermalCueBanner(cue: cue, trend: d.tempTrend?.doubleValue) }
            if let c = engine.conflict { ConflictBanner(c: c).onTapGesture { mapHandle.tapped = Tapped(id: "t:*") } }
            if let n = engine.trafficNear, engine.conflict?.alert.t.id != n.t.id { FlightAlertBar(a: n, data: d) }
            if let g = d.goTo { GoToBanner(g: g, d: d) { engine.goTo(nil) } }
            TaskEventBanner(event: engine.taskEvent)
            StartBanner(d: d, task: engine.task, windowMin: s.startWindowMin)
            CeilingBanner(altitude: d.altitude, hasFix: d.hasFix && d.phase == FlightPhase.flying, ceiling: s.ceiling, warnBand: s.ceilingWarn)
            AirspaceBanner(warnings: d.airspaceWarnings)
            if !engine.status.isEmpty {
                HStack {
                    Text(engine.status).font(.system(size: 13)).foregroundStyle(Sky.text).multilineTextAlignment(.center).frame(maxWidth: .infinity)
                    Button("OK") { engine.status = "" }.foregroundStyle(Sky.accent)
                }
                .padding(.horizontal, 8).padding(.vertical, 6)
                .background(Sky.panel, in: RoundedRectangle(cornerRadius: 8))
            }
        }
        // in landscape as wide as in portrait (the screen's shorter side), centred, so the map shows on both sides
        .frame(maxWidth: min(UIScreen.main.bounds.width, UIScreen.main.bounds.height))
        .frame(maxWidth: .infinity)
        .movable("ban_port")
    }
}

private func bannerText(_ t: String, _ size: CGFloat, _ w: Font.Weight = .bold, _ c: Color = .black) -> some View {
    Text(t).font(.system(size: size, weight: w)).foregroundStyle(c).lineLimit(1).minimumScaleFactor(0.6)
}

/// Why the GPS dot is red, and the fix in one tap (Android's GpsHelpBanner, with the iPhone's reasons).
private struct GpsHelpBanner: View {
    let hasFix: Bool
    @State private var noFixSince: Date?
    @State private var hidden = false
    @State private var auth = CLLocationManager().authorizationStatus
    @State private var precise = CLLocationManager().accuracyAuthorization == .fullAccuracy

    var body: some View {
        TimelineView(.periodic(from: .now, by: 3)) { t in
            content(now: t.date)
        }
        .onAppear { refresh() }
        .onChange(of: hasFix) { f in if f { hidden = false; noFixSince = nil } else { noFixSince = Date() } }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.didBecomeActiveNotification)) { _ in refresh() }
    }

    private func refresh() {
        let m = CLLocationManager()
        auth = m.authorizationStatus; precise = m.accuracyAuthorization == .fullAccuracy
        if !hasFix && noFixSince == nil { noFixSince = Date() }
    }

    @ViewBuilder private func content(now: Date) -> some View {
        let settings = { UIApplication.shared.open(URL(string: UIApplication.openSettingsURLString)!) }
        if auth == .denied || auth == .restricted {
            row("GPS off: allow Location for SkyNav", "Tap to fix", settings)
        } else if !precise && auth != .notDetermined {
            row("GPS off: allow Precise location for SkyNav", "Tap to fix", settings)
        } else if !hasFix, let since = noFixSince, now.timeIntervalSince(since) > 45, !hidden {
            row("Waiting for GPS satellites · go outside under open sky", "OK") { hidden = true }
        }
    }

    private func row(_ text: String, _ action: String, _ tap: @escaping () -> Void) -> some View {
        HStack {
            Text(text).font(.system(size: 15, weight: .bold)).foregroundStyle(.black).multilineTextAlignment(.center).frame(maxWidth: .infinity)
            Text(action).font(.system(size: 13)).foregroundStyle(.black)
        }
        .padding(.horizontal, 12).padding(.vertical, 6)
        .background(Sky.warn, in: RoundedRectangle(cornerRadius: 12))
        .onTapGesture(perform: tap)
    }
}

/// The simulator's controls: ■ stop, ⏩ fast forward (1× → 4× → 16×), ✈ test aircraft.
private struct DemoBanner: View {
    @EnvironmentObject var engine: FlightEngine
    var body: some View {
        HStack(spacing: 8) {
            Button { engine.stopDemo() } label: {
                RoundedRectangle(cornerRadius: 2).fill(.black).frame(width: 11, height: 11)
                    .frame(width: 34, height: 34).background(Sky.accent, in: Circle())
            }
            Button { engine.demoFaster() } label: {
                Text(engine.demoSpeedShown > 1 ? "⏩ \(engine.demoSpeedShown)×" : "⏩").font(.system(size: 15, weight: .bold))
                    .foregroundStyle(engine.demoSpeedShown > 1 ? .black : .white)
                    .padding(.horizontal, 12).padding(.vertical, 7)
                    .background(engine.demoSpeedShown > 1 ? Sky.accent : Color.black.opacity(0.6), in: Capsule())
            }
            Button { engine.demoTestPlane() } label: {
                Text("✈ test").font(.system(size: 15, weight: .bold)).foregroundStyle(.white)
                    .padding(.horizontal, 12).padding(.vertical, 7).background(Color.black.opacity(0.6), in: Capsule())
            }
            Spacer()
        }
    }
}

/// Takeoff thermal cue: warm air reaching launch, stronger when the wind picks up too.
private struct ThermalCueBanner: View {
    let cue: Int
    let trend: Double?
    var body: some View {
        HStack {
            Text(cue >= 2 ? "Warm air arriving · wind picking up" : "Warm air arriving").font(.system(size: 15, weight: .bold)).foregroundStyle(.black).frame(maxWidth: .infinity)
            Text(trend.map { String(format: "%+.1f °C/min", $0) } ?? "").font(.system(size: 13)).foregroundStyle(.black)
        }
        .padding(.horizontal, 12).padding(.vertical, 6)
        .background(Sky.climb, in: RoundedRectangle(cornerRadius: 12))
    }
}

/// Aircraft drawn as Android draws it: a plane, or a helicopter for kind "H".
struct TrafficGlyph: View {
    let kind: UInt16
    let color: Color
    var size: CGFloat = 36
    var body: some View {
        Image(systemName: kind == 72 ? "fanblades.fill" : "airplane").font(.system(size: size * 0.75, weight: .bold)).foregroundStyle(color)
            .frame(width: size, height: size)
    }
}

/// Aircraft conflict (ADS-B): red when its path enters the red zone around you, amber within the amber zone; with
/// the way out (turn right / left, go down). 70 % see-through.
private struct ConflictBanner: View {
    let c: TrafficAlert.Conflict
    var body: some View {
        let a = c.alert, red = c.level == 2
        let fg: Color = red ? .white : Sky.c(0x1A1200)
        VStack(spacing: 2) {
            HStack(spacing: 6) {
                TrafficGlyph(kind: a.t.kind, color: fg)
                bannerText("\(Fmt.shared.distStr(m: a.distM)) · \(a.dz >= 0 ? "+" : "−")\(Fmt.shared.alt(m: Double(abs(a.dz)))) \(Fmt.shared.altU)" +
                           (a.inS > 0 ? " · in \(a.inS) s" : " · now"), 26, .bold, fg)
            }
            if let ad = c.advice {
                bannerText((ad == TrafficAlert.Advice.right ? "➜ " : (ad == TrafficAlert.Advice.left ? "⬅ " : "⬇ ")) + ad.show, 33, .black, fg)
            }
        }
        .padding(.horizontal, 14).padding(.vertical, 8)
        .frame(maxWidth: .infinity)
        .background(red ? Sky.c(0xD50000, 0.7) : Sky.c(0xFF8F00, 0.7), in: RoundedRectangle(cornerRadius: 12))
    }
}

/// Flight alert: the nearest aircraft within the chosen distance (✕: not this one again while it stays near).
private struct FlightAlertBar: View {
    @EnvironmentObject var engine: FlightEngine
    @EnvironmentObject var mapHandle: MapHandle
    @ObservedObject private var s = AppSettings.shared
    let a: TrafficAlert.Alert
    let data: FlightData
    var body: some View {
        let km = Double(s.flightAlertKm) * 1000
        let more = engine.traffic.filter { $0.age(nowMs: nowMs()) <= 60 && TrafficAlert.shared.distanceNow(t: $0, lat: data.lat, lon: data.lon) <= km }.count - 1
        HStack(spacing: 4) {
            TrafficGlyph(kind: a.t.kind, color: .white)
            bannerText([a.t.callsign.isEmpty ? a.t.type : a.t.callsign, Fmt.shared.distStr(m: a.distM),
                        "\(a.dz >= 0 ? "+" : "−")\(Fmt.shared.alt(m: Double(abs(a.dz)))) \(Fmt.shared.altU)"].filter { !$0.isEmpty }.joined(separator: " · "), 22, .bold, .white)
                .frame(maxWidth: .infinity)
            if more > 0 {
                Text("+\(more)").font(.system(size: 20, weight: .bold)).foregroundStyle(Sky.c(0x1A237E))
                    .padding(.horizontal, 7).padding(.vertical, 1).background(.white, in: RoundedRectangle(cornerRadius: 10))
            }
            Button { engine.dismissFlight(a.t.id) } label: {
                Text("✕").font(.system(size: 26, weight: .bold)).foregroundStyle(.white).padding(.horizontal, 10)
            }
        }
        .padding(.leading, 12).padding(.vertical, 4)
        .background(Sky.c(0x1A237E, 0.6), in: RoundedRectangle(cornerRadius: 12))
        // tap: this aircraft's details, or all of them within the alert distance when there are several
        .contentShape(Rectangle())
        .onTapGesture { mapHandle.tapped = Tapped(id: more > 0 ? "t:*" : "t:" + a.t.id) }
    }
}

private func arrowTo(_ bearing: Double, from track: Double) -> String {
    let rel = ((bearing - track).truncatingRemainder(dividingBy: 360) + 360).truncatingRemainder(dividingBy: 360)
    let arrows = Array("↑↗→↘↓↙←↖")
    return String(arrows[Int((rel + 22.5) / 45) % 8])
}

private struct GoToBanner: View {
    let g: GoToState
    let d: FlightData
    let onStop: () -> Void
    var body: some View {
        HStack {
            VStack(spacing: 0) {
                bannerText(g.arrived ? "Arrived: \(g.name)" : "GO TO \(g.name)", 20, .bold, .white)
                if !g.arrived {
                    bannerText("\(arrowTo(g.bearing, from: d.track)) \(Fmt.shared.distStr(m: g.distance)) · \(Int(g.bearing))°" +
                               (g.arrival.map { " · arrival \($0.doubleValue >= 0 ? "+" : "")\(Fmt.shared.altStr(m: $0.doubleValue))" } ?? ""), 18, .semibold, .white)
                }
            }
            .frame(maxWidth: .infinity).padding(.vertical, 6)
            Button("Stop", action: onStop).font(.system(size: 16, weight: .bold)).foregroundStyle(.white).padding(.horizontal, 12)
        }
        .padding(.leading, 12)
        .background(Sky.c(0x0A9D58), in: RoundedRectangle(cornerRadius: 12))
    }
}

/// Task moments, big and unmissable: turnpoint tagged / start / ESS for 6 s, GOAL for 30 s (tap to close).
private struct TaskEventBanner: View {
    let event: TaskEventInfo?
    @State private var closed: Int64 = 0
    var body: some View {
        TimelineView(.periodic(from: .now, by: 1)) { t in
            // the start is shown once, by the green TASK STARTED banner (with the next turnpoint and its distance)
            if let e = event, e.atMs != closed, e.kind != .started {
                let life: Int64 = e.kind == .goal ? 30_000 : 6_000
                if Int64(t.date.timeIntervalSince1970 * 1000) - e.atMs < life { banner(e) }
            }
        }
    }
    private func banner(_ e: TaskEventInfo) -> some View {
        let (title, colour): (String, Color) = {
            switch e.kind {
            case .goal: return ("GOAL!  \(e.name)", Sky.c(0x0A9D58, 0.5))
            case .ess: return ("ESS  \(e.name)  ✓", Sky.c(0x0A9D58, 0.5))
            case .started: return ("STARTED  \(e.name)", Sky.c(0x1E6FE0, 0.5))
            case .tagged: return ("✓  \(e.name)  tagged", Sky.c(0x8E24AA, 0.5))
            }
        }()
        let sub: String = e.kind == .goal ? "Task complete" + (e.speedSectionSec.map { " · speed section \(Fmt.shared.duration(sec: $0))" } ?? "")
            : [e.nextName.map { "Next: \($0)" }, e.nextDistance.map { Fmt.shared.distStr(m: $0) },
               e.kind == .ess ? e.speedSectionSec.map { "time \(Fmt.shared.duration(sec: $0))" } : nil].compactMap { $0 }.joined(separator: " · ")
        return VStack(spacing: 2) {
            bannerText(title, e.kind == .goal ? 26 : 20, .bold, .white)
            if !sub.isEmpty { bannerText(sub, 19, .semibold, .white) }
        }
        .padding(.horizontal, 14).padding(.vertical, 10).frame(maxWidth: .infinity)
        .background(colour, in: RoundedRectangle(cornerRadius: 12))
        .onTapGesture { closed = e.atMs }
    }
}

/// Start gate, by the clock: countdown [windowMin] before the gate, START OPEN after it, TASK STARTED for 10 s.
private struct StartBanner: View {
    let d: FlightData
    let task: SkyTask?
    let windowMin: Int
    /// ✕ closes the countdown / START OPEN for this gate (it comes back for the next gate; TASK STARTED still shows)
    @State private var closedGate: Int?
    var body: some View {
        TimelineView(.periodic(from: .now, by: 0.25)) { _ in content(now: TaskClock.shared.nowMs()) }
    }
    @ViewBuilder private func content(now: Int64) -> some View {
        if let task, task.sssIndex >= 0 {
            let t = d.task
            if t.started {
                // (a start "in the future": the simulator's clock runs ahead of the phone's; once it stops, gone at once)
                if let at = t.startCrossedMs?.int64Value, now - at <= 10_000, now >= at - 2_000 {
                    let blink = now - at < 3_000 && (now / 500) % 2 == 0
                    VStack(spacing: 2) {
                        Text("TASK STARTED").font(Condensed.font(24)).foregroundStyle(.black)
                        bannerText("Start time " + Self.hms.string(from: Date(timeIntervalSince1970: Double(at) / 1000)) + " · next: \(t.nextName)" + (t.distanceToNext > 0 ? " " + Fmt.shared.distStr(m: t.distanceToNext) : ""), 19, .semibold)
                    }
                    .padding(.horizontal, 14).padding(.vertical, 10).frame(maxWidth: .infinity)
                    .background(Sky.climb.opacity(blink ? 0.7 : 0.5), in: RoundedRectangle(cornerRadius: 14))
                }
            } else if let g = countdown(task, now), g.gate != closedGate {
                countdownView(task, g.left)
                    .overlay(alignment: .topTrailing) {
                        Button { closedGate = g.gate } label: {
                            Text("✕").font(.system(size: 22, weight: .bold)).foregroundStyle(g.left <= 60 ? Color.black : Sky.text)
                                .padding(.horizontal, 12).padding(.vertical, 6)
                        }
                    }
            }
        }
    }
    private static let hms: DateFormatter = { let f = DateFormatter(); f.dateFormat = "HH:mm:ss"; return f }()

    private func countdown(_ task: SkyTask, _ now: Int64) -> (left: Int, gate: Int)? {
        let gates = task.startGates.map { Int(truncating: $0) }
        guard !gates.isEmpty else { return nil }
        let secOfDay = Int((now / 1000) % 86_400)
        let gate = gates.first { $0 > secOfDay } ?? gates.last!
        var c = gate - secOfDay
        if c < -43_200 { c += 86_400 }
        if c > windowMin * 60 || c < -30 * 60 { return nil }
        return (c, gate)
    }

    private func countdownView(_ task: SkyTask, _ countdown: Int) -> some View {
        let sss = task.points[Int(task.sssIndex)]
        let dist = d.hasFix ? Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: sss.waypoint.lat, lon2: sss.waypoint.lon) : -1
        let inside = dist >= 0 && dist <= sss.radius
        let edge = abs(sss.radius - dist)
        let exit = task.sssDirection == SssDirection.exit
        let ready = exit ? inside : !inside
        let (bg, fg): (Color, Color) = countdown <= 0 ? (Sky.climb.opacity(0.5), .black) : (countdown <= 60 ? (Sky.warn.opacity(0.55), .black) : (Sky.panelSolid.opacity(0.45), Sky.text))
        return VStack(spacing: 2) {
            HStack(spacing: 16) {
                bannerText(countdown > 0 ? "START IN" : "START OPEN", 22, .bold, fg)
                if countdown > 0 { Text(String(format: "%d:%02d", countdown / 60, countdown % 60)).font(Condensed.font(34)).foregroundStyle(fg) }
            }
            if dist >= 0 {
                Text((exit ? "Exit start · " : "Enter start · ") + (inside ? "inside, " : "outside, ") + "\(Fmt.shared.distStr(m: edge)) to edge" +
                     (!ready ? (exit ? " – fly into the cylinder first" : " – stay outside until the gate opens") : ""))
                    .font(.system(size: 19, weight: .semibold)).foregroundStyle(fg).multilineTextAlignment(.center).lineLimit(2)
            }
        }
        .padding(.horizontal, 14).padding(.vertical, 8).frame(maxWidth: .infinity)
        .background(bg, in: RoundedRectangle(cornerRadius: 14))
    }
}

/// Altitude ceiling: orange within the warning band below it, red above it (half see-through).
private struct CeilingBanner: View {
    let altitude: Double
    let hasFix: Bool
    let ceiling: Double
    let warnBand: Double
    var body: some View {
        if ceiling > 0 && hasFix && ceiling - altitude <= warnBand {
            let margin = ceiling - altitude, over = margin < 0
            VStack(spacing: 2) {
                bannerText(over ? "ABOVE CEILING by \(Fmt.shared.altStr(m: -margin))" : "CEILING in \(Fmt.shared.altStr(m: margin))", 22, .black)
                bannerText("Ceiling \(Fmt.shared.altStr(m: ceiling)) · you \(Fmt.shared.altStr(m: altitude))", 15, .semibold)
            }
            .padding(.horizontal, 12).padding(.vertical, 6).frame(maxWidth: .infinity)
            .background((over ? Sky.strongSink : Sky.warn).opacity(0.55), in: RoundedRectangle(cornerRadius: 12))
        }
    }
}

/// The most urgent airspace warning.
private struct AirspaceBanner: View {
    let warnings: [AirspaceWarning]
    var body: some View {
        if let w = warnings.first {
            let a = w.airspace
            let (bg, text): (Color, String) = {
                switch w.alert {
                case .inside: return (Sky.strongSink, "INSIDE \(a.cls) · \(a.name)")
                case .near: return (Sky.warn, "\(a.cls) \(a.name) · \(Fmt.shared.altStr(m: w.horizontal))")
                case .below: return (Sky.warn, "\(a.cls) \(a.name) · \(Fmt.shared.altStr(m: w.vertical)) above you")
                default: return (Sky.warn, "\(a.cls) \(a.name) · \(Fmt.shared.altStr(m: w.vertical)) below you")
                }
            }()
            VStack(spacing: 2) {
                bannerText(text, 20)
                bannerText("\(a.floor.label()) – \(a.ceiling.label())" + (warnings.count > 1 ? "  ·  +\(warnings.count - 1) more" : ""), 17, .semibold)
            }
            .padding(.horizontal, 12).padding(.vertical, 6).frame(maxWidth: .infinity)
            .background(bg, in: RoundedRectangle(cornerRadius: 12))
        }
    }
}
