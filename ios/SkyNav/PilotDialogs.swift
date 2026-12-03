import SwiftUI
import PhotosUI
import CoreImage
import SkyNavCore

/*
 * Taps on the flying screen's pilots, aircraft, thermals and points, shown as Android shows them (FlyScreen.kt's
 * AlertDialogs): a rounded card in the middle of the screen over the dimmed map, the name large with its colour dot,
 * the details, and text buttons along the bottom (Buddies · Close · Go to). The flight alert or the conflict banner
 * with several aircraft near → all of them within the alert distance, nearest first.
 */

/// What was tapped: "t:*" (all aircraft near), "t:<id>" (one aircraft), or a pilot's id.
struct Tapped: Identifiable { let id: String }

/// Android's AlertDialog (Material 3): title, text, buttons on the right, on a rounded card.
struct SkyDialog<Title: View, Content: View>: View {
    let onDismiss: () -> Void
    let buttons: [(String, () -> Void)]
    @ViewBuilder let title: () -> Title
    @ViewBuilder let content: () -> Content

    var body: some View {
        ZStack {
            Color.black.opacity(0.32).ignoresSafeArea().onTapGesture(perform: onDismiss)
            VStack(alignment: .leading, spacing: 16) {
                title().font(.system(size: 24, weight: .regular)).foregroundStyle(Sky.text)
                content().foregroundStyle(Sky.text)
                HStack(spacing: 8) {
                    Spacer(minLength: 0)
                    ForEach(Array(buttons.enumerated()), id: \.offset) { _, b in
                        Button(action: b.1) {
                            Text(b.0).font(.system(size: 16, weight: .semibold)).foregroundStyle(Sky.accent)
                                .padding(.horizontal, 12).padding(.vertical, 10)
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.top, 4)
            }
            .padding(.horizontal, 24).padding(.top, 24).padding(.bottom, 16)
            .frame(maxWidth: 360, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 28, style: .continuous).fill(Sky.sun ? Sky.c(0xF3EDF7) : Sky.c(0x2B2930)))
            .shadow(color: .black.opacity(0.3), radius: 12, y: 4)
            .padding(.horizontal, 28)
        }
        .transition(.opacity)
    }
}

/// A square tick box with its label, as Android's Checkbox row.
private struct CheckRow: View {
    let on: Bool
    let label: String
    let toggle: () -> Void
    var body: some View {
        Button(action: toggle) {
            HStack(alignment: .center, spacing: 12) {
                Image(systemName: on ? "checkmark.square.fill" : "square").font(.system(size: 24))
                    .foregroundStyle(on ? Sky.accent : Sky.dim)
                Text(label).font(.system(size: 14)).foregroundStyle(Sky.text).multilineTextAlignment(.leading)
            }
        }
        .buttonStyle(.plain)
    }
}

/// The card for what was tapped (a pilot, an aircraft, or all aircraft near).
struct TappedCard: View {
    @EnvironmentObject var engine: FlightEngine
    let what: Tapped
    let onClose: () -> Void
    let onBuddies: () -> Void
    var body: some View {
        if what.id == "t:*" { TrafficListCard(onClose: onClose) }
        else if what.id.hasPrefix("t:") { TrafficCard(id: String(what.id.dropFirst(2)), onClose: onClose) }
        else { PilotCard(id: what.id, onClose: onClose, onBuddies: onBuddies) }
    }
}

private func aircraftName(_ t: Traffic) -> String {
    let n = [t.callsign, t.type].filter { !$0.isEmpty }.joined(separator: " · ")
    return n.isEmpty ? (t.kind == 72 ? "Helicopter" : "Aircraft") : n
}

/// All aircraft within the flight alert distance, nearest first.
private struct TrafficListCard: View {
    @EnvironmentObject var engine: FlightEngine
    @ObservedObject private var s = AppSettings.shared
    let onClose: () -> Void
    var body: some View {
        let d = engine.data
        let within = Double(s.flightAlertKm) * 1000
        let near: [(Traffic, Double)] = d.hasFix ? engine.traffic.filter { $0.age(nowMs: nowMs()) <= 60 }
            .map { ($0, TrafficAlert.shared.distanceNow(t: $0, lat: d.lat, lon: d.lon)) }
            .filter { $0.1 <= within }.sorted { $0.1 < $1.1 } : []
        SkyDialog(onDismiss: onClose, buttons: [("OK", onClose)]) {
            Text("\(near.count) aircraft within \(Fmt.shared.distStr(m: within))")
        } content: {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if near.isEmpty { Text("None now.").foregroundStyle(Sky.dim) }
                    ForEach(near, id: \.0.id) { t, dist in
                        let dz = Double(t.alt) - d.altitude
                        let vr = t.vr?.doubleValue ?? 0
                        let trend = vr > 2.5 ? " ↑" : (vr < -2.5 ? " ↓" : "")
                        let close = dist <= TrafficAlert.shared.H_M && abs(dz) <= TrafficAlert.shared.V_M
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
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .frame(maxHeight: 420).fixedSize(horizontal: false, vertical: near.count < 6)
        }
    }
}

private struct TrafficCard: View {
    @EnvironmentObject var engine: FlightEngine
    let id: String
    let onClose: () -> Void
    var body: some View {
        let d = engine.data
        if let t = engine.traffic.first(where: { $0.id == id }) {
            let dist = Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: t.lat, lon2: t.lon)
            let dz = Double(t.alt) - d.altitude
            SkyDialog(onDismiss: onClose, buttons: [("OK", onClose)]) {
                Text(aircraftName(t))
            } content: {
                VStack(alignment: .leading, spacing: 2) {
                    Text((t.kind == 72 ? "Helicopter" : "Aircraft") + " · \(Fmt.shared.distStr(m: dist)) away")
                    Text("Height \(Fmt.shared.altStr(m: Double(t.alt))) (\(dz >= 0 ? "+" : "−")\(Fmt.shared.altStr(m: abs(dz))) from you)")
                    if let vr = t.vr?.doubleValue { Text("Climb \(Fmt.shared.vario(v: vr)) \(Fmt.shared.varioU)") }
                    if let gs = t.gs { Text("Speed \(gs) km/h, track \(t.trk)°") }
                    Text("Position \(t.age(nowMs: nowMs())) s old (ADS-B)")
                }
                .font(.system(size: 15))
            }
        } else {
            Color.clear.onAppear(perform: onClose)   // gone out of range
        }
    }
}

/// A pilot's dot: a SkyNav buddy, or another app or tracker (OGN, ids "o:…").
private struct PilotCard: View {
    @EnvironmentObject var engine: FlightEngine
    @ObservedObject private var s = AppSettings.shared
    let id: String
    let onClose: () -> Void
    let onBuddies: () -> Void
    var body: some View {
        let d = engine.data
        let other = id.hasPrefix("o:")
        if let b = (other ? engine.otherPilots : engine.livePilots).first(where: { $0.id == id }) {
            let goTo: (String, () -> Void) = (engine.followBuddy == b.id ? "Going there" : "Go to", {
                let name = other ? "\(b.typeCode) \(b.id.suffix(4))" : (b.name.isEmpty ? b.mapName : b.name)
                engine.goTo(Waypoint.companion.point(name: name, lat: b.lat, lon: b.lon, elevation: 0, code: ""))
                engine.followBuddy = b.id
                onClose()
            })
            SkyDialog(onDismiss: onClose, buttons: (other ? [] : [("Buddies", onBuddies)]) + [("Close", onClose), goTo]) {
                HStack(spacing: 14) {
                    if other {
                        Circle().fill(.white).frame(width: 8, height: 8).padding(3).background(Color(hex: MapOverlays.shared.OTHER_COLOR), in: Circle())
                    } else {
                        Circle().fill(Color(hex: MapOverlays.shared.pilotColor(id: b.id))).frame(width: 14, height: 14)
                    }
                    Text(other ? (b.typeCode == "HG" ? "Hang glider" : "Paraglider") : (b.name.isEmpty ? b.mapName : b.name))
                        .font(.system(size: 26, weight: .bold)).lineLimit(2)
                }
            } content: {
                VStack(alignment: .leading, spacing: 4) {
                    if other {
                        Text("Another app or tracker · via \(b.glider.isEmpty ? "OGN" : b.glider) · \(String(b.id.split(separator: ":").last ?? "").suffix(4))")
                            .font(.system(size: 14)).foregroundStyle(Sky.dim)
                    } else if !b.glider.isEmpty { Text(b.glider).font(.system(size: 14)).foregroundStyle(Sky.dim) }
                    Text("Height \(Fmt.shared.altStr(m: Double(b.alt)))" + (d.hasFix ? "  (\(Double(b.alt) >= d.altitude ? "+" : "")\(Fmt.shared.altStr(m: Double(b.alt) - d.altitude)) from you)" : ""))
                        .font(.system(size: 17)).padding(.top, 6)
                    Text("Climb \(Fmt.shared.vario(v: b.vario)) \(Fmt.shared.varioU)").font(.system(size: 17)).foregroundStyle(b.vario >= 0.3 ? Sky.climb : Sky.text)
                    if d.hasFix { Text(String(format: "%.1f km away", Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: b.lat, lon2: b.lon) / 1000)).font(.system(size: 17)) }
                    Text(other ? (b.ageS >= 60 ? "Position \(b.ageS / 60) min \(b.ageS % 60) s old" : "Position \(b.ageS) s old") + " · OGN positions lag 10–60 s: not for avoiding collisions"
                         : (b.ageS > 60 ? "Position \(b.ageS / 60) min old" : "Position just now"))
                        .font(.system(size: 13)).foregroundStyle(Sky.dim).padding(.top, 4)
                    if !other {
                        CheckRow(on: s.buddyChosen.contains(b.id), label: "Keep on my map when showing only ticked pilots") {
                            var c = s.buddyChosen.filter { $0 != b.id }
                            if !s.buddyChosen.contains(b.id) { c.append(b.id) }
                            s.buddyChosen = c
                        }
                        .padding(.top, 10)
                    }
                }
            }
        } else {
            Color.clear.onAppear(perform: onClose)   // the pilot has gone off the list
        }
    }
}

/// A point held on the map, a waypoint or a live thermal: where it is, how far, arrival height, Go to (Android's GoToDialog).
struct PointCard: View {
    @EnvironmentObject var engine: FlightEngine
    @ObservedObject private var s = AppSettings.shared
    let p: PickedPoint
    let onClose: () -> Void
    var body: some View {
        let d = engine.data
        let wp = p.waypoint
        let terrain = engine.terrain.cache.at(lat: p.lat, lon: p.lon)?.doubleValue
        let elev: Double? = (wp?.elevation ?? 0) > 0 ? wp!.elevation : terrain
        let name = wp?.name ?? p.title ?? String(format: "%.4f, %.4f", p.lat, p.lon)
        SkyDialog(onDismiss: onClose, buttons: [("Close", onClose), ("Go to", {
            engine.goTo(Waypoint.companion.point(name: name, lat: p.lat, lon: p.lon, elevation: elev ?? 0, code: wp?.code ?? ""))
            onClose()
        })]) {
            Text(wp?.name ?? p.title ?? "Point on the map").font(.system(size: 24, weight: .bold))
        } content: {
            VStack(alignment: .leading, spacing: 4) {
                if let n = p.note { Text(n).font(.system(size: 14)).fixedSize(horizontal: false, vertical: true) }
                if let w = wp, !w.description_.isEmpty { Text(w.description_).font(.system(size: 13)).foregroundStyle(Sky.dim) }
                Text(String(format: "%.5f, %.5f", p.lat, p.lon)).font(.system(size: 13)).foregroundStyle(Sky.dim)
                if let e = elev { Text("Elevation \(Fmt.shared.altStr(m: e))") }
                if d.hasFix {
                    let dist = Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: p.lat, lon2: p.lon)
                    let brg = Geo.shared.bearing(lat1: d.lat, lon1: d.lon, lat2: p.lat, lon2: p.lon)
                    Text("\(Fmt.shared.distStr(m: dist)) away · bearing \(Int(brg))°")
                    if let e = elev {
                        let arr = d.altitude - e - dist / s.arrivalGlide
                        Text("Arrival \(arr >= 0 ? "+" : "")\(Fmt.shared.altStr(m: arr)) at L/D \(Int(s.arrivalGlide))")
                            .bold().foregroundStyle(arr >= 100 ? Sky.climb : Sky.warn)
                    }
                }
            }
            .font(.system(size: 15))
        }
    }
}

// MARK: - ☰ → Select task to fly (Android's SelectTaskDialog)


/// Which task to fly, or none: scan the organiser's QR code, read it from a picture, free flight, the current task,
/// the saved tasks (the one flying ticked). Edit tasks opens the task editor.
struct SelectTaskCard: View {
    @EnvironmentObject var engine: FlightEngine
    let onClose: () -> Void
    let onEdit: () -> Void
    @State private var scanning = false
    @State private var photo: PhotosPickerItem?

    private struct Saved: Identifiable { let id: String; let points: Int; let km: Double; let modified: Date }

    var body: some View {
        let active = TaskLibrary.activeName
        let current = engine.task
        let saved: [Saved] = TaskLibrary.list().compactMap { it in
            guard let t = TaskLibrary.load(it.name) else { return nil }
            let mod = (try? it.url.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? Date()
            return Saved(id: it.name, points: t.points.count, km: t.optimizedDistance() / 1000, modified: mod)
        }
        let df: DateFormatter = { let f = DateFormatter(); f.dateFormat = "d MMM"; return f }()
        SkyDialog(onDismiss: onClose, buttons: [("Edit tasks", { onClose(); onEdit() }), ("Close", onClose)]) {
            Text("Select task to fly")
        } content: {
            ScrollView {
                VStack(spacing: 6) {
                    row(false, { scanning = true }) {
                        Image(systemName: "qrcode.viewfinder").font(.system(size: 24)).foregroundStyle(Sky.accent).frame(width: 34)
                        twoLines("Scan task QR code", "From the organiser's Task Builder or XCTrack")
                    }
                    PhotosPicker(selection: $photo, matching: .images) {
                        rowLabel(false) {
                            Image(systemName: "photo.fill").font(.system(size: 22)).foregroundStyle(Sky.accent).frame(width: 34)
                            twoLines("Upload QR image", "A screenshot or photo of the task QR code")
                        }
                    }
                    .buttonStyle(.plain)
                    let none = current == nil || current!.points.isEmpty
                    row(none, {
                        engine.setTask(nil); UserDefaults.standard.removeObject(forKey: "activeTask")
                        engine.status = "Free flight – no task"; onClose()
                    }) {
                        twoLines("No task (free flight)", "FAI assistant and the normal map only")
                        if none { tick }
                    }
                    if let t = current, t.points.count >= 2, active == nil || !saved.contains(where: { $0.id == active }) {
                        row(true, onClose) {
                            twoLines("Current task (not saved)", "\(t.points.count) points")
                            tick
                        }
                    }
                    ForEach(saved) { st in
                        let on = st.id == active && current != nil
                        row(on, {
                            if let t = TaskLibrary.load(st.id) {
                                engine.setTask(t); UserDefaults.standard.set(st.id, forKey: "activeTask")
                                engine.status = "Flying \"\(st.id)\""
                            }
                            onClose()
                        }) {
                            twoLines(st.id, "\(st.points) points · \(String(format: "%.1f", st.km)) km · \(df.string(from: st.modified))")
                            if on { tick }
                        }
                    }
                    if saved.isEmpty {
                        Text("No saved tasks yet. Scan one above, or import or build one under Settings → Task, waypoints & airspace.")
                            .font(.system(size: 13)).foregroundStyle(Sky.dim).padding(.top, 8)
                    }
                }
            }
            .frame(maxHeight: 440)
        }
        .sheet(isPresented: $scanning) {
            QRScannerView { c in scanning = false; engine.importQr(c); onClose() }.ignoresSafeArea()
        }
        .onChange(of: photo) { item in
            guard let item else { return }
            _Concurrency.Task {
                let data = try? await item.loadTransferable(type: Data.self)
                let text = data.flatMap { qrText(in: $0) }
                await MainActor.run {
                    photo = nil
                    if let text { engine.importQr(text); onClose() } else { engine.status = "No QR code found in that picture" }
                }
            }
        }
    }

    private var tick: some View { Image(systemName: "checkmark.circle.fill").font(.system(size: 24)).foregroundStyle(Sky.climb) }
    private func twoLines(_ a: String, _ b: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(a).font(.system(size: 16, weight: .semibold)).foregroundStyle(Sky.text)
            Text(b).font(.system(size: 13)).foregroundStyle(Sky.dim)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
    private func rowLabel<C: View>(_ active: Bool, @ViewBuilder _ c: () -> C) -> some View {
        HStack(spacing: 10, content: c)
            .padding(12).frame(maxWidth: .infinity, alignment: .leading)
            .background((active ? Sky.climb.opacity(0.14) : Sky.panelSolid), in: RoundedRectangle(cornerRadius: 10))
            .contentShape(Rectangle())
    }
    private func row<C: View>(_ active: Bool, _ f: @escaping () -> Void, @ViewBuilder _ c: () -> C) -> some View {
        Button(action: f) { rowLabel(active, c) }.buttonStyle(.plain)
    }
}

/// The text of the first QR code in a picture.
func qrText(in data: Data) -> String? {
    guard let img = CIImage(data: data),
          let det = CIDetector(ofType: CIDetectorTypeQRCode, context: nil, options: [CIDetectorAccuracy: CIDetectorAccuracyHigh]) else { return nil }
    return det.features(in: img).compactMap { ($0 as? CIQRCodeFeature)?.messageString }.first
}

// MARK: - ☰ → Go to waypoint… (Android's WaypointPicker with distance and bearing)

struct GoToListCard: View {
    @EnvironmentObject var engine: FlightEngine
    let onClose: () -> Void
    let onPick: (Waypoint) -> Void
    @State private var q = ""
    var body: some View {
        let d = engine.data
        let s = q.trimmingCharacters(in: .whitespaces).lowercased()
        let all = d.hasFix ? engine.waypointList.sorted {
            Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: $0.lat, lon2: $0.lon) < Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: $1.lat, lon2: $1.lon)
        } : engine.waypointList
        let list = s.isEmpty ? all : all.filter { $0.name.lowercased().contains(s) || $0.code.lowercased().contains(s) || $0.description_.lowercased().contains(s) }
        SkyDialog(onDismiss: onClose, buttons: [("Cancel", onClose)]) {
            Text("Go to")
        } content: {
            VStack(alignment: .leading, spacing: 8) {
                TextField("Search", text: $q)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                    .padding(.horizontal, 14).padding(.vertical, 12)
                    .overlay(RoundedRectangle(cornerRadius: 6).stroke(Sky.dim.opacity(0.7)))
                if engine.waypointList.isEmpty {
                    Text("No waypoints loaded: Settings → Task, waypoints & airspace").font(.system(size: 13)).foregroundStyle(Sky.dim)
                }
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 0) {
                        ForEach(Array(list.prefix(300)), id: \.self) { w in
                            Button { onPick(w) } label: {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(w.name).font(.system(size: 16)).foregroundStyle(Sky.text)
                                    Text(d.hasFix ? "\(Fmt.shared.distStr(m: Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: w.lat, lon2: w.lon))) · \(Int(Geo.shared.bearing(lat1: d.lat, lon1: d.lon, lat2: w.lat, lon2: w.lon)))° · \(Int(w.elevation)) m"
                                         : "\(w.code) · \(Int(w.elevation)) m \(w.description_)")
                                        .font(.system(size: 12)).foregroundStyle(Sky.dim).lineLimit(1)
                                }
                                .padding(.vertical, 8).frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .frame(maxHeight: 380)
            }
        }
    }
}
