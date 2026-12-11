import SwiftUI
import QuartzCore
import MapLibre
import SkyNavCore

/*
 * Drawn over the map around the glider, as Android's AroundGlider (FlyScreen.kt): distance rings, thermal bubbles
 * (bigger and redder where the lift was stronger) and the estimated core; the side view panel (SideView.kt), movable
 * up and down; and the Go to dialog for a point held on the map.
 */

private let RING_KM: [Double] = [0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0]
/// Lift colour scale, max sink → max lift (Android's LIFT_COLORS).
private let LIFT: [(Double, Double, Double)] = [(0x1E, 0x50, 0xFF), (0x2E, 0xB4, 0xFF), (0x2F, 0xCB, 0x5C), (0xFF, 0xE1, 0x35), (0xFF, 0x9A, 0x1F), (0xE8, 0x23, 0x1A)]
private func liftColor(_ v: Double) -> Color {
    let stops = [-3.0, -1.5, 0.0, 1.0, 2.0, 3.5]
    func c(_ t: (Double, Double, Double)) -> Color { Color(red: t.0 / 255, green: t.1 / 255, blue: t.2 / 255) }
    if v <= stops[0] { return c(LIFT[0]) }
    if v >= stops[5] { return c(LIFT[5]) }
    let i = (0..<5).first { v <= stops[$0 + 1] } ?? 4
    let f = (v - stops[i]) / (stops[i + 1] - stops[i])
    let a = LIFT[i], b = LIFT[i + 1]
    return c((a.0 + (b.0 - a.0) * f, a.1 + (b.1 - a.1) * f, a.2 + (b.2 - a.2) * f))
}

/// Your glider, drawn by the flying screen above the thermal bubbles, the core, the compass ring and its heading line
/// (Android draws it there too), pointing where you're heading.
struct GliderMark: View {
    let at: CGPoint
    let rotation: Double
    private static let image = gliderImage()
    var body: some View {
        Image(uiImage: Self.image).rotationEffect(.degrees(rotation)).position(at).allowsHitTesting(false)
    }
}

/// When the last GPS position came (wall clock), how often they come, and the thermal core slid between estimates.
final class FixClock {
    static let shared = FixClock()
    private var lat = 0.0, lon = 0.0, at = 0.0, interval = 1.0
    private var from: (Double, Double)?, to: (Double, Double)?, shownCore: (Double, Double)?, coreAt = 0.0
    func update(_ d: FlightData) {
        guard d.lat != lat || d.lon != lon else { return }
        let now = CACurrentMediaTime()
        if at > 0 { let g = now - at; if g > 0.05 && g < 3 { interval = interval * 0.7 + g * 0.3 } }
        lat = d.lat; lon = d.lon; at = now
    }
    var sinceFix: Double { at > 0 ? min(max(CACurrentMediaTime() - at, 0), 3) : 0 }
    /// The core to draw now for the latest estimate (lat, lon, already drifted).
    func core(lat: Double, lon: Double) -> (Double, Double) {
        let now = CACurrentMediaTime()
        if let t = to, abs(t.0 - lat) + abs(t.1 - lon) > 1e-7 {
            // a new estimate (more than the wind's drift since the last frame): slide from where it's drawn
            let moved = abs(t.0 - lat) + abs(t.1 - lon)
            if moved > 3e-5 { from = shownCore ?? t; coreAt = now }
        }
        to = (lat, lon)
        guard let f = from else { shownCore = to; return to! }
        let u = min(max((now - coreAt) / max(interval, 0.3), 0), 1)
        let p = (f.0 + (lat - f.0) * u, f.1 + (lon - f.1) * u)
        if u >= 1 { from = nil }
        shownCore = p
        return p
    }
}

struct AroundGlider: View {
    let map: MLNMapView?
    let d: FlightData
    let rings: Bool
    let thermalMode: String
    /// Redraw when the camera moves.
    let tick: CGPoint?

    var body: some View {
        Canvas { ctx, size in
            guard let map, d.hasFix else { return }
            func pt(_ lat: Double, _ lon: Double) -> CGPoint { map.convert(CLLocationCoordinate2D(latitude: lat, longitude: lon), toPointTo: map) }
            // the glider: where the flying screen draws it (the camera's middle while following), as on Android
            let g = tick ?? pt(d.lat, d.lon)
            let n = pt(d.lat + 100.0 / 111_320.0, d.lon)
            let g0 = pt(d.lat, d.lon)
            let ppm = hypot(n.x - g0.x, n.y - g0.y) / 100   // points per metre
            let th = d.thermal
            let cosLat = cos(d.lat * .pi / 180)
            // the bubbles drift with the wind since the GPS fix (Android): smooth between fixes. Timed from the fix
            // itself, not the data's time (each barometer reading moves that on, which restarted the drift: jitter)
            let clock = FixClock.shared
            clock.update(d)
            let dt = clock.sinceFix
            let we = (d.wind?.east ?? 0) * dt, wn = (d.wind?.north ?? 0) * dt
            func at(_ e: Double, _ nn: Double) -> CGPoint { pt(d.lat + (nn + wn) / 111_320.0, d.lon + (e + we) / (111_320.0 * cosLat)) }
            if rings && ppm > 0 {
                let halfH = size.height / 2 / ppm
                let halfDiag = hypot(size.width / 2, size.height / 2) / ppm
                let radii = RING_KM.map { $0 * 1000 }.filter { $0 >= halfH * 0.12 && $0 <= halfDiag }.suffix(4)
                let ink = Sky.c(0x24303D)
                for r in radii {
                    let rp = r * ppm
                    ctx.stroke(Path(ellipseIn: CGRect(x: g.x - rp, y: g.y - rp, width: 2 * rp, height: 2 * rp)),
                               with: .color(ink.opacity(0.55)), style: StrokeStyle(lineWidth: 1.3, dash: [4, 3]))
                    let res = ctx.resolve(Text(Fmt.shared.distStr(m: r)).font(.system(size: CGFloat(12 * Sky.labelScale), weight: .bold)).foregroundColor(ink))
                    let sz = res.measure(in: CGSize(width: 200, height: 40))
                    let lp = CGPoint(x: g.x + rp * 0.7071, y: g.y - rp * 0.7071)
                    ctx.fill(Path(roundedRect: CGRect(x: lp.x - sz.width / 2 - 3, y: lp.y - sz.height / 2, width: sz.width + 6, height: sz.height), cornerRadius: 4),
                             with: .color(.white.opacity(0.75)))
                    ctx.draw(res, at: lp)
                }
            }
            // thermal bubbles: bigger and redder where the lift was stronger
            if thermalMode == "BUBBLES" && th.thermalling {
                for s in th.samples {
                    let v = s.vario
                    let rd: Double = v <= -2 ? 3 : (v <= 0 ? 3 + (v + 2) / 2 : (v <= 1 ? 4 + 2 * v : (v <= 2.5 ? 6 + (v - 1) / 1.5 * 4 : (v <= 4 ? 10 + (v - 2.5) / 1.5 * 4 : 14))))
                    let p = at(s.east, s.north), r = CGFloat(rd)
                    let circle = Path(ellipseIn: CGRect(x: p.x - r, y: p.y - r, width: 2 * r, height: 2 * r))
                    ctx.fill(circle, with: .color(liftColor(v).opacity(0.5)))
                    ctx.stroke(circle, with: .color(Sky.c(0x3A2A00).opacity(0.5)), lineWidth: 1.2)
                }
            }
            // estimated core: filled disc, dashed line from the glider, distance
            if thermalMode != "OFF" && th.thermalling, let ce = th.coreEast?.doubleValue, let cn = th.coreNorth?.doubleValue {
                // a new estimate each fix: slid to over one fix interval instead of jumping
                let c = clock.core(lat: d.lat + (cn + wn) / 111_320.0, lon: d.lon + (ce + we) / (111_320.0 * cosLat))
                let o = pt(c.0, c.1)
                let mag = Sky.c(0xB4119B)
                var line = Path(); line.move(to: g); line.addLine(to: o)
                ctx.stroke(line, with: .color(mag), style: StrokeStyle(lineWidth: 3, dash: [6, 4.5]))
                let disc = Path(ellipseIn: CGRect(x: o.x - 20, y: o.y - 20, width: 40, height: 40))
                ctx.fill(disc, with: .color(mag.opacity(0.85)))
                ctx.stroke(disc, with: .color(.white), lineWidth: 2.5)
                let res = ctx.resolve(Text(Fmt.shared.altStr(m: th.coreDistance?.doubleValue ?? 0)).font(.system(size: 15, weight: .bold)).foregroundColor(Sky.c(0x6D0A5E)))
                let sz = res.measure(in: CGSize(width: 200, height: 40))
                let tl = CGPoint(x: o.x - sz.width / 2, y: o.y + 25)
                ctx.fill(Path(roundedRect: CGRect(x: tl.x - 3, y: tl.y, width: sz.width + 6, height: sz.height), cornerRadius: 4), with: .color(.white.opacity(0.8)))
                ctx.draw(res, at: CGPoint(x: o.x, y: tl.y + sz.height / 2))
            }
        }
        .allowsHitTesting(false)
    }
}

// MARK: - side view

/// The side view floating over the bottom of the screen, half see-through; hold it ~½ s and drag it up or down.
struct MovableSideView: View {
    let calc: SideViewData
    /// ✕: close it until the next hill (or, when it's set to always show, until you land)
    var onClose: (() -> Void)? = nil
    @ObservedObject private var s = AppSettings.shared
    @State private var drag: CGFloat = 0
    @State private var dragging = false

    var body: some View {
        GeometryReader { geo in
            let h = min(max(max(geo.size.height, geo.size.width) * 0.17, 130), 170)
            let maxUp = Double(max(geo.size.height - h - 90, 0) / max(geo.size.height, 1))
            let dy = min(max(s.sideViewDy + Double(-drag / max(geo.size.height, 1)), 0), maxUp)
            SideViewPanel(calc: calc, badgeRight: onClose != nil ? 46 : 8)
                .frame(height: h)
                .overlay(alignment: .topTrailing) {
                    if let onClose {
                        Button(action: onClose) {
                            // see-through, so nothing under it is hidden
                            Text("\u{2715}").font(.system(size: 17, weight: .bold)).foregroundStyle(Sky.text.opacity(0.8))
                                .frame(width: 30, height: 30)
                                .background(Sky.panel.opacity(0.25), in: Circle())
                                .frame(width: 44, height: 44)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Close side view")
                    }
                }
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(dragging ? Sky.c(0xFFA000) : .clear, lineWidth: 2))
                .padding(.horizontal, 8).padding(.vertical, 6)
                .frame(maxHeight: .infinity, alignment: .bottom)
                .offset(y: -CGFloat(dy) * geo.size.height)
                .gesture(LongPressGesture(minimumDuration: 0.5)
                    .onEnded { _ in dragging = true; UIImpactFeedbackGenerator(style: .medium).impactOccurred() }
                    .sequenced(before: DragGesture())
                    .onChanged { v in if case .second(true, let d?) = v { drag = d.translation.height } }
                    .onEnded { _ in s.sideViewDy = dy; drag = 0; dragging = false })
        }
    }
}

struct SideViewPanel: View {
    let calc: SideViewData
    /// Room on the right of the badge (for the ✕).
    var badgeRight: CGFloat = 8
    private let TERRAIN = Sky.c(0xD9AE62), EDGE = Sky.c(0x8A6A46), CLEAR = Sky.c(0x2E9E4F), SHORT = Sky.c(0xE24B4A), AIR = Sky.c(0xE24B4A)
    private let TXT: CGFloat = 1.6

    var body: some View {
        Canvas { ctx, size in
            func label(_ s: String, _ p: CGPoint, _ c: Color, _ sp: CGFloat, anchorEnd: Bool = false) {
                let r = ctx.resolve(Text(s).font(.system(size: sp * TXT, weight: .semibold)).foregroundColor(c))
                let sz = r.measure(in: CGSize(width: 400, height: 60))
                ctx.draw(r, at: CGPoint(x: anchorEnd ? p.x - sz.width / 2 : p.x + sz.width / 2, y: p.y + sz.height / 2))
            }
            label("Side view · \(calc.mode)", CGPoint(x: 10, y: 3), Sky.dim, 8)
            let left: CGFloat = 14, right = size.width - 10, top: CGFloat = 32, bottom = size.height - 26
            guard right - left >= 50, bottom - top >= 30 else { return }
            let dist = calc.dist().map { $0.doubleValue }, ground = calc.ground().map { $0.doubleValue }
            let rangeM = calc.rangeM
            var lo = min(calc.lowest(), calc.glideAt(m: rangeM)), hi = max(calc.startAlt, calc.highest())
            for b in calc.bands() where b.floor > hi && b.floor < calc.startAlt + 1000 { hi = b.floor }
            let pad = max(60, (hi - lo) * 0.12)
            lo -= pad; hi += pad
            func x(_ m: Double) -> CGFloat { left + (right - left) * CGFloat(m / rangeM) }
            func y(_ a: Double) -> CGFloat { bottom - (bottom - top) * CGFloat((a - lo) / (hi - lo)) }
            // airspace crossing the line
            for b in calc.bands() {
                let yT = y(min(b.ceiling, hi)), yB = y(max(b.floor, lo))
                guard yB > yT else { continue }
                ctx.fill(Path(CGRect(x: x(b.fromM), y: yT, width: max(2, x(b.toM) - x(b.fromM)), height: yB - yT)), with: .color(AIR.opacity(0.18)))
                var l = Path(); l.move(to: CGPoint(x: x(b.fromM), y: yB)); l.addLine(to: CGPoint(x: x(b.toM), y: yB))
                ctx.stroke(l, with: .color(AIR), lineWidth: 1.5)
            }
            // their names and floors (e.g. "VAR38 Pune 742"), one under the other where they'd overlap, left out with no room
            var placed: [CGRect] = []
            for b in calc.bands().sorted(by: { $0.fromM < $1.fromM }) where b.floor >= lo && b.floor <= hi {
                let r = ctx.resolve(Text("\(b.name) \(Fmt.shared.alt(m: b.floor))").font(.system(size: 10 * TXT, weight: .semibold)).foregroundColor(AIR))
                let sz = r.measure(in: CGSize(width: 600, height: 60))
                let lx = min(x(b.fromM) + 3, right - sz.width)
                var rect = CGRect(x: lx, y: y(b.floor) - 28, width: sz.width, height: sz.height)
                var tries = 0
                while placed.contains(where: { $0.intersects(rect) }) && tries < 3 { rect.origin.y += sz.height; tries += 1 }
                if placed.contains(where: { $0.intersects(rect) }) || rect.maxY > bottom { continue }
                placed.append(rect)
                ctx.draw(r, at: CGPoint(x: rect.midX, y: rect.midY))
            }
            // terrain: filled, broken where tiles are still loading
            var edge = Path(); var fill: Path?; var firstX: CGFloat = 0, lastX: CGFloat = 0
            func close() {
                if var p = fill { p.addLine(to: CGPoint(x: lastX, y: bottom)); p.addLine(to: CGPoint(x: firstX, y: bottom)); p.closeSubpath(); ctx.fill(p, with: .color(TERRAIN.opacity(0.9))) }
                fill = nil
            }
            for i in dist.indices {
                let gv = i < ground.count ? ground[i] : .nan
                if gv.isNaN { close(); continue }
                let p = CGPoint(x: x(dist[i]), y: y(gv))
                if fill == nil { var np = Path(); np.move(to: p); fill = np; firstX = p.x; edge.move(to: p) }
                else { fill!.addLine(to: p); edge.addLine(to: p) }
                lastX = p.x
            }
            close()
            ctx.stroke(edge, with: .color(EDGE), lineWidth: 1.3)
            // target (Go to point / next turnpoint)
            if calc.targetM >= 0 {
                var l = Path(); l.move(to: CGPoint(x: x(calc.targetM), y: top)); l.addLine(to: CGPoint(x: x(calc.targetM), y: bottom))
                ctx.stroke(l, with: .color(Sky.c(0x534AB7)), style: StrokeStyle(lineWidth: 1, dash: [4, 4]))
                if !calc.targetName.isEmpty { label(calc.targetName, CGPoint(x: x(calc.targetM) - 4, y: top), Sky.c(0x534AB7), 10, anchorEnd: true) }
            }
            // glide line
            let clearance = calc.clearance?.doubleValue
            let clears = (clearance ?? 1) >= 0
            var gl = Path(); gl.move(to: CGPoint(x: x(0), y: y(calc.startAlt))); gl.addLine(to: CGPoint(x: x(rangeM), y: y(calc.glideAt(m: rangeM))))
            ctx.stroke(gl, with: .color(clears ? CLEAR : SHORT), style: StrokeStyle(lineWidth: 2, dash: [7, 5]))
            if calc.impactM >= 0 {
                let p = CGPoint(x: x(calc.impactM), y: y(calc.glideAt(m: calc.impactM)))
                let c = Path(ellipseIn: CGRect(x: p.x - 4.5, y: p.y - 4.5, width: 9, height: 9))
                ctx.fill(c, with: .color(calc.landsAtM >= 0 ? CLEAR : SHORT)); ctx.stroke(c, with: .color(.white), lineWidth: 1.2)
            }
            // you
            let gx = x(0), gy = y(calc.startAlt), s: CGFloat = 7
            var me = Path(); me.move(to: CGPoint(x: gx, y: gy - s)); me.addLine(to: CGPoint(x: gx + s * 0.8, y: gy + s * 0.6)); me.addLine(to: CGPoint(x: gx - s * 0.8, y: gy + s * 0.6)); me.closeSubpath()
            ctx.fill(me, with: .color(SHORT))
            // badge: clears by / short by
            let known = calc.anyGround()
            let lands = calc.landsAtM >= 0
            let badge: String = !known ? "Terrain loading…" : lands
                ? (clearance.map { "Clears by \(Fmt.shared.altStr(m: $0)), " } ?? "") + "lands at \(Fmt.shared.distStr(m: calc.landsAtM))"
                : (clearance == nil ? "" : (clears ? "Clears by \(Fmt.shared.altStr(m: clearance!))"
                : "Short by \(Fmt.shared.altStr(m: abs(clearance!))) at \(Fmt.shared.distStr(m: calc.clearanceAtM))"))
            if !badge.isEmpty {
                let r = ctx.resolve(Text(badge).font(.system(size: 11 * TXT, weight: .bold))
                    .foregroundColor(!known ? Sky.dim : (clears ? Sky.c(0x1B6B33) : Sky.c(0x8F1D1D))))
                let sz = r.measure(in: CGSize(width: 400, height: 60))
                let bw = sz.width + 12, bh = sz.height + 4, bx = size.width - bw - badgeRight, by: CGFloat = 2
                if known { ctx.fill(Path(roundedRect: CGRect(x: bx, y: by, width: bw, height: bh), cornerRadius: 6), with: .color(clears ? Sky.c(0xDDF3E2) : Sky.c(0xFCE3E3))) }
                ctx.draw(r, at: CGPoint(x: bx + bw / 2, y: by + bh / 2))
            }
            // distance axis and glide used
            label("0", CGPoint(x: left - 4, y: bottom + 2), Sky.dim, 10)
            label(Fmt.shared.distStr(m: rangeM / 2), CGPoint(x: x(rangeM / 2) - 24, y: bottom + 2), Sky.dim, 10)
            label(Fmt.shared.distStr(m: rangeM), CGPoint(x: right, y: bottom + 2), Sky.dim, 10, anchorEnd: true)
            label(String(format: "L/D %.1f over ground", calc.groundGlide), CGPoint(x: left + 10, y: bottom - 30), Sky.text, 10)
            let step = [50.0, 100, 200, 250, 500, 1000].first { $0 >= (hi - lo) / 3 } ?? 1000
            var hh = (lo / step).rounded(.up) * step
            while hh < hi {
                if hh > lo + step * 0.3 {
                    var l = Path(); l.move(to: CGPoint(x: left, y: y(hh))); l.addLine(to: CGPoint(x: right, y: y(hh)))
                    ctx.stroke(l, with: .color(Sky.dim.opacity(0.25)), lineWidth: 0.6)
                }
                hh += step
            }
        }
        .background(Sky.panel.opacity(0.5), in: RoundedRectangle(cornerRadius: 14))
    }
}

// MARK: - Go to a point held on the map (Android's GoToDialog)

struct GoToDialog: View {
    @EnvironmentObject var engine: FlightEngine
    @ObservedObject private var s = AppSettings.shared
    @Environment(\.dismiss) private var dismiss
    let p: PickedPoint

    var body: some View {
        let d = engine.data
        let wp = p.waypoint
        let terrain = engine.terrain.cache.at(lat: p.lat, lon: p.lon)?.doubleValue
        let elev: Double? = (wp?.elevation ?? 0) > 0 ? wp!.elevation : terrain
        let name = wp?.name ?? p.title ?? String(format: "%.4f, %.4f", p.lat, p.lon)
        NavigationStack {
            VStack(alignment: .leading, spacing: 6) {
                if let w = wp, !w.description_.isEmpty { Text(w.description_).font(.system(size: 13)).foregroundStyle(Sky.dim) }
                if let n = p.note { Text(n).font(.system(size: 14)).foregroundStyle(Sky.text).fixedSize(horizontal: false, vertical: true) }
                Text(String(format: "%.5f, %.5f", p.lat, p.lon)).font(.system(size: 13)).foregroundStyle(Sky.dim)
                if let e = elev { Text("Elevation \(Fmt.shared.altStr(m: e))").foregroundStyle(Sky.text) }
                if d.hasFix {
                    let dist = Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: p.lat, lon2: p.lon)
                    let brg = Geo.shared.bearing(lat1: d.lat, lon1: d.lon, lat2: p.lat, lon2: p.lon)
                    Text("\(Fmt.shared.distStr(m: dist)) away · bearing \(Int(brg))°").foregroundStyle(Sky.text)
                    if let e = elev {
                        let arr = d.altitude - e - dist / s.arrivalGlide
                        Text("Arrival \(arr >= 0 ? "+" : "")\(Fmt.shared.altStr(m: arr)) at L/D \(Int(s.arrivalGlide))")
                            .bold().foregroundStyle(arr >= 100 ? Sky.climb : Sky.warn)
                    }
                }
                Spacer()
                Button {
                    engine.goTo(Waypoint.companion.point(name: name, lat: p.lat, lon: p.lon, elevation: elev ?? 0, code: wp?.code ?? ""))
                    dismiss()
                } label: {
                    Label("Go to", systemImage: "location.north.fill").frame(maxWidth: .infinity).padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent).foregroundStyle(.black)
            }
            .padding()
            .navigationTitle(wp?.name ?? p.title ?? "Point on the map").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
        .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
    }
}
