import SwiftUI
import SkyNavCore

/*
 * Task, waypoints & airspace (Android's TaskScreen): the task's turnpoints (type, radius and shape, order), start and
 * goal (exit / enter, start gate, cylinder / line, deadline), the saved tasks, QR codes and XContest task codes, and the
 * waypoint and airspace files. Edits are the shared TaskEdit rules.
 */

/// Saved tasks: .xctsk files in Documents/nav/tasks (imported, scanned and downloaded tasks are saved here too).
enum TaskLibrary {
    static var folder: URL {
        let d = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("nav/tasks", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }
    static func list() -> [(name: String, url: URL)] {
        ((try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: [.contentModificationDateKey])) ?? [])
            .filter { $0.pathExtension == "xctsk" }
            .sorted { ((try? $0.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast) >
                      ((try? $1.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast) }
            .map { ($0.deletingPathExtension().lastPathComponent, $0) }
    }
    static func url(_ name: String) -> URL { folder.appendingPathComponent(name.replacingOccurrences(of: "/", with: "-") + ".xctsk") }
    static func save(_ t: SkyTask, name: String) {
        try? Xctsk.shared.write(task: t).write(to: url(name), atomically: true, encoding: .utf8)
        UserDefaults.standard.set(name, forKey: "activeTask")
    }
    static func load(_ name: String) -> SkyTask? { (try? String(contentsOf: url(name), encoding: .utf8)).flatMap { NavFiles.shared.task(text: $0) } }
    static func delete(_ name: String) { try? FileManager.default.removeItem(at: url(name)) }
    static var activeName: String? { UserDefaults.standard.string(forKey: "activeTask") }
    static func autoName(_ base: String) -> String {
        let f = DateFormatter(); f.dateFormat = "d MMM HH:mm"
        return "\(base) \(f.string(from: Date()))"
    }
}

struct TaskFilesView: View {
    @EnvironmentObject var engine: FlightEngine
    @State private var importing = false
    @State private var indiaBusy = false
    @State private var scanning = false
    @State private var showQr = false
    @State private var picking = false
    @State private var editShape: Int?
    @State private var confirmClear: String?
    @State private var saving = false
    @State private var saveName = ""
    @State private var library = false
    @State private var askCode = false
    @State private var code = ""
    @State private var busy = false
    @State private var note: String?
    @State private var modified = false

    private var t: SkyTask { engine.task ?? TaskEdit.shared.empty() }
    private func update(_ n: SkyTask) { engine.setTask(n.points.isEmpty ? nil : n); modified = true }
    private func local(_ utc: Int32) -> Int { let off = TimeZone.current.secondsFromGMT(); return ((Int(utc) + off) % 86_400 + 86_400) % 86_400 }
    private func hhmm(_ sec: Int) -> String { String(format: "%02d:%02d", sec / 3600, (sec % 3600) / 60) }

    var body: some View {
        List {
            Section {
                HStack {
                    Button { saveName = TaskLibrary.activeName ?? ""; saving = true } label: { Label("Save", systemImage: "square.and.arrow.down") }
                        .disabled(t.points.count < 2)
                    Spacer()
                    Button { library = true } label: { Label("Saved tasks (\(TaskLibrary.list().count))", systemImage: "folder") }
                }
                .buttonStyle(.bordered)
                Text(t.points.isEmpty ? "Flying: no task (free flight)" : (!modified && TaskLibrary.activeName != nil ? "Flying: \(TaskLibrary.activeName!)" : "Flying: current task (not saved)"))
                    .font(.system(size: 15, weight: .bold)).foregroundStyle(Sky.climb)
                Text(t.points.isEmpty ? "No task. Import the organiser's .xctsk file, or add turnpoints from your waypoints."
                     : "\(t.points.count) points · \(String(format: "%.1f", t.points.count >= 2 ? t.optimizedDistance() / 1000 : 0)) km optimised")
                    .font(.system(size: 14)).foregroundStyle(Sky.dim)
                if t.points.count >= 2 {
                    let gate = TaskEdit.shared.startGate(t: t)
                    Text(t.sssIndex < 0 ? "No start set – tap a turnpoint's type and choose SSS, then set the start time below."
                         : (gate < 0 ? "Start: \(TaskEdit.shared.isExit(t: t) ? "exit" : "enter") – no start time set (see Start below)"
                            : "Start gate \(hhmm(local(gate))) · \(TaskEdit.shared.isExit(t: t) ? "exit" : "enter") cylinder"))
                        .font(.system(size: 14, weight: .semibold)).foregroundStyle(t.sssIndex < 0 || gate < 0 ? Sky.warn : Sky.accent)
                }
            }
            Section {
                ForEach(Array(t.points.enumerated()), id: \.offset) { i, tp in row(i, tp) }
                Button { picking = true } label: { Label("Add turnpoint", systemImage: "plus") }.disabled(engine.waypointList.isEmpty)
                if engine.waypointList.isEmpty { Text("Import a waypoint file first (.cup, .wpt, .gpx).").font(.system(size: 12)).foregroundStyle(Sky.dim) }
            }
            if t.points.count >= 2 { startAndGoal }
            Section(header: Text("WAYPOINTS").foregroundStyle(Sky.accent)) {
                HStack {
                    Text("\(engine.waypointList.count) turnpoints loaded")
                    Spacer()
                    if !engine.waypointList.isEmpty { Button("Clear") { confirmClear = "waypoints" }.buttonStyle(.borderless) }
                }
                Button { importing = true } label: { Label("Import turnpoints file", systemImage: "doc") }
                Text("SeeYou .cup, .wpt (CompeGPS / OziExplorer / GpsDump), .gpx or a task .xctsk. New points are added to the ones you have; a point with the same name is replaced. Also works from WhatsApp / e-mail: open the file and choose SkyNav.")
                    .font(.system(size: 12)).foregroundStyle(Sky.dim)
            }
            Section(header: Text("AIRSPACE").foregroundStyle(Sky.accent)) {
                HStack {
                    Text("\(engine.airspaceList.count) airspaces loaded (OpenAIR)")
                    Spacer()
                    if !engine.airspaceList.isEmpty { Button("Clear") { confirmClear = "airspace" }.buttonStyle(.borderless) }
                }
                Button { importing = true } label: { Label("Import airspace file (OpenAIR)", systemImage: "doc") }
                Button {
                    indiaBusy = true
                    _Concurrency.Task { @MainActor in engine.status = await engine.downloadIndiaAirspace(); indiaBusy = false }
                } label: { Label(indiaBusy ? "Downloading…" : "Download India airspace (official AAI eAIP)", systemImage: "arrow.down.circle") }
                .disabled(indiaBusy)
                Text("India airspace: control zones and areas, ATZs, prohibited, restricted and danger areas and TRA/TSA from the AIP of the Airports Authority of India, updated every 28 days (it replaces the airspace loaded now). SkyNav then keeps it up to date by itself, checking once a day when opened; loading an airspace file of your own stops that. TRA/TSA count only when activated (AUP/UUP), and NOTAMs and AIP supplements aren't included: check them before you fly.")
                    .font(.system(size: 12)).foregroundStyle(Sky.dim)
                Text("Warnings: restricted, danger, prohibited and controlled airspace (A–D, CTR, TMA, TMZ/RMZ), as set in Settings → Airspace warnings. Flight levels use standard pressure, so they're approximate.")
                    .font(.system(size: 12)).foregroundStyle(Sky.dim)
            }
            if !t.points.isEmpty { Button("Delete task", role: .destructive) { confirmClear = "task" } }
            if !engine.status.isEmpty { Text(engine.status).font(.footnote) }
        }
        .navigationTitle("Task")
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    Button { scanning = true } label: { Label("Scan QR code", systemImage: "qrcode.viewfinder") }
                    Button { importing = true } label: { Label("Open a task file (.xctsk)", systemImage: "doc") }
                    Button { saveName = ""; saving = true } label: { Label("Save task…", systemImage: "square.and.arrow.down") }.disabled(t.points.count < 2)
                    Button { library = true } label: { Label("Saved tasks (\(TaskLibrary.list().count))", systemImage: "folder") }
                    Button { update(TaskEdit.shared.empty()) } label: { Label("New empty task", systemImage: "plus") }
                    Button { code = ""; askCode = true } label: { Label("Enter XContest task code", systemImage: "arrow.down.circle") }
                    Button { showQr = true } label: { Label("Show task QR code", systemImage: "qrcode") }.disabled(t.points.count < 2)
                    if t.points.count >= 2 {
                        ShareLink(item: shareFile()) { Label("Share task file (.xctsk)", systemImage: "square.and.arrow.up") }
                    }
                } label: { Image(systemName: "ellipsis.circle") }
            }
        }
        .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
        .fileImporter(isPresented: $importing, allowedContentTypes: [.data, .text, .json, .plainText], allowsMultipleSelection: true) { r in
            if case .success(let urls) = r { urls.forEach { engine.importFile($0) }; modified = false }
        }
        .sheet(isPresented: $scanning) { QRScannerView { c in scanning = false; engine.importQr(c); modified = false }.ignoresSafeArea() }
        .sheet(isPresented: $showQr) {
            if let s = engine.taskQr() { TaskQRView(text: s) } else { Text("Task too large for a QR code. Share the .xctsk file instead.") }
        }
        .sheet(isPresented: $picking) {
            WaypointPickerView(all: engine.waypointList, title: "Add turnpoint") { w in picking = false; update(TaskEdit.shared.add(t: t, w: w)) }
        }
        .sheet(item: Binding(get: { editShape.map { ShapeEdit(i: $0) } }, set: { editShape = $0?.i })) { e in
            ShapeSheet(t: t, i: e.i) { r, shape in update(TaskEdit.shared.setShape(t: t, i: Int32(e.i), radius: r, shape: shape)); editShape = nil }
        }
        .sheet(isPresented: $library) { LibrarySheet { name in
            if let lt = TaskLibrary.load(name) { engine.setTask(lt); UserDefaults.standard.set(name, forKey: "activeTask"); modified = false }
            library = false
        } }
        .alert("Save task", isPresented: $saving) {
            TextField("Name", text: $saveName)
            Button("Save") { if !saveName.trimmingCharacters(in: .whitespaces).isEmpty { TaskLibrary.save(t, name: saveName.trimmingCharacters(in: .whitespaces)); modified = false } }
            Button("Cancel", role: .cancel) {}
        } message: { Text(TaskLibrary.list().contains { $0.name == saveName } ? "A task with this name exists and will be replaced." : "") }
        .alert("XContest task code", isPresented: $askCode) {
            TextField("Code", text: $code).textInputAutocapitalization(.characters)
            Button("Load") {
                busy = true
                _Concurrency.Task { let m = await engine.downloadTaskCode(code); await MainActor.run { busy = false; note = m; modified = false } }
            }
            Button("Cancel", role: .cancel) {}
        } message: { Text("The short code the organiser gives at the briefing.") }
        .alert(note ?? "", isPresented: Binding(get: { note != nil }, set: { if !$0 { note = nil } })) { Button("OK") {} }
        .alert("Delete \(confirmClear ?? "")?", isPresented: Binding(get: { confirmClear != nil }, set: { if !$0 { confirmClear = nil } })) {
            Button("Delete", role: .destructive) {
                switch confirmClear {
                case "task": engine.setTask(nil)
                case "waypoints": engine.clearWaypoints()
                default: engine.clearAirspace()
                }
            }
            Button("Cancel", role: .cancel) {}
        } message: { Text("This removes the \(confirmClear ?? "") from this iPhone. You can import the file again later.") }
    }

    private func shareFile() -> URL {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("\(TaskLibrary.activeName ?? "task").xctsk")
        try? Xctsk.shared.write(task: t).write(to: u, atomically: true, encoding: .utf8)
        return u
    }

    private func row(_ i: Int, _ tp: TaskPoint) -> some View {
        let isGoal = i == t.points.count - 1 && t.points.count > 1
        return HStack(spacing: 6) {
            Text("\(i + 1)").font(.system(size: 14, design: .monospaced)).foregroundStyle(Sky.dim).frame(width: 22)
            Menu {
                ForEach(TaskEdit.shared.types(), id: \.name) { ty in Button(ty.name) { update(TaskEdit.shared.setType(t: t, i: Int32(i), type: ty)) } }
            } label: {
                Text(TaskEdit.shared.label(t: t, i: Int32(i))).font(.system(size: 12, weight: .bold)).foregroundStyle(Sky.accent)
                    .padding(.horizontal, 6).padding(.vertical, 3).background(Sky.accent.opacity(0.15), in: RoundedRectangle(cornerRadius: 6))
            }
            .disabled(isGoal)
            VStack(alignment: .leading, spacing: 1) {
                Text(tp.waypoint.name).foregroundStyle(Sky.text).lineLimit(1)
                Text(TaskEdit.shared.detail(t: t, i: Int32(i))).font(.system(size: 12)).foregroundStyle(Sky.dim)
                    .onTapGesture { editShape = i }
            }
            Spacer()
            Button { update(TaskEdit.shared.moveUp(t: t, i: Int32(i))) } label: { Image(systemName: "arrow.up") }.buttonStyle(.borderless)
            Button { update(TaskEdit.shared.moveDown(t: t, i: Int32(i))) } label: { Image(systemName: "arrow.down") }.buttonStyle(.borderless)
            Button { update(TaskEdit.shared.remove(t: t, i: Int32(i))) } label: { Image(systemName: "xmark") }.buttonStyle(.borderless)
        }
        .foregroundStyle(Sky.dim)
    }

    private var startAndGoal: some View {
        Group {
            Section(header: Text("START").foregroundStyle(Sky.accent)) {
                if t.sssIndex < 0 { Text("Mark one turnpoint as SSS to set a start.").font(.system(size: 13)).foregroundStyle(Sky.dim) }
                else {
                    Picker("", selection: Binding(get: { TaskEdit.shared.isExit(t: t) }, set: { update(TaskEdit.shared.setExit(t: t, exit: $0)) })) {
                        Text("Exit").tag(true); Text("Enter").tag(false)
                    }.pickerStyle(.segmented)
                    timeField("Start gate", TaskEdit.shared.startGate(t: t)) { update(TaskEdit.shared.setStartGate(t: t, utcSec: $0)) }
                }
            }
            Section(header: Text("GOAL").foregroundStyle(Sky.accent)) {
                Picker("", selection: Binding(get: { TaskEdit.shared.isGoalLine(t: t) }, set: { update(TaskEdit.shared.setGoalLine(t: t, line: $0)) })) {
                    Text("Cylinder").tag(false); Text("Line").tag(true)
                }.pickerStyle(.segmented)
                timeField("Task deadline", TaskEdit.shared.deadline(t: t)) { update(TaskEdit.shared.setDeadline(t: t, utcSec: $0)) }
            }
        }
    }

    /// Start / deadline: shown and chosen in local time, stored as UTC seconds of the day (as Android's TimeField).
    private func timeField(_ label: String, _ utc: Int32, _ set: @escaping (Int32) -> Void) -> some View {
        let off: Int = TimeZone.current.secondsFromGMT()
        let l: Int? = utc >= 0 ? local(utc) : nil
        let start: Date = Calendar.current.startOfDay(for: Date())
        let shownSec: Int = l ?? 12 * 3600
        let date = Binding<Date>(
            get: { start.addingTimeInterval(Double(shownSec)) },
            set: { d in
                let c = Calendar.current.dateComponents([.hour, .minute], from: d)
                let h: Int = c.hour ?? 0, m: Int = c.minute ?? 0
                let localSec: Int = h * 3600 + m * 60
                let u: Int = ((localSec - off) % 86_400 + 86_400) % 86_400
                set(Int32(u))
            })
        return VStack(alignment: .leading, spacing: 4) {
            Text(label).font(.system(size: 13)).foregroundStyle(Sky.dim)
            HStack {
                if let l {
                    VStack(alignment: .leading) {
                        Text(hhmm(l)).font(Condensed.font(26)).foregroundStyle(Sky.climb)
                        Text("✓ set (your local time)").font(.system(size: 12)).foregroundStyle(Sky.climb)
                    }
                } else { Text("Not set – choose").font(.system(size: 16, weight: .semibold)).foregroundStyle(Sky.warn) }
                Spacer()
                DatePicker("", selection: date, displayedComponents: .hourAndMinute).labelsHidden()
                if l != nil { Button("Clear") { set(-1) }.buttonStyle(.borderless) }
            }
        }
    }
}

private struct ShapeEdit: Identifiable { let i: Int; var id: Int { i } }

/// Turnpoint shape: cylinder for any point, FAI sector for turnpoints and ESS, line for the goal; and its radius.
private struct ShapeSheet: View {
    let t: SkyTask
    let i: Int
    let onOK: (Double, String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var shape = "CYLINDER"
    @State private var text = ""
    var body: some View {
        let isGoal = i == Int(t.goalIndex) && i > 0
        NavigationStack {
            VStack(alignment: .leading, spacing: 12) {
                FlowLayout(spacing: 8) {
                    SChip(text: "Cylinder", on: shape == "CYLINDER") { shape = "CYLINDER" }
                    if TaskEdit.shared.canSector(t: t, i: Int32(i)) { SChip(text: "Sector 90°", on: shape == "SECTOR") { shape = "SECTOR" } }
                    if isGoal { SChip(text: "Line", on: shape == "LINE") { shape = "LINE" } }
                }
                Text(shape == "SECTOR" ? "FAI quadrant opening away from the course. Tagged when you fly into it."
                     : (shape == "LINE" ? "Finish line across the last leg, 2 × radius long. Tagged when you cross it." : "Tagged when you cross the edge."))
                    .font(.system(size: 12)).foregroundStyle(Sky.dim)
                SField(label: shape == "LINE" ? "Half line length (m)" : "Radius (m)", text: Binding(get: { text }, set: { text = $0.filter(\.isNumber) }), keyboard: .numberPad)
                Spacer()
            }
            .padding()
            .navigationTitle("Turnpoint shape").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("OK") { if let r = Double(text) { onOK(r, shape) } else { dismiss() } } }
            }
            .onAppear { shape = TaskEdit.shared.shapeOf(t: t, i: Int32(i)); text = i < t.points.count ? String(Int(t.points[i].radius)) : "" }
        }
        .presentationDetents([.medium])
        .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
    }
}

/// Saved tasks: tap to fly it, swipe to delete.
private struct LibrarySheet: View {
    let onPick: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var items = TaskLibrary.list()
    var body: some View {
        NavigationStack {
            List {
                if items.isEmpty { Text("No saved tasks yet. Tasks you import, scan or download are saved here automatically, and you can save your own with Save.").foregroundStyle(Sky.dim) }
                ForEach(items, id: \.name) { it in
                    Button { onPick(it.name) } label: {
                        HStack {
                            Text(it.name).foregroundStyle(Sky.text)
                            Spacer()
                            if it.name == TaskLibrary.activeName { Text("flying").font(.caption).foregroundStyle(Sky.climb) }
                        }
                    }
                }
                .onDelete { idx in idx.forEach { TaskLibrary.delete(items[$0].name) }; items = TaskLibrary.list() }
            }
            .navigationTitle("Saved tasks").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Close") { dismiss() } } }
        }
        .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
    }
}

/// Waypoints to pick from, searchable (Android's WaypointPicker).
struct WaypointPickerView: View {
    let all: [Waypoint]
    let title: String
    let onPick: (Waypoint) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var q = ""
    var body: some View {
        let s = q.trimmingCharacters(in: .whitespaces).lowercased()
        let list = s.isEmpty ? all : all.filter { $0.name.lowercased().contains(s) || $0.code.lowercased().contains(s) || $0.description_.lowercased().contains(s) }
        NavigationStack {
            List(Array(list.prefix(300)), id: \.self) { w in
                Button { onPick(w) } label: {
                    VStack(alignment: .leading) {
                        Text(w.name).foregroundStyle(Sky.text)
                        Text("\(w.code) · \(Int(w.elevation)) m \(w.description_)").font(.system(size: 12)).foregroundStyle(Sky.dim).lineLimit(1)
                    }
                }
            }
            .searchable(text: $q)
            .navigationTitle(title).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
        .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
    }
}
