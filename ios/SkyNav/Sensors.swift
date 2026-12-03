import Foundation
import CoreLocation
import CoreMotion
import SkyNavCore

/// GPS from CoreLocation, as SkyNavCore Fix values (1 Hz, raw GNSS rather than smoothed where iOS allows).
/// Keeps running in the background (UIBackgroundModes: location), so recording continues with the screen off.
final class LocationSource: NSObject, CLLocationManagerDelegate {
    var onFix: ((Fix) -> Void)?
    var onStatus: ((Bool) -> Void)?
    /// The phone's compass, degrees true (magnetic where true isn't known yet), on the main thread.
    var onHeading: ((Double) -> Void)?
    private let lm = CLLocationManager()
    private var prev: CLLocation?
    private var stopped = false

    /// Exit SkyNav / Turn off GPS & vario: no more fixes, and the background location ends.
    func stop() { stopped = true; lm.stopUpdatingLocation(); lm.stopUpdatingHeading(); lm.allowsBackgroundLocationUpdates = false; onStatus?(false) }

    func start() {
        stopped = false
        lm.delegate = self
        lm.desiredAccuracy = kCLLocationAccuracyBestForNavigation
        lm.distanceFilter = kCLDistanceFilterNone
        lm.activityType = .airborne                  // tells iOS this is flight, not driving or walking
        lm.pausesLocationUpdatesAutomatically = false
        lm.allowsBackgroundLocationUpdates = true
        lm.showsBackgroundLocationIndicator = true
        lm.requestWhenInUseAuthorization()           // "while using" is enough: updates started in front carry on behind
        lm.startUpdatingLocation()
        if CLLocationManager.headingAvailable() { lm.headingFilter = 1; lm.startUpdatingHeading() }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateHeading h: CLHeading) {
        guard h.headingAccuracy >= 0 else { return }
        onHeading?(h.trueHeading >= 0 ? h.trueHeading : h.magneticHeading)
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        switch manager.authorizationStatus {
        case .authorizedAlways, .authorizedWhenInUse: if !stopped { manager.startUpdatingLocation() }
        default: onStatus?(false)
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        for loc in locations { handle(loc) }
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) { onStatus?(false) }

    private func handle(_ loc: CLLocation) {
        guard loc.horizontalAccuracy >= 0 else { return }
        if let p = prev, p.timestamp == loc.timestamp { return }       // the same fix again
        let p = prev
        prev = loc
        // CoreLocation gives MSL altitude directly (`altitude`) and the WGS84 ellipsoid height separately; the IGC file
        // records GPS altitude above the ellipsoid (HFALGALTGPS:ELL), as on Android.
        let ellipsoid = loc.ellipsoidalAltitude
        let track: Double = loc.course >= 0 ? loc.course : (p.map { bearing($0.coordinate, loc.coordinate) } ?? 0)
        let speed: Double = loc.speed >= 0 ? loc.speed
            : (p.map { loc.distance(from: $0) / max(0.001, loc.timestamp.timeIntervalSince($0.timestamp)) } ?? 0)
        let fix = Fix(
            timeMs: Int64(loc.timestamp.timeIntervalSince1970 * 1000),
            lat: loc.coordinate.latitude, lon: loc.coordinate.longitude,
            gpsAltitude: ellipsoid,
            mslAltitude: loc.verticalAccuracy >= 0 ? KotlinDouble(value: loc.altitude) : nil,
            pressureAlt: nil,
            groundSpeed: speed, track: track,
            accuracy: Float(loc.horizontalAccuracy)
        )
        onStatus?(loc.horizontalAccuracy < 50)
        onFix?(fix)
    }

    private func bearing(_ a: CLLocationCoordinate2D, _ b: CLLocationCoordinate2D) -> Double {
        Geo.shared.bearing(lat1: a.latitude, lon1: a.longitude, lat2: b.latitude, lon2: b.longitude)
    }
}

/// The iPhone barometer (CMAltimeter), as pressure in hPa for FlightComputer.onPressure.
/// iPhones deliver pressure about once a second (Android phones: up to 50 Hz); the accelerometer
/// (MotionSource) fills in between, as the Android app does with its vario/accelerometer fusion.
final class BaroSource {
    private let altimeter = CMAltimeter()
    private let queue = OperationQueue()

    /// Returns false if the phone has no barometer (the vario then falls back to GPS altitude).
    func start(_ onPressure: @escaping (Double, Int64) -> Void) -> Bool {
        guard CMAltimeter.isRelativeAltitudeAvailable() else { return false }
        queue.maxConcurrentOperationCount = 1
        altimeter.startRelativeAltitudeUpdates(to: queue) { data, _ in
            guard let data else { return }
            let hPa = data.pressure.doubleValue * 10.0                     // kPa → hPa
            onPressure(hPa, wallMs(fromUptime: data.timestamp))
        }
        return true
    }

    func stop() { altimeter.stopRelativeAltitudeUpdates() }
}

/// Vertical acceleration (m/s², up positive) at 100 Hz, for the instant vario (FlightComputer.onAccel).
final class MotionSource {
    private let mm = CMMotionManager()
    private let queue = OperationQueue()

    func start(_ onVertical: @escaping (Double, Int64) -> Void) {
        guard mm.isDeviceMotionAvailable else { return }
        queue.maxConcurrentOperationCount = 1
        mm.deviceMotionUpdateInterval = 0.01
        mm.startDeviceMotionUpdates(to: queue) { m, _ in
            guard let m else { return }
            let g = m.gravity, a = m.userAcceleration                      // both in g; gravity points down
            let norm = (g.x * g.x + g.y * g.y + g.z * g.z).squareRoot()
            guard norm > 0.1 else { return }
            let up = -(a.x * g.x + a.y * g.y + a.z * g.z) / norm * 9.80665
            onVertical(up, wallMs(fromUptime: m.timestamp))
        }
    }

    func stop() { mm.stopDeviceMotionUpdates() }
}

/// Sensor timestamps are seconds since boot; the shared code works in wall-clock milliseconds (like Android).
func wallMs(fromUptime t: TimeInterval) -> Int64 {
    let ageS = ProcessInfo.processInfo.systemUptime - t
    return Int64((Date().timeIntervalSince1970 - ageS) * 1000)
}
