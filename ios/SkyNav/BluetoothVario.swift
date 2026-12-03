import Foundation
import CoreBluetooth
import SkyNavCore

/// Bluetooth LE varios through CoreBluetooth. Which characteristics to use and how to read them is the shared
/// BleVario (the same code as the Android app); this class finds, connects and reconnects.
///
/// iPhones only talk Bluetooth LE to accessories: classic serial varios (older BlueFly, SkyDrop without BLE) can't
/// connect to an iPhone at all. Varios with BLE (XCTracer, BlueFly BLE, Vector Vario, SkyDrop BLE, Skytraxx…) work.
final class BluetoothVario: NSObject, ObservableObject, CBCentralManagerDelegate, CBPeripheralDelegate {
    enum Status: String { case off = "Off", scanning = "Scanning", connecting = "Connecting", connected = "Connected" }

    struct Found: Identifiable { let id: UUID; let name: String; let rssi: Int }

    @Published private(set) var status: Status = .off
    @Published private(set) var found: [Found] = []
    @Published private(set) var deviceName = ""
    @Published private(set) var sends = ""
    @Published private(set) var error: String?
    @Published private(set) var battery: Int?
    @Published private(set) var lastSentence = ""

    /// Readings, on the Bluetooth queue (pressure, vario, air values).
    var onReading: ((ExternalReading, Int64) -> Void)?
    /// Positions from the vario's own GPS.
    var onGps: ((Fix) -> Void)?

    private let queue = DispatchQueue(label: "skynav.ble")
    private lazy var central = CBCentralManager(delegate: self, queue: queue,
                                                options: [CBCentralManagerOptionRestoreIdentifierKey: "skynav.vario"])
    private let decoder = BleVario()
    private var peripheral: CBPeripheral?
    private var wanted: UUID?
    private var polled: [CBCharacteristic] = []
    private var pollTimer: DispatchSourceTimer?
    private var lastUi: TimeInterval = 0

    override init() {
        super.init()
        decoder.onReading = { [weak self] r, t in self?.onReading?(r, t.int64Value); self?.publishReading() }
        decoder.onGps = { [weak self] f in self?.onGps?(f) }
    }

    /// Reconnects the remembered vario (from Settings), if any.
    func reconnect(id: String, name: String) {
        guard let uuid = UUID(uuidString: id) else { return }
        wanted = uuid
        ui { self.deviceName = name; self.status = .connecting }
        queue.async { if self.central.state == .poweredOn { self.connectWanted() } }
    }

    func startScan() {
        queue.async {
            guard self.central.state == .poweredOn else { self.ui { self.error = "Bluetooth is off" }; return }
            self.ui { self.found = []; self.error = nil; if self.status == .off { self.status = .scanning } }
            self.central.scanForPeripherals(withServices: nil, options: [CBCentralManagerScanOptionAllowDuplicatesKey: false])
            self.queue.asyncAfter(deadline: .now() + 15) { self.stopScan() }
        }
    }

    func stopScan() {
        queue.async {
            if self.central.isScanning { self.central.stopScan() }
            self.ui { if self.status == .scanning { self.status = .off } }
        }
    }

    func connect(_ f: Found) {
        stopScan()
        disconnect()
        wanted = f.id
        let s = AppSettings.shared
        ui { s.btId = f.id.uuidString; s.btName = f.name; self.deviceName = f.name; self.status = .connecting }
        queue.async { self.connectWanted() }
    }

    func disconnect(forget: Bool = false) {
        wanted = nil
        queue.async {
            self.pollTimer?.cancel(); self.pollTimer = nil
            if let p = self.peripheral { self.central.cancelPeripheralConnection(p) }
            self.peripheral = nil
        }
        if forget { let s = AppSettings.shared; s.btId = ""; s.btName = "" }
        ui { self.status = .off; self.sends = ""; self.battery = nil }
    }

    private func connectWanted() {
        guard let id = wanted, let p = central.retrievePeripherals(withIdentifiers: [id]).first else { return }
        peripheral = p
        p.delegate = self
        // pending connect: iOS keeps trying until the vario is in range, even with SkyNav in the background
        central.connect(p, options: nil)
    }

    // MARK: CBCentralManagerDelegate

    func centralManagerDidUpdateState(_ c: CBCentralManager) {
        if c.state == .poweredOn { connectWanted() }
        else { ui { self.error = c.state == .unauthorized ? "Bluetooth not allowed for SkyNav (Settings → SkyNav)" : "Bluetooth is off" } }
    }

    func centralManager(_ c: CBCentralManager, willRestoreState dict: [String: Any]) {
        if let p = (dict[CBCentralManagerRestoredStatePeripheralsKey] as? [CBPeripheral])?.first {
            peripheral = p; p.delegate = self; wanted = p.identifier
        }
    }

    func centralManager(_ c: CBCentralManager, didDiscover p: CBPeripheral, advertisementData: [String: Any], rssi: NSNumber) {
        // unnamed devices aren't varios
        guard let name = (advertisementData[CBAdvertisementDataLocalNameKey] as? String) ?? p.name else { return }
        let f = Found(id: p.identifier, name: name, rssi: rssi.intValue)
        ui {
            self.found = (self.found.filter { $0.id != f.id } + [f]).sorted { $0.rssi > $1.rssi }
        }
    }

    func centralManager(_ c: CBCentralManager, didConnect p: CBPeripheral) {
        p.discoverServices(nil)
    }

    func centralManager(_ c: CBCentralManager, didFailToConnect p: CBPeripheral, error: Error?) {
        retry(p, "Couldn't connect – retrying")
    }

    func centralManager(_ c: CBCentralManager, didDisconnectPeripheral p: CBPeripheral, error: Error?) {
        pollTimer?.cancel(); pollTimer = nil
        retry(p, "Connection lost – reconnecting")
    }

    private func retry(_ p: CBPeripheral, _ msg: String) {
        guard wanted == p.identifier else { return }
        ui { self.status = .connecting; self.error = msg }
        queue.asyncAfter(deadline: .now() + 2) { if self.wanted == p.identifier { self.central.connect(p, options: nil) } }
    }

    // MARK: CBPeripheralDelegate

    private var servicesLeft = 0

    func peripheral(_ p: CBPeripheral, didDiscoverServices error: Error?) {
        let services = p.services ?? []
        servicesLeft = services.count
        for s in services { p.discoverCharacteristics(nil, for: s) }
    }

    func peripheral(_ p: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        servicesLeft -= 1
        guard servicesLeft <= 0 else { return }
        // all characteristics known: let the shared code choose, as on Android
        let services = p.services ?? []
        let chars = services.flatMap { $0.characteristics ?? [] }
        let info = chars.map {
            BleVario.Characteristic(uuid: $0.uuid.uuidString,
                                    canNotify: $0.properties.contains(.notify),
                                    canIndicate: $0.properties.contains(.indicate),
                                    canRead: $0.properties.contains(.read))
        }
        let plan = decoder.plan(serviceUuids: services.map { $0.uuid.uuidString }, chars: info)
        if let err = plan.error { ui { self.error = err; self.status = .connected }; return }
        func find(_ id: String) -> CBCharacteristic? { chars.first { $0.uuid.uuidString == id } }
        for id in plan.subscribe { if let c = find(id) { p.setNotifyValue(true, for: c) } }
        polled = plan.poll.compactMap(find)
        if !polled.isEmpty { startPolling(p) }
        ui { self.status = .connected; self.error = nil; self.sends = plan.sends }
    }

    func peripheral(_ p: CBPeripheral, didUpdateValueFor c: CBCharacteristic, error: Error?) {
        guard error == nil, let v = c.value else { return }
        decoder.onValue(uuid: c.uuid.uuidString, b: v.toKotlin())
    }

    /// Values that can only be read are asked for once a second, while connected.
    private func startPolling(_ p: CBPeripheral) {
        let t = DispatchSource.makeTimerSource(queue: queue)
        t.schedule(deadline: .now() + 1, repeating: 1)
        t.setEventHandler { [weak self] in
            guard let self, p.state == .connected else { return }
            for c in self.polled { p.readValue(for: c) }
        }
        t.resume()
        pollTimer = t
    }

    private func publishReading() {
        let now = Date().timeIntervalSince1970
        guard now - lastUi >= 0.33 else { return }   // the screen: at most 3 updates a second
        lastUi = now
        let r = decoder.lastReading
        let s = decoder.lastSentence
        ui { self.battery = r?.batteryPercent?.intValue; self.lastSentence = s }
    }

    private func ui(_ f: @escaping () -> Void) { DispatchQueue.main.async(execute: f) }
}
