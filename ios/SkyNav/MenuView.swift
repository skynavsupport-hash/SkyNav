import SwiftUI
import UniformTypeIdentifiers
import SkyNavCore

/// ☰: task and files, QR codes, Bluetooth vario, live tracking, offline map, settings.
struct MenuView: View {
    @EnvironmentObject var engine: FlightEngine
    @ObservedObject private var settings = AppSettings.shared
    @StateObject private var offline = OfflineDownloader()
    @Environment(\.dismiss) private var dismiss
    let mapHandle: MapHandle
    @State private var importing = false
    @State private var scanning = false
    @State private var showQr = false

    var body: some View {
        NavigationStack {
            List {
                Section("Task, waypoints & airspace") {
                    if let t = engine.task {
                        LabeledContent("Task", value: "\(t.points.count) points, \(String(format: "%.1f", engine.data.task.taskDistance / 1000)) km")
                    } else { Text("No task (free flight)").foregroundStyle(.secondary) }
                    LabeledContent("Waypoints", value: "\(engine.waypointList.count)")
                    LabeledContent("Airspaces", value: "\(engine.airspaceList.count)")
                    Button("Open a file (.xctsk, .cup, .wpt, .gpx, OpenAir)…") { importing = true }
                    Button("Scan a task QR code") { scanning = true }
                    if engine.task != nil {
                        Button("Show task QR code") { showQr = true }
                        Button("Clear task", role: .destructive) { engine.setTask(nil) }
                    }
                    if engine.goToPoint != nil { Button("Stop go to") { engine.goTo(nil) } }
                }

                Section("Instruments") {
                    Button("Edit instrument layout") { engine.editLayoutRequested = true; dismiss() }
                }

                Section("Map") {
                    Picker("Map", selection: $settings.mapType) {
                        ForEach(MapType.allCases) { Text($0.title).tag($0) }
                    }
                    if settings.mapType == .satellite && settings.maptilerKey.isEmpty {
                        Text("Satellite needs a MapTiler key (Settings)").font(.footnote).foregroundStyle(.orange)
                    }
                    Button("Download this area for offline use") {
                        if let m = mapHandle.map, let url = mapHandle.styleURL { offline.download(m, styleURL: url, name: "Area \(Date().formatted(date: .abbreviated, time: .omitted))") }
                    }
                    NavigationLink("Region packs (offline maps and terrain)") { PacksView() }
                    if let p = offline.progress { ProgressView(value: p) }
                    if !offline.message.isEmpty { Text(offline.message).font(.footnote) }
                }

                Section("Bluetooth vario") {
                    NavigationLink { DevicesView(bt: engine.bluetooth) } label: {
                        LabeledContent("Vario", value: engine.bluetooth.status == .off ? "None" : "\(engine.bluetooth.deviceName) – \(engine.bluetooth.status.rawValue)")
                    }
                }

                Section("Air traffic") {
                    Toggle("Show aircraft (ADS-B) on the map", isOn: $settings.showTraffic)
                    if settings.showTraffic {
                        Toggle("Red warning (alarm)", isOn: $settings.trafficRed)
                        Toggle("Amber warning (beep)", isOn: $settings.trafficAmber)
                        Toggle("Line to the nearest aircraft (5 km)", isOn: $settings.flightAlert)
                    }
                }

                Section("Live tracking") {
                    NavigationLink("Live tracking settings") { LiveSettingsView() }
                    if !engine.livePilots.isEmpty { LabeledContent("Pilots nearby", value: "\(engine.livePilots.count)") }
                }

                Section("Flights") {
                    if let f = engine.lastSavedFlight {
                        ShareLink(item: f) { Label("Share last flight (\(f.lastPathComponent))", systemImage: "square.and.arrow.up") }
                    }
                    Text("All flights: Files app → On My iPhone → SkyNav → igc").font(.footnote).foregroundStyle(.secondary)
                }

                Section {
                    Toggle("Vario sound on the ground (test)", isOn: $engine.varioOnGround)
                    NavigationLink("Settings") { SettingsView() }
                }
            }
            .navigationTitle("SkyNav")
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
            .fileImporter(isPresented: $importing, allowedContentTypes: [.data, .text, .json, .plainText], allowsMultipleSelection: true) { r in
                if case .success(let urls) = r { urls.forEach { engine.importFile($0) } }
            }
            .sheet(isPresented: $scanning) {
                QRScannerView { code in scanning = false; engine.importQr(code) }.ignoresSafeArea()
            }
            .sheet(isPresented: $showQr) {
                if let s = engine.taskQr() { TaskQRView(text: s) } else { Text("This task can't be shown as a QR code") }
            }
        }
    }
}

/// Bluetooth vario: scan, connect (remembered and reconnected at start), what it sends.
/// Region packs: whole flying areas as one download each (map, relief and terrain for AGL), for flying without signal.
struct PacksView: View {
    @ObservedObject private var store = PackStore.shared

    var body: some View {
        List {
            if !store.installed.isEmpty {
                Section("On this iPhone") {
                    ForEach(store.installed, id: \.id) { p in
                        HStack {
                            VStack(alignment: .leading) { Text(p.name); Text("Built \(p.built)").font(.caption).foregroundStyle(.secondary) }
                            Spacer()
                            Button("Delete", role: .destructive) { store.delete(p.id) }.buttonStyle(.borderless)
                        }
                    }
                }
            }
            Section("Available") {
                if let e = store.remoteError { Text(e).foregroundStyle(.orange) }
                if store.remote.isEmpty && store.remoteError == nil { ProgressView() }
                ForEach(store.remote, id: \.id) { p in
                    let have = store.installed.first { $0.id == p.id }
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(p.name)
                                Text("\(p.group.isEmpty ? "" : p.group + " · ")\(ByteCountFormatter.string(fromByteCount: p.totalBytes, countStyle: .file))")
                                    .font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            if let pr = store.progress[p.id], pr.error == nil {
                                Text("\(pr.total > 0 ? Int(100 * pr.done / pr.total) : 0) %").monospacedDigit()
                            } else if have != nil && have?.built == p.built {
                                Image(systemName: "checkmark.circle.fill").foregroundStyle(.green)
                            } else {
                                Button(have != nil ? "Update" : "Download") { store.install(p) }.buttonStyle(.borderless)
                            }
                        }
                        if let pr = store.progress[p.id] {
                            ProgressView(value: Double(pr.done), total: Double(max(pr.total, 1)))
                            if let e = pr.error { Text(e).font(.caption).foregroundStyle(.orange) }
                        }
                    }
                }
            }
            Section {
                Text("Download over Wi-Fi at home. The map, its relief and the terrain heights (AGL) then work without any signal while you're inside the pack's area.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
        }
        .navigationTitle("Region packs")
        .onAppear { store.loadIndex() }
    }
}

struct DevicesView: View {
    @ObservedObject var bt: BluetoothVario

    var body: some View {
        List {
            Section {
                LabeledContent("Status", value: bt.status.rawValue)
                if !bt.deviceName.isEmpty { LabeledContent("Device", value: bt.deviceName) }
                if !bt.sends.isEmpty { LabeledContent("Sends", value: bt.sends) }
                if let b = bt.battery { LabeledContent("Battery", value: "\(b) %") }
                if !bt.lastSentence.isEmpty { Text(bt.lastSentence).font(.caption.monospaced()).foregroundStyle(.secondary) }
                if let e = bt.error { Text(e).foregroundStyle(.orange) }
                if bt.status != .off { Button("Disconnect and forget", role: .destructive) { bt.disconnect(forget: true) } }
            }
            Section("Varios nearby") {
                Button(bt.status == .scanning ? "Scanning…" : "Scan") { bt.startScan() }.disabled(bt.status == .scanning)
                ForEach(bt.found) { f in
                    Button { bt.connect(f) } label: { LabeledContent(f.name, value: "\(f.rssi) dBm") }
                }
            }
            Section {
                Text("iPhones connect to Bluetooth LE varios (XCTracer, BlueFly BLE, Vector Vario, Skytraxx, SkyDrop BLE…). Classic-Bluetooth-only varios can't connect to an iPhone.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
        }
        .navigationTitle("Bluetooth vario")
    }
}

struct LiveSettingsView: View {
    @ObservedObject private var s = AppSettings.shared

    var body: some View {
        Form {
            Section(footer: Text("The SkyNav live server (see server/README.md). Your position is sent only while flying, and only when sharing is on.")) {
                TextField("Server address", text: $s.liveServer).textInputAutocapitalization(.never).autocorrectionDisabled().keyboardType(.URL)
                Toggle("Share my live position", isOn: $s.shareLive)
                Toggle("Show SkyNav pilots nearby", isOn: $s.showNearby)
                Toggle("Show me on the public map", isOn: $s.publicMap).disabled(!s.shareLive)
                TextField("My map code (3 letters)", text: $s.mapName).textInputAutocapitalization(.characters)
            }
            Section("SkyLines → FlyXC", content: {
                Toggle("Send to SkyLines", isOn: $s.skylinesEnabled)
                TextField("SkyLines live tracking key", text: $s.skylinesKey).textInputAutocapitalization(.never).autocorrectionDisabled()
            })
            Section(header: Text("LiveTrack24"), footer: Text(Secrets.lt24AppKey.isEmpty ? "This build has no LiveTrack24 app key (local.properties)." : "One session per flight; your password stays in the iPhone's keychain.")) {
                Toggle("Send to LiveTrack24", isOn: $s.lt24Enabled).disabled(Secrets.lt24AppKey.isEmpty)
                TextField("Username", text: $s.lt24User).textInputAutocapitalization(.never).autocorrectionDisabled()
                SecureField("Password", text: $s.lt24Pass)
                Picker("Track privacy", selection: $s.lt24Privacy) {
                    Text("Public").tag(0); Text("Private").tag(1); Text("Friends").tag(2)
                }
            }
        }
        .navigationTitle("Live tracking")
    }
}

struct SettingsView: View {
    @ObservedObject private var s = AppSettings.shared

    var body: some View {
        Form {
            Section("Pilot (written into every IGC file)") {
                TextField("Pilot name", text: $s.pilotName)
                TextField("Glider", text: $s.gliderType)
            }
            Section("Vario sound") {
                Toggle("Sound on", isOn: $s.audioEnabled)
                VStack(alignment: .leading) { Text("Volume"); Slider(value: $s.audioVolume, in: 0...1) }
                Stepper(String(format: "Climb beep from %.1f m/s", s.climbThreshold), value: $s.climbThreshold, in: 0...1, step: 0.1)
                Stepper(String(format: "Sink tone below %.1f m/s", s.sinkThreshold), value: $s.sinkThreshold, in: -6...(-0.5), step: 0.5)
            }
            Section("Voice") {
                Toggle("Spoken task announcements", isOn: $s.announcements)
            }
            Section(header: Text("Maps"), footer: Text("A MapTiler key adds contour lines and the satellite map (maptiler.com, free plan).")) {
                TextField("MapTiler key", text: $s.maptilerKey).textInputAutocapitalization(.never).autocorrectionDisabled()
            }
            Section("About") {
                LabeledContent("Version", value: appVersion())
                LabeledContent("IGC signing", value: Secrets.igcSignKey.isEmpty ? "Off (no key in this build)" : "On")
            }
        }
        .navigationTitle("Settings")
    }
}
