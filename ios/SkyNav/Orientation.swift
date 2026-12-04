import UIKit

/// Settings → Display & units → Screen rotation (Android's autoRotate): portrait only, or following the phone.
enum OrientationLock {
    /// iPad: always as the iPad is held (all four ways); iPhone: the setting.
    static var isPad: Bool { UIDevice.current.userInterfaceIdiom == .pad }
    static var mask: UIInterfaceOrientationMask { isPad ? .all : (AppSettings.shared.autoRotate ? .allButUpsideDown : .portrait) }
    /// After the setting changed: iOS asks the app again, and turns back to portrait if that's all that's allowed now.
    static func apply() {
        DispatchQueue.main.async {
            for case let ws as UIWindowScene in UIApplication.shared.connectedScenes {
                ws.keyWindow?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
                ws.requestGeometryUpdate(.iOS(interfaceOrientations: mask)) { _ in }
            }
        }
    }
}

final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        OrientationLock.mask
    }
}
