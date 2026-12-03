import SwiftUI
import SkyNavCore

/// The flying screen: the map with SkyNav's overlays, the big instruments on top, and the controls
/// (re-centre, north-up / track-up, voice, menu). Instrument pages as on Android come next.
struct FlyView: View {
    @EnvironmentObject var engine: FlightEngine
    @ObservedObject private var settings = AppSettings.shared
    @StateObject private var mapHandle = MapHandle()
    @State private var follow = true
    @State private var menu = false
    @State private var layers = false

    var body: some View {
        let d = engine.data
        ZStack(alignment: .top) {
            SkyMapView(engine: engine, settings: settings, follow: $follow, handle: mapHandle)
                .ignoresSafeArea()

            // compass ring around the glider (Layers → Compass ring), turning with the map
            if settings.layer(.compass), let g = mapHandle.glider {
                CompassRing(center: g, mapBearing: mapHandle.bearing, track: d.track, moving: d.groundSpeed > 1.5, wind: d.wind)
                    .ignoresSafeArea()
            }

            // the instrument pages (shared layouts, as on Android), over the whole screen
            InstrumentPagesView(data: d)
                .ignoresSafeArea(edges: .bottom)

            // top bar, as on Android: menu · clock and status · mic · layers; below on the right the compass needle
            VStack(spacing: 6) {
                HStack(spacing: 4) {
                    GlassButton(system: "line.3.horizontal") { menu = true }
                    StatusItems(data: d, gpsOk: engine.gpsOk, baro: engine.baroAvailable,
                                btStatus: engine.bluetooth.status, btBattery: engine.bluetooth.battery)
                        .lineLimit(1).minimumScaleFactor(0.6)
                    Spacer(minLength: 4)
                    GlassButton(system: engine.voice.listening ? "mic.slash.fill" : "mic.fill",
                                background: engine.voice.listening ? Color(red: 0.83, green: 0.18, blue: 0.18) : nil) { engine.voice.toggle() }
                    GlassButton(system: "square.3.layers.3d") { layers = true }
                }
                ZStack(alignment: .topTrailing) {
                    if d.phase == FlightPhase.flying {
                        HStack(spacing: 3) {
                            Circle().fill(Color(red: 0.75, green: 0.3, blue: 0.9)).frame(width: 9, height: 9).padding(1.5).background(Color.white, in: Circle())
                            Text(flightTime(d.flightSeconds)).font(.system(size: 18, weight: .semibold, design: .rounded)).foregroundStyle(.white).shadow(color: .black, radius: 1.5)
                        }
                        .frame(maxWidth: .infinity).padding(.top, 4)
                    }
                    CompassNeedle(mapBearing: mapHandle.bearing, northUp: settings.northUp) {
                        settings.northUp.toggle(); follow = true
                    }
                }
                VoicePanel(voice: engine.voice)
                if let c = engine.conflict { TrafficBanner(conflict: c) }
                if let g = d.goTo {
                    Text("GO TO \(g.name)  \(String(format: "%.1f km", g.distance / 1000))").font(.callout.bold()).foregroundStyle(.white)
                        .padding(.horizontal, 12).padding(.vertical, 6)
                        .background(Color(red: 0.04, green: 0.6, blue: 0.35).opacity(0.85), in: Capsule())
                }
                if !engine.status.isEmpty {
                    Text(engine.status).font(.footnote).foregroundStyle(.white).padding(8).background(.black.opacity(0.6), in: Capsule())
                        .onTapGesture { engine.status = "" }
                }
            }
            .padding(.horizontal, 6)

            // re-centre: appears when you've panned away from the glider (right edge, as on Android)
            if !follow {
                HStack {
                    Spacer()
                    Button { follow = true } label: {
                        Image(systemName: "location.north.fill").font(.system(size: 26, weight: .bold)).foregroundStyle(.white)
                            .frame(width: 54, height: 54).background(Color(red: 0x1F / 255, green: 0x4F / 255, blue: 0xD1 / 255), in: Circle())
                    }
                    .padding(.trailing, 10)
                }
                .frame(maxHeight: .infinity).offset(y: -60)
            }
        }
        .preferredColorScheme(.dark)
        .onChange(of: engine.followRequested) { req in if req { follow = true; engine.followRequested = false } }
        .sheet(isPresented: $menu) { MenuView(mapHandle: mapHandle).environmentObject(engine) }
        .sheet(isPresented: $layers) { LayersSheet() }
    }

    private func flightTime(_ s: Int64) -> String {
        s >= 3600 ? String(format: "%lld:%02lld", s / 3600, (s % 3600) / 60) : String(format: "%lld:%02lld", s / 60, s % 60)
    }
}

/// Red / amber air traffic warning: where the aircraft is and what to do (shared TrafficWatch words).
private struct TrafficBanner: View {
    let conflict: TrafficAlert.Conflict
    var body: some View {
        let a = conflict.alert
        VStack(spacing: 2) {
            Text((a.t.kind == 72 ? "HELICOPTER" : "AIRCRAFT") + " \(a.clock) O'CLOCK").font(.headline.bold())
            Text(String(format: "%.1f km · %+d m", a.distM / 1000, a.dz)).font(.subheadline.bold())
            if let adv = conflict.advice { Text(adv.show).font(.title3.weight(.heavy)) }
        }
        .foregroundStyle(.white)
        .frame(maxWidth: .infinity).padding(8)
        .background(conflict.level == 2 ? Color.red : Color.orange, in: RoundedRectangle(cornerRadius: 12))
    }
}

private struct TaskTile: View {
    let state: TaskState
    var body: some View {
        HStack(spacing: 6) {
            Tile(label: "NEXT \(state.nextName)", value: String(format: "%.1f km", state.distanceToNext / 1000))
            Tile(label: "GOAL", value: state.goalReached ? "✓" : String(format: "%.1f km", state.distanceToGoal / 1000))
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

struct Tile: View {
    let label: String
    let value: String
    var color: Color = .white
    var big = false

    var body: some View {
        VStack(spacing: 0) {
            Text(value)
                .font(.system(size: big ? 64 : 30, weight: .heavy, design: .rounded))
                .monospacedDigit().minimumScaleFactor(0.4).lineLimit(1)
                .foregroundStyle(color)
                .shadow(color: .black, radius: 1)
            Text(label).font(.caption2.bold()).foregroundStyle(.white.opacity(0.85)).lineLimit(1)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 4)
        .background(Color.black.opacity(0.45), in: RoundedRectangle(cornerRadius: 10))
    }
}

struct Chip: View {
    let text: String
    let ok: Bool
    var body: some View {
        Text(text).font(.caption.bold())
            .padding(.horizontal, 10).padding(.vertical, 4)
            .background(ok ? Color.green.opacity(0.8) : Color.orange.opacity(0.8), in: Capsule())
    }
}

struct RoundButton: View {
    let system: String
    var tint: Color = .white
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Image(systemName: system).font(.title2).foregroundStyle(tint)
                .frame(width: 54, height: 54).background(.black.opacity(0.6), in: Circle())
        }
    }
}
