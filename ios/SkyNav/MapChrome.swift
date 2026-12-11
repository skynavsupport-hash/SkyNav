import SwiftUI
import SkyNavCore

/*
 * The controls around the map, as on the Android app (ui/fly/MapChrome.kt and FlyScreen.kt): round see-through
 * "glass" buttons, the compass needle (tap: north-up / heading-up), the compass ring with the wind around the
 * glider, the re-centre button, the status (clock, GPS and vario dots) and the layers sheet.
 */

/// Round see-through map button (dark glass, white symbol), 35 pt as on Android.
struct GlassButton: View {
    let system: String
    var tint: Color? = nil
    var background: Color? = nil
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: system).font(.system(size: 19, weight: .semibold)).foregroundStyle(tint ?? (background != nil ? .white : Sky.glassIcon))
                .frame(width: 38, height: 38)
                .background(background ?? Sky.glass, in: Circle())
                .overlay(Circle().stroke(Sky.glassEdge, lineWidth: 1))
        }
        .padding(3)
    }
}

/// Red/white compass needle button: shows north, tap toggles north-up / heading-up.
struct CompassNeedle: View {
    let mapBearing: Double
    let northUp: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Canvas { ctx, size in
                let w = size.width, h = size.height
                let c = CGPoint(x: w / 2, y: h / 2)
                ctx.translateBy(x: c.x, y: c.y)
                ctx.rotate(by: .degrees(-mapBearing))
                ctx.translateBy(x: -c.x, y: -c.y)
                let nw: CGFloat = 12, nh: CGFloat = 28
                let x0 = (w - nw) / 2, y0 = (h - nh) / 2
                var north = Path(); north.move(to: CGPoint(x: x0 + nw / 2, y: y0)); north.addLine(to: CGPoint(x: x0 + nw * 0.92, y: y0 + nh / 2))
                north.addLine(to: CGPoint(x: x0 + nw * 0.08, y: y0 + nh / 2)); north.closeSubpath()
                var south = Path(); south.move(to: CGPoint(x: x0 + nw / 2, y: y0 + nh)); south.addLine(to: CGPoint(x: x0 + nw * 0.92, y: y0 + nh / 2))
                south.addLine(to: CGPoint(x: x0 + nw * 0.08, y: y0 + nh / 2)); south.closeSubpath()
                ctx.stroke(north, with: .color(.white), lineWidth: 3); ctx.stroke(south, with: .color(.white), lineWidth: 3)
                ctx.fill(north, with: .color(Color(red: 0xE0 / 255, green: 0x16 / 255, blue: 0x1E / 255)))
                ctx.fill(south, with: .color(Color(white: 0.95)))
                ctx.stroke(south, with: .color(Color(white: 0.43)), lineWidth: 1)
                let dot = Path(ellipseIn: CGRect(x: c.x - 3, y: c.y - 3, width: 6, height: 6))
                ctx.fill(dot, with: .color(.white)); ctx.stroke(dot, with: .color(Color(white: 0.43)), lineWidth: 1)
                // heading-up: a small blue bar across the needle, a hint the map turns with you
                if !northUp {
                    var bar = Path(); bar.move(to: CGPoint(x: x0 + nw * 0.1, y: c.y)); bar.addLine(to: CGPoint(x: x0 + nw * 0.9, y: c.y))
                    ctx.stroke(bar, with: .color(Color(red: 0x1F / 255, green: 0x4F / 255, blue: 0xD1 / 255)), lineWidth: 2)
                }
            }
            .frame(width: 38, height: 38)
            .background(Sky.glass, in: Circle())
            .overlay(Circle().stroke(Sky.glassEdge, lineWidth: 1))
        }
        .padding(3)
    }
}

/// Compass rose around the glider (SeeYou style), turning with the map, with the heading line and the wind arrow.
struct CompassRing: View {
    let center: CGPoint
    let mapBearing: Double
    let track: Double
    let moving: Bool
    let wind: Wind?
    /// The wind is the forecast, not measured: dark navy arrow, "fcst" in the label (measured: bright blue).
    var windIsForecast = false
    /// Faded while the landing zone's touchdown dot is shown, so the dot isn't hidden under the wind.
    var windAlpha: Double = 1
    /// The arrow (and its speed) moved out so its point stays outside the ring: the landing dot near the glider shows.
    var windOut = false

    var body: some View {
        Canvas { ctx, _ in
            let r: CGFloat = 103, band: CGFloat = 20
            let c = center
            func at(_ deg: Double, _ rad: CGFloat) -> CGPoint {
                let a = (deg - mapBearing) * .pi / 180
                return CGPoint(x: c.x + CGFloat(Darwin.sin(a)) * rad, y: c.y - CGFloat(Darwin.cos(a)) * rad)
            }
            if moving {
                var line = Path(); line.move(to: c); line.addLine(to: at(track, r * 2.4))
                ctx.stroke(line, with: .color(Color(white: 0.13)), lineWidth: 2)
            }
            ctx.stroke(Path(ellipseIn: CGRect(x: c.x - r, y: c.y - r, width: 2 * r, height: 2 * r)), with: .color(.black.opacity(0.14)), lineWidth: band)
            let ri = r - band / 2
            ctx.stroke(Path(ellipseIn: CGRect(x: c.x - ri, y: c.y - ri, width: 2 * ri, height: 2 * ri)), with: .color(.black.opacity(0.4)), lineWidth: 1.5)
            for deg in stride(from: 0, to: 360, by: 30) where deg % 90 != 0 {
                var tick = Path(); tick.move(to: at(Double(deg), r - band * 0.35)); tick.addLine(to: at(Double(deg), r + band * 0.35))
                ctx.stroke(tick, with: .color(.white), lineWidth: 3)
            }
            for (label, deg) in [("N", 0.0), ("E", 90.0), ("S", 180.0), ("W", 270.0)] {
                let p = at(deg, r)
                var g = ctx
                g.translateBy(x: p.x, y: p.y); g.rotate(by: .degrees(deg - mapBearing))
                g.fill(Path(roundedRect: CGRect(x: -13, y: -13, width: 26, height: 26), cornerRadius: 5),
                       with: .color(label == "N" ? Color(red: 0xE0 / 255, green: 0x16 / 255, blue: 0x1E / 255) : Color(white: 0.08)))
                g.draw(Text(label).font(.system(size: 19, weight: .bold, design: .rounded)).foregroundColor(.white), at: .zero)
            }
            // wind: blue arrow on the upwind side of the ring, pointing the way the air moves, and its speed
            guard let w = wind else { return }
            ctx.opacity = windAlpha
            let blue = windIsForecast ? Sky.c(0x1B3E9E) : Color(red: 0x1F / 255, green: 0x4F / 255, blue: 0xD1 / 255)
            let tagBg = windIsForecast ? Sky.c(0x16337F) : blue
            let pre = windIsForecast ? "fcst " : ""
            if w.speed > 0.5 {
                let from = w.fromDeg - mapBearing
                let len = CGFloat(26 + min(w.speed, 12) * 3), aw: CGFloat = 13
                let out: CGFloat = windOut ? len * 0.45 + 8 : 0
                var g = ctx
                g.translateBy(x: c.x, y: c.y); g.rotate(by: .degrees(from))
                let top = -r - out - len * 0.55, tip = -r - out + len * 0.45, head = tip - aw * 1.6
                var arrow = Path()
                arrow.move(to: CGPoint(x: -aw * 0.45, y: top)); arrow.addLine(to: CGPoint(x: aw * 0.45, y: top))
                arrow.addLine(to: CGPoint(x: aw * 0.45, y: head)); arrow.addLine(to: CGPoint(x: aw, y: head))
                arrow.addLine(to: CGPoint(x: 0, y: tip)); arrow.addLine(to: CGPoint(x: -aw, y: head)); arrow.addLine(to: CGPoint(x: -aw * 0.45, y: head))
                arrow.closeSubpath()
                g.stroke(arrow, with: .color(.white), style: StrokeStyle(lineWidth: 5, lineJoin: .round))
                g.fill(arrow, with: .color(blue))
                let lp = at(w.fromDeg, r + out + len * 0.55 + 22)
                let label = Text(pre + Fmt.shared.kmh(ms: w.speed) + " " + Fmt.shared.speedU)
                    .font(.system(size: 22, weight: .bold, design: .rounded)).foregroundColor(.white)
                let res = ctx.resolve(label)
                let sz = res.measure(in: CGSize(width: 200, height: 50))
                ctx.fill(Path(roundedRect: CGRect(x: lp.x - sz.width / 2 - 4, y: lp.y - sz.height / 2 - 2, width: sz.width + 8, height: sz.height + 4),
                              cornerRadius: 6), with: .color(tagBg.opacity(0.75)))
                ctx.draw(res, at: lp)
            } else {
                let p = CGPoint(x: c.x, y: c.y - r - 18)
                let res = ctx.resolve(Text(windIsForecast ? "fcst calm" : "Wind calm").font(.system(size: 16, weight: .bold)).foregroundColor(.white))
                let sz = res.measure(in: CGSize(width: 200, height: 50))
                ctx.fill(Path(roundedRect: CGRect(x: p.x - sz.width / 2 - 4, y: p.y - sz.height / 2 - 2, width: sz.width + 8, height: sz.height + 4),
                              cornerRadius: 6), with: .color(blue.opacity(windIsForecast ? 0.6 : 0.75)))
                ctx.draw(res, at: p)
            }
        }
        .allowsHitTesting(false)
    }
}

/// The wind fixed where the pilot put it (Settings → Map → Wind arrow → Fixed): the arrow turns on the spot to point
/// where the air moves on screen, with the speed next to it; hold it ½ s and drag to move it.
struct FixedWindBadge: View {
    let wind: Wind
    let forecast: Bool
    let mapBearing: Double
    var body: some View {
        let blue = forecast ? Sky.c(0x1B3E9E) : Sky.c(0x1F4FD1)
        let len = CGFloat(30 + min(wind.speed, 12) * 2)
        HStack(spacing: 10) {
            Canvas { ctx, size in
                let c = CGPoint(x: size.width / 2, y: size.height / 2), w: CGFloat = 12
                ctx.fill(Path(ellipseIn: CGRect(x: c.x - len / 2 - 6, y: c.y - len / 2 - 6, width: len + 12, height: len + 12)), with: .color(.black.opacity(0.25)))
                var g = ctx
                g.translateBy(x: c.x, y: c.y); g.rotate(by: .degrees(wind.fromDeg - mapBearing + 180))
                let tail = len / 2, tip = -len / 2, head = tip + w * 1.6
                var a = Path()
                a.move(to: CGPoint(x: -w * 0.45, y: tail)); a.addLine(to: CGPoint(x: w * 0.45, y: tail)); a.addLine(to: CGPoint(x: w * 0.45, y: head))
                a.addLine(to: CGPoint(x: w, y: head)); a.addLine(to: CGPoint(x: 0, y: tip)); a.addLine(to: CGPoint(x: -w, y: head)); a.addLine(to: CGPoint(x: -w * 0.45, y: head)); a.closeSubpath()
                g.stroke(a, with: .color(.white), style: StrokeStyle(lineWidth: 5, lineJoin: .round))
                g.fill(a, with: .color(blue))
            }
            .frame(width: len + 14, height: len + 14)
            Text((forecast ? "fcst " : "") + (wind.speed > 0.5 ? "\(Fmt.shared.kmh(ms: wind.speed)) \(Fmt.shared.speedU)" : "calm"))
                .font(.system(size: 22, weight: .bold, design: .rounded)).foregroundStyle(.white)
                .padding(.horizontal, 4).background((forecast ? Sky.c(0x16337F) : blue).opacity(0.75), in: RoundedRectangle(cornerRadius: 6))
        }
    }
}

/// Status in SeeYou style: the clock, then GPS and vario dots with their words (as Android's StatusItems).
struct StatusItems: View {
    let data: FlightData
    let gpsOk: Bool
    let baro: Bool
    let btStatus: BluetoothVario.Status
    let btBattery: Int?

    private static let hhmm: DateFormatter = { let f = DateFormatter(); f.dateFormat = "HH:mm"; return f }()

    var body: some View {
        HStack(spacing: 8) {
            TimelineView(.periodic(from: .now, by: 10)) { t in
                OutlinedText(text: Self.hhmm.string(from: t.date), size: 30)
            }
            dot("GPS", !data.hasFix ? Sky.strongSink : (data.accuracy < 10 ? Sky.climb : Sky.warn))
            switch btStatus {
            case .connected: dot("BT" + (btBattery.map { " \($0)%" } ?? ""), Sky.climb)
            case .connecting: dot("BT", Sky.warn)
            default: dot(baro ? "Baro" : "No baro", baro ? (data.altitudeCalibrated ? Sky.climb : Sky.dim) : Sky.warn)
            }
        }
    }

    private func dot(_ label: String, _ color: Color) -> some View {
        HStack(spacing: 3) {
            Circle().fill(color).frame(width: 9, height: 9).padding(1.5).background(Color.white, in: Circle())
            OutlinedText(text: label, size: 18, weight: .semibold)
        }
    }
}

/// Bottom sheet with base maps (round previews) and layer switches, as on Android (SeeYou Navigator style).
struct LayersSheet: View {
    @ObservedObject private var settings = AppSettings.shared
    @Environment(\.dismiss) private var dismiss

    private let columns = [GridItem(.adaptive(minimum: 76), spacing: 10, alignment: .top)]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 6) {
                header("BASE MAP")
                LazyVGrid(columns: columns, spacing: 12) {
                    ForEach(MapType.allCases.sorted { $0.title.lowercased() < $1.title.lowercased() }) { t in
                        let enabled = t != .satellite || !settings.maptilerKey.isEmpty
                        RoundChoice(label: t.title, colors: preview(t), selected: settings.mapType == t, enabled: enabled) {
                            if enabled { settings.mapType = t }
                        }
                    }
                }
                if settings.maptilerKey.isEmpty {
                    Text("Satellite needs a free MapTiler key: ☰ → Settings → Maps.").font(.caption).foregroundStyle(.secondary)
                }
                group("FLIGHT", [.compass, .rings, .track, .sideView])
                group("NAVIGATION", [.airspace, .offline, .task, .waypoints])
                group("PILOTS & AIRCRAFT", [.traffic, .others, .buddies])
                group("THERMALS", [.kk7Thermals, .kk7Skyways, .liveThermals, .triggers])
                if settings.layer(.triggers) {
                    FlowLayout(spacing: 6) {
                        ForEach([("simple", "Simple"), ("height", "By height"), ("both", "Both")], id: \.0) { k, l in
                            SChip(text: l, on: settings.triggerMode == k) { settings.triggerMode = k }
                        }
                    }
                }
                group("WEATHER & TERRAIN", [.convergence, .lee])
                group("XC & LANDING", [.fai, .landing])
                if settings.layer(.kk7Thermals) || settings.layer(.kk7Skyways) {
                    header("KK7 – SEASON")
                    FlowLayout(spacing: 6) {
                        ForEach(Array(zip(Kk7.shared.seasons.map { $0.first as? String ?? "" }, Kk7.shared.seasons.map { $0.second as? String ?? "" })), id: \.0) { k, l in
                            SChip(text: l, on: settings.kk7Season == k) { settings.kk7Season = k }
                        }
                    }
                    header("TIME OF DAY")
                    FlowLayout(spacing: 6) {
                        ForEach(Array(zip(Kk7.shared.times.map { $0.first as? String ?? "" }, Kk7.shared.times.map { $0.second as? String ?? "" })), id: \.0) { k, l in
                            SChip(text: l, on: settings.kk7Time == k) { settings.kk7Time = k }
                        }
                    }
                    Text("All year + All day show the most flights. Auto = today's season and the hours since sunrise where you are (whole day in the evening). Data: thermal.kk7.ch (Michael von Känel), from thousands of flights. Needs internet.")
                        .font(.caption).foregroundStyle(.secondary)
                }

            }
            .padding(16)
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
    }

    private func header(_ s: String) -> some View {
        Text(s).font(.footnote.weight(.semibold)).kerning(1).foregroundStyle(.secondary).padding(.top, 8)
    }

    private func group(_ title: String, _ layers: [MapLayer]) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            header(title)
            LazyVGrid(columns: columns, spacing: 12) {
                ForEach(layers.sorted { $0.title.lowercased() < $1.title.lowercased() }, id: \.word) { l in
                    LayerToggle(label: l.title, icon: l.icon, on: settings.layer(l) && !l.soon) { if !l.soon { settings.setLayer(l, !settings.layer(l)) } }
                        .opacity(l.soon ? 0.4 : 1)
                }
            }
        }
    }

    private func preview(_ t: MapType) -> [Color] {
        func c(_ hex: UInt32) -> Color { Color(red: Double((hex >> 16) & 0xff) / 255, green: Double((hex >> 8) & 0xff) / 255, blue: Double(hex & 0xff) / 255) }
        switch t {
        case .skynav: return [c(0x9CCB68), c(0xF2E88A), c(0xD9AE62)]
        case .skynavDark: return [c(0x141A20), c(0x263723), c(0x55432F)]
        case .satellite: return [c(0x2E4A2A), c(0x5E6F3E), c(0x2F5C73)]
        case .topo: return [c(0xF2EAD3), c(0xC9B48A), c(0x9CC3E6)]
        }
    }
}

private struct RoundChoice: View {
    let label: String
    let colors: [Color]
    let selected: Bool
    let enabled: Bool
    let action: () -> Void
    private let blue = Color(red: 0x1F / 255, green: 0x4F / 255, blue: 0xD1 / 255)

    var body: some View {
        Button(action: action) {
            VStack(spacing: 4) {
                ZStack {
                    Circle().fill(LinearGradient(colors: colors, startPoint: .topLeading, endPoint: .bottomTrailing)).padding(3)
                    Circle().stroke(selected ? blue : Color.gray.opacity(0.4), lineWidth: 3)
                    if selected { Image(systemName: "checkmark").font(.title3.bold()).foregroundStyle(.white).padding(6).background(blue.opacity(0.35), in: Circle()) }
                    if !enabled { Circle().fill(Color.white.opacity(0.55)).padding(3) }
                }
                .frame(width: 56, height: 56)
                Text(label).font(.caption).foregroundStyle(enabled ? .primary : .secondary).multilineTextAlignment(.center).lineLimit(2)
            }
        }
        .buttonStyle(.plain)
    }
}

private struct LayerToggle: View {
    let label: String
    let icon: String
    let on: Bool
    let action: () -> Void
    private let teal = Color(red: 0x0D / 255, green: 0x5C / 255, blue: 0x8F / 255)

    var body: some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Image(systemName: icon).font(.system(size: 24)).foregroundStyle(on ? .white : teal)
                    .frame(width: 56, height: 56)
                    .background(on ? teal : .clear, in: Circle())
                    .overlay(Circle().stroke(teal, lineWidth: 3))
                Text(label).font(.caption).foregroundStyle(.primary).multilineTextAlignment(.center).lineLimit(2)
            }
        }
        .buttonStyle(.plain)
    }
}
