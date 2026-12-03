import SwiftUI
import MapLibre
import SkyNavCore

/// The flying map: MapLibre Native with SkyNav's own style and overlays (both from SkyNavCore, the same as Android),
/// following the glider track-up or north-up. Panning stops following; the re-centre button brings it back.
struct SkyMapView: UIViewRepresentable {
    @ObservedObject var engine: FlightEngine
    @ObservedObject var settings: AppSettings
    @Binding var follow: Bool
    /** Gives the screen's buttons (offline download) access to the map. */
    let handle: MapHandle

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> MLNMapView {
        let map = MLNMapView(frame: .zero, styleURL: context.coordinator.styleURL(for: settings))
        map.delegate = context.coordinator
        map.logoView.isHidden = false
        map.compassView.isHidden = true            // SkyNav's own compass control does this
        map.allowsTilting = false
        map.zoomLevel = 12
        map.maximumZoomLevel = 16
        context.coordinator.map = map
        handle.map = map
        return map
    }

    func updateUIView(_ map: MLNMapView, context: Context) {
        context.coordinator.parent = self
        context.coordinator.refresh(map)
    }

    final class Coordinator: NSObject, MLNMapViewDelegate {
        var parent: SkyMapView
        weak var map: MLNMapView?
        private var styleKey = ""
        private var styleLoaded = false
        private var shown = [String: Int]()          // overlay versions already on the map

        init(_ p: SkyMapView) { parent = p }

        /// Writes the chosen base map + overlays as a style file (MapLibre and the offline downloader read it).
        func styleURL(for s: AppSettings) -> URL {
            let key = s.maptilerKey.trimmingCharacters(in: .whitespaces)
            let base: String
            switch s.mapType {
            case .skynav: base = SkyNavMapStyle.shared.build(maptilerKey: key.isEmpty ? nil : key, demMaxZoom: 14, mapPack: nil, demPack: nil, contourPack: nil)
            case .skynavDark: base = SkyNavMapStyle.shared.darken(light: SkyNavMapStyle.shared.build(maptilerKey: key.isEmpty ? nil : key, demMaxZoom: 14, mapPack: nil, demPack: nil, contourPack: nil))
            case .topo: base = MapOverlays.shared.rasterStyle(name: "OpenTopoMap",
                tiles: ["https://a.tile.opentopomap.org/{z}/{x}/{y}.png", "https://b.tile.opentopomap.org/{z}/{x}/{y}.png", "https://c.tile.opentopomap.org/{z}/{x}/{y}.png"],
                attribution: "© OpenTopoMap (CC-BY-SA) © OpenStreetMap contributors", maxZoom: 17, tileSize: 256)
            case .satellite:
                base = key.isEmpty
                    ? SkyNavMapStyle.shared.build(maptilerKey: nil, demMaxZoom: 14, mapPack: nil, demPack: nil, contourPack: nil)   // needs a key
                    : MapOverlays.shared.rasterStyle(name: "Satellite", tiles: ["https://api.maptiler.com/tiles/satellite-v2/{z}/{x}/{y}.jpg?key=\(key)"],
                        attribution: "© MapTiler © OpenStreetMap contributors", maxZoom: 20, tileSize: 512)
            }
            let json = MapOverlays.shared.withOverlays(baseStyle: base)
            let dir = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("styles", isDirectory: true)
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            let url = dir.appendingPathComponent("skynav-\(s.mapType.rawValue).json")
            if (try? String(contentsOf: url, encoding: .utf8)) != json { try? json.write(to: url, atomically: true, encoding: .utf8) }
            styleKey = s.mapType.rawValue + "|" + key
            parent.handle.styleURL = url
            return url
        }

        func refresh(_ map: MLNMapView) {
            let s = parent.settings
            if styleKey != s.mapType.rawValue + "|" + s.maptilerKey.trimmingCharacters(in: .whitespaces) {
                styleLoaded = false; shown = [:]
                map.styleURL = styleURL(for: s)
                return
            }
            guard styleLoaded, let style = map.style else { return }
            let e = parent.engine
            let d = e.data
            // the glider and the camera: every update
            if d.hasFix {
                set(style, MapOverlays.shared.SRC_GLIDER, MapOverlays.shared.gliderJson(lat: d.lat, lon: d.lon, bearing: d.track))
                if parent.follow {
                    let dir = s.northUp ? 0 : d.track
                    map.setCenter(CLLocationCoordinate2D(latitude: d.lat, longitude: d.lon), zoomLevel: map.zoomLevel, direction: dir, animated: true)
                }
            }
            // the rest only when it changed
            for (src, version, json) in e.overlays() where shown[src] != version {
                set(style, src, json())
                shown[src] = version
            }
        }

        private func set(_ style: MLNStyle, _ id: String, _ json: String) {
            guard let src = style.source(withIdentifier: id) as? MLNShapeSource,
                  let shape = try? MLNShape(data: Data(json.utf8), encoding: String.Encoding.utf8.rawValue) else { return }
            src.shape = shape
        }

        // MARK: MLNMapViewDelegate

        func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
            style.setImage(gliderImage(), forName: MapOverlays.shared.IMG_GLIDER)
            styleLoaded = true
            shown = [:]
            refresh(mapView)
        }

        func mapView(_ mapView: MLNMapView, regionWillChangeWith reason: MLNCameraChangeReason, animated: Bool) {
            // the pilot moved the map: stop following until re-centred
            if reason.contains(.gesturePan) {
                DispatchQueue.main.async { self.parent.follow = false }
            }
        }
    }
}

/// The map view and its current style file, for the buttons around the map.
final class MapHandle {
    weak var map: MLNMapView?
    var styleURL: URL?
}

/// The glider symbol, 30 pt: a blue arrow with a white edge (as Android's, like SeeYou Navigator's).
func gliderImage() -> UIImage {
    let size = CGSize(width: 30, height: 30)
    return UIGraphicsImageRenderer(size: size).image { ctx in
        let c = ctx.cgContext
        c.scaleBy(x: size.width / 96, y: size.height / 96)          // the 96-unit design of the Android icon
        let path = UIBezierPath()
        path.move(to: CGPoint(x: 48, y: 6)); path.addLine(to: CGPoint(x: 84, y: 84))
        path.addLine(to: CGPoint(x: 48, y: 66)); path.addLine(to: CGPoint(x: 12, y: 84)); path.close()
        path.lineJoinStyle = .round
        path.lineWidth = 12
        UIColor.white.setStroke(); path.stroke()
        UIColor(red: 0x1F / 255.0, green: 0x4F / 255.0, blue: 0xD1 / 255.0, alpha: 1).setFill(); path.fill()
    }
}

/// "Download this area": the visible map (zoom 6–14) for flying without signal, with MapLibre's offline packs.
final class OfflineDownloader: ObservableObject {
    @Published private(set) var progress: Double?
    @Published private(set) var message = ""

    init() {
        NotificationCenter.default.addObserver(self, selector: #selector(changed(_:)), name: .MLNOfflinePackProgressChanged, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(failed(_:)), name: .MLNOfflinePackError, object: nil)
    }

    func download(_ map: MLNMapView, styleURL: URL, name: String) {
        let region = MLNTilePyramidOfflineRegion(styleURL: styleURL, bounds: map.visibleCoordinateBounds,
                                                 fromZoomLevel: 6, toZoomLevel: min(14, max(map.zoomLevel + 2, 12)))
        let ctx = Data(name.utf8)
        progress = 0; message = "Downloading \(name)…"
        MLNOfflineStorage.shared.addPack(for: region, withContext: ctx) { [weak self] pack, error in
            if let error { self?.message = "Download failed: \(error.localizedDescription)"; self?.progress = nil; return }
            pack?.resume()
        }
    }

    @objc private func changed(_ n: Notification) {
        guard let pack = n.object as? MLNOfflinePack else { return }
        let p = pack.progress
        let frac = p.countOfResourcesExpected > 0 ? Double(p.countOfResourcesCompleted) / Double(p.countOfResourcesExpected) : 0
        DispatchQueue.main.async {
            if pack.state == .complete { self.progress = nil; self.message = "Saved for offline use" }
            else { self.progress = frac }
        }
    }

    @objc private func failed(_ n: Notification) {
        let err = (n.userInfo?[MLNOfflinePackUserInfoKey.error] as? Error)?.localizedDescription ?? "unknown error"
        DispatchQueue.main.async { self.message = "Download failed: \(err) – no internet?" }
    }
}
