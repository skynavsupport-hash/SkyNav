import SwiftUI
import UniformTypeIdentifiers
import SkyNavCore

/// Bluetooth vario: scan, connect (remembered and reconnected at start), what it sends.
/// Region packs: whole flying areas as one download each (map, relief and terrain for AGL), for flying without signal.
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

