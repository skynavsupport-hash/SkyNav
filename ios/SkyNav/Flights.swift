import SwiftUI
import CryptoKit
import MapLibre
import SkyNavCore

/*
 * Tracklogs (Android's FlightsScreen and FlightDetailScreen): each flight as a card with its numbers and a preview of
 * the track coloured by climb; competition, Air buddies, XContest, Share and Delete as symbols. Tap a flight for the
 * replay: the track on the map with the glider moving along it, play at 10–120×, a height graph to tap or drag, the
 * numbers at that moment, the wind, and the insights.
 */

/// Competitions on the SkyNav server (Android's CompClient).
enum CompClient {
    static func clean(_ code: String) -> String { String(code.uppercased().filter { $0.isLetter || $0.isNumber }.prefix(6)) }
    /// Stable id for this phone in comps: a hash, so the live-tracking device id itself isn't shared.
    static func appId() -> String {
        SHA256.hash(data: Data(("comp:" + AppSettings.shared.deviceId).utf8)).prefix(12).map { String(format: "%02x", $0) }.joined()
    }
    static func sentTo(_ igcName: String) -> String? { (UserDefaults.standard.dictionary(forKey: "compSent") as? [String: String])?[igcName] }

    /// Uploads one IGC file; a line for the pilot ("Task 2: track sent for Asha Rao").
    static func send(_ code: String, _ igc: URL) async throws -> String {
        let s = AppSettings.shared
        let body: [String: Any] = ["igc": try String(contentsOf: igc, encoding: .utf8), "name": s.pilotName, "glider": s.gliderType,
                                   "appId": appId(), "file": igc.lastPathComponent, "src": "app"]
        var req = URLRequest(url: URL(string: "https://skynav.co.in/api/comp/\(clean(code))/track")!, timeoutInterval: 30)
        req.httpMethod = "POST"; req.setValue("application/json", forHTTPHeaderField: "content-type")
        req.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (data, resp) = try await URLSession.shared.data(for: req)
        let j = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
        let code2 = (resp as? HTTPURLResponse)?.statusCode ?? 0
        if !(200..<300).contains(code2) { throw ArchiveClient.Failure(message: j["error"] as? String ?? "Server error \(code2)") }
        var m = UserDefaults.standard.dictionary(forKey: "compSent") as? [String: String] ?? [:]
        m[igc.lastPathComponent] = clean(code); UserDefaults.standard.set(m, forKey: "compSent")
        return "\(j["taskName"] as? String ?? "Task"): \((j["replaced"] as? Bool) == true ? "track replaced" : "track sent") for \(j["pilot"] as? String ?? "")"
    }
}

/// A flight on this iPhone: its file and, once read, its replay data (read in the background, kept while the list is open).
final class FlightItem: ObservableObject, Identifiable {
    let url: URL
    var id: String { url.lastPathComponent }
    @Published var replay: FlightReplay?
    @Published var unreadable = false
    init(_ url: URL) { self.url = url }
    func load() {
        guard replay == nil && !unreadable else { return }
        let u = url
        DispatchQueue.global(qos: .userInitiated).async {
            let r = (try? String(contentsOf: u, encoding: .utf8)).flatMap { FlightReplay.companion.read(text: $0) }
            DispatchQueue.main.async { if let r { self.replay = r } else { self.unreadable = true } }
        }
    }
}

private func liftColor(_ v: Double) -> Color {
    let stops = [-3.0, -1.5, 0.0, 1.0, 2.0, 3.5]
    let c: [(Double, Double, Double)] = [(0x1E, 0x50, 0xFF), (0x2E, 0xB4, 0xFF), (0x2F, 0xCB, 0x5C), (0xFF, 0xE1, 0x35), (0xFF, 0x9A, 0x1F), (0xE8, 0x23, 0x1A)]
    func col(_ t: (Double, Double, Double)) -> Color { Color(red: t.0 / 255, green: t.1 / 255, blue: t.2 / 255) }
    if v <= stops[0] { return col(c[0]) }
    if v >= stops[5] { return col(c[5]) }
    let i = (0..<5).first { v <= stops[$0 + 1] } ?? 4
    let f = (v - stops[i]) / (stops[i + 1] - stops[i])
    return col((c[i].0 + (c[i + 1].0 - c[i].0) * f, c[i].1 + (c[i + 1].1 - c[i].1) * f, c[i].2 + (c[i + 1].2 - c[i].2) * f))
}

private func hms(_ s: Int64) -> String { String(format: "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60) }

struct FlightsView: View {
    @ObservedObject private var settings = AppSettings.shared
    @State private var items: [FlightItem] = []
    @State private var toDelete: FlightItem?
    @State private var note: String?
    @State private var opening: String?
    @State private var sending: String?
    @State private var tick = 0

    var body: some View {
        ScrollView {
            LazyVStack(spacing: 10) {
                if items.isEmpty {
                    Text("No flights yet. Recording starts by itself when you take off. To test on the ground: ☰ → Start flight manually, walk for a minute, then ☰ → End flight now.")
                        .foregroundStyle(Sky.dim).padding(24)
                }
                ForEach(items) { f in
                    NavigationLink { FlightDetailView(item: f) } label: { card(f) }.buttonStyle(.plain)
                }
            }
            .padding(12)
        }
        .background(Sky.bg.ignoresSafeArea())
        .navigationTitle("Tracklogs  \(items.count)")
        .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
        .onAppear { if items.isEmpty { items = ArchiveClient.igcFiles().map(FlightItem.init) } }
        .alert(note ?? "", isPresented: Binding(get: { note != nil }, set: { if !$0 { note = nil } })) { Button("OK") {} }
        .alert("Delete flight?", isPresented: Binding(get: { toDelete != nil }, set: { if !$0 { toDelete = nil } })) {
            Button("Delete", role: .destructive) {
                guard let f = toDelete else { return }
                _Concurrency.Task { await ArchiveClient.delete(f.id) }
                try? FileManager.default.removeItem(at: f.url)
                items.removeAll { $0.id == f.id }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("The flight and its IGC file will be permanently deleted from this iPhone" +
                 (toDelete.flatMap { ArchiveClient.fidOf($0.id) } != nil ? ", and from My flights on the SkyNav server" : "") + ". This can't be undone.")
        }
    }

    private func card(_ f: FlightItem) -> some View {
        FlightCard(item: f, comp: CompClient.clean(settings.compCode).count == 6 ? (sending == f.id ? "…" : (CompClient.sentTo(f.id) == CompClient.clean(settings.compCode) ? "✓" : "")) : nil,
                   buddiesBusy: opening == f.id, tick: tick,
                   onComp: { sendComp(f) }, onBuddies: { buddies(f) },
                   onXc: { UIApplication.shared.open(URL(string: "https://www.xcontest.org/")!); note = "Log in to XContest and add the flight there: use Share (↑) to save the IGC file to Files first." },
                   onDelete: { toDelete = f })
    }

    /// The flight on the web with the pilots who took off from the same place that day (sent first if needed).
    private func buddies(_ f: FlightItem) {
        guard opening == nil else { return }
        if settings.flightArchive == "off" { note = "Flight archive is Off: turn it on in Settings → Flight archive to compare with others"; return }
        opening = f.id
        _Concurrency.Task {
            var url: URL?, why = ""
            do {
                var fid = ArchiveClient.fidOf(f.id)
                if fid == nil { fid = try await ArchiveClient.upload(f.url) }
                url = try await ArchiveClient.openUrl("/replay?f=\(fid!)")
            } catch let e as ArchiveClient.Failure { why = e.message }
            catch let e as URLError { why = e.code == .notConnectedToInternet || e.code == .timedOut ? "No connection to skynav.co.in. Try again with signal." : e.localizedDescription }
            catch { why = error.localizedDescription }
            await MainActor.run {
                opening = nil
                if let url { UIApplication.shared.open(url) } else { note = "Air buddies: " + why }
            }
        }
    }

    private func sendComp(_ f: FlightItem) {
        guard sending == nil else { return }
        sending = f.id
        _Concurrency.Task {
            let msg: String
            do { msg = try await CompClient.send(settings.compCode, f.url) } catch { msg = "Not sent: \(error.localizedDescription)" }
            await MainActor.run { sending = nil; tick += 1; note = msg }
        }
    }
}

private struct FlightCard: View {
    @ObservedObject var item: FlightItem
    let comp: String?
    let buddiesBusy: Bool
    let tick: Int
    let onComp: () -> Void, onBuddies: () -> Void, onXc: () -> Void, onDelete: () -> Void
    private static let df: DateFormatter = { let f = DateFormatter(); f.dateFormat = "EEE d MMM yyyy · HH:mm"; return f }()

    var body: some View {
        let r = item.replay
        VStack(alignment: .leading, spacing: 8) {
            Text(r.map { Self.df.string(from: Date(timeIntervalSince1970: Double($0.takeoffMs) / 1000)) } ?? item.url.deletingPathExtension().lastPathComponent)
                .font(.system(size: 16, weight: .semibold)).foregroundStyle(Sky.text)
            if let r {
                HStack {
                    stat("Time", hms(r.durationSec)); Spacer()
                    stat("Max alt", Fmt.shared.altStr(m: Double(r.maxAlt()))); Spacer()
                    stat("Dist", Fmt.shared.distStr(m: r.maxDistance)); Spacer()
                    stat("Climb", Fmt.shared.vario(v: r.bestClimb))
                }
                TrackPreview(r: r).frame(height: 120)
            } else if item.unreadable {
                Text("Couldn't read this file").font(.footnote).foregroundStyle(Sky.dim)
            } else { ProgressView().frame(maxWidth: .infinity, minHeight: 60) }
            HStack(spacing: 0) {
                Spacer()
                if let c = comp { act(onComp) { Image(systemName: "trophy.fill").foregroundStyle(c == "✓" ? Sky.climb : Sky.accent) } }
                act(onBuddies) {
                    if buddiesBusy { ProgressView().tint(Sky.accent) } else { Image(systemName: "person.3.fill").foregroundStyle(Sky.accent) }
                }
                act(onXc) {
                    Text("XC").font(.system(size: 12, weight: .black)).foregroundStyle(Sky.accent)
                        .padding(.horizontal, 4).padding(.vertical, 1).overlay(RoundedRectangle(cornerRadius: 5).stroke(Sky.accent, lineWidth: 2))
                }
                ShareLink(item: item.url) { Image(systemName: "square.and.arrow.up").foregroundStyle(Sky.accent).frame(width: 46, height: 46) }
                act(onDelete) { Image(systemName: "trash").foregroundStyle(Sky.dim) }
            }
        }
        .padding(14)
        .background(Sky.panelSolid, in: RoundedRectangle(cornerRadius: 14))
        .onAppear { item.load() }
    }

    private func stat(_ l: String, _ v: String) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(l).font(.system(size: 11)).foregroundStyle(Sky.dim)
            Text(v).font(.system(size: 15, design: .monospaced)).foregroundStyle(Sky.text)
        }
    }
    private func act<C: View>(_ a: @escaping () -> Void, @ViewBuilder _ c: () -> C) -> some View {
        Button(action: a) { c().frame(width: 46, height: 46) }.buttonStyle(.borderless)
    }
}

/// The track's shape (north up), coloured by climb.
private struct TrackPreview: View {
    let r: FlightReplay
    var body: some View {
        let xs = r.previewX().map { CGFloat($0.doubleValue) }, ys = r.previewY().map { CGFloat($0.doubleValue) }, vs = r.previewClimb().map(\.doubleValue)
        let sx = CGFloat(r.previewSpanX()), sy = CGFloat(r.previewSpanY())
        Canvas { ctx, size in
            guard xs.count > 1 else { return }
            let w = size.width - 16, h = size.height - 16
            let sc = min(w / sx, h / sy)
            let ox = 8 + (w - sx * sc) / 2, oy = 8 + (h - sy * sc) / 2
            func o(_ i: Int) -> CGPoint { CGPoint(x: ox + xs[i] * sc, y: oy + (sy - ys[i]) * sc) }
            for i in 1..<xs.count {
                var p = Path(); p.move(to: o(i - 1)); p.addLine(to: o(i))
                ctx.stroke(p, with: .color(liftColor(vs[i])), style: StrokeStyle(lineWidth: 2, lineCap: .round))
            }
            ctx.fill(Path(ellipseIn: CGRect(x: o(0).x - 4, y: o(0).y - 4, width: 8, height: 8)), with: .color(Sky.c(0x2FCB5C)))
            let e = o(xs.count - 1)
            ctx.fill(Path(ellipseIn: CGRect(x: e.x - 4, y: e.y - 4, width: 8, height: 8)), with: .color(Sky.c(0xE8231A)))
        }
        .background(Sky.bg.opacity(0.5), in: RoundedRectangle(cornerRadius: 10))
    }
}

// MARK: - replay

struct FlightDetailView: View {
    @ObservedObject var item: FlightItem
    @State private var pos = 0
    @State private var playing = false
    @State private var speed = 30
    private static let df: DateFormatter = { let f = DateFormatter(); f.dateFormat = "EEE d MMM yyyy · HH:mm"; return f }()

    var body: some View {
        GeometryReader { geo in
            VStack(spacing: 0) {
                if let r = item.replay {
                    HStack {
                        stat("Time", hms(r.durationSec)); Spacer()
                        stat("Max alt", Fmt.shared.altStr(m: Double(r.maxAlt()))); Spacer()
                        stat("From TO", Fmt.shared.distStr(m: r.maxDistance)); Spacer()
                        stat("Track", Fmt.shared.distStr(m: r.trackLength)); Spacer()
                        stat("Best climb", Fmt.shared.vario(v: r.bestClimb))
                    }
                    .padding(.horizontal, 12).padding(.vertical, 4)
                    ReplayMap(r: r, pos: pos)
                        .frame(height: geo.size.height * 0.44)
                        .clipShape(RoundedRectangle(cornerRadius: 12)).padding(8)
                    ScrollView {
                        VStack(spacing: 8) {
                            replayPanel(r)
                            insights(r)
                        }
                        .padding(.horizontal, 8)
                    }
                } else {
                    Text(item.unreadable ? "Couldn't read the track file" : "Loading…").foregroundStyle(Sky.dim).frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
        }
        .background(Sky.bg.ignoresSafeArea())
        .navigationTitle(item.replay.map { Self.df.string(from: Date(timeIntervalSince1970: Double($0.takeoffMs) / 1000)) } ?? "Flight")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { item.load() }
        .task(id: playing) { await play() }
    }

    private func play() async {
        guard playing, let r = item.replay else { return }
        if pos >= Int(r.n) - 1 { pos = 0 }
        var simT = r.time(i: Int32(pos))
        var last = pos
        while playing && !_Concurrency.Task.isCancelled {
            try? await _Concurrency.Task.sleep(nanoseconds: 100_000_000)
            if pos != last { simT = r.time(i: Int32(pos)) }   // the graph was tapped or an insight opened
            simT += Int64(100 * speed)
            let i = Int(r.indexAt(ms: simT))
            if i >= Int(r.n) - 1 { pos = Int(r.n) - 1; playing = false; break }
            pos = i; last = i
        }
    }

    private func stat(_ l: String, _ v: String) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(l).font(.system(size: 11)).foregroundStyle(Sky.dim)
            Text(v).font(.system(size: 14, design: .monospaced)).foregroundStyle(Sky.text)
        }
    }

    private func replayPanel(_ r: FlightReplay) -> some View {
        let i = Int32(min(max(pos, 0), Int(r.n) - 1))
        let wind = r.windAt(i: i)
        return VStack(alignment: .leading, spacing: 6) {
            HStack {
                Button { playing.toggle() } label: { Image(systemName: playing ? "pause.fill" : "play.fill").font(.system(size: 28)).foregroundStyle(Sky.accent) }
                Text(Fmt.shared.duration(sec: (r.time(i: i) - r.time(i: 0)) / 1000)).font(.system(size: 15, weight: .semibold)).foregroundStyle(Sky.text)
                Spacer()
                ForEach([10, 30, 60, 120], id: \.self) { sp in SChip(text: "\(sp)×", on: speed == sp) { speed = sp } }
            }
            HStack {
                num("Height", Fmt.shared.altStr(m: Double(r.alt(i: i))))
                num("Climb", Fmt.shared.vario(v: r.climb(i: i)) + " " + Fmt.shared.varioU, color: Sky.varioColor(r.climb(i: i)))
                num("Speed", Fmt.shared.kmh(ms: r.groundSpeed(i: i)) + " " + Fmt.shared.speedU)
                num("Wind", wind.map { "\(Fmt.shared.kmh(ms: $0.speed)) \(Fmt.shared.speedU) \(Int($0.fromDeg))°" } ?? "--")
            }
            HeightGraph(r: r, pos: Int(i)) { pos = $0 }.frame(height: 120)
            Text("━ your height (colour = climb)").font(.system(size: 10)).foregroundStyle(Sky.dim)
        }
        .padding(8)
        .background(Sky.panelSolid, in: RoundedRectangle(cornerRadius: 12))
    }

    private func num(_ l: String, _ v: String, color: Color = Sky.text) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(l).font(.system(size: 11)).foregroundStyle(Sky.dim)
            Text(v).font(.system(size: 15, weight: .semibold)).foregroundStyle(color).lineLimit(1).minimumScaleFactor(0.7)
        }.frame(maxWidth: .infinity, alignment: .leading)
    }

    private func insights(_ r: FlightReplay) -> some View {
        let names = r.insightStatNames(), values = r.insightStatValues()
        return VStack(alignment: .leading, spacing: 4) {
            Text("Flight insights").font(.system(size: 17, weight: .bold)).foregroundStyle(Sky.text)
            ForEach(names.indices, id: \.self) { k in
                HStack(alignment: .top) {
                    Text(names[k]).font(.system(size: 13)).foregroundStyle(Sky.dim).frame(maxWidth: .infinity, alignment: .leading)
                    Text(values[k]).font(.system(size: 13)).foregroundStyle(Sky.text).frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            findings("✓ What went well", r.insightGood(), r)
            findings("→ What to try next", r.insightTips(), r)
            Text("▶ = tap to see that moment on the map and the chart.").font(.system(size: 11)).foregroundStyle(Sky.dim).padding(.top, 6)
        }
        .padding(12).frame(maxWidth: .infinity, alignment: .leading)
        .background(Sky.panelSolid, in: RoundedRectangle(cornerRadius: 12))
    }

    @ViewBuilder private func findings(_ title: String, _ list: [FlightInsights.Finding], _ r: FlightReplay) -> some View {
        if !list.isEmpty {
            Text(title).font(.system(size: 15, weight: .bold)).foregroundStyle(Sky.text).padding(.top, 10)
            ForEach(list.indices, id: \.self) { k in
                let f = list[k], t = r.findingTime(f: f)
                Button { if t >= 0 { pos = Int(r.indexAt(ms: t)) } } label: {
                    HStack(alignment: .top, spacing: 6) {
                        Text("•").foregroundStyle(Sky.dim)
                        Text(f.text + (t >= 0 ? "  ▶" : "")).font(.system(size: 14)).foregroundStyle(Sky.text).multilineTextAlignment(.leading)
                    }
                }
                .buttonStyle(.plain).disabled(t < 0)
            }
        }
    }
}

/// Height over the flight, coloured by climb; tap or drag to move the replay there.
private struct HeightGraph: View {
    let r: FlightReplay
    let pos: Int
    let onPos: (Int) -> Void
    var body: some View {
        GeometryReader { geo in
            let n = Int(r.n)
            let lo = Double(r.minAlt() - 20), hi = Double(r.maxAlt() + 20)
            let t0 = r.time(i: 0), span = max(r.time(i: Int32(n - 1)) - t0, 1)
            let w = geo.size.width, h = geo.size.height
            Canvas { ctx, _ in
                func x(_ k: Int) -> CGFloat { w * CGFloat(r.time(i: Int32(k)) - t0) / CGFloat(span) }
                func y(_ a: Double) -> CGFloat { h - h * CGFloat((a - lo) / (hi - lo)) }
                let step = max(1, n / max(Int(w), 1))
                var k = step
                while k < n {
                    var p = Path(); p.move(to: CGPoint(x: x(k - step), y: y(Double(r.alt(i: Int32(k - step)))))); p.addLine(to: CGPoint(x: x(k), y: y(Double(r.alt(i: Int32(k))))))
                    ctx.stroke(p, with: .color(liftColor(r.climb(i: Int32(k)))), lineWidth: 2.5)
                    k += step
                }
                let cx = x(min(max(pos, 0), n - 1))
                var l = Path(); l.move(to: CGPoint(x: cx, y: 0)); l.addLine(to: CGPoint(x: cx, y: h))
                ctx.stroke(l, with: .color(Sky.text.opacity(0.8)), lineWidth: 1.5)
                let cy = y(Double(r.alt(i: Int32(min(max(pos, 0), n - 1)))))
                ctx.fill(Path(ellipseIn: CGRect(x: cx - 5, y: cy - 5, width: 10, height: 10)), with: .color(Sky.c(0xE8231A)))
            }
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 0).onChanged { v in
                let f = min(max(v.location.x / max(w, 1), 0), 1)
                onPos(Int(r.indexAt(ms: t0 + Int64(Double(span) * Double(f)))))
            })
        }
    }
}

/// The track on the SkyNav map, coloured by climb, with the glider at the replay position.
private struct ReplayMap: UIViewRepresentable {
    let r: FlightReplay
    let pos: Int

    func makeUIView(context: Context) -> MLNMapView {
        let style = MapOverlays.shared.withOverlays(baseStyle: SkyNavMapStyle.shared.build(maptilerKey: nil, demMaxZoom: 14, mapPack: nil, demPack: nil, contourPack: nil))
        let url = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("replay-style.json")
        try? style.write(to: url, atomically: true, encoding: .utf8)
        let map = MLNMapView(frame: .zero, styleURL: url)
        map.delegate = context.coordinator
        map.allowsTilting = false
        map.compassView.isHidden = true
        var lo = (lat: 90.0, lon: 180.0), hi = (lat: -90.0, lon: -180.0)
        for i in 0..<Int(r.n) {
            let la = r.lat(i: Int32(i)), lon = r.lon(i: Int32(i))
            lo = (min(lo.lat, la), min(lo.lon, lon)); hi = (max(hi.lat, la), max(hi.lon, lon))
        }
        map.setVisibleCoordinateBounds(MLNCoordinateBounds(sw: CLLocationCoordinate2D(latitude: lo.lat, longitude: lo.lon),
                                                          ne: CLLocationCoordinate2D(latitude: hi.lat, longitude: hi.lon)),
                                       edgePadding: UIEdgeInsets(top: 30, left: 30, bottom: 30, right: 30), animated: false, completionHandler: nil)
        return map
    }

    func updateUIView(_ map: MLNMapView, context: Context) { context.coordinator.parent = self; context.coordinator.update(map) }
    func makeCoordinator() -> Coord { Coord(self) }

    final class Coord: NSObject, MLNMapViewDelegate {
        var parent: ReplayMap
        private var loaded = false
        init(_ p: ReplayMap) { parent = p }
        func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
            loaded = true
            style.setImage(gliderImage(), forName: MapOverlays.shared.IMG_GLIDER)
            set(style, MapOverlays.shared.SRC_TRACK, parent.r.trackJson())
            update(mapView)
        }
        func update(_ map: MLNMapView) {
            guard loaded, let style = map.style else { return }
            let i = Int32(min(max(parent.pos, 0), Int(parent.r.n) - 1))
            set(style, MapOverlays.shared.SRC_GLIDER, MapOverlays.shared.gliderJson(lat: parent.r.lat(i: i), lon: parent.r.lon(i: i), bearing: parent.r.heading(i: i)))
        }
        private func set(_ style: MLNStyle, _ id: String, _ json: String) {
            guard let src = style.source(withIdentifier: id) as? MLNShapeSource,
                  let shape = try? MLNShape(data: Data(json.utf8), encoding: String.Encoding.utf8.rawValue) else { return }
            src.shape = shape
        }
    }
}

// MARK: - SkyNav Buddies (Android's PilotsDialog)

/// Who's flying around you, nearest first; on the ground choose which show on the map and what their labels say;
/// in the air a short list with big Where? buttons (Go to them, following them as they fly).
struct BuddiesView: View {
    @EnvironmentObject var engine: FlightEngine
    @ObservedObject private var s = AppSettings.shared
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""

    var body: some View {
        let d = engine.data
        let flying = d.phase == FlightPhase.flying
        let chosen = Set(s.buddyChosen)
        let all = engine.livePilots
        let list = all.filter { b in
            flying ? (!s.buddyOnlyChosen || chosen.contains(b.id) || b.id == engine.followBuddy)
                   : (query.isEmpty || b.name.localizedCaseInsensitiveContains(query) || b.mapName.localizedCaseInsensitiveContains(query))
        }.sorted { a, b in !d.hasFix ? false :
            Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: a.lat, lon2: a.lon) < Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: b.lat, lon2: b.lon) }
        List {
            if flying {
                Text("Choosing buddies, search and labels are set up on the ground before takeoff.").font(.system(size: 12)).foregroundStyle(Sky.dim)
            } else {
                Section {
                    Picker("", selection: Binding(get: { s.buddyOnlyChosen }, set: { s.buddyOnlyChosen = $0 })) {
                        Text("Show all").tag(false); Text("Only ticked").tag(true)
                    }.pickerStyle(.segmented)
                    HStack { Text("Labels:").foregroundStyle(Sky.dim); Toggle("Height", isOn: $s.buddyShowAlt); Toggle("Climb", isOn: $s.buddyShowVario) }
                        .toggleStyle(.button).tint(Sky.accent)
                    TextField("Find a pilot", text: $query)
                }
            }
            if list.isEmpty {
                Text(all.isEmpty ? "No SkyNav pilots sharing their position within 60 km right now."
                     : (flying ? "None of your ticked buddies is in range right now." : "No pilot by that name."))
                    .font(.system(size: 13)).foregroundStyle(Sky.dim)
            }
            ForEach(list, id: \.id) { b in
                HStack(spacing: 8) {
                    if !flying {
                        Button {
                            var c = s.buddyChosen
                            if let i = c.firstIndex(of: b.id) { c.remove(at: i) } else { c.append(b.id) }
                            s.buddyChosen = c
                        } label: { Image(systemName: chosen.contains(b.id) ? "checkmark.square.fill" : "square").foregroundStyle(Sky.accent) }
                            .buttonStyle(.borderless)
                    }
                    Circle().fill(Color(hex: MapOverlays.shared.pilotColor(id: b.id))).frame(width: flying ? 16 : 12, height: flying ? 16 : 12)
                    VStack(alignment: .leading, spacing: 1) {
                        Text("\(b.mapName) · \(b.name)").font(.system(size: flying ? 18 : 15)).foregroundStyle(Sky.text).lineLimit(1)
                        Text(([d.hasFix ? String(format: "%.1f km", Geo.shared.distance(lat1: d.lat, lon1: d.lon, lat2: b.lat, lon2: b.lon) / 1000) : nil,
                               Fmt.shared.altStr(m: Double(b.alt)), "\(Fmt.shared.vario(v: b.vario)) \(Fmt.shared.varioU)"] as [String?]).compactMap { $0 }.joined(separator: " · "))
                            .font(.system(size: 12)).foregroundStyle(Sky.dim)
                    }
                    Spacer()
                    Button(engine.followBuddy == b.id ? "Going" : "Where?") {
                        engine.goTo(Waypoint.companion.point(name: b.name.isEmpty ? b.mapName : b.name, lat: b.lat, lon: b.lon, elevation: 0, code: ""))
                        engine.followBuddy = b.id
                        dismiss()
                    }
                    .buttonStyle(.borderedProminent).foregroundStyle(.black).font(.system(size: flying ? 16 : 14))
                }
            }
        }
        .navigationTitle("SkyNav Buddies (\(flying ? list.count : all.count))")
        .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
    }
}

extension Color {
    /// "#1f4fd1" → colour.
    init(hex: String) {
        let v = UInt32(hex.trimmingCharacters(in: CharacterSet(charactersIn: "#")), radix: 16) ?? 0
        self = Sky.c(v)
    }
}
