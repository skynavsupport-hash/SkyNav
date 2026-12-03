import SwiftUI
import SkyNavCore

@main
struct SkyNavApp: App {
    @StateObject private var engine = FlightEngine()

    var body: some Scene {
        WindowGroup {
            FlyView()
                .environmentObject(engine)
                .onAppear { engine.start() }
                // "Open in SkyNav" from Files / WhatsApp: tasks, waypoints, airspace
                .onOpenURL { url in engine.importFile(url) }
        }
    }
}
