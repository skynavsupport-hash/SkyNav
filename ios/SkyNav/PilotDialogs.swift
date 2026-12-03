import SwiftUI
import SkyNavCore

/*
 * Taps on the flying screen's pilots and aircraft, as Android's PilotDialogs (FlyScreen.kt): the flight alert or the
 * conflict banner with several aircraft near → all of them within the alert distance, nearest first; an aircraft on the
 * map → its details; a pilot's dot (SkyNav buddy or OGN) → who it is, height, climb, Go to.
 */

/// What was tapped: "t:*" (all aircraft near), "t:<id>" (one aircraft), or a pilot's id.
struct Tapped: Identifiable { let id: String }

struct TappedSheet: View {
    @EnvironmentObject var engine: FlightEngine
    let what: Tapped
    var body: some View {
        Group {
            if what.id == "t:*" { TrafficListSheet() }
            else if what.id.hasPrefix("t:") { TrafficDetailSheet(id: String(what.id.dropFirst(2))) }
            else { PilotSheet(id: what.id) }
        }
        .presentationDetents([.medium, .large])
        .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
    }
}

private func aircraftName(_ t: Traffic) -> String {
    let n = [t.callsign, t.type].filter { !$0.isEmpty }.joined(separator: " · ")
    return n.isEmpty ? (t.kind == 72 ? "Helicopter" : "Aircraft") : n
}

/// All aircraft within the flight alert distance, nearest first.
private struct TrafficListSheet: View {
    @EnvironmentObject var engine: FlightEngine
    @ObservedObject private var s = AppSettings.shared
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        let d = engine.data
        let within = Double(s.flightAlertKm) * 1000
        let near: [(Traffic, Double)] = d.hasFix ? engine.traffic.filter { $0.age(nowMs: nowMs()) <= 60 }
            .map { ($0, TrafficAlert.shared.distanceNow(t: $0, lat: d.lat, lon: d.lon)) }
            .filter { $0.1 <= within }.sorted { $0.1 < $1.1 } : []
        NavigationStack {
            List {
                if near.isEmpty { Text("None now.").foregroundStyle(Sky.dim) }
                ForEach(near, id: \.0.id) { t, dist in
                    let dz = Double(t.alt) - d.altitude
                    let vr = t.vr?.doubleValue ?? 0
                    let trend = vr > 2.5 ? " ↑" : (vr < -2.5 ? " ↓" : "")
                    let close = dist <= TrafficAlert.shared.H_M && abs(dz) <= TrafficAlert.shared.V_M
                    NavigationLink { TrafficDetailSheet(id: t.id) } label: {
                        HStack(spacing: 10) {
                            TrafficGlyph(kind: t.kind, color: close ? Sky.c(0xFF5252) : Sky.text, size: 26)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("\(Fmt.shared.distStr(m: dist)) · \(dz >= 0 ? "+" : "−")\(Fmt.shared.altStr(m: abs(dz)))\(trend)")
                                    .font(.system(size: 16, weight: .bold)).foregroundStyle(close ? Sky.c(0xD50000) : Sky.text)
                                Text([aircraftName(t), t.gs.map { "\($0) km/h" }, "\(t.age(nowMs: nowMs())) s old"].compactMap { $0 }.joined(separator: " · "))
                                    .font(.system(size: 13)).foregroundStyle(Sky.dim)
                            }
                        }
                    }
                }
            }
            .navigationTitle("\(near.count) aircraft within \(Fmt.shared.distStr(m: within))").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("OK") { dismiss() } } }
        }
    }
}

private struct TrafficDetailSheet: View {
    @EnvironmentObject var engine: FlightEngine
    @Environment(\.dismiss) private var dismiss
    let id: String
    var body: some View {
        let d = engine.data
        NavigationStack {
            Group {
                if let t = engine.traffic.first(where: { $0.id == id }) {
                    let dist = Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: t.lat, lon2: t.lon)
                    let dz = Double(t.alt) - d.altitude
                    VStack(alignment: .leading, spacing: 6) {
                        Text((t.kind == 72 ? "Helicopter" : "Aircraft") + " · \(Fmt.shared.distStr(m: dist)) away")
                        Text("Height \(Fmt.shared.altStr(m: Double(t.alt))) (\(dz >= 0 ? "+" : "−")\(Fmt.shared.altStr(m: abs(dz))) from you)")
                        if let vr = t.vr?.doubleValue { Text("Climb \(Fmt.shared.vario(v: vr)) \(Fmt.shared.varioU)") }
                        if let gs = t.gs { Text("Speed \(gs) km/h, track \(t.trk)°") }
                        Text("Position \(t.age(nowMs: nowMs())) s old (ADS-B)").foregroundStyle(Sky.dim)
                        Spacer()
                    }
                    .foregroundStyle(Sky.text).frame(maxWidth: .infinity, alignment: .leading).padding()
                    .navigationTitle(aircraftName(t))
                } else {
                    Text("This aircraft is out of range now.").foregroundStyle(Sky.dim).padding()
                }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("OK") { dismiss() } } }
        }
    }
}

/// A pilot's dot: a SkyNav buddy, or another app or tracker (OGN, ids "o:…").
private struct PilotSheet: View {
    @EnvironmentObject var engine: FlightEngine
    @ObservedObject private var s = AppSettings.shared
    @Environment(\.dismiss) private var dismiss
    @State private var list = false
    let id: String
    var body: some View {
        let d = engine.data
        let other = id.hasPrefix("o:")
        NavigationStack {
            Group {
                if let b = (other ? engine.otherPilots : engine.livePilots).first(where: { $0.id == id }) {
                    VStack(alignment: .leading, spacing: 6) {
                        if other {
                            Text("Another app or tracker · via \(b.glider.isEmpty ? "OGN" : b.glider) · \(String(b.id.split(separator: ":").last ?? "").suffix(4))")
                                .font(.system(size: 13)).foregroundStyle(Sky.dim)
                        } else if !b.glider.isEmpty { Text(b.glider).font(.system(size: 13)).foregroundStyle(Sky.dim) }
                        Text("Height \(Fmt.shared.altStr(m: Double(b.alt)))" + (d.hasFix ? "  (\(Double(b.alt) >= d.altitude ? "+" : "")\(Fmt.shared.altStr(m: Double(b.alt) - d.altitude)) from you)" : ""))
                            .font(.system(size: 16)).padding(.top, 6)
                        Text("Climb \(Fmt.shared.vario(v: b.vario)) \(Fmt.shared.varioU)").font(.system(size: 16)).foregroundStyle(b.vario >= 0.3 ? Sky.climb : Sky.text)
                        if d.hasFix { Text(String(format: "%.1f km away", Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: b.lat, lon2: b.lon) / 1000)).font(.system(size: 16)) }
                        Text(other ? (b.ageS >= 60 ? "Position \(b.ageS / 60) min \(b.ageS % 60) s old" : "Position \(b.ageS) s old") + " · OGN positions lag 10–60 s: not for avoiding collisions"
                             : (b.ageS > 60 ? "Position \(b.ageS / 60) min old" : "Position just now"))
                            .font(.system(size: 12)).foregroundStyle(Sky.dim)
                        if !other {
                            Toggle("Keep on my map when showing only ticked pilots", isOn: Binding(get: { s.buddyChosen.contains(b.id) }, set: { on in
                                var c = s.buddyChosen.filter { $0 != b.id }; if on { c.append(b.id) }; s.buddyChosen = c
                            })).font(.system(size: 13)).tint(Sky.accent)
                        }
                        Spacer()
                        HStack {
                            if !other { Button("Buddies") { list = true } }
                            Spacer()
                            Button(engine.followBuddy == b.id ? "Going there" : "Go to") {
                                let name = other ? "\(b.typeCode) \(b.id.suffix(4))" : (b.name.isEmpty ? b.mapName : b.name)
                                engine.goTo(Waypoint.companion.point(name: name, lat: b.lat, lon: b.lon, elevation: 0, code: ""))
                                engine.followBuddy = b.id
                                dismiss()
                            }
                            .buttonStyle(.borderedProminent).foregroundStyle(.black)
                        }
                    }
                    .foregroundStyle(Sky.text).padding()
                    .navigationTitle(other ? (b.typeCode == "HG" ? "Hang glider" : "Paraglider") : (b.name.isEmpty ? b.mapName : b.name))
                } else {
                    Text("This pilot is out of range now.").foregroundStyle(Sky.dim).padding()
                }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
            .navigationDestination(isPresented: $list) { BuddiesView() }
        }
    }
}
