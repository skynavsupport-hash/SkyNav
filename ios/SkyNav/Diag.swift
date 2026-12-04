import Foundation
import UIKit
import QuartzCore

/// A measuring mode for the simulator launch check only (launch argument -skynavDiag): starts the flight simulator by
/// itself and every 5 s logs how smoothly the map draws, how often screens redraw and the zoom wanted versus shown.
/// Off in normal use: then every call here returns at once.
enum Diag {
    static let on = ProcessInfo.processInfo.arguments.contains("-skynavDiag")
    static var frames = 0, maxGapMs = 0.0, lastFrame = 0.0
    static var flyBodies = 0, settingsBodies = 0
    static var refreshes = 0, refreshMs = 0.0, refreshMaxMs = 0.0
    static var sourceSets = 0, sourceMs = 0.0, sourceMaxMs = 0.0, sourceMaxId = ""
    static var zoomWanted = 0.0, zoomShown = 0.0, thermalling = false, zoomScale = 0.0
    static var fixes = 0

    static func frame() {
        guard on else { return }
        let t = CACurrentMediaTime()
        if lastFrame > 0 { maxGapMs = max(maxGapMs, (t - lastFrame) * 1000) }
        lastFrame = t; frames += 1
    }
    static func timed<T>(_ f: () -> T, _ add: (Double) -> Void) -> T {
        guard on else { return f() }
        let t = CACurrentMediaTime(); let r = f(); add((CACurrentMediaTime() - t) * 1000); return r
    }
    static func start(_ engine: FlightEngine, openSettings: @escaping () -> Void) {
        guard on else { return }
        DispatchQueue.main.asyncAfter(deadline: .now() + 8) { engine.startDemo() }
        // -skynavLandscape: turn the screen to landscape (the iPad check: a simulator can't be turned from outside)
        if ProcessInfo.processInfo.arguments.contains("-skynavLandscape") {
            DispatchQueue.main.asyncAfter(deadline: .now() + 3) {
                for case let ws as UIWindowScene in UIApplication.shared.connectedScenes {
                    ws.requestGeometryUpdate(.iOS(interfaceOrientations: .landscapeRight)) { _ in }
                }
            }
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 100) { openSettings() }
        Timer.scheduledTimer(withTimeInterval: 5, repeats: true) { _ in
            NSLog("SKYDIAG fps %.1f maxGap %.0fms | flyBody %d settingsBody %d | refresh %d avg %.1fms max %.1fms | sources %d avg %.1fms max %.1fms (%@) | fixes %d | zoom wanted %.2f shown %.2f thermalling %@ scale %.2f",
                  Double(frames) / 5, maxGapMs, flyBodies, settingsBodies, refreshes, refreshes > 0 ? refreshMs / Double(refreshes) : 0, refreshMaxMs,
                  sourceSets, sourceSets > 0 ? sourceMs / Double(sourceSets) : 0, sourceMaxMs, sourceMaxId, fixes,
                  zoomWanted, zoomShown, thermalling ? "yes" : "no", zoomScale)
            frames = 0; maxGapMs = 0; flyBodies = 0; settingsBodies = 0; refreshes = 0; refreshMs = 0; refreshMaxMs = 0
            sourceSets = 0; sourceMs = 0; sourceMaxMs = 0; sourceMaxId = ""; fixes = 0
        }
    }
}
