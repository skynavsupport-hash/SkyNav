import Foundation
import SkyNavCore

/// Today's and tomorrow's soaring forecast for where you are (Open-Meteo, free), as Android's ForecastStore: asked for
/// a point on a fixed ~5 km grid, again 5 km away or after an hour, and kept in a file so a forecast loaded at home or
/// on launch still works in the air without signal. Feeds the forecast tiles, the wind arrow ("fcst") and the lee side.
final class ForecastStore: ObservableObject {
    static let shared = ForecastStore()
    @Published private(set) var current: Forecast?
    private var point: (Double, Double)?
    private var lastTryMs: Int64 = 0
    private var busy = false
    private var loaded = false
    private let GRID = 0.05, REFRESH_MS: Int64 = 3_600_000, MOVE_M = 5_000.0

    private var file: URL { FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("nav/forecast.json") }
    private func snap(_ v: Double) -> Double { (v / GRID).rounded() * GRID }

    /// With each GPS fix (main thread); does nothing most of the time.
    func maybeFetch(lat: Double, lon: Double) {
        if !loaded {
            loaded = true
            if let text = try? String(contentsOf: file, encoding: .utf8) {
                let mod = (try? file.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? Date()
                current = Forecast.companion.parseOrNull(json: text, fetchedMs: Int64(mod.timeIntervalSince1970 * 1000))
                if let k = UserDefaults.standard.string(forKey: "forecastPoint")?.split(separator: ","), k.count == 2,
                   let a = Double(k[0]), let b = Double(k[1]) { point = (a, b) }
            }
        }
        let now = nowMs()
        if let f = current, let p = point, Geo.shared.distance(lat1: p.0, lon1: p.1, lat2: lat, lon2: lon) < MOVE_M, now - f.fetchedMs < REFRESH_MS { return }
        if busy || now - lastTryMs < 60_000 { return }
        refresh(lat: lat, lon: lon) { _ in }
    }

    /// Download it again now (tap on a forecast tile → Refresh), whatever its age.
    func refresh(lat: Double, lon: Double, done: @escaping (Bool) -> Void) {
        guard !busy else { done(false); return }
        busy = true
        let sLat = snap(lat), sLon = snap(lon)
        guard let url = URL(string: Forecast.companion.url(lat: sLat, lon: sLon)) else { busy = false; done(false); return }
        URLSession.shared.dataTask(with: url) { data, resp, _ in
            var ok = false
            if (resp as? HTTPURLResponse)?.statusCode == 200, let data, let text = String(data: data, encoding: .utf8),
               let f = Forecast.companion.parseOrNull(json: text, fetchedMs: nowMs()) {
                try? FileManager.default.createDirectory(at: self.file.deletingLastPathComponent(), withIntermediateDirectories: true)
                try? text.write(to: self.file, atomically: true, encoding: .utf8)
                UserDefaults.standard.set("\(sLat),\(sLon)", forKey: "forecastPoint")
                ok = true
                DispatchQueue.main.async { self.point = (sLat, sLon); self.current = f; self.lastTryMs = 0 }
            } else { DispatchQueue.main.async { self.lastTryMs = nowMs() } }
            DispatchQueue.main.async { self.busy = false; done(ok) }
        }.resume()
    }

    /// Forecast here and now; the wind for [altitude] (m above sea level), nil = ~1500 m.
    func now(lat: Double, lon: Double, altitude: Double?) -> Forecast.Now? {
        guard let f = current, f.covers(lat: lat, lon: lon) else { return nil }
        return f.at(nowMs: nowMs(), altitude: altitude.map { KotlinDouble(value: $0) })
    }

    /// Measured wind if it's recent and from about this height, else the forecast at this altitude (true = forecast).
    func windToShow(_ d: FlightData) -> (Wind, Bool)? {
        let fc = d.hasFix ? now(lat: d.lat, lon: d.lon, altitude: d.altitude) : nil
        let fw = WindChoice.shared.forecastWind(kmh: fc?.windKmh, fromDeg: fc?.windFrom, altitude: d.altitude)
        guard let p = WindChoice.shared.pick(measured: d.wind, forecast: fw, nowMs: d.timeMs > 0 ? d.timeMs : nowMs(), altitude: d.altitude),
              let w = p.first as? Wind else { return nil }
        return (w, (p.second as? Bool) ?? ((p.second as? KotlinBoolean)?.boolValue ?? false))
    }

    /// Wind for the lee shading: AUTO = the arrow's wind; GROUND = 10 m above the ground; else that height (m MSL).
    func leeWind(_ d: FlightData, setting: String) -> Wind? {
        if setting == "AUTO" || !d.hasFix { return windToShow(d)?.0 }
        let f = current.flatMap { $0.covers(lat: d.lat, lon: d.lon) ? $0 : nil }
        let ground = f?.elevation ?? (d.altitude - (d.agl?.doubleValue ?? 0))
        let alt = setting == "GROUND" ? ground + 10 : (Double(setting) ?? d.altitude)
        let n = f?.at(nowMs: nowMs(), altitude: KotlinDouble(value: alt))
        let p = WindChoice.shared.pick(measured: d.wind, forecast: WindChoice.shared.forecastWind(kmh: n?.windKmh, fromDeg: n?.windFrom, altitude: alt),
                                       nowMs: d.timeMs > 0 ? d.timeMs : nowMs(), altitude: alt)
        return p?.first as? Wind
    }
}
