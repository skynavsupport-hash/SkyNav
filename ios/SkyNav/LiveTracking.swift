import Foundation
import Network
import SkyNavCore

/// Runs the shared LiveSession (SkyNav live server, SkyLines → FlyXC, LiveTrack24): the logic is the same Kotlin
/// as on Android; this only supplies the network (URLSession for HTTP, Network framework for UDP).
final class LiveTracking {
    let session: LiveSession
    private let net = DispatchQueue(label: "skynav.live", qos: .utility)
    private let transport = NetTransport()

    init() {
        session = LiveSession(transport: transport)
    }

    /// Called on the flight queue for every fix: cheap. The network work, if any, goes to the live queue.
    func onFix(_ d: FlightData, config: LiveConfig) {
        session.config = config
        guard let work = session.onFix(d: d, nowMs: nowMs()) else { return }
        net.async { [session] in session.perform(w: work) }
    }

    func stop() { net.async { [session] in session.stop() } }
}

/// LiveTransport for iOS. `request` blocks (it's called on the live queue, as Android's tracker thread does).
final class NetTransport: NSObject, LiveTransport {
    private let urlSession: URLSession = {
        let c = URLSessionConfiguration.default
        c.timeoutIntervalForRequest = 8
        c.timeoutIntervalForResource = 15
        c.waitsForConnectivity = false          // no signal in the air: fail fast, the next fix tries again
        return URLSession(configuration: c)
    }()
    private var udp: NWConnection?
    private var udpHost = ""

    func request(url: String, jsonBody: String?) -> String? {
        guard let u = URL(string: url) else { return nil }
        var req = URLRequest(url: u)
        if let body = jsonBody {
            req.httpMethod = "POST"
            req.setValue("application/json", forHTTPHeaderField: "content-type")
            req.httpBody = Data(body.utf8)
        }
        let done = DispatchSemaphore(value: 0)
        var result: String?
        urlSession.dataTask(with: req) { data, response, _ in
            if let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode), let data {
                result = String(decoding: data, as: UTF8.self)
            }
            done.signal()
        }.resume()
        _ = done.wait(timeout: .now() + 16)
        return result
    }

    func sendUdp(host: String, port: Int32, data: KotlinByteArray) {
        if udp == nil || udpHost != host {
            udp?.cancel()
            let c = NWConnection(host: NWEndpoint.Host(host), port: NWEndpoint.Port(integerLiteral: UInt16(port)), using: .udp)
            c.start(queue: DispatchQueue(label: "skynav.udp"))
            udp = c; udpHost = host
        }
        udp?.send(content: data.toData(), completion: .contentProcessed { [weak self] error in
            if error != nil { self?.udp?.cancel(); self?.udp = nil }   // e.g. no signal: open a new one next time
        })
    }
}

extension KotlinByteArray {
    func toData() -> Data {
        var d = Data(count: Int(size))
        for i in 0..<Int(size) { d[i] = UInt8(bitPattern: get(index: Int32(i))) }
        return d
    }
}

extension Data {
    func toKotlin() -> KotlinByteArray {
        let out = KotlinByteArray(size: Int32(count))
        for (i, b) in enumerated() { out.set(index: Int32(i), value: Int8(bitPattern: b)) }
        return out
    }
}
