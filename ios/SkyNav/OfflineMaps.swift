import SwiftUI
import MapLibre
import SkyNavCore

/*
 * Offline maps, as Android's OfflineMapsScreen: a summary (saved areas, sizes, whether where you are is covered); the
 * region packs (on this phone, where you are, then by group) with Show, Download / Update, ＋ Satellite and Delete;
 * running downloads; a new download around you (5–100 km), for the active task + 20 km, or of the area shown on the
 * map; and the saved areas with Show, Update / Resume, ＋ Satellite and Delete. An area saves the SkyNav map with its
 * relief (MapLibre's offline store), the terrain heights for AGL, and the satellite map if ticked (MapTiler key).
 */

/// The saved areas and running downloads (MapLibre offline packs + terrain tiles).
final class OfflineStore: ObservableObject {
    static let shared = OfflineStore()

    struct Area: Identifiable {
        let id: String           // the pack's own id in its context
        let name: String
        let box: GeoBox
        let savedMs: Int64
        let pack: MLNOfflinePack
        var sat: MLNOfflinePack?
        var complete: Bool { pack.state == .complete }
        var percent: Int { OfflineStore.percent(pack) }
        var bytes: Int64 { Int64(pack.progress.countOfBytesCompleted) + Int64(sat?.progress.countOfBytesCompleted ?? 0) }
    }
    struct Job: Identifiable {
        let id: String           // the area's name
        var mapPercent = 0
        var mapDone = false
        var terrainDone = 0, terrainTotal = 0
        var sat = false, satPercent = 0, satDone = false
        var error: String?
        var text: String {
            error ?? ("Downloading \(id) – map " + (mapDone ? "✓" : "\(mapPercent)%") + " · terrain " +
                      (terrainTotal == 0 ? "…" : (terrainDone >= terrainTotal ? "✓" : "\(terrainDone)/\(terrainTotal)")) +
                      (sat ? " · satellite " + (satDone ? "✓" : "\(satPercent)%") : ""))
        }
    }

    @Published private(set) var areas: [Area] = []
    /// Satellite maps of region packs, by pack id.
    @Published private(set) var packSats: [String: MLNOfflinePack] = [:]
    @Published private(set) var jobs: [Job] = []
    @Published private(set) var terrainBytes: Int64 = 0
    static let minZoom = 6.0, maxZoom = 14.0, satMax = 14.0

    private init() {
        NotificationCenter.default.addObserver(self, selector: #selector(progressed(_:)), name: .MLNOfflinePackProgressChanged, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(failed(_:)), name: .MLNOfflinePackError, object: nil)
        reload()
    }

    static func percent(_ p: MLNOfflinePack) -> Int {
        let e = p.progress.countOfResourcesExpected
        return p.state == .complete ? 100 : (e > 0 ? Int(100 * p.progress.countOfResourcesCompleted / e) : 0)
    }

    private struct Meta: Codable { var k: String; var name: String; var ms: Int64; var of: String? }
    private static func meta(_ p: MLNOfflinePack) -> Meta? {
        if let m = try? JSONDecoder().decode(Meta.self, from: p.context) { return m }
        // areas saved by the first iPhone versions: the context was just the name
        return String(data: p.context, encoding: .utf8).map { Meta(k: "area", name: $0, ms: 0, of: nil) }
    }
    /// A saved area's name for the map's outlines (nil for satellite maps: they outline nothing new).
    static func label(_ p: MLNOfflinePack) -> String? { meta(p).flatMap { $0.k == "area" ? $0.name : nil } }
    private static func box(_ p: MLNOfflinePack) -> GeoBox? {
        guard let r = p.region as? MLNTilePyramidOfflineRegion else { return nil }
        return GeoBox(south: r.bounds.sw.latitude, west: r.bounds.sw.longitude, north: r.bounds.ne.latitude, east: r.bounds.ne.longitude)
    }

    func reload() {
        let packs = MLNOfflineStorage.shared.packs ?? []
        var list: [Area] = [], sats: [String: MLNOfflinePack] = [:]
        for p in packs {
            guard let m = Self.meta(p), let b = Self.box(p) else { continue }
            if m.k == "area" { list.append(Area(id: m.name + "|\(m.ms)", name: m.name, box: b, savedMs: m.ms, pack: p)) }
        }
        for p in packs {
            guard let m = Self.meta(p), m.k == "sat", let of = m.of else { continue }
            if let i = list.firstIndex(where: { $0.id == of }) { list[i].sat = p } else { sats[of] = p }
        }
        areas = list.sorted { $0.savedMs > $1.savedMs }
        packSats = sats
        let dir = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("dem")
        DispatchQueue.global(qos: .utility).async {
            var n: Int64 = 0
            if let e = FileManager.default.enumerator(at: dir, includingPropertiesForKeys: [.fileSizeKey]) {
                for case let f as URL in e { n += Int64((try? f.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0) }
            }
            DispatchQueue.main.async { self.terrainBytes = n }
        }
    }

    // MARK: styles for the offline store (the same tiles as the map draws, so the map finds them)

    private func styleFile(_ name: String, _ json: String) -> URL {
        let dir = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("styles", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let u = dir.appendingPathComponent(name)
        if (try? String(contentsOf: u, encoding: .utf8)) != json { try? json.write(to: u, atomically: true, encoding: .utf8) }
        return u
    }
    private var mapStyle: URL {
        let key = AppSettings.shared.maptilerKey.trimmingCharacters(in: .whitespaces)
        return styleFile("offline-skynav.json", MapOverlays.shared.withOverlays(baseStyle:
            SkyNavMapStyle.shared.build(maptilerKey: key.isEmpty ? nil : key, demMaxZoom: 14, mapPack: nil, demPack: nil, contourPack: nil)))
    }
    private var satStyle: URL? {
        let key = AppSettings.shared.maptilerKey.trimmingCharacters(in: .whitespaces)
        guard !key.isEmpty else { return nil }
        return styleFile("offline-satellite.json", MapOverlays.shared.withOverlays(baseStyle: MapOverlays.shared.rasterStyle(name: "Satellite",
            tiles: ["https://api.maptiler.com/tiles/satellite-v2/{z}/{x}/{y}.jpg?key=\(key)"],
            attribution: "© MapTiler © OpenStreetMap contributors", maxZoom: 20, tileSize: 512)))
    }
    var hasKey: Bool { !AppSettings.shared.maptilerKey.trimmingCharacters(in: .whitespaces).isEmpty }

    private func bounds(_ b: GeoBox) -> MLNCoordinateBounds {
        MLNCoordinateBounds(sw: CLLocationCoordinate2D(latitude: b.south, longitude: b.west), ne: CLLocationCoordinate2D(latitude: b.north, longitude: b.east))
    }
    private func addPack(_ style: URL, _ b: GeoBox, maxZoom: Double, meta: Meta, done: @escaping (String?) -> Void) {
        let region = MLNTilePyramidOfflineRegion(styleURL: style, bounds: bounds(b), fromZoomLevel: Self.minZoom, toZoomLevel: maxZoom)
        let ctx = (try? JSONEncoder().encode(meta)) ?? Data()
        MLNOfflineStorage.shared.addPack(for: region, withContext: ctx) { pack, error in
            if let error { done(error.localizedDescription); return }
            pack?.resume(); done(nil)
            self.reload()
        }
    }

    // MARK: downloads

    /// Map + terrain (and the satellite map with [satellite] and a key) for [box].
    func download(_ box: GeoBox, name: String, satellite: Bool) {
        let ms = Int64(Date().timeIntervalSince1970 * 1000)
        let id = name + "|\(ms)"
        var job = Job(id: name); job.sat = satellite && hasKey
        jobs.removeAll { $0.id == name }; jobs.append(job)
        addPack(mapStyle, box, maxZoom: Self.maxZoom, meta: Meta(k: "area", name: name, ms: ms, of: nil)) { e in
            if let e { self.update(name) { $0.error = "Download failed: \(e)" } }
        }
        if job.sat, let s = satStyle {
            addPack(s, box, maxZoom: Self.satMax, meta: Meta(k: "sat", name: name + " satellite", ms: ms, of: id)) { _ in }
        }
        terrain(box, name)
    }

    /// The satellite map of a saved area or of an installed region pack ("pack:<id>").
    func addSatellite(of id: String, box: GeoBox, name: String) {
        guard let s = satStyle else { return }
        var job = Job(id: name); job.sat = true; job.mapDone = true; job.terrainDone = 1; job.terrainTotal = 1
        jobs.removeAll { $0.id == name }; jobs.append(job)
        addPack(s, box, maxZoom: Self.satMax, meta: Meta(k: "sat", name: name + " satellite", ms: Int64(Date().timeIntervalSince1970 * 1000), of: id)) { e in
            if let e { self.update(name) { $0.error = "Download failed: \(e)" } }
        }
    }

    /// Resume an unfinished area, or update a finished one (its tiles fetched again).
    func resumeOrUpdate(_ a: Area) {
        var job = Job(id: a.name); job.sat = a.sat != nil
        jobs.removeAll { $0.id == a.name }; jobs.append(job)
        for p in [a.pack, a.sat].compactMap({ $0 }) {
            if p.state == .complete { MLNOfflineStorage.shared.invalidatePack(p) { _ in p.resume() } } else { p.resume() }
        }
        terrain(a.box, a.name)
    }

    func delete(_ a: Area) {
        for p in [a.pack, a.sat].compactMap({ $0 }) { MLNOfflineStorage.shared.removePack(p) { _ in self.reload() } }
        jobs.removeAll { $0.id == a.name }
    }
    func deletePackSatellite(_ packId: String) {
        if let p = packSats[packId] { MLNOfflineStorage.shared.removePack(p) { _ in self.reload() } }
    }
    func dismissJob(_ name: String) { jobs.removeAll { $0.id == name } }

    /// The terrain heights (AGL) for the box, into the terrain cache the flight computer reads.
    private func terrain(_ box: GeoBox, _ name: String) {
        let tiles = Array(TerrainMath.shared.tilesFor(minLat: box.south, minLon: box.west, maxLat: box.north, maxLon: box.east,
                                                      z: TerrainMath.shared.ZOOM).prefix(2500))   // ≈ 200 × 200 km at z12
        let dir = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("dem", isDirectory: true)
        update(name) { $0.terrainTotal = tiles.count }
        DispatchQueue.global(qos: .utility).async {
            var done = 0
            let group = DispatchGroup(), sem = DispatchSemaphore(value: 6)
            for k in tiles {
                let f = dir.appendingPathComponent("\(k.z)/\(k.x)/\(k.y).png")
                if FileManager.default.fileExists(atPath: f.path) { done += 1; continue }
                guard let u = URL(string: TerrainCache.Companion.shared.url(z: k.z, x: k.x, y: k.y)) else { continue }
                sem.wait(); group.enter()
                URLSession.shared.dataTask(with: u) { data, resp, _ in
                    if let data, (resp as? HTTPURLResponse)?.statusCode == 200 {
                        try? FileManager.default.createDirectory(at: f.deletingLastPathComponent(), withIntermediateDirectories: true)
                        try? data.write(to: f)
                    }
                    sem.signal(); group.leave()
                }.resume()
                done += 1
                if done % 20 == 0 { let d = done; DispatchQueue.main.async { self.update(name) { $0.terrainDone = d } } }
            }
            group.wait()
            DispatchQueue.main.async { self.update(name) { $0.terrainDone = tiles.count }; self.finishIfDone(name); self.reload() }
        }
    }

    private func update(_ name: String, _ f: (inout Job) -> Void) {
        guard let i = jobs.firstIndex(where: { $0.id == name }) else { return }
        f(&jobs[i])
    }
    private func finishIfDone(_ name: String) {
        guard let j = jobs.first(where: { $0.id == name }), j.error == nil, j.mapDone,
              j.terrainTotal > 0, j.terrainDone >= j.terrainTotal, !j.sat || j.satDone else { return }
        jobs.removeAll { $0.id == name }
    }

    @objc private func progressed(_ n: Notification) {
        guard let p = n.object as? MLNOfflinePack, let m = Self.meta(p) else { return }
        DispatchQueue.main.async {
            let name = m.k == "sat" ? String(m.name.dropLast(" satellite".count)) : m.name
            self.update(name) { j in
                if m.k == "sat" { j.satPercent = Self.percent(p); j.satDone = p.state == .complete }
                else { j.mapPercent = Self.percent(p); j.mapDone = p.state == .complete }
            }
            if p.state == .complete { self.finishIfDone(name); self.reload() }
            self.objectWillChange.send()
        }
    }
    @objc private func failed(_ n: Notification) {
        guard let p = n.object as? MLNOfflinePack, let m = Self.meta(p) else { return }
        let err = (n.userInfo?[MLNOfflinePackUserInfoKey.error] as? Error)?.localizedDescription ?? "unknown error"
        DispatchQueue.main.async {
            let name = m.k == "sat" ? String(m.name.dropLast(" satellite".count)) : m.name
            self.update(name) { $0.error = "Download failed: \(err) – no internet?" }
        }
    }
}

private func mb(_ bytes: Int64) -> String {
    bytes >= 1_000_000_000 ? String(format: "%.1f GB", Double(bytes) / 1e9) : "\(Int((Double(bytes) / 1e6).rounded())) MB"
}

private func fileBytes(_ paths: [String?]) -> Int64 {
    paths.compactMap { $0 }.reduce(Int64(0)) { $0 + Int64(((try? FileManager.default.attributesOfItem(atPath: $1))?[.size] as? NSNumber)?.int64Value ?? 0) }
}

/// Settings → Offline maps & region packs (the name kept from the first version, which had the packs only).
struct PacksView: View {
    @EnvironmentObject var engine: FlightEngine
    @EnvironmentObject var mapHandle: MapHandle
    @ObservedObject private var store = PackStore.shared
    @ObservedObject private var off = OfflineStore.shared
    @ObservedObject private var s = AppSettings.shared
    @State private var plan: (box: GeoBox, name: String)?
    @State private var withSat = false
    @State private var areaToDelete: OfflineStore.Area?
    @State private var packToDelete: InstalledPack?

    private struct Row: Identifiable { let id: String; let name: String; let group: String; let box: GeoBox }

    var body: some View {
        let d = engine.data
        let here: (Double, Double)? = d.hasFix ? (d.lat, d.lon) : nil
        let mapBytes: Int64 = summaryBytes()
        let covered: Bool = isCovered(here)
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                // ---- summary
                card {
                    Text("\(off.areas.count) saved \(off.areas.count == 1 ? "area" : "areas") · \(mb(mapBytes + off.terrainBytes))").font(.system(size: 17, weight: .bold))
                    Text("Map \(mb(mapBytes)) · terrain \(mb(off.terrainBytes))").font(.system(size: 13)).foregroundStyle(Sky.dim)
                    Group {
                        if here == nil { Text("Waiting for GPS to check your position…").foregroundStyle(Sky.dim) }
                        else if covered { Text("✓ Your current position is covered offline").bold().foregroundStyle(Sky.climb) }
                        else { Text("Your current position is NOT downloaded yet").bold().foregroundStyle(Sky.warn) }
                    }
                    .font(.system(size: 14)).padding(.top, 4)
                }
                packsCard(here)
                // ---- running downloads
                ForEach(off.jobs) { j in
                    card {
                        Text(j.text).font(.system(size: 14)).foregroundStyle(j.error != nil ? Sky.warn : Sky.text)
                        if j.error == nil { ProgressView(value: Double(j.mapPercent), total: 100).tint(Sky.accent) }
                        else { Button("Dismiss") { off.dismissJob(j.id) }.foregroundStyle(Sky.accent) }
                    }
                }
                downloadCard(here)
                // ---- saved areas
                if !off.areas.isEmpty { Text("Saved areas").font(.system(size: 17, weight: .bold)).padding(.top, 4) }
                ForEach(off.areas) { a in areaCard(a, here) }
                Spacer(minLength: 24)
            }
            .foregroundStyle(Sky.text)
            .padding(.horizontal, 12).padding(.top, 8)
        }
        .background(Sky.bg.ignoresSafeArea())
        .navigationTitle("Offline maps")
        .onAppear { store.loadIndex(); off.reload() }
        .overlay {
            if let p = plan {
                let satMb = Int(OfflineArea.shared.satEstimateMb(b: p.box, maxZoom: Int32(OfflineStore.satMax)))
                let est = Int(OfflineArea.shared.estimateMb(b: p.box)) + (withSat && off.hasKey ? satMb : 0)
                SkyDialog(onDismiss: { plan = nil }, buttons: [("Cancel", { plan = nil }), ("Download", {
                    off.download(p.box, name: p.name, satellite: withSat); plan = nil
                })]) {
                    Text("Download \(p.name)?")
                } content: {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("\(Int(p.box.widthKm)) × \(Int(p.box.heightKm)) km · about \(est) MB").font(.system(size: 15))
                        if est > 150 { Text("A big download: best over Wi-Fi.").font(.system(size: 13)).foregroundStyle(Sky.warn) }
                        if off.hasKey {
                            Button { withSat.toggle() } label: {
                                HStack(spacing: 10) {
                                    Image(systemName: withSat ? "checkmark.square.fill" : "square").font(.system(size: 22)).foregroundStyle(withSat ? Sky.accent : Sky.dim)
                                    Text("Satellite map too  (+\(satMb) MB)").font(.system(size: 14))
                                }
                            }.buttonStyle(.plain)
                        }
                    }
                }
            } else if let a = areaToDelete {
                SkyDialog(onDismiss: { areaToDelete = nil }, buttons: [("Cancel", { areaToDelete = nil }), ("Delete", { off.delete(a); areaToDelete = nil })]) {
                    Text("Delete \(a.name)?")
                } content: { Text("Frees about \(mb(a.bytes))").font(.system(size: 15)) }
            } else if let p = packToDelete {
                SkyDialog(onDismiss: { packToDelete = nil }, buttons: [("Cancel", { packToDelete = nil }), ("Delete", {
                    store.delete(p.id); off.deletePackSatellite(p.id); packToDelete = nil
                })]) {
                    Text("Delete \(p.name)?")
                } content: { Text("Frees \(mb(fileBytes([p.mapPath, p.demPath, p.contoursPath]))). You can download it again any time.").font(.system(size: 15)) }
            }
        }
        .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
    }

    private func summaryBytes() -> Int64 {
        var n: Int64 = 0
        for a in off.areas { n += a.bytes }
        for p in store.installed { n += fileBytes([p.mapPath, p.demPath, p.contoursPath]) }
        return n
    }
    private func isCovered(_ here: (Double, Double)?) -> Bool {
        guard let h = here else { return false }
        if off.areas.contains(where: { $0.complete && $0.box.contains(lat: h.0, lon: h.1) }) { return true }
        return store.installed.contains(where: { $0.box.contains(lat: h.0, lon: h.1) })
    }
    private func satLine(_ i: InstalledPack, _ ps: MLNOfflinePack?) -> String {
        if let p = ps {
            if p.state == .complete { return "🛰 Satellite map saved · \(mb(Int64(p.progress.countOfBytesCompleted)))" }
            return "🛰 Satellite map \(OfflineStore.percent(p))%"
        }
        if !off.hasKey { return "🛰 Satellite map: needs your MapTiler key (Settings → Map)" }
        let est = Int(OfflineArea.shared.satEstimateMb(b: i.box, maxZoom: Int32(OfflineStore.satMax)))
        return "🛰 No satellite map saved (+\(est) MB)"
    }
    private func packLine(_ r: Row, _ remote: PackInfo?, _ inst: InstalledPack?, _ prog: PackStore.Progress?, _ newer: Bool) -> String {
        if let e = prog?.error { return e }
        if let p = prog {
            let pc = p.total > 0 ? Int(100 * p.done / p.total) : 0
            return "Downloading \(mb(p.done)) of \(mb(p.total)) (\(pc)%)"
        }
        if let i = inst {
            let built = i.built.isEmpty ? "" : " · map of \(i.built)"
            return "On this phone · \(mb(fileBytes([i.mapPath, i.demPath, i.contoursPath])))" + built + (newer ? " · update available" : "")
        }
        if let rp = remote { return mb(rp.totalBytes) + (rp.built.isEmpty ? "" : " · map of \(rp.built)") }
        return ""
    }

    private func card<C: View>(@ViewBuilder _ c: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 4, content: c)
            .padding(14).frame(maxWidth: .infinity, alignment: .leading)
            .background(Sky.panelSolid, in: RoundedRectangle(cornerRadius: 12))
    }
    private func act(_ title: String, _ icon: String, _ f: @escaping () -> Void) -> some View {
        Button(action: f) { Label(title, systemImage: icon).font(.system(size: 14, weight: .semibold)) }
            .buttonStyle(.plain).foregroundStyle(Sky.accent).padding(.vertical, 6).padding(.trailing, 10)
    }
    private func show(_ b: GeoBox) { mapHandle.showBox = b }

    // ---- region packs (one file per area, fast)
    @ViewBuilder private func packsCard(_ here: (Double, Double)?) -> some View {
        let rows: [Row] = {
            var seen = Set<String>(), out: [Row] = []
            for p in store.remote where seen.insert(p.id).inserted { out.append(Row(id: p.id, name: p.name, group: p.group, box: p.box)) }
            for p in store.installed where seen.insert(p.id).inserted { out.append(Row(id: p.id, name: p.name, group: p.group, box: p.box)) }
            return out
        }()
        let isHere = { (r: Row) in here.map { r.box.contains(lat: $0.0, lon: $0.1) } ?? false }
        let mine = rows.filter { r in store.installed.contains { $0.id == r.id } || store.progress[r.id] != nil }
        let nearby = rows.filter { r in !mine.contains { $0.id == r.id } && isHere(r) }.sorted { $0.box.areaKm2 < $1.box.areaKm2 }
        let rest = rows.filter { r in !mine.contains { $0.id == r.id } && !nearby.contains { $0.id == r.id } }
        let sections: [(String, [Row])] = {
            var out: [(String, [Row])] = []
            if !mine.isEmpty { out.append(("On this phone", mine)) }
            if !nearby.isEmpty { out.append(("Where you are", nearby)) }
            var groups: [String: [Row]] = [:], order: [String] = []
            for r in rest { let g = r.group.isEmpty ? "Other" : r.group; if groups[g] == nil { order.append(g) }; groups[g, default: []].append(r) }
            for g in order { out.append((g, groups[g]!.sorted { $0.name < $1.name })) }
            return out
        }()
        card {
            Text("Region packs").font(.system(size: 17, weight: .bold))
            Text("Whole flying areas in one fast download. Fully offline: map, relief and AGL.").font(.system(size: 12)).foregroundStyle(Sky.dim)
            if rows.isEmpty {
                Text(store.remoteError ?? "Loading the pack list…").font(.system(size: 13)).foregroundStyle(store.remoteError != nil ? Sky.warn : Sky.dim).padding(.top, 6)
                if store.remoteError != nil { act("Retry", "arrow.clockwise") { store.loadIndex() } }
            }
            ForEach(sections, id: \.0) { g, list in
                Text(g.uppercased()).font(.system(size: 12, weight: .bold)).foregroundStyle(Sky.accent).padding(.top, 14)
                ForEach(list) { r in packRow(r, here) }
            }
        }
    }

    @ViewBuilder private func packRow(_ r: Row, _ here: (Double, Double)?) -> some View {
        let remote = store.remote.first { $0.id == r.id }
        let inst = store.installed.first { $0.id == r.id }
        let prog = store.progress[r.id]
        let newer: Bool = {
            guard let i = inst, let rp = remote else { return false }
            return rp.built > i.built
        }()
        let ps = off.packSats[r.id]
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 6) {
                if inst != nil && prog == nil { Image(systemName: "checkmark.circle.fill").foregroundStyle(Sky.climb) }
                Text(r.name).font(.system(size: 15, weight: .bold))
                Spacer()
                if let h = here, r.box.contains(lat: h.0, lon: h.1) { Image(systemName: "location.fill").foregroundStyle(Sky.accent) }
            }
            Text(packLine(r, remote, inst, prog, newer)).font(.system(size: 13))
                .foregroundStyle(prog?.error != nil || newer ? Sky.warn : Sky.dim)
            if let p = prog, p.error == nil { ProgressView(value: Double(p.done), total: Double(max(p.total, 1))).tint(Sky.accent) }
            if let i = inst { Text(satLine(i, ps)).font(.system(size: 13)).foregroundStyle(Sky.dim) }
            HStack(spacing: 4) {
                act("Show", "map") { show(r.box) }
                if let rp = remote, prog == nil || prog?.error != nil, inst == nil || newer || prog?.error != nil {
                    act(inst != nil ? "Update" : (prog?.error != nil ? "Continue" : "Download"), "arrow.down.circle") { store.install(rp) }
                }
                if let i = inst, off.hasKey, ps == nil { act("＋ Satellite", "globe") { off.addSatellite(of: r.id, box: i.box, name: i.name) } }
                if inst != nil || prog != nil {
                    act(inst != nil ? "Delete" : "Cancel", "trash") { if let i = inst { packToDelete = i } else { store.delete(r.id) } }
                }
            }
        }
        .padding(.top, 10)
    }

    // ---- new download
    @ViewBuilder private func downloadCard(_ here: (Double, Double)?) -> some View {
        let wps = engine.waypointList
        card {
            Text("Download").font(.system(size: 17, weight: .bold))
            Text("Around me").font(.system(size: 13)).foregroundStyle(Sky.dim).padding(.top, 6)
            FlowLayout(spacing: 8) {
                ForEach([5, 10, 25, 50, 100], id: \.self) { km in
                    Button {
                        guard let h = here else { return }
                        let b = OfflineArea.shared.around(lat: h.0, lon: h.1, radiusKm: Double(km))
                        withSat = false; plan = (b, OfflineArea.shared.name(b: b, waypoints: wps, fallback: nil))
                    } label: {
                        Text("\(km) km").font(.system(size: 14, weight: .semibold)).padding(.horizontal, 14).padding(.vertical, 8)
                            .overlay(Capsule().stroke(Sky.dim.opacity(0.6)))
                    }
                    .buttonStyle(.plain).foregroundStyle(here == nil ? Sky.dim : Sky.accent).disabled(here == nil)
                }
            }
            if here == nil { Text("Needs a GPS position").font(.system(size: 12)).foregroundStyle(Sky.dim) }
            if let t = engine.task, let b = OfflineArea.shared.forTask(task: t, marginKm: 20) {
                wide("Active task + 20 km  (≈ \(Int(OfflineArea.shared.estimateMb(b: b))) MB)") {
                    withSat = false; plan = (b, "Task \(TaskLibrary.activeName ?? "")".trimmingCharacters(in: .whitespaces))
                }
            }
            if let m = mapHandle.map {
                let vb = m.visibleCoordinateBounds
                let b = GeoBox(south: vb.sw.latitude, west: vb.sw.longitude, north: vb.ne.latitude, east: vb.ne.longitude)
                wide("Area shown on the map  (\(Int(b.widthKm)) × \(Int(b.heightKm)) km)") {
                    withSat = false; plan = (b, OfflineArea.shared.name(b: b, waypoints: wps, fallback: nil))
                }
            }
            Text("Saves the SkyNav map with relief and terrain heights (for AGL), and the satellite map if you tick it (needs your MapTiler key). Topo and Streets need internet.")
                .font(.system(size: 12)).foregroundStyle(Sky.dim).padding(.top, 8)
        }
    }
    private func wide(_ title: String, _ f: @escaping () -> Void) -> some View {
        Button(action: f) {
            Text(title).font(.system(size: 14, weight: .semibold)).frame(maxWidth: .infinity).padding(.vertical, 10)
                .overlay(Capsule().stroke(Sky.dim.opacity(0.6)))
        }
        .buttonStyle(.plain).foregroundStyle(Sky.accent).padding(.top, 8)
    }

    // ---- a saved area
    private func areaCard(_ a: OfflineStore.Area, _ here: (Double, Double)?) -> some View {
        let running = off.jobs.contains { $0.id == a.name && $0.error == nil }
        let f = DateFormatter(); f.dateFormat = "d MMM yyyy"
        let size = "\(Int(a.box.widthKm)) × \(Int(a.box.heightKm)) km · \(mb(a.bytes)) · "
        var sat = ""
        if let st = a.sat { sat = "🛰 satellite" + (st.state == .complete ? "" : " \(OfflineStore.percent(st))%") + " · " }
        let when = a.savedMs > 0 ? f.string(from: Date(timeIntervalSince1970: Double(a.savedMs) / 1000)) : ""
        let state = a.complete ? "" : (running ? " · downloading \(a.percent)%" : " · incomplete (\(a.percent)%)")
        let line: String = size + sat + when + state
        return card {
            HStack(spacing: 6) {
                if a.complete { Image(systemName: "checkmark.circle.fill").foregroundStyle(Sky.climb) }
                Text(a.name).font(.system(size: 16, weight: .bold))
                Spacer()
                if let h = here, a.box.contains(lat: h.0, lon: h.1) { Image(systemName: "location.fill").foregroundStyle(Sky.accent) }
            }
            Text(line)
                .font(.system(size: 13)).foregroundStyle(a.complete || running ? Sky.dim : Sky.warn)
            if a.sat == nil && !off.hasKey { Text("🛰 Satellite map: needs your MapTiler key (Settings → Map)").font(.system(size: 13)).foregroundStyle(Sky.dim) }
            HStack(spacing: 4) {
                act("Show", "map") { show(a.box) }
                act(a.complete ? "Update" : "Resume", "arrow.clockwise") { off.resumeOrUpdate(a) }.disabled(running)
                if a.sat == nil && off.hasKey { act("＋ Satellite", "globe") { off.addSatellite(of: a.id, box: a.box, name: a.name) }.disabled(running) }
                act("Delete", "trash") { areaToDelete = a }
            }
        }
    }
}
