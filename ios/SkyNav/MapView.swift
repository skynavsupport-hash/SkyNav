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
        map.maximumZoomLevel = 19   // thermal zoom goes up to 19 (16 held every thermal zoom setting above 1× at the same zoom)
        context.coordinator.map = map
        handle.map = map
        // hold on the map: Go to that point (or the waypoint under your finger), as Android
        let lp = UILongPressGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.longPress(_:)))
        lp.minimumPressDuration = 0.6
        map.addGestureRecognizer(lp)
        // tap on a pilot's dot or an aircraft: who or what it is
        let tap = UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.tap(_:)))
        for r in map.gestureRecognizers ?? [] where (r as? UITapGestureRecognizer)?.numberOfTapsRequired == 2 { tap.require(toFail: r) }
        map.addGestureRecognizer(tap)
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
        private var lastLat = 0.0, lastLon = 0.0, lastFixAt = 0.0, fixInterval = 1.0
        private var layersShown = ""
        private var kk7Shown = ""
        private var leeShown = ""
        private var reliefGen = 0
        private var lastRamp = ""
        private var reliefShown = ""
        /// This MapLibre refused the lee shading's values: left out rather than crash.
        private var leeBroken = false
        private var trigShown = "?"
        private var convAskedMs: Int64 = 0
        private var opacityShown = ""
        private var savedZoom: Double?
        private var preTrafficZoom: Double?
        // + / − zoom buttons (gloves): while an auto zoom drives the camera (thermal, landing, task, XC) a press shifts
        // that auto zoom by one step (2×), remembered per kind for this session; otherwise it zooms the map itself
        private var zoomOffsets = [String: Double]()
        private var autoKind = ""
        private var autoRaw: Double?
        private var manualZoom: Double?
        private var taskTagHoldUntil: Int64 = 0

        init(_ p: SkyMapView) {
            parent = p
            super.init()
            MapZoomNudge.handler = { [weak self] d in self?.nudge(d) }
        }

        func nudge(_ dz: Double) {
            guard let map else { return }
            let d = parent.engine.data
            if parent.follow && d.hasFix {
                let target: Double
                if !autoKind.isEmpty, let raw = autoRaw {
                    let o = min(max((zoomOffsets[autoKind] ?? 0) + dz, -4), 4)
                    zoomOffsets[autoKind] = o
                    target = raw + o
                } else {
                    manualZoom = (manualZoom ?? map.zoomLevel) + dz
                    target = manualZoom!
                }
                map.setZoomLevel(min(max(target, 3), 19), animated: true)
            } else {
                map.setZoomLevel(min(max(map.zoomLevel + dz, 1), 19), animated: true)
            }
        }

        @objc func tap(_ g: UITapGestureRecognizer) {
            guard let map else { return }
            let pt = g.location(in: map)
            let box = CGRect(x: pt.x - 22, y: pt.y - 22, width: 44, height: 44)
            // a pilot, an aircraft or a live thermal: whichever is nearest to the finger (a thermal dot often has the
            // pilots climbing in it right next to it)
            let ids: Set<String> = ["buddy-dot", "buddy-label", "other-dot", "other-label", "traffic-icon", "traffic-label", "lth-dot"]
            var best: (d: CGFloat, id: String?, th: Int?)?
            for f in map.visibleFeatures(in: box, styleLayerIdentifiers: ids) {
                let q = map.convert(f.coordinate, toPointTo: map)
                let dist = hypot(q.x - pt.x, q.y - pt.y)
                let id = f.attribute(forKey: "id") as? String
                let th = id == nil ? (f.attribute(forKey: "i") as? NSNumber)?.intValue : nil
                if id == nil && th == nil { continue }
                if best == nil || dist < best!.d { best = (dist, id, th) }
            }
            if let id = best?.id { parent.handle.tapped = Tapped(id: id) }
            else if let i = best?.th, let p = thermalPick(i) { parent.handle.picked = p }
            else if !map.visibleFeatures(at: pt, styleLayerIdentifiers: ["air-fill"]).isEmpty {
                // airspace drawn there: what it is (name, class, from–to, the eAIP's notes)
                let c = map.convert(pt, toCoordinateFrom: map)
                parent.handle.airTapped = AirTap(lat: c.latitude, lon: c.longitude)
            }
        }

        /// A live thermal's details, as Android's: when and by how many it was climbed, its top, and where the core is at
        /// your height (the column leans with the wind; the dot is drawn there, and Go to aims there).
        private func thermalPick(_ i: Int) -> PickedPoint? {
            let e = parent.engine
            guard i >= 0, i < e.liveThermals.count else { return nil }
            let t = e.liveThermals[i], d = e.data
            let ground = e.terrain.cache.at(lat: t.lat, lon: t.lon)
            let lean = d.hasFix ? LiveThermals.shared.coreAt(t: t, ground: ground, now: d.wind, myAlt: d.altitude) : nil
            let mins = Int(t.ageS / 60)
            let ago = mins < 1 ? "just now" : (mins < 60 ? "\(mins) min ago" : "\(mins / 60) h \(mins % 60) min ago")
            var note = ""
            let lift = t.kind == 76   // 'L'
            if lift { note += "Lift, not a thermal: a weak or broken climb, or air going up along a line (a lift band).\n" }
            note += "Climbed \(ago)" + (t.pilots > 1 ? " by \(t.pilots) pilots" : "") + ", up to \(Fmt.shared.altStr(m: Double(t.top)))."
            if let l = lean, l.shift > 0 {
                let dirs = ["north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"]
                note += "\nAt your height (\(Fmt.shared.altStr(m: d.altitude))) the core is about \(Fmt.shared.distStr(m: l.shift)) " +
                    "\(dirs[Int(((l.bearing + 22.5).truncatingRemainder(dividingBy: 360)) / 45) % 8]) of where it was reported, because the column " +
                    "leans with the wind; the dot is drawn there. Go to aims there."
            }
            if lean?.turned == true { note += "\nThe wind has turned since it was reported: the thermal may have moved or stopped." }
            let title = (lift ? "Lift " : "Thermal ") + String(format: "+%.1f ", t.avg) + Fmt.shared.varioU
            return PickedPoint(lat: lean?.lat ?? t.lat, lon: lean?.lon ?? t.lon, waypoint: nil, title: title, note: note)
        }

        @objc func longPress(_ g: UILongPressGestureRecognizer) {
            guard g.state == .began, let map else { return }
            let pt = g.location(in: map)
            let c = map.convert(pt, toCoordinateFrom: map)
            // a waypoint within 30 points of the finger
            let near = parent.engine.waypointList.map { w -> (Waypoint, CGFloat) in
                let p = map.convert(CLLocationCoordinate2D(latitude: w.lat, longitude: w.lon), toPointTo: map)
                return (w, hypot(p.x - pt.x, p.y - pt.y))
            }.filter { $0.1 < 30 }.min { $0.1 < $1.1 }?.0
            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
            parent.handle.picked = PickedPoint(lat: near?.lat ?? c.latitude, lon: near?.lon ?? c.longitude, waypoint: near)
        }

        /// Writes the chosen base map + overlays as a style file (MapLibre and the offline downloader read it).
        /// The installed region pack under the map's position (SkyNav maps then come from it, fully offline).
        /// The region pack for what the map shows: where it's centred (also when panned to another area), else the
        /// pilot (as Android). It used the pilot's position only, so a pack for Bir never showed when looking at Bir
        /// from elsewhere, and a pack elsewhere left Bir without map and relief.
        private func pack() -> InstalledPack? {
            guard parent.settings.mapType == .skynav || parent.settings.mapType == .skynavDark else { return nil }
            let d = parent.engine.data
            guard let c = parent.engine.viewCentre ?? (d.hasFix ? (d.lat, d.lon) : nil) else { return nil }
            return PackStore.shared.packAt(c.0, c.1)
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
                tiles: ["https://tile.opentopomap.org/{z}/{x}/{y}.png"],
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
            Diag.timed({ refreshBody(map) }) { ms in Diag.refreshes += 1; Diag.refreshMs += ms; Diag.refreshMaxMs = max(Diag.refreshMaxMs, ms) }
        }

        private func refreshBody(_ map: MLNMapView) {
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
            // a new GPS position (not just a new barometer reading: those come 10 times a second and made the camera
            // restart its glide each time, rushing to the fix and then standing still: the jumpy map)
            let moved = d.hasFix && (d.lat != lastLat || d.lon != lastLon)
            if moved {
                lastLat = d.lat; lastLon = d.lon
                let now = CACurrentMediaTime()
                let gap = lastFixAt > 0 ? now - lastFixAt : 0
                lastFixAt = now
                // how often fixes come (1 s from the phone, 0.2–1 s from varios), smoothed: the glide lasts that long
                if gap > 0.05 && gap < 3 { fixInterval = fixInterval * 0.7 + gap * 0.3 }
                if parent.follow {
                    // glide at an even speed from where the camera is to the new fix, arriving as the next one comes:
                    // the map (and the glider at its middle) keeps moving instead of hopping once a second
                    let z = followZoom(map, s, d)
                    if Diag.on { Diag.fixes += 1; Diag.zoomWanted = z; Diag.zoomShown = map.zoomLevel; Diag.thermalling = d.thermal.thermalling; Diag.zoomScale = s.thermalZoomScale }
                    let cam = map.camera
                    cam.centerCoordinate = CLLocationCoordinate2D(latitude: d.lat, longitude: d.lon)
                    cam.heading = s.northUp ? 0 : e.heading
                    cam.altitude = map.camera.altitude * pow(2, map.zoomLevel - z)
                    let dt = lastCenteredMs > 0 && gap > 0 && gap < 3 ? min(max(fixInterval * 1.08, 0.2), 1.6) : 0
                    lastCenteredMs = d.timeMs
                    map.setCamera(cam, withDuration: dt, animationTimingFunction: CAMediaTimingFunction(name: .linear))
                }
            } else if parent.follow && !s.northUp && e.compassHeading {
                // standing or slow: the map turns as you turn the phone (Android's compass heading)
                let h = e.heading
                if abs(((h - map.direction + 540).truncatingRemainder(dividingBy: 360)) - 180) > 3 { map.setDirection(h, animated: true) }
            }
            if !parent.follow { lastCenteredMs = -1; lastLat = 0; lastLon = 0; manualZoom = nil }
            publishCamera(map)
            style.layer(withIdentifier: "glider")?.isVisible = false
            // layers switched on/off in the layers sheet
            if layersShown != s.layersOn {
                layersShown = s.layersOn
                for l in MapLayer.allCases {
                    let on = s.layer(l)
                    for id in l.styleLayers { style.layer(withIdentifier: id)?.isVisible = on }
                }
            }
            // kk7 thermals and skyways (raster tiles from thermal.kk7.ch), hidden while the landing zone shows
            let k7 = kk7Key(s, d, landing: e.landingShown)
            if kk7Shown != k7 { kk7Shown = k7; updateKk7(style, s, d, landing: e.landingShown) }
            // Convergence: the forecast grid around you in flight, else around the middle of the screen
            if s.layer(.convergence) && nowMs() - convAskedMs > 5_000 {
                convAskedMs = nowMs()
                let c = (d.phase == FlightPhase.flying && d.hasFix) ? CLLocationCoordinate2D(latitude: d.lat, longitude: d.lon) : map.centerCoordinate
                let half = Double(hypot(map.bounds.width, map.bounds.height) / 2) * map.metersPerPoint(atLatitude: c.latitude)
                ConvergenceStore.shared.maybeFetch(lat: c.latitude, lon: c.longitude, stepM: ConvergenceMap.shared.stepFor(halfViewM: half))
            }
            // Thermal triggers: simple and / or by height
            let tm = s.layer(.liveThermals) ? s.triggerMode : ""
            if trigShown != tm {
                trigShown = tm
                for id in ["lth-trig", "lth-trig-line"] { style.layer(withIdentifier: id)?.isVisible = tm == "simple" || tm == "both" }
                for id in ["lth-trig2", "lth-trig2-line"] { style.layer(withIdentifier: id)?.isVisible = tm == "height" || tm == "both" }
            }
            // height colours: again when the setting is changed
            let rk = "\(s.adaptiveColours)/\(s.mapType.rawValue)"
            if reliefShown != rk { reliefShown = rk; updateRelief(map, attempt: 0) }
            // Lee side: slopes facing away from the wind tinted red (the wind as the arrow's, or at the height set)
            let lee = leeKey(s, d)
            if leeShown != lee { leeShown = lee; updateLee(style, s, d) }
            // Settings → Map → Layer opacity
            let ok = "\(s.landingOpacity)/\(s.kk7Opacity)/\(s.convergenceOpacity)/\(s.triggersOpacity)"
            if opacityShown != ok { opacityShown = ok; applyOpacity(style, s) }
            // the rest only when it changed
            for (src, version, json) in e.overlays() where shown[src] != version {
                set(style, src, json())
                shown[src] = version
            }
        }

        /// The zoom while following, as Android's FlightMap: thermalling (assistant zoom), the landing zone when low,
        /// the next turnpoint on screen in a task, XC auto zoom by height, out for an aircraft conflict.
        private func followZoom(_ map: MLNMapView, _ s: AppSettings, _ d: FlightData) -> Double {
            let cur = map.zoomLevel
            let flying = d.phase == FlightPhase.flying
            let w = Double(map.bounds.width), h = Double(map.bounds.height)
            func fit(_ pts: Double, _ m: Double) -> Double { log2(40_075_016 * cos(d.lat * .pi / 180) * pts / (512 * m)) }
            func off(_ k: String) -> Double { zoomOffsets[k] ?? 0 }
            // hysteresis on the zoom as shown (the auto zoom plus the pilot's + / − shift)
            func steady(_ z: Double, _ k: String = "", _ eps: Double = 0.3) -> Double { abs(z + off(k) - cur) < eps ? cur - off(k) : z }
            let thermal = s.thermalMode != "OFF" && d.thermal.thermalling
            let agl = d.agl?.doubleValue
            var landZoom: Double?
            if parent.engine.landingShown, let a = agl, w > 0 {
                let p = s.polar()
                let ld = s.landingGlide >= 2 ? s.landingGlide : p.trimKmh / 3.6 / p.trimSink
                landZoom = steady(min(max(fit(min(w, h) * 0.35, max(max(a, 0) * ld, 150)), 13.5), 16.5), "land")
            }
            // task: the distance to where you'll touch the next cylinder (or cross the start or goal) fills ~40 % of
            // the height, zoom 10.5–17, so it closes right in at the edge (it stopped at 15, about 500 m out); after
            // a tag (start, turnpoint, goal) it stays close for 8 s, then eases out to the next one (as Android's)
            if d.task.justTagged != nil { taskTagHoldUntil = nowMs() + 8_000 }
            let taskHold = d.task.active && nowMs() < taskTagHoldUntil
            var taskZoom: Double?
            if flying && d.task.active && h > 0 && (taskHold || (!d.task.goalReached && d.task.distanceToNext > 20)) {
                taskZoom = taskHold ? steady(16.5, "task")
                    : steady(min(max(fit(h * 0.4, max(d.task.distanceToNext, 120)), 10.5), 17), "task")
            }
            var xcZoom: Double?
            if s.autoZoomXc && taskZoom == nil && !d.task.active && flying, let a = agl {
                xcZoom = steady(14 - 3 * min(max((a - 200) / 1300, 0), 1), "xc")
            }
            let base: Double
            var kind = "", raw: Double? = nil
            if thermal {
                if savedZoom == nil { savedZoom = cur }
                // as Android's: zoom 15.6 at 1×, 1.5× and 2× closer and so on (the map allows up to 19)
                kind = "thermal"; raw = min(15.6 + log2(min(max(s.thermalZoomScale, 0.5), 4)), 19)
            } else if let z = landZoom { savedZoom = nil; kind = "land"; raw = z }
            else if let z = taskZoom { savedZoom = nil; kind = "task"; raw = z }
            else if let z = xcZoom { savedZoom = nil; kind = "xc"; raw = z }
            autoKind = kind; autoRaw = raw
            if let r = raw { base = min(max(r + off(kind), 3), 19); manualZoom = nil }
            else if let z = savedZoom { savedZoom = nil; base = z }
            else if cur < 8 { base = 13 }
            // no auto zoom: the zoom set with + / − (the camera may still be easing to it), else where it is
            else { base = preTrafficZoom ?? manualZoom ?? cur }
            // an aircraft conflict: zoom out (never in) so it stays on screen; back once it's over
            if let c = parent.engine.conflict, w > 0 {
                let z = min(max(fit(min(w, h) * 0.42, max(c.alert.distM, 600)), 8.5), 17)
                if z < base { if preTrafficZoom == nil { preTrafficZoom = base }; return steady(z, "", 0.2) }
            } else { preTrafficZoom = nil }
            return base
        }

        private func leeFrom(_ s: AppSettings, _ d: FlightData) -> Int? {
            guard s.layer(.lee), let w = ForecastStore.shared.leeWind(d, setting: s.leeWindHeight), w.speed * 3.6 >= 8 else { return nil }
            return ((Int(w.fromDeg) + 2) / 5 * 5) % 360      // below 8 km/h there's no meaningful lee
        }
        private func leeKey(_ s: AppSettings, _ d: FlightData) -> String { "\(leeFrom(s, d) ?? -1)/\(s.leeOpacity)" }

        /// Android's lee shading: a second hillshade on the terrain, lit from the wind, only its shadow shown, in red;
        /// faded in from zoom 10 to 11 (one wind direction lights the whole layer, so only at local zooms).
        private func updateLee(_ style: MLNStyle, _ s: AppSettings, _ d: FlightData) {
            guard !leeBroken, let dem = style.source(withIdentifier: "dem"), let base = style.layer(withIdentifier: "hillshade") else { return }
            // MapLibre takes some hillshade values as one value or as a list (multidirectional); whichever it refuses
            // raises an Objective-C exception, so each is tried both ways and the lee shading is left out if neither works
            func put(_ l: MLNStyleLayer, _ key: String, _ v: Any) -> Bool {
                for value in [v, [v]] as [Any] {
                    guard let why = SNTry.run({ l.setValue(NSExpression(forConstantValue: value), forKey: key) }) else { return true }
                    NSLog("SkyNav lee: %@ refused %@: %@", key, value is [Any] ? "a list" : "one value", why)
                }
                return false
            }
            var layer = style.layer(withIdentifier: "lee-shade") as? MLNHillshadeStyleLayer
            if layer == nil {
                let l = MLNHillshadeStyleLayer(identifier: "lee-shade", source: dem)
                let ok = put(l, "hillshadeHighlightColor", UIColor.clear) && put(l, "hillshadeAccentColor", UIColor.clear)
                    && SNTry.run({
                        l.hillshadeIlluminationAnchor = NSExpression(forConstantValue: "map")
                        l.hillshadeExaggeration = NSExpression(mglJSONObject: ["interpolate", ["linear"], ["zoom"], 10, 0, 11, 0.5])
                        l.minimumZoomLevel = 10
                    }) == nil
                guard ok else { leeBroken = true; return }
                // "basic" (true light angle, light 35° up) where this MapLibre has it: only faces tilted away get red
                if l.responds(to: NSSelectorFromString("setHillshadeMethod:")) { _ = SNTry.run { l.setValue(NSExpression(forConstantValue: "basic"), forKey: "hillshadeMethod") } }
                if l.responds(to: NSSelectorFromString("setHillshadeIlluminationAltitude:")) { _ = put(l, "hillshadeIlluminationAltitude", NSNumber(value: 35)) }
                l.isVisible = false
                guard SNTry.run({ style.insertLayer(l, above: base) }) == nil else { leeBroken = true; return }
                layer = l
            }
            guard let layer else { return }
            let from = leeFrom(s, d)
            let color = UIColor(red: 212 / 255, green: 42 / 255, blue: 30 / 255, alpha: min(max(s.leeOpacity, 0.1), 0.9))
            if put(layer, "hillshadeIlluminationDirection", NSNumber(value: from ?? 0)) && put(layer, "hillshadeShadowColor", color) {
                layer.isVisible = from != nil
            } else { layer.isVisible = false; leeBroken = true }
        }

        private func kk7Key(_ s: AppSettings, _ d: FlightData, landing: Bool) -> String {
            let th = s.layer(.kk7Thermals), sky = s.layer(.kk7Skyways)
            if !th && !sky { return "" }
            let r = Kk7.shared.resolve(season: s.kk7Season, time: s.kk7Time, lat: d.hasFix ? d.lat : 20, lon: d.hasFix ? d.lon : 78, nowMs: nowMs())
            return "\(th)/\(sky)/\(r.first ?? "")/\(r.second ?? "")/\(landing)"
        }

        /// kk7 raster layers just above the base map, below SkyNav's own layers (as Android).
        private func updateKk7(_ style: MLNStyle, _ s: AppSettings, _ d: FlightData, landing: Bool) {
            for l in [Kk7.Layer.thermals, Kk7.Layer.skyways] {
                let id = "kk7-\(l.id)"
                if let layer = style.layer(withIdentifier: id) { style.removeLayer(layer) }
                if let src = style.source(withIdentifier: id) { style.removeSource(src) }
            }
            let r = Kk7.shared.resolve(season: s.kk7Season, time: s.kk7Time, lat: d.hasFix ? d.lat : 20, lon: d.hasFix ? d.lon : 78, nowMs: nowMs())
            let se = (r.first as? String) ?? "all", ti = (r.second as? String) ?? "all"
            for (l, on) in [(Kk7.Layer.thermals, s.layer(.kk7Thermals)), (Kk7.Layer.skyways, s.layer(.kk7Skyways))] where on {
                let id = "kk7-\(l.id)"
                let src = MLNRasterTileSource(identifier: id, tileURLTemplates: [Kk7.shared.tileUrl(layer: l, season: se, time: ti)], options: [
                    .tileSize: 256, .minimumZoomLevel: 0, .maximumZoomLevel: l.maxZoom,
                    .tileCoordinateSystem: MLNTileCoordinateSystem.TMS.rawValue,   // kk7 numbers tile rows from the bottom
                    .attributionInfos: [MLNAttributionInfo(title: NSAttributedString(string: Kk7.shared.ATTRIBUTION), url: nil)],
                ])
                style.addSource(src)
                let layer = MLNRasterStyleLayer(identifier: id, source: src)
                layer.rasterOpacity = NSExpression(forConstantValue: kk7Alpha(l, s.kk7Opacity))
                layer.isVisible = !landing
                if let below = style.layer(withIdentifier: "fai-fill") { style.insertLayer(layer, below: below) } else { style.addLayer(layer) }
            }
        }

        private func kk7Alpha(_ l: Kk7.Layer, _ o: Double) -> Double { min(max(l == Kk7.Layer.thermals ? o : o * 0.875, 0.05), 1) }

        private func applyOpacity(_ style: MLNStyle, _ s: AppSettings) {
            let k = min(max(s.landingOpacity, 0.1), 1)
            (style.layer(withIdentifier: "reach-fill") as? MLNFillStyleLayer)?.fillOpacity =
                NSExpression(mglJSONObject: ["case", ["==", ["get", "p"], "core"], 0.2 * k, 0.09 * k])
            (style.layer(withIdentifier: "reach-max") as? MLNLineStyleLayer)?.lineOpacity = NSExpression(forConstantValue: 0.9 * k)
            (style.layer(withIdentifier: "reach-min") as? MLNLineStyleLayer)?.lineOpacity = NSExpression(forConstantValue: 0.9 * k)
            (style.layer(withIdentifier: "reach-spotline") as? MLNLineStyleLayer)?.lineOpacity = NSExpression(forConstantValue: 0.85 * k)
            (style.layer(withIdentifier: "reach-spot") as? MLNCircleStyleLayer)?.circleOpacity = NSExpression(forConstantValue: k)
            let c = min(max(s.convergenceOpacity, 0.1), 1), t = min(max(s.triggersOpacity, 0.1), 1)
            (style.layer(withIdentifier: "conv-fc") as? MLNFillStyleLayer)?.fillOpacity =
                NSExpression(mglJSONObject: ["*", ["interpolate", ["linear"], ["get", "c"], 0, 0.08 * c, 1, 0.55 * c], ["coalesce", ["get", "f"], 1]])
            (style.layer(withIdentifier: "conv-arrow") as? MLNSymbolStyleLayer)?.iconOpacity = NSExpression(forConstantValue: 0.8 * c)
            (style.layer(withIdentifier: "conv-fline") as? MLNLineStyleLayer)?.lineOpacity = NSExpression(forConstantValue: 0.85 * c)
            (style.layer(withIdentifier: "conv-calm") as? MLNCircleStyleLayer)?.circleStrokeOpacity = NSExpression(forConstantValue: 0.75 * c)
            (style.layer(withIdentifier: "conv-pair") as? MLNLineStyleLayer)?.lineOpacity = NSExpression(forConstantValue: 0.5 * c)
            (style.layer(withIdentifier: "conv-line") as? MLNLineStyleLayer)?.lineOpacity = NSExpression(forConstantValue: 0.9 * c)
            for id in ["lth-trig", "lth-trig2"] {
                (style.layer(withIdentifier: id) as? MLNCircleStyleLayer)?.circleOpacity =
                    NSExpression(mglJSONObject: ["interpolate", ["linear"], ["get", "age"], 0, 1.0 * t, 1800, 0.85 * t, 7200, 0.35 * t])
                (style.layer(withIdentifier: id) as? MLNCircleStyleLayer)?.circleStrokeOpacity = NSExpression(forConstantValue: t)
            }
            for id in ["lth-trig-line", "lth-trig2-line"] { (style.layer(withIdentifier: id) as? MLNLineStyleLayer)?.lineOpacity = NSExpression(forConstantValue: 0.8 * t) }
            for l in [Kk7.Layer.thermals, Kk7.Layer.skyways] {
                (style.layer(withIdentifier: "kk7-\(l.id)") as? MLNRasterStyleLayer)?.rasterOpacity = NSExpression(forConstantValue: kk7Alpha(l, s.kk7Opacity))
            }
        }

        private func set(_ style: MLNStyle, _ id: String, _ json: String) {
            Diag.timed({
                guard let src = style.source(withIdentifier: id) as? MLNShapeSource,
                      let shape = try? MLNShape(data: Data(json.utf8), encoding: String.Encoding.utf8.rawValue) else { return }
                src.shape = shape
            }) { ms in Diag.sourceSets += 1; Diag.sourceMs += ms; if ms > Diag.sourceMaxMs { Diag.sourceMaxMs = ms; Diag.sourceMaxId = id } }
        }

        // MARK: MLNMapViewDelegate

        func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
            let m = MapOverlays.shared
            style.setImage(gliderImage(), forName: m.IMG_GLIDER)
            style.setImage(thermalImage("T"), forName: m.IMG_THERMAL)
            style.setImage(thermalImage("L"), forName: m.IMG_LIFT)
            style.setImage(trafficImage(heli: false), forName: m.IMG_PLANE)
            style.setImage(trafficImage(heli: true), forName: m.IMG_HELI)
            style.setImage(windArrowImage(), forName: m.IMG_CONV_ARROW)
            styleLoaded = true
            shown = [:]; layersShown = ""; lastCenteredMs = -1; lastLat = 0; lastLon = 0; kk7Shown = ""; opacityShown = ""; leeShown = ""; trigShown = "?"; lastRamp = ""; reliefShown = ""
            refresh(mapView)
        }

        /// The compass needle and ring follow the map as it turns and moves.
        func mapViewRegionIsChanging(_ mapView: MLNMapView) { publishCamera(mapView) }
        /// every frame the map draws (also during the gliding camera), so the overlays move with it
        func mapViewDidFinishRenderingFrame(_ mapView: MLNMapView, fullyRendered: Bool) { Diag.frame(); publishCamera(mapView) }
        func mapView(_ mapView: MLNMapView, regionDidChangeAnimated animated: Bool) {
            publishCamera(mapView)
            // the airspace is drawn around what the map shows (also where it was panned to)
            parent.engine.viewCentre = (mapView.centerCoordinate.latitude, mapView.centerCoordinate.longitude)
            // relative height colours: re-sampled once the map has settled (a new call cancels the wait)
            reliefGen += 1
            let g = reliefGen
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { [weak self, weak mapView] in
                if let self, let mapView, self.reliefGen == g { self.updateRelief(mapView, attempt: 0) }
            }
        }

        /// Settings → Map → Height colours "Relative to screen" (Android's): sample the terrain on screen (15 × 15
        /// points from the elevation tiles in memory) and stretch the colour scale over its 5th–95th percentile
        /// heights; re-coloured only when the range changes. Fixed colours otherwise.
        func updateRelief(_ map: MLNMapView, attempt: Int) {
            guard styleLoaded, let style = map.style, let layer = style.layer(withIdentifier: "relief-colour") else { return }
            let s = parent.settings
            let dark = s.mapType == .skynavDark
            var ramp = SkyNavMapStyle.shared.fixedRamp(dark: dark)
            if s.adaptiveColours && map.zoomLevel >= 9.5 && (s.mapType == .skynav || s.mapType == .skynavDark) {
                let b = map.visibleCoordinateBounds
                let terrain = parent.engine.terrain.cache
                var hs = [Double]()
                for i in 0..<15 { for j in 0..<15 {
                    let la = b.sw.latitude + (b.ne.latitude - b.sw.latitude) * (Double(i) + 0.5) / 15
                    let lo = b.sw.longitude + (b.ne.longitude - b.sw.longitude) * (Double(j) + 0.5) / 15
                    if let h = terrain.at(lat: la, lon: lo)?.doubleValue { hs.append(h) }
                } }
                if hs.count < 200 && attempt < 3 {
                    // elevation tiles still loading: look again
                    let g = reliefGen
                    DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { [weak self, weak map] in
                        if let self, let map, self.reliefGen == g { self.updateRelief(map, attempt: attempt + 1) }
                    }
                }
                if hs.count >= 60 {
                    hs.sort()
                    let lo = (hs[Int(Double(hs.count) * 0.05)] / 25).rounded(.down) * 25
                    let hi = (hs[min(Int(Double(hs.count) * 0.95), hs.count - 1)] / 25).rounded(.up) * 25
                    ramp = SkyNavMapStyle.shared.adaptiveRamp(lo: lo, hi: max(hi, lo + 100), dark: dark)
                } else if !lastRamp.isEmpty { ramp = lastRamp }
            }
            guard ramp != lastRamp, let data = ramp.data(using: .utf8), let obj = try? JSONSerialization.jsonObject(with: data) else { return }
            if SNTry.run({ layer.setValue(NSExpression(mglJSONObject: obj), forKey: "colorReliefColor") }) == nil { lastRamp = ramp }
        }

        private func publishCamera(_ map: MLNMapView) {
            let d = parent.engine.data
            let h = parent.handle
            let b = map.direction
            let at = parent.follow && lastCenteredMs > 0 ? map.centerCoordinate : CLLocationCoordinate2D(latitude: d.lat, longitude: d.lon)
            let g: CGPoint? = d.hasFix ? map.convert(at, toPointTo: map) : nil
            let c = h.cam
            if abs(c.bearing - b) > 0.2 { c.bearing = b }
            if let g, let old = c.glider, abs(old.x - g.x) < 0.3 && abs(old.y - g.y) < 0.3 { return }
            c.glider = g
        }

        func mapView(_ mapView: MLNMapView, regionWillChangeWith reason: MLNCameraChangeReason, animated: Bool) {
            // the pilot moved the map: stop following until re-centred
            if reason.contains(.gesturePan) || reason.contains(.gesturePinch) || reason.contains(.gestureRotate) {
                DispatchQueue.main.async {
                    if reason.contains(.gesturePan) { self.parent.follow = false }
                    // the flying screen brings following back 10 s after the last touch in flight
                    NotificationCenter.default.post(name: .skyNavMapTouched, object: nil)
                }
            }
        }
    }
}

/// The map view and its current style file, for the buttons around the map; and where the map points and where
/// the glider is on screen, for the compass needle and ring.
/// The camera as the overlays need it, every screen frame: its own object, so only the overlays drawn over the map
/// (rings, bubbles, compass ring, glider, needle) redraw each frame, not the whole flying screen (as Android's CameraScope).
final class CameraState: ObservableObject {
    @Published var bearing: Double = 0
    @Published var glider: CGPoint?
}

final class MapHandle: ObservableObject {
    weak var map: MLNMapView?
    var styleURL: URL?
    let cam = CameraState()
    /// Offline maps → Show: the flying screen stops following and shows this box.
    @Published var showBox: GeoBox?
    var bearing: Double { cam.bearing }
    var glider: CGPoint? { cam.glider }
    /// A point held on the map, for the Go to dialog.
    @Published var picked: PickedPoint?
    /// A pilot, an aircraft or the flight alert tapped: its details (PilotDialogs.swift).
    @Published var tapped: Tapped?
    /// Airspace tapped: where (the card lists every area over that point).
    @Published var airTapped: AirTap?
}

struct AirTap: Identifiable { let id = UUID(); let lat: Double; let lon: Double }

/// Tap on airspace: every area over that point (the classes shown), lowest floor first, with what it is, from what
/// height to what height, and the source's notes. Below an area's floor you're outside it.
struct AirspaceTapSheet: ViewModifier {
    @ObservedObject var handle: MapHandle
    let engine: FlightEngine
    func body(content: Content) -> some View {
        content.sheet(item: $handle.airTapped) { t in
            let here = AirspaceInfo.shared.at(list: engine.airspaceList, lat: t.lat, lon: t.lon, classes: Set(AppSettings.shared.airspaceClasses))
            NavigationStack {
                List {
                    ForEach(Array(here.enumerated()), id: \.offset) { _, a in
                        VStack(alignment: .leading, spacing: 4) {
                            Text(a.name).font(.system(size: 16, weight: .bold))
                            Text(AirspaceInfo.shared.text(a: a)).font(.system(size: 14))
                        }
                    }
                    Text("Below an area's floor you're outside it. Restricted areas and TRA/TSA are often active only at times: check NOTAMs and the day's airspace use plan.")
                        .font(.system(size: 12)).foregroundStyle(Sky.dim)
                }
                .navigationTitle(here.count == 1 ? "Airspace here" : "\(here.count) airspaces here")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { handle.airTapped = nil } } }
            }
            .presentationDetents([.medium, .large])
        }
    }
}

/// A spot held on the map, or a waypoint (Android's PickedPoint).
struct PickedPoint: Identifiable {
    let lat: Double
    let lon: Double
    let waypoint: Waypoint?
    /// A live thermal tapped: its title ("Thermal +2.1 m/s") and what's known about it (Android's).
    var title: String? = nil
    var note: String? = nil
    var id: String { "\(lat),\(lon)" }
}

/// The glider symbol, 30 pt: a blue arrow with a white edge (as Android's, like SeeYou Navigator's).
/// The forecast wind arrow (Layers → Convergence), pointing up before it's turned: dark purple with a white edge.
func windArrowImage() -> UIImage {
    let w: CGFloat = 36, h: CGFloat = 64, k: CGFloat = 2.75     // Android's pixels → points (a typical phone's density)
    let f = UIGraphicsImageRendererFormat(); f.scale = 3
    return UIGraphicsImageRenderer(size: CGSize(width: w / k, height: h / k), format: f).image { ctx in
        ctx.cgContext.scaleBy(x: 1 / k, y: 1 / k)
        let p = UIBezierPath()
        p.move(to: CGPoint(x: w / 2, y: 3)); p.addLine(to: CGPoint(x: w - 4, y: 26)); p.addLine(to: CGPoint(x: w / 2 + 5, y: 22))
        p.addLine(to: CGPoint(x: w / 2 + 5, y: h - 4)); p.addLine(to: CGPoint(x: w / 2 - 5, y: h - 4)); p.addLine(to: CGPoint(x: w / 2 - 5, y: 22))
        p.addLine(to: CGPoint(x: 4, y: 26)); p.close()
        p.lineJoinStyle = .round; p.lineWidth = 5
        UIColor.white.setStroke(); p.stroke()
        UIColor(red: 0x4a / 255, green: 0x14 / 255, blue: 0x8c / 255, alpha: 1).setFill(); p.fill()
    }
}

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

/// + / − zoom button presses, from the flying screen to the map (one step = 2×).
enum MapZoomNudge {
    static var handler: ((Double) -> Void)?
    static func nudge(_ d: Double) { handler?(d) }
}

extension Notification.Name {
    /// The pilot moved the map by hand (pan, pinch, rotate)
    static let skyNavMapTouched = Notification.Name("skyNavMapTouched")
}
