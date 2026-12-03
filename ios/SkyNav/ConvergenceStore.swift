import Foundation
import MapLibre
import SkyNavCore

/// The forecast 10 m wind on an 11 × 11 grid around you (or the middle of the screen on the ground), for Layers →
/// Convergence, as Android's ConvergenceStore: ECMWF IFS from Open-Meteo (Open-Meteo's own choice if refused), again
/// when the middle has moved a step or after 3 hours; at most one failed try a minute. Memory only.
final class ConvergenceStore {
    static let shared = ConvergenceStore()
    private(set) var grid: ConvergenceMap.Grid?
    /// Bumps when [grid] changes (the map redraws).
    private(set) var version = 0
    private var recent: [ConvergenceMap.Grid] = []
    private var busy = false
    private var failMs: Int64 = 0
    private var want: (Double, Double, Double)?

    /// Main thread.
    func maybeFetch(lat: Double, lon: Double, stepM: Double) {
        let now = nowMs()
        want = (lat, lon, stepM)
        if let g = recent.first(where: { $0.suits(lat: lat, lon: lon, stepM: stepM, nowMs: now) }) { set(g); return }
        // meanwhile the closest recent grid that still covers this spot, or none rather than one far away
        let cover = recent.filter { now - $0.fetchedMs < 3 * 3_600_000 && Geo.shared.distance(lat1: $0.cLat, lon1: $0.cLon, lat2: lat, lon2: lon) < 3 * $0.stepM }
            .min { Geo.shared.distance(lat1: $0.cLat, lon1: $0.cLon, lat2: lat, lon2: lon) / $0.stepM < Geo.shared.distance(lat1: $1.cLat, lon1: $1.cLon, lat2: lat, lon2: lon) / $1.stepM }
        set(cover)
        if busy || now - failMs < 60_000 { return }
        busy = true
        let m = ConvergenceMap.shared
        let cLat = m.centreLat(lat: lat, stepM: stepM), cLon = m.centreLon(lat: lat, lon: lon, stepM: stepM)
        func get(_ ecmwf: Bool, _ done: @escaping (String?, Bool) -> Void) {
            guard let u = URL(string: m.url(lat: cLat, lon: cLon, stepM: stepM, ecmwf: ecmwf)) else { done(nil, false); return }
            URLSession.shared.dataTask(with: u) { data, resp, _ in
                let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
                done(code == 200 ? data.flatMap { String(data: $0, encoding: .utf8) } : nil, code == 429)
            }.resume()
        }
        func finish(_ text: String?) {
            let g = text.flatMap { m.parse(text: $0, lat: cLat, lon: cLon, stepM: stepM, nowMs: nowMs()) }
            DispatchQueue.main.async {
                self.busy = false
                if let g {
                    self.recent.insert(g, at: 0); if self.recent.count > 6 { self.recent.removeLast() }
                    if let w = self.want { self.maybeFetch(lat: w.0, lon: w.1, stepM: w.2) }
                } else { self.failMs = nowMs() }
            }
        }
        get(true) { text, busyAnswer in
            if text != nil || busyAnswer { finish(text) } else { get(false) { t, _ in finish(t) } }
        }
    }

    private func set(_ g: ConvergenceMap.Grid?) { if g !== grid { grid = g; version += 1 } }
}
