import Foundation
import SkyNavCore

/// Flight archive on the SkyNav server (My flights, Air buddies), as Android's ArchiveClient: sends a flight's own IGC
/// file after landing; which flights were sent, and their id on the server, are kept here. Calls block: use them off
/// the main thread (or with the async wrappers).
enum ArchiveClient {
    private static let BIG = 3_000_000
    private static let KEEP_DAYS = 730.0
    private static let SKIP = "-"
    private static var sent: [String: String] {
        get { UserDefaults.standard.dictionary(forKey: "arcSent") as? [String: String] ?? [:] }
        set { UserDefaults.standard.set(newValue, forKey: "arcSent") }
    }

    struct Failure: LocalizedError { let message: String; var errorDescription: String? { message } }

    /// POST to the live server with this phone's id and private key added; the reply, or the server's error.
    static func call(_ path: String, _ extra: [String: Any] = [:]) async throws -> [String: Any] {
        let s = AppSettings.shared
        var body: [String: Any] = ["id": s.deviceId, "ak": s.archiveKey, "name": s.pilotName]
        extra.forEach { body[$0.key] = $0.value }
        guard let url = URL(string: s.liveServer.trimmingCharacters(in: CharacterSet(charactersIn: "/ ")) + path) else { throw Failure(message: "No server address") }
        var req = URLRequest(url: url, timeoutInterval: 30)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "content-type")
        req.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (data, resp) = try await URLSession.shared.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        let m = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
        if !(200..<300).contains(code) { throw Failure(message: m["error"] as? String ?? "The server said no (\(code))") }
        return m
    }

    /// The flight's id on the server (for its replay page), if it was sent.
    static func fidOf(_ igcName: String) -> String? { sent[igcName].flatMap { $0 == SKIP ? nil : $0 } }

    /// Sends one flight's IGC file; returns its id on the server.
    @discardableResult
    static func upload(_ file: URL) async throws -> String {
        let s = AppSettings.shared
        var text = try String(contentsOf: file, encoding: .utf8)
        if text.count > BIG { text = text.components(separatedBy: .newlines).filter { !$0.hasPrefix("LSKY10") && !$0.hasPrefix("LSKYVV") }.joined(separator: "\r\n") }
        let tz = TimeZone.current.secondsFromGMT() / 60
        let m = try await call("/api/arc/upload", ["igc": text, "glider": s.gliderType, "cls": s.polarClass, "vis": s.flightArchive, "tz": tz, "file": file.lastPathComponent])
        guard let fid = m["fid"] as? String else { throw Failure(message: "No flight id in the reply") }
        sent[file.lastPathComponent] = fid
        return fid
    }

    static func igcFolder() -> URL { FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("igc") }
    static func igcFiles() -> [URL] {
        ((try? FileManager.default.contentsOfDirectory(at: igcFolder(), includingPropertiesForKeys: [.contentModificationDateKey])) ?? [])
            .filter { $0.pathExtension.lowercased() == "igc" }
            .sorted { $0.lastPathComponent > $1.lastPathComponent }
    }

    struct Sent { let sent: Int; let total: Int; let error: String? }
    /// Flights not sent yet (archive on): after landing and at start (last 7 days, not tried before), or all of them up
    /// to 2 years old (Settings → Flight archive → Upload my tracklogs to server, recentDays 0).
    static func sendAll(recentDays: Int = 7, onEach: @escaping (Int, Int) -> Void = { _, _ in }) async -> Sent {
        let s = AppSettings.shared
        if s.flightArchive == "off" { return Sent(sent: 0, total: 0, error: "Flight archive is Off") }
        let since = Date().addingTimeInterval(-(recentDays > 0 ? Double(recentDays) : KEEP_DAYS) * 86_400)
        let todo = igcFiles().filter { f in
            let d = (try? f.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast
            return d >= since && (recentDays > 0 ? sent[f.lastPathComponent] == nil : fidOf(f.lastPathComponent) == nil)
        }
        var n = 0, err: String?
        for (i, f) in todo.enumerated() {
            do { try await upload(f); n += 1 }
            catch {
                err = "\(f.lastPathComponent): \(error.localizedDescription)"
                // a flight the server won't keep (too short, too old): not tried again by itself
                if error.localizedDescription.hasPrefix("Too short") || error.localizedDescription.hasPrefix("Older than") { sent[f.lastPathComponent] = SKIP }
            }
            await MainActor.run { onEach(i + 1, todo.count) }
        }
        return Sent(sent: n, total: todo.count, error: err)
    }

    static func countOnServer() async -> Int? { (try? await call("/api/arc/me"))?["flights"].flatMap { ($0 as? [Any])?.count } }

    /// A link that signs the phone's browser in and opens [next] (a flight's replay, or My flights).
    static func openUrl(_ next: String) async throws -> URL {
        let m = try await call("/api/link/open", ["next": next])
        guard let u = (m["url"] as? String).flatMap(URL.init(string:)) else { throw Failure(message: "No link in the reply") }
        return u
    }

    /// Deleted on the phone: also from the server, if it was sent.
    static func delete(_ igcName: String) async {
        guard let fid = fidOf(igcName) else { return }
        if (try? await call("/api/arc/del", ["fid": fid])) != nil { sent[igcName] = nil }
    }

    /// All flights deleted from the server: the flights on the phone aren't sent again by themselves.
    static func forgetAll() { var m = [String: String](); igcFiles().forEach { m[$0.lastPathComponent] = SKIP }; sent = m }

    /// "123 456" or a QR code's link ending in the 6 digits → "123456".
    static func codeOf(_ text: String) -> String? {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let r = t.range(of: #"(\d{3})\s?(\d{3})\s*$"#, options: .regularExpression) else { return nil }
        let digits = t[r].filter(\.isNumber)
        return digits.count == 6 ? String(digits) : nil
    }
}
