import Foundation
import UIKit
import SkyNavCore

/// Region packs on the iPhone: the pack list, resumable downloads, installed packs. The formats, file names and
/// which pack covers a point are the shared RegionPacks (as the Android app's PackStore); MapLibre reads the map
/// files directly (pmtiles://), the terrain files give heights for AGL.
final class PackStore: NSObject, ObservableObject, URLSessionDataDelegate {
    static let shared = PackStore()

    struct Progress { var done: Int64; var total: Int64; var error: String? }

    @Published private(set) var remote: [PackInfo] = []
    @Published private(set) var remoteError: String?
    @Published private(set) var installed: [InstalledPack] = []
    @Published private(set) var progress: [String: Progress] = [:]

    let terrain = PackTerrain()
    private let dir: URL
    private lazy var session = URLSession(configuration: .default, delegate: self, delegateQueue: nil)
    private struct Download { let file: FileHandle; let part: URL; let dest: URL; let packId: String; let base: Int64; var have: Int64; let onDone: (Error?) -> Void }
    private var downloading: [Int: Download] = [:]
    private var lastUi: [String: TimeInterval] = [:]

    override init() {
        dir = (try? FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true))!
            .appendingPathComponent("packs", isDirectory: true)
        super.init()
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var noBackup = URLResourceValues(); noBackup.isExcludedFromBackup = true   // big, and downloadable again
        var d = dir; try? d.setResourceValues(noBackup)
        loadInstalled()
    }

    /// The pack covering this point (smallest first), or nil.
    func packAt(_ lat: Double, _ lon: Double) -> InstalledPack? { RegionPacks.shared.packAt(list: installed, lat: lat, lon: lon) }

    // MARK: installed

    func loadInstalled() {
        let files = (try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)) ?? []
        let list = files.filter { $0.lastPathComponent.hasSuffix(".pack.json") }.compactMap { f -> InstalledPack? in
            guard let text = try? String(contentsOf: f, encoding: .utf8) else { return nil }
            return RegionPacks.shared.parseMeta(text: text, dir: self.dir.path, exists: { KotlinBoolean(value: FileManager.default.fileExists(atPath: $0)) })
        }.sorted { $0.name < $1.name }
        DispatchQueue.main.async { self.installed = list }
    }

    func delete(_ id: String) {
        terrain.close(id: id)
        for f in ownFiles(id) { try? FileManager.default.removeItem(at: f) }
        try? FileManager.default.removeItem(at: dir.appendingPathComponent("\(id).pack.json"))
        progress[id] = nil
        loadInstalled()
    }

    private func ownFiles(_ id: String) -> [URL] {
        let files = (try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)) ?? []
        let re = try? NSRegularExpression(pattern: "^" + NSRegularExpression.escapedPattern(for: id) + "(-dem|-contours)?(\\.\\d+)?\\.pmtiles(\\.part(\\.src)?)?$")
        return files.filter { f in
            let n = f.lastPathComponent
            return re?.firstMatch(in: n, range: NSRange(n.startIndex..., in: n)) != nil
        }
    }

    // MARK: pack list

    func loadIndex() {
        let url = AppSettings.shared.packsUrl
        guard let u = URL(string: url) else { return }
        URLSession.shared.dataTask(with: u) { data, resp, err in
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            let text = data.map { String(decoding: $0, as: UTF8.self) } ?? ""
            let list = (200..<300).contains(code) ? RegionPacks.shared.parseIndexOrNull(text: text, indexUrl: url) : nil
            DispatchQueue.main.async {
                if let list { self.remote = list; self.remoteError = nil }
                else if let err { self.remoteError = "Can't reach \(u.host ?? url) – no internet? (\(err.localizedDescription))" }
                else { self.remoteError = code == 404 ? "No packs found at \(url)" : "Couldn't load the pack list (HTTP \(code))" }
            }
        }.resume()
    }

    // MARK: download (resumable, one file after the other)

    func install(_ p: PackInfo) {
        guard progress[p.id] == nil || progress[p.id]?.error != nil else { return }
        progress[p.id] = Progress(done: 0, total: p.totalBytes, error: nil)
        terrain.close(id: p.id)
        let r = RegionPacks.shared
        let names = (map: r.mapFileName(p: p), dem: r.demFileName(p: p), con: r.contoursFileName(p: p))
        var steps: [(url: String, dest: URL, base: Int64)] = [(p.mapUrl, dir.appendingPathComponent(names.map), 0)]
        if let d = p.demUrl { steps.append((d, dir.appendingPathComponent(names.dem), p.mapBytes)) }
        if let c = p.contoursUrl { steps.append((c, dir.appendingPathComponent(names.con), p.mapBytes + p.demBytes)) }
        func next(_ i: Int) {
            guard i < steps.count else { finish(p, names: names); return }
            let s = steps[i]
            fetch(s.url, to: s.dest, packId: p.id, base: s.base) { [weak self] error in
                if let error { self?.fail(p, error); return }
                next(i + 1)
            }
        }
        next(0)
    }

    private func finish(_ p: PackInfo, names: (map: String, dem: String, con: String)) {
        let map = names.map, dem = names.dem, con = names.con
        let meta = RegionPacks.shared.metaJson(p: p, mapName: map, demName: p.demUrl == nil ? nil : dem, contoursName: p.contoursUrl == nil ? nil : con)
        try? meta.write(to: dir.appendingPathComponent("\(p.id).pack.json"), atomically: true, encoding: .utf8)
        // the previous build's files are no longer used
        let keep: Set<String> = [map, dem, con]
        for f in ownFiles(p.id) where !keep.contains(f.lastPathComponent) && !f.lastPathComponent.hasSuffix(".part") && !f.lastPathComponent.hasSuffix(".src") {
            try? FileManager.default.removeItem(at: f)
        }
        DispatchQueue.main.async { self.progress[p.id] = nil }
        loadInstalled()
    }

    private func fail(_ p: PackInfo, _ e: Error) {
        let ns = e as NSError
        let msg: String
        if ns.domain == NSURLErrorDomain { msg = "No internet – tap Download again to continue" }
        else if ns.domain == NSCocoaErrorDomain && ns.code == NSFileWriteOutOfSpaceError { msg = "Phone storage is full" }
        else { msg = "Download stopped (\(e.localizedDescription)) – tap Download again to continue" }
        DispatchQueue.main.async { self.progress[p.id]?.error = msg }
    }

    /// One file, continuing a .part file with an HTTP Range request (as Android does).
    private func fetch(_ url: String, to dest: URL, packId: String, base: Int64, done: @escaping (Error?) -> Void) {
        guard let u = URL(string: url) else { done(NSError(domain: "pack", code: 1)); return }
        let part = URL(fileURLWithPath: dest.path + ".part")
        let src = URL(fileURLWithPath: dest.path + ".part.src")
        // a .part from a different build (another ?v=) must not be continued: the bytes would come from two files
        if FileManager.default.fileExists(atPath: part.path), (try? String(contentsOf: src, encoding: .utf8)) != url {
            try? FileManager.default.removeItem(at: part)
        }
        try? url.write(to: src, atomically: true, encoding: .utf8)
        if !FileManager.default.fileExists(atPath: part.path) { FileManager.default.createFile(atPath: part.path, contents: nil) }
        guard let fh = try? FileHandle(forWritingTo: part) else { done(NSError(domain: "pack", code: 2)); return }
        let have = (try? fh.seekToEnd()).map { Int64($0) } ?? 0
        var req = URLRequest(url: u)
        req.timeoutInterval = 30
        if have > 0 { req.setValue("bytes=\(have)-", forHTTPHeaderField: "Range") }
        let task = session.dataTask(with: req)
        downloading[task.taskIdentifier] = Download(file: fh, part: part, dest: dest, packId: packId, base: base, have: have, onDone: done)
        task.resume()
    }

    func urlSession(_ s: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse,
                    completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        guard var d = downloading[dataTask.taskIdentifier], let http = response as? HTTPURLResponse else { completionHandler(.cancel); return }
        if http.statusCode == 416 { completionHandler(.cancel); return }   // already complete: handled in didComplete
        if !(200..<300).contains(http.statusCode) { completionHandler(.cancel); return }
        if http.statusCode == 200 && d.have > 0 {                         // the server ignored the range: start over
            try? d.file.truncate(atOffset: 0)
            d.have = 0
            downloading[dataTask.taskIdentifier] = d
        }
        completionHandler(.allow)
    }

    func urlSession(_ s: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        guard let d = downloading[dataTask.taskIdentifier] else { return }
        try? d.file.write(contentsOf: data)
        let now = Date().timeIntervalSince1970
        if now - (lastUi[d.packId] ?? 0) > 0.3 {
            lastUi[d.packId] = now
            let done = d.base + d.have + Int64(dataTask.countOfBytesReceived)
            DispatchQueue.main.async { self.progress[d.packId]?.done = done }
        }
    }

    func urlSession(_ s: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let d = downloading.removeValue(forKey: task.taskIdentifier) else { return }
        try? d.file.close()
        let code = (task.response as? HTTPURLResponse)?.statusCode ?? 0
        if code == 416 || (error == nil && (200..<300).contains(code)) {
            // it must be a PMTiles file (not an error page)
            guard RegionPacks.shared.isPmTiles(path: d.part.path) else {
                try? FileManager.default.removeItem(at: d.part)
                d.onDone(NSError(domain: "pack", code: 3, userInfo: [NSLocalizedDescriptionKey: "the file isn't a map pack"])); return
            }
            try? FileManager.default.removeItem(at: d.dest)
            do { try FileManager.default.moveItem(at: d.part, to: d.dest) } catch { d.onDone(error); return }
            try? FileManager.default.removeItem(at: URL(fileURLWithPath: d.part.path + ".src"))
            d.onDone(nil)
        } else {
            d.onDone(error ?? NSError(domain: "pack", code: code, userInfo: [NSLocalizedDescriptionKey: "HTTP \(code)"]))
        }
    }
}

/// Terrain heights (AGL, clearance, thermal positions): from an installed region pack, else tiles cached on the
/// phone, else the free elevation tiles online (kept, so an area flown once works offline). The cache and the
/// heights maths are the shared TerrainCache.
final class TerrainLoader {
    let cache = TerrainCache(capacity: 24)
    private let queue = DispatchQueue(label: "skynav.terrain", qos: .utility, attributes: .concurrent)
    private let dir: URL

    init() {
        dir = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("dem", isDirectory: true)
        cache.onMissing = { [weak self] z, x, y in self?.load(Int(z.int32Value), Int(x.int32Value), Int(y.int32Value)) }
    }

    private func load(_ z: Int, _ x: Int, _ y: Int) {
        queue.async {
            let packs = PackStore.shared.installed
            if let png = PackStore.shared.terrain.tile(packs: packs, z: Int32(z), x: Int32(x), y: Int32(y)), let h = self.decode(png.toData()) {
                self.cache.put(z: Int32(z), x: Int32(x), y: Int32(y), heights: h); return
            }
            let f = self.dir.appendingPathComponent("\(z)/\(x)/\(y).png")
            if let data = try? Data(contentsOf: f), let h = self.decode(data) {
                self.cache.put(z: Int32(z), x: Int32(x), y: Int32(y), heights: h); return
            }
            guard let u = URL(string: TerrainCache.Companion.shared.url(z: Int32(z), x: Int32(x), y: Int32(y))) else { return }
            URLSession.shared.dataTask(with: u) { data, resp, _ in
                guard let data, (resp as? HTTPURLResponse)?.statusCode == 200, let h = self.decode(data) else {
                    self.cache.put(z: Int32(z), x: Int32(x), y: Int32(y), heights: nil)   // ask again on a later fix
                    return
                }
                try? FileManager.default.createDirectory(at: f.deletingLastPathComponent(), withIntermediateDirectories: true)
                try? data.write(to: f)
                self.cache.put(z: Int32(z), x: Int32(x), y: Int32(y), heights: h)
            }.resume()
        }
    }

    /// PNG → RGBA bytes → heights (shared decoding).
    private func decode(_ png: Data) -> KotlinShortArray? {
        guard let cg = UIImage(data: png)?.cgImage, cg.width == 256, cg.height == 256 else { return nil }
        var rgba = [UInt8](repeating: 0, count: 256 * 256 * 4)
        let ok = rgba.withUnsafeMutableBytes { buf -> Bool in
            guard let ctx = CGContext(data: buf.baseAddress, width: 256, height: 256, bitsPerComponent: 8, bytesPerRow: 256 * 4,
                                      space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue) else { return false }
            ctx.draw(cg, in: CGRect(x: 0, y: 0, width: 256, height: 256))
            return true
        }
        guard ok else { return nil }
        return TerrainCache.Companion.shared.heightsFromRgba(rgba: Data(rgba).toKotlin(), width: 256, height: 256)
    }
}
