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
        private var lastCenteredMs: Int64 = -1
        private var layersShown = ""

        init(_ p: SkyMapView) { parent = p }

        /// Writes the chosen base map + overlays as a style file (MapLibre and the offline downloader read it).
        /// The installed region pack under the map's position (SkyNav maps then come from it, fully offline).
        private func pack() -> InstalledPack? {
            let d = parent.engine.data
            guard d.hasFix, parent.settings.mapType == .skynav || parent.settings.mapType == .skynavDark else { return nil }
            return PackStore.shared.packAt(d.lat, d.lon)
        }

        private func key(_ s: AppSettings) -> String {
            s.mapType.rawValue + "|" + s.maptilerKey.trimmingCharacters(in: .whitespaces) + "|" + (pack()?.mapPath ?? "")
        }

        func styleURL(for s: AppSettings) -> URL {
            let key = s.maptilerKey.trimmingCharacters(in: .whitespaces)
            let base: String
            let p = pack()
            func skynav() -> String {
                guard let p else { return SkyNavMapStyle.shared.build(maptilerKey: key.isEmpty ? nil : key, demMaxZoom: 14, mapPack: nil, demPack: nil, contourPack: nil) }
                return SkyNavMapStyle.shared.build(maptilerKey: key.isEmpty ? nil : key, demMaxZoom: 12,
                    mapPack: "pmtiles://file://" + p.mapPath, demPack: p.demPath.map { "pmtiles://file://" + $0 },
                    contourPack: p.contoursPath.map { "pmtiles://file://" + $0 })
            }
            switch s.mapType {
            case .skynav: base = skynav()
            case .skynavDark: base = SkyNavMapStyle.shared.darken(light: skynav())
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
            let url = dir.appendingPathComponent("skynav-\(s.mapType.rawValue)\(p.map { "-pack-" + $0.id } ?? "").json")
            if (try? String(contentsOf: url, encoding: .utf8)) != json { try? json.write(to: url, atomically: true, encoding: .utf8) }
            styleKey = self.key(s)
            parent.handle.styleURL = url
            return url
        }

        func refresh(_ map: MLNMapView) {
            let s = parent.settings
            if styleKey != key(s) {
                styleLoaded = false; shown = [:]
                map.styleURL = styleURL(for: s)
                return
            }
            guard styleLoaded, let style = map.style else { return }
            let e = parent.engine
            let d = e.data
            // the glider and the camera: every update
            if d.hasFix && d.timeMs != lastCenteredMs {
                // once per new fix (not on every screen update: that would fight the camera animation)
                set(style, MapOverlays.shared.SRC_GLIDER, MapOverlays.shared.gliderJson(lat: d.lat, lon: d.lon, bearing: d.track))
                if parent.follow {
                    lastCenteredMs = d.timeMs
                    let dir = s.northUp ? 0 : d.track
                    map.setCenter(CLLocationCoordinate2D(latitude: d.lat, longitude: d.lon), zoomLevel: map.zoomLevel, direction: dir, animated: true)
                }
            }
            if !parent.follow { lastCenteredMs = -1 }
            publishCamera(map)
            // layers switched on/off in the layers sheet
            if layersShown != s.layersOn {
                layersShown = s.layersOn
                for l in MapLayer.allCases {
                    let on = s.layer(l)
                    for id in l.styleLayers { style.layer(withIdentifier: id)?.isVisible = on }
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
            let m = MapOverlays.shared
            style.setImage(gliderImage(), forName: m.IMG_GLIDER)
            style.setImage(thermalImage("T"), forName: m.IMG_THERMAL)
            style.setImage(thermalImage("L"), forName: m.IMG_LIFT)
            style.setImage(trafficImage(heli: false), forName: m.IMG_PLANE)
            style.setImage(trafficImage(heli: true), forName: m.IMG_HELI)
            styleLoaded = true
            shown = [:]; layersShown = ""; lastCenteredMs = -1
            refresh(mapView)
        }

        /// The compass needle and ring follow the map as it turns and moves.
        func mapViewRegionIsChanging(_ mapView: MLNMapView) { publishCamera(mapView) }
        func mapView(_ mapView: MLNMapView, regionDidChangeAnimated animated: Bool) { publishCamera(mapView) }

        private func publishCamera(_ map: MLNMapView) {
            let d = parent.engine.data
            let h = parent.handle
            let b = map.direction
            let g: CGPoint? = d.hasFix ? map.convert(CLLocationCoordinate2D(latitude: d.lat, longitude: d.lon), toPointTo: map) : nil
            if abs(h.bearing - b) > 0.5 { h.bearing = b }
            if let g, let old = h.glider, abs(old.x - g.x) < 0.5 && abs(old.y - g.y) < 0.5 { return }
            h.glider = g
        }

        func mapView(_ mapView: MLNMapView, regionWillChangeWith reason: MLNCameraChangeReason, animated: Bool) {
            // the pilot moved the map: stop following until re-centred
            if reason.contains(.gesturePan) {
                DispatchQueue.main.async { self.parent.follow = false }
            }
        }
    }
}

/// The map view and its current style file, for the buttons around the map; and where the map points and where
/// the glider is on screen, for the compass needle and ring.
final class MapHandle: ObservableObject {
    weak var map: MLNMapView?
    var styleURL: URL?
    @Published var bearing: Double = 0
    @Published var glider: CGPoint?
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

/// Live-thermal symbol: a golden circle with a bold T (thermal) or L (lift), as on Android (96 px design).
func thermalImage(_ letter: String) -> UIImage {
    UIGraphicsImageRenderer(size: CGSize(width: 48, height: 48)).image { ctx in
        let c = ctx.cgContext
        c.scaleBy(x: 0.5, y: 0.5)
        let r = CGRect(x: 8, y: 8, width: 80, height: 80)
        UIColor(red: 1, green: 0xB3 / 255.0, blue: 0, alpha: 1).setFill(); c.fillEllipse(in: r)
        c.setLineWidth(7); UIColor(red: 0x4a / 255.0, green: 0x2f / 255.0, blue: 0, alpha: 1).setStroke(); c.strokeEllipse(in: r)
        let attrs: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 58, weight: .heavy),
                                                    .foregroundColor: UIColor(red: 0x3a / 255.0, green: 0x24 / 255.0, blue: 0, alpha: 1)]
        let t = NSAttributedString(string: letter, attributes: attrs)
        let sz = t.size()
        t.draw(at: CGPoint(x: 48 - sz.width / 2, y: 48 - sz.height / 2))
    }
}

/// Aircraft symbol pointing up (north) before it's turned: a plane or a helicopter, dark blue with a white edge.
func trafficImage(heli: Bool) -> UIImage {
    UIGraphicsImageRenderer(size: CGSize(width: 96, height: 96)).image { ctx in
        let c = ctx.cgContext
        let path = UIBezierPath()
        if heli {
            path.append(UIBezierPath(ovalIn: CGRect(x: 34, y: 30, width: 28, height: 36)))
            path.append(UIBezierPath(rect: CGRect(x: 45, y: 62, width: 6, height: 28)))
            path.append(UIBezierPath(rect: CGRect(x: 38, y: 84, width: 20, height: 6)))
        } else {
            let pts: [(CGFloat, CGFloat)] = [(48, 6), (53, 16), (53, 38), (90, 56), (90, 63), (53, 54), (53, 76), (66, 86), (66, 91), (48, 86),
                                             (30, 91), (30, 86), (43, 76), (43, 54), (6, 63), (6, 56), (43, 38), (43, 16)]
            path.move(to: CGPoint(x: pts[0].0, y: pts[0].1))
            for p in pts.dropFirst() { path.addLine(to: CGPoint(x: p.0, y: p.1)) }
            path.close()
        }
        path.lineJoinStyle = .round; path.lineWidth = 7
        UIColor.white.setStroke(); path.stroke()
        let blue = UIColor(red: 0x1A / 255.0, green: 0x23 / 255.0, blue: 0x7E / 255.0, alpha: 1)
        blue.setFill(); path.fill()
        if heli { c.setLineWidth(4); blue.setStroke(); c.strokeEllipse(in: CGRect(x: 14, y: 12, width: 68, height: 68)) }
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
