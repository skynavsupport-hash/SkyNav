import SwiftUI
import SkyNavCore

@main
struct SkyNavApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @StateObject private var engine = FlightEngine()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            FlyView()
                .environmentObject(engine)
                .onAppear { engine.start() }
                // "Open in SkyNav" from Files / WhatsApp: tasks, waypoints, airspace
                .onOpenURL { url in engine.importFile(url) }
                // India airspace downloaded earlier: a newer eAIP edition replaces it (once a day, never in flight,
                // never over a file of the pilot's)
                .onChange(of: scenePhase) { p in
                    if p == .active { _Concurrency.Task { @MainActor in await engine.autoUpdateIndiaAirspace() } }
                }
        }
    }
}
