import SwiftUI
import CoreText
import SkyNavCore

/*
 * Free-floating instrument tiles over the map, in pages: the same as Android's FreeTiles (ui/fly/InstrumentPages.kt),
 * with the same look (outlined condensed numbers, stacked units, names under the values), the same layouts (shared
 * code, so a layout saved on one phone looks the same on the other) and the same editor:
 *  - hold a tile 1.5 s on the ground (or ☰ → Edit instrument layout) to edit;
 *  - tap tiles to select them (several can be selected); drag a selected tile near its top-left corner to move it,
 *    near its bottom-right corner to resize it, on a 12 × 40 grid with a tick at each step; several selected move together;
 *  - the edit bar: Undo, + Tile (pick several), + Page, Done; Change, Delete, Match size, Background for the selected
 *    tile; All backgrounds, Delete page, Reset otherwise; drag it up or down, or minimise it.
 */

/// Android's colours (com.skynav.ui.Sky, dark theme).
enum Sky {
    /// Settings → Display & units → Text size: tile names and map labels (Android's Sky.labelScale).
    static var labelScale: Double = 1
    static func c(_ hex: UInt32, _ a: Double = 1) -> Color {
        Color(red: Double((hex >> 16) & 0xff) / 255, green: Double((hex >> 8) & 0xff) / 255, blue: Double(hex & 0xff) / 255, opacity: a)
    }
    /// Sunlight mode (☀ on the flying screen): white panels, black heavier text, darker signal colours, readable in
    /// direct sunlight through sunglasses (Android's Sky.sun). Kept in AppSettings.sunTheme.
    static var sun = false
    static var bg: Color { sun ? c(0xF4F4F2) : c(0x0E1116) }
    /// translucent instrument panels over the map
    static var panel: Color { sun ? c(0xFFFFFF, 0.95) : c(0x12161D, 0.8) }
    static var panelSolid: Color { sun ? c(0xFFFFFF) : c(0x181D25) }
    static var text: Color { sun ? c(0x000000) : c(0xF4F6F8) }
    static var dim: Color { sun ? c(0x3C3C3C) : c(0x9AA4B2) }
    static var accent: Color { sun ? c(0xB85C00) : c(0xFFB020) }
    static var climb: Color { sun ? c(0x00802B) : c(0x3DDC84) }
    static var strongClimb: Color { sun ? c(0xB000B0) : c(0xFFD43B) }
    static var sink: Color { sun ? c(0x0047B3) : c(0x4DA3FF) }
    static var strongSink: Color { sun ? c(0xC40000) : c(0xFF5A5F) }
    static var warn: Color { sun ? c(0xD14900) : c(0xFF8A3D) }
    /// The outline around numbers on the map: black, white in sunlight mode.
    static var outline: Color { sun ? .white : .black }
    /// Round see-through map buttons: light glass with dark symbols in sunlight mode, dark glass otherwise.
    static var glass: Color { sun ? c(0xFFFFFF, 0.55) : c(0x000000, 0.35) }
    static var glassEdge: Color { sun ? Color.black.opacity(0.15) : Color.white.opacity(0.35) }
    static var glassIcon: Color { sun ? c(0x1B1F27) : .white }

    static func varioColor(_ v: Double) -> Color {
        if v >= 2.5 { return strongClimb }
        if v >= 0.2 { return climb }
        if v <= -2.5 { return strongSink }
        if v <= -0.5 { return sink }
        return text
    }

    static func tone(_ s: Inst.Shown) -> Color {
        switch s.tone {
        case .vario: return varioColor(s.vario)
        case .dim: return dim
        case .warn: return warn
        case .climb: return climb
        case .strongSink: return strongSink
        case .accent: return accent
        default: return text
        }
    }
}

/// Barlow Semi Condensed, Android's instrument font.
enum Condensed {
    static func name(_ weight: Font.Weight) -> String {
        switch weight {
        case .medium: return "BarlowSemiCondensed-Medium"
        case .semibold: return "BarlowSemiCondensed-SemiBold"
        default: return "BarlowSemiCondensed-Bold"
        }
    }
    static func font(_ size: CGFloat, _ weight: Font.Weight = .bold) -> Font {
        let name: String
        switch weight {
        case .medium: name = "BarlowSemiCondensed-Medium"
        case .semibold: name = "BarlowSemiCondensed-SemiBold"
        default: name = "BarlowSemiCondensed-Bold"
        }
        return .custom(name, fixedSize: size)
    }
}

/// Text with a black outline so it reads directly on the map (Android's OutlinedText): the letters' own outlines are
/// stroked (12 % of the size, round joins) and then filled, so the edge is crisp in both colour modes.
struct OutlinedText: View {
    let text: String
    let size: CGFloat
    var weight: Font.Weight = .bold
    var color: Color = Sky.text

    var body: some View {
        let g = GlyphPath.make(text, Condensed.name(weight), size)
        let stroke = size * 0.12
        Canvas { ctx, _ in
            ctx.translateBy(x: stroke / 2, y: stroke / 2)
            let p = Path(g.path)
            ctx.stroke(p, with: .color(Sky.outline), style: StrokeStyle(lineWidth: stroke, lineCap: .round, lineJoin: .round))
            ctx.fill(p, with: .color(color))
        }
        .frame(width: g.width + stroke, height: g.height + stroke)
        .accessibilityLabel(text)
    }
}

/// The outlines of a line of text, from Core Text (cached: tiles redraw ten times a second).
enum GlyphPath {
    struct Glyphs { let path: CGPath; let width: CGFloat; let height: CGFloat }
    private static var cache = [String: Glyphs]()
    private static let lock = NSLock()

    static func make(_ text: String, _ font: String, _ size: CGFloat) -> Glyphs {
        let key = "\(font)|\(Int(size * 4))|\(text)"
        lock.lock(); defer { lock.unlock() }
        if let r = cache[key] { return r }
        let f = CTFontCreateWithName(font as CFString, size, nil)
        let line = CTLineCreateWithAttributedString(NSAttributedString(string: text, attributes: [NSAttributedString.Key(kCTFontAttributeName as String): f]))
        var ascent: CGFloat = 0, descent: CGFloat = 0, leading: CGFloat = 0
        let width = CGFloat(CTLineGetTypographicBounds(line, &ascent, &descent, &leading))
        let path = CGMutablePath()
        for run in (CTLineGetGlyphRuns(line) as? [CTRun]) ?? [] {
            let n = CTRunGetGlyphCount(run)
            var glyphs = [CGGlyph](repeating: 0, count: n), pos = [CGPoint](repeating: .zero, count: n)
            CTRunGetGlyphs(run, CFRange(location: 0, length: n), &glyphs)
            CTRunGetPositions(run, CFRange(location: 0, length: n), &pos)
            let attrs = CTRunGetAttributes(run) as NSDictionary
            let rfAny = attrs[kCTFontAttributeName as String]
            let rf: CTFont = rfAny != nil ? (rfAny as! CTFont) : f
            for i in 0..<n {
                guard let gp = CTFontCreatePathForGlyph(rf, glyphs[i], nil) else { continue }
                // Core Text draws upwards from the baseline; flip it into the view's coordinates
                let t = CGAffineTransform(translationX: pos[i].x, y: ascent).scaledBy(x: 1, y: -1)
                path.addPath(gp, transform: t)
            }
        }
        // Android's line height is 1.0 em: the box is the font size tall, the baseline where the ascent puts it
        let r = Glyphs(path: path, width: max(width, 1), height: max(ascent + descent, size))
        if cache.count > 4000 { cache.removeAll() }
        cache[key] = r
        return r
    }
}

/// Units like "km/h" stacked (km over h) as in SeeYou; others on one line.
struct StackedUnit: View {
    let unit: String
    let size: CGFloat

    var body: some View {
        let parts = unit.split(separator: "/", omittingEmptySubsequences: false).map(String.init)
        if unit.isEmpty { EmptyView() }
        else if parts.count == 2 {
            VStack(spacing: 0) {
                OutlinedText(text: parts[0], size: size, weight: .semibold)
                Rectangle().fill(Sky.text).frame(width: size * 1.4, height: 2).padding(.vertical, 1).background(Sky.outline)
                OutlinedText(text: parts[1], size: size, weight: .semibold)
            }
        } else { OutlinedText(text: unit, size: size, weight: .semibold) }
    }
}

/// Value + unit + name, the SeeYou tile (Android's InstrumentText).
struct InstrumentText: View {
    let value: String
    let unit: String
    let label: String
    let valueSize: CGFloat
    var valueColor: Color = Sky.text

    var body: some View {
        VStack(spacing: 0) {
            HStack(alignment: .bottom, spacing: 1) {
                OutlinedText(text: value, size: valueSize, color: valueColor)
                StackedUnit(unit: unit, size: max(valueSize * 0.30, 10))
            }
            OutlinedText(text: label, size: min(max(valueSize * 0.30, 10), 20) * CGFloat(Sky.labelScale), weight: .medium)
        }
    }
}

struct InstrumentPagesView: View {
    let data: FlightData
    /// The top bar's height: tiles may go up there too (under its buttons); positions count from below it.
    var topRoom: CGFloat = 0
    /// Settings → Full screen: the view goes edge to edge, so the screen's own top margin is added to [topRoom]
    var fullScreen = false
    @EnvironmentObject var engine: FlightEngine
    @ObservedObject private var settings = AppSettings.shared
    /// The page last chosen, kept (also over a restart), task or not: the Task and XC pages are only the starting layout.
    @AppStorage("lastPage") private var page = 0
    @State private var editing = false
    @State private var work: [[TileSpec]] = []
    @State private var selected: Int?
    @State private var extra = Set<Int>()
    @State private var picking: Int?            // tile index, -1 = add new
    @State private var history: [[[TileSpec]]] = []
    @State private var dragging: Int?
    // the drag being made
    @State private var raw: TileSpec?
    @State private var startCells: GridBlock?
    @State private var lastCells: GridBlock?
    @State private var resize = false
    @State private var groupMembers: [Int] = []
    @State private var groupStart: [GridBlock] = []

    private let tick = UISelectionFeedbackGenerator()
    /// The phone turned (Settings → Display & units → Screen rotation: Automatic): the landscape pages, its own once
    /// arranged there, else the portrait ones fitted to the wide screen (as Android).
    @State private var land = false
    // share pages with other pilots (a small text file), and bring theirs in: added, or replacing yours
    @State private var importing = false
    @State private var imported: [[TileSpec]]?
    @State private var importFailed = false
    @State private var editLand = false
    private var layout: [[TileSpec]] {
        let portrait = Pages.shared.parse(s: settings.pages)
        guard land else { return portrait }
        if !settings.pagesLand.isEmpty { return Pages.shared.parse(s: settings.pagesLand) }
        let b = UIScreen.main.bounds
        let long = Double(max(b.width, b.height)), short = Double(min(b.width, b.height))
        return Pages.shared.adapt(p: portrait, srcW: short, srcH: long - 68, dstW: long, dstH: short - 68)
    }
    private var pagesNow: [[TileSpec]] { editing ? work : layout }
    private var group: Set<Int> { extra.union(selected.map { [$0] } ?? []) }

    var body: some View {
        GeometryReader { geo in
            let all = pagesNow
            let p = min(page, max(all.count - 1, 0))
            let tiles = all.indices.contains(p) ? all[p] : []
            // the whole screen, the top bar's strip too (its buttons stay on top): tile positions count from below it
            // the view goes edge to edge, so the screen's own top margin (notch, Dynamic Island) is added back here: row 0
            // stays just below the top bar's buttons, as before
            let safeTop = !fullScreen ? 0 : UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first?.safeAreaInsets.top ?? 0
            let top = min(topRoom + safeTop, geo.size.height * 0.3)
            let base = CGSize(width: geo.size.width, height: max(geo.size.height - top, 1))
            let topRows = Int(floor(top / (base.height / CGFloat(Pages.shared.gridRows))))
            let _ = { Pages.shared.topRows = Int32(topRows) }()
            // landscape: the narrowest tile as wide on the screen as in portrait (fewer columns), so a portrait layout
            // keeps its sizes when edited there
            let _ = { Pages.shared.minCols = geo.size.width > geo.size.height
                ? Int32(max(3, min(6, Int(floor(6 * geo.size.height / geo.size.width))))) : 6 }()
            let selCells: GridBlock? = (extra.isEmpty ? selected : nil).flatMap { tiles.indices.contains($0) ? Pages.shared.cells(t: tiles[$0]) : nil }
            ZStack(alignment: .topLeading) {
                Color.clear.allowsHitTesting(false)
                if editing { EditGrid(top: top, topRows: topRows).allowsHitTesting(false) }
                ForEach(Array(tiles.enumerated()), id: \.offset) { i, t in
                    tile(t, index: i, page: p, size: base, top: top, selCells: selCells)
                }
                PageArrows(data: data, count: all.count, editing: editing, engine: engine) { delta in
                    let n = max(all.count, 1)
                    page = (p + delta + n) % n; clearSel()
                }
                .frame(width: geo.size.width, height: geo.size.height)
                if editing {
                    EditBar(selected: selected.flatMap { tiles.indices.contains($0) ? tiles[$0] : nil },
                            canUndo: !history.isEmpty, busy: dragging != nil, room: geo.size.height,
                            page: p, pages: all.count,
                            onPage: { delta in let n = max(all.count, 1); page = (p + delta + n) % n; clearSel() },
                            onAction: { act($0, page: p) })
                }
            }
            .coordinateSpace(name: "tiles")
            .onAppear { land = geo.size.width > geo.size.height }
            .onChange(of: geo.size) { sz in
                let l = sz.width > sz.height
                if l != land { land = l; if editing { editing = false; clearSel() } }   // the page stays (shown within range)
            }
        }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.plainText, .text, .data]) { r in
            guard case .success(let url) = r else { return }
            let ok = url.startAccessingSecurityScopedResource()
            defer { if ok { url.stopAccessingSecurityScopedResource() } }
            let text = (try? Data(contentsOf: url)).flatMap { $0.count < 200_000 ? String(data: $0, encoding: .utf8) : nil }
            if let t = text, let p = Pages.shared.fromShare(text: t) { imported = p } else { importFailed = true }
        }
        .alert("No SkyNav pages in that file", isPresented: $importFailed) { Button("OK", role: .cancel) {} }
        .alert("Import \(imported?.count ?? 0) page\((imported?.count ?? 0) == 1 ? "" : "s")",
               isPresented: Binding(get: { imported != nil }, set: { if !$0 { imported = nil } })) {
            Button("Add") { if let p = imported { saveUndo(); work += p; page = work.count - p.count; clearSel() }; imported = nil }
            Button("Replace all", role: .destructive) { if let p = imported { saveUndo(); work = p; page = 0; clearSel() }; imported = nil }
            Button("Cancel", role: .cancel) { imported = nil }
        } message: { Text("Add them after your pages, or replace all your pages with them? (Until you tap Done, ↶ Undo brings yours back.)") }
        .onChange(of: engine.editLayoutRequested) { req in
            if req { startEditing(nil); engine.editLayoutRequested = false }
        }
        .onChange(of: engine.pageRequest?.delta) { _ in voicePage() }
        .onChange(of: engine.pageRequest?.n) { _ in voicePage() }
        .sheet(isPresented: Binding(get: { picking != nil }, set: { if !$0 { picking = nil } })) {
            InstrumentPicker(adding: (picking ?? -1) < 0,
                             current: currentPicked, onPage: Set(pageTiles.map { $0.inst.name }), pageOf: pageOfOthers) { insts, off in
                pick(insts, remove: off)
            }
        }
    }

    // MARK: tiles

    @ViewBuilder private func tile(_ t: TileSpec, index i: Int, page p: Int, size: CGSize, top: CGFloat, selCells: GridBlock?) -> some View {
        let W = size.width, H = size.height
        let w = CGFloat(t.w) * W, h = CGFloat(t.h) * H
        let shown = t.inst.show(d: data, forecast: { alt in data.hasFix ? ForecastStore.shared.now(lat: data.lat, lon: data.lon, altitude: alt?.doubleValue) : nil },
                                tzOffsetMin: Int32(TimeZone.current.secondsFromGMT() / 60))
        let sel = editing && group.contains(i)
        let single = group.count <= 1
        let same: Bool = {
            guard editing, !sel, let sc = selCells else { return false }
            let c = Pages.shared.cells(t: t); return c.cols == sc.cols && c.rows == sc.rows
        }()
        // value size follows the tile: ~56 % of its height, limited by the width for long values
        // a larger tile name (Settings → Display & units → Text size) takes its room from the value
        let hS = h * 0.56 / (1 + 0.3 * (CGFloat(Sky.labelScale) - 1))
        let wS = w / (CGFloat(max(shown.value.count, 2)) * 0.55 + 0.9)
        let vs = max(min(hS, wS), 6)
        ZStack {
            RoundedRectangle(cornerRadius: 10).fill(Sky.panelSolid.opacity(Double(t.bg)))
            if editing {
                RoundedRectangle(cornerRadius: 10).stroke(sel ? Sky.accent : (same ? Sky.climb : Sky.text.opacity(0.6)), lineWidth: sel || same ? 2 : 1)
            }
            InstrumentText(value: shown.value, unit: shown.unit, label: Pages.shared.tileName(inst: t.inst, d: data),
                           valueSize: vs, valueColor: Sky.tone(shown))
                .padding(.horizontal, 6).padding(.vertical, 2)
            if sel && single {
                let c = Pages.shared.cells(t: t)
                HandleDot(move: true).position(x: 11, y: 11)
                HandleDot(move: false).position(x: w - 11, y: h - 11)
                Text("\(c.cols)×\(c.rows)").font(.system(size: 11, weight: .bold)).foregroundStyle(Sky.accent)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing).padding(.trailing, 6)
            }
        }
        .frame(width: w, height: h)
        .contentShape(Rectangle())
        // on the ground: a deliberate 1.5 s hold starts editing (in flight use ☰ → Edit instrument layout)
        .onLongPressGesture(minimumDuration: 1.5, maximumDistance: 10) {
            guard !editing, data.phase != FlightPhase.flying else { return }
            UIImpactFeedbackGenerator(style: .heavy).impactOccurred()
            startEditing(i)
        }
        .simultaneousGesture(TapGesture().onEnded { tapTile(i) }, including: editing ? .all : .none)
        .simultaneousGesture(DragGesture(minimumDistance: 2, coordinateSpace: .named("tiles"))
            .onChanged { v in dragChanged(i, page: p, v: v, size: size, top: top) }
            .onEnded { _ in raw = nil; dragging = nil }, including: sel ? .all : .none)
        .position(x: CGFloat(t.x) * W + w / 2, y: top + CGFloat(t.y) * H + h / 2)
    }

    private func tapTile(_ i: Int) {
        if i == selected { selected = extra.first; if let s = selected { extra.remove(s) } }
        else if extra.contains(i) { extra.remove(i) }
        else if selected == nil { selected = i }
        else { extra.insert(i) }
    }

    private func dragChanged(_ i: Int, page p: Int, v: DragGesture.Value, size: CGSize, top: CGFloat) {
        guard editing, work.indices.contains(p), work[p].indices.contains(i) else { return }
        let W = Float(size.width), H = Float(size.height)
        if raw == nil {
            let cur = work[p][i]
            raw = cur; let st = Pages.shared.cells(t: cur); startCells = st; lastCells = st; saveUndo()
            // which corner the touch is nearer to (in proportion to the tile's size)
            let lx = (Float(v.startLocation.x) / W - cur.x) / cur.w, ly = (Float(v.startLocation.y - top) / H - cur.y) / cur.h
            let single = group.count <= 1
            resize = single && lx + ly > 1
            if single { groupMembers = []; groupStart = [] }
            else {
                groupMembers = group.sorted().filter { work[p].indices.contains($0) }
                groupStart = groupMembers.map { Pages.shared.cells(t: work[p][$0]) }
            }
            dragging = i
            tick.prepare()
        }
        guard let r0 = raw, let st = startCells else { return }
        let dx = Float(v.translation.width) / W, dy = Float(v.translation.height) / H
        let r = resize ? r0.doCopy(inst: r0.inst, x: r0.x, y: r0.y, w: r0.w + dx, h: r0.h + dy, bg: r0.bg)
                       : r0.doCopy(inst: r0.inst, x: r0.x + dx, y: r0.y + dy, w: r0.w, h: r0.h, bg: r0.bg)
        if !groupMembers.isEmpty {
            let c0 = Pages.shared.cells(t: Pages.shared.snapMove(raw: r))
            let moved = Pages.shared.groupMove(page: work[p], members: groupMembers.map { KotlinInt(value: Int32($0)) }, start: groupStart,
                                               wantDc: c0.col - st.col, wantDr: c0.row - st.row)
            let c = Pages.shared.cells(t: moved[groupMembers[0]])
            if c != lastCells { lastCells = c; tick.selectionChanged(); work[p] = moved }
            return
        }
        let next = resize ? Pages.shared.snapResize(start: st, raw: r, base: work[p][i]) : Pages.shared.snapMove(raw: r)
        let c = Pages.shared.cells(t: next)
        if c != lastCells { lastCells = c; tick.selectionChanged(); work[p][i] = next }
    }

    // MARK: editing

    private var pageTiles: [TileSpec] { work.indices.contains(page) ? work[page] : [] }
    private var currentPicked: String? {
        guard let i = picking, i >= 0, pageTiles.indices.contains(i) else { return nil }
        return pageTiles[i].inst.name
    }
    private var pageOfOthers: [String: Int] {
        var m = [String: Int]()
        for (pi, pg) in work.enumerated() where pi != page { for t in pg where m[t.inst.name] == nil { m[t.inst.name] = pi + 1 } }
        return m
    }

    private func startEditing(_ i: Int?) {
        work = layout; history = []; clearSel(); editing = true; selected = i; editLand = land
        page = min(page, max(work.count - 1, 0))
    }

    private func clearSel() { selected = nil; extra = [] }
    private func saveUndo() { history = Array((history + [work]).suffix(50)) }

    private func voicePage() {
        guard let r = engine.pageRequest else { return }
        let n = max(pagesNow.count, 1)
        page = r.n.map { min(max($0 - 1, 0), n - 1) } ?? ((page + r.delta + n) % n)
        engine.pageRequest = nil
    }

    private func pick(_ insts: [Inst], remove off: Set<String> = []) {
        guard let idx = picking, work.indices.contains(page) else { picking = nil; return }
        saveUndo()
        // unticked in Add tiles: off the page
        if idx < 0 && !off.isEmpty { work[page] = work[page].filter { !off.contains($0.inst.name) }; clearSel() }
        if idx < 0 && insts.isEmpty { picking = nil; return }
        if idx < 0 { work[page] += Pages.shared.addTiles(insts: insts, page: work[page], wide: UIScreen.main.bounds.width > UIScreen.main.bounds.height) }
        else if let inst = insts.first, work[page].indices.contains(idx) { work[page][idx] = Pages.shared.withInstrument(t: work[page][idx], inst: inst) }
        picking = nil
    }

    private func act(_ a: EditBar.Action, page p: Int) {
        switch a {
        case .add: picking = -1
        case .change: if let s = selected { picking = s }
        case .delete:
            let del = group
            guard !del.isEmpty, work.indices.contains(p) else { return }
            saveUndo()
            work[p] = work[p].enumerated().filter { !del.contains($0.offset) }.map { $0.element }
            clearSel()
            // a page with no tiles left removes itself
            if work[p].isEmpty && work.count > 1 { work.remove(at: p); page = max(p - 1, 0) }
        case .deletePage:
            saveUndo()
            if work.count > 1 { work.remove(at: p) } else { work = [[]] }
            page = max(p - 1, 0); clearSel()
        case .opacity(let a):
            for s in group where work.indices.contains(p) && work[p].indices.contains(s) {
                work[p][s] = Pages.shared.withBackground(t: work[p][s], bg: a)
            }
        case .opacityAll(let a):
            work = work.map { $0.map { Pages.shared.withBackground(t: $0, bg: a) } }
        case .addPage:
            saveUndo(); work.append([]); page = work.count - 1; clearSel()
        case .duplicatePage:
            guard work.indices.contains(p) else { return }
            saveUndo(); work = Pages.shared.duplicated(p: work, index: Int32(p)); page = p + 1; clearSel()
        case .sharePages:
            let u = FileManager.default.temporaryDirectory.appendingPathComponent("SkyNav pages.txt")
            try? Pages.shared.shareText(p: work, shape: land ? "landscape" : "portrait").write(to: u, atomically: true, encoding: .utf8)
            presentShare([u])
        case .importPages:
            importing = true
        case .reset:
            saveUndo(); work = Pages.shared.standard(); page = 0; clearSel()
        case .matchSize:
            if let s = selected, extra.isEmpty, work.indices.contains(p) {
                saveUndo(); work[p] = Pages.shared.matchSize(page: work[p], sel: Int32(s))
            }
        case .undo:
            if let prev = history.last {
                work = prev; history.removeLast(); clearSel()
                if page > work.count - 1 { page = max(work.count - 1, 0) }
            }
        case .done:
            let keep = work.filter { !$0.isEmpty }
            let std = Pages.shared.write(p: Pages.shared.standard())
            if editLand {
                settings.pagesLand = keep.isEmpty ? "" : Pages.shared.write(p: keep)
                // portrait is never changed from here: each orientation keeps its own pages (as Android)
            } else {
                let w = Pages.shared.write(p: keep.isEmpty ? Pages.shared.standard() : keep)
                settings.pages = w; settings.pagesStdCustom = w != std
            }
            editing = false; clearSel()
        }
    }
}

/// The edit grid: 48 columns × 40 rows, every twelfth column and fourth row a little stronger.
private struct EditGrid: View {
    var top: CGFloat = 0       // the top bar's strip, above row 0
    var topRows = 0
    var body: some View {
        Canvas { ctx, size in
            let cols = Int(Pages.shared.gridCols), rows = Int(Pages.shared.gridRows)
            for k in 1..<cols {
                let x = size.width * CGFloat(k) / CGFloat(cols)
                var p = Path(); p.move(to: CGPoint(x: x, y: 0)); p.addLine(to: CGPoint(x: x, y: size.height))
                ctx.stroke(p, with: .color(Sky.text.opacity(k % 12 == 0 ? 0.22 : 0.10)), lineWidth: 0.5)
            }
            let h = size.height - top
            for k in (1 - topRows)..<rows {
                let y = top + h * CGFloat(k) / CGFloat(rows)
                var p = Path(); p.move(to: CGPoint(x: 0, y: y)); p.addLine(to: CGPoint(x: size.width, y: y))
                ctx.stroke(p, with: .color(Sky.text.opacity(k % 4 == 0 ? 0.22 : 0.10)), lineWidth: 0.5)
            }
        }
    }
}

/// Page arrows (like SeeYou) at the left and right edges, middle of the screen. With a task being flown, holding them
/// skips the target turnpoint (▶) or goes back one (◀), shown by a small dot under the arrow.
private struct PageArrows: View {
    let data: FlightData
    let count: Int
    let editing: Bool
    let engine: FlightEngine
    let onPage: (Int) -> Void

    var body: some View {
        let tk = data.task
        let recording = data.phase == FlightPhase.flying
        let canSkip = !editing && recording && tk.active && !tk.goalReached && tk.nextType != TpType.goal
        let canBack = !editing && recording && tk.active && tk.backTo != nil
        // not while editing: a tile's move or resize corner under an arrow couldn't be grabbed (Dec 2026);
        // the edit bar has its own ‹ 2/3 › then
        if !editing && (count > 1 || canSkip || canBack) {
            HStack {
                arrow("chevron.left", hold: canBack ? { engine.back() } : nil) { if count > 1 { onPage(-1) } }
                Spacer()
                arrow("chevron.right", hold: canSkip ? { engine.skip(to: nil) } : nil) { if count > 1 { onPage(1) } }
            }
        }
    }

    private func arrow(_ name: String, hold: (() -> Void)?, tap: @escaping () -> Void) -> some View {
        ZStack {
            Image(systemName: name).font(.system(size: 20, weight: .bold)).foregroundStyle(Sky.glassIcon)
                .frame(width: 35, height: 35)
                .background(Sky.glass, in: Circle())
                .overlay(Circle().stroke(Sky.glassEdge, lineWidth: 1))
            if hold != nil { Circle().fill(Sky.accent).frame(width: 6, height: 6).offset(y: 24) }
        }
        .frame(width: 52, height: 80)
        .contentShape(Rectangle())
        .onTapGesture(perform: tap)
        .onLongPressGesture(minimumDuration: 0.5) {
            if let hold { UIImpactFeedbackGenerator(style: .heavy).impactOccurred(); hold() }
        }
    }
}

/// Edit handle: four arrows = move, a diagonal double arrow = resize.
private struct HandleDot: View {
    let move: Bool
    var body: some View {
        Canvas { ctx, size in
            let c = CGPoint(x: size.width / 2, y: size.height / 2)
            ctx.fill(Path(ellipseIn: CGRect(origin: .zero, size: size)), with: .color(Sky.accent))
            func arrow(_ dx: CGFloat, _ dy: CGFloat, _ len: CGFloat) {
                let tip = CGPoint(x: c.x + dx * len, y: c.y + dy * len), head: CGFloat = 3
                let px = -dy, py = dx
                var p = Path()
                p.move(to: c); p.addLine(to: tip)
                p.move(to: tip); p.addLine(to: CGPoint(x: tip.x - dx * head + px * head, y: tip.y - dy * head + py * head))
                p.move(to: tip); p.addLine(to: CGPoint(x: tip.x - dx * head - px * head, y: tip.y - dy * head - py * head))
                ctx.stroke(p, with: .color(.white), style: StrokeStyle(lineWidth: 1.8, lineCap: .round))
            }
            let dirs: [(CGFloat, CGFloat)] = [(1, 0), (-1, 0), (0, 1), (0, -1)]
            if move { for (x, y) in dirs { arrow(x, y, 6.5) } }
            else { let d: CGFloat = 0.7071; arrow(d, d, 6.5); arrow(-d, -d, 6.5) }
        }
        .frame(width: 22, height: 22)
        .allowsHitTesting(false)
    }
}

/// The edit bar, as Android's: movable (drag the handle strip), can be minimised; both kept for the next edit.
private struct EditBar: View {
    enum Action { case add, change, delete, deletePage, addPage, reset, done, undo, matchSize, opacity(Float), opacityAll(Float),
                  duplicatePage, sharePages, importPages }
    let selected: TileSpec?
    let canUndo: Bool
    let busy: Bool
    let room: CGFloat
    var page = 0
    var pages = 1
    var onPage: (Int) -> Void = { _ in }
    let onAction: (Action) -> Void

    /// ‹ 2/3 ›: changes the page while editing (the page arrows on the sides are hidden then).
    @ViewBuilder private var pageNav: some View {
        if pages > 1 {
            Button { onPage(-1) } label: { Image(systemName: "chevron.left").font(.system(size: 17, weight: .bold)).frame(width: 30, height: 30) }
            Text("\(page + 1)/\(pages)").bold().foregroundStyle(Sky.text).lineLimit(1).fixedSize()
            Button { onPage(1) } label: { Image(systemName: "chevron.right").font(.system(size: 17, weight: .bold)).frame(width: 30, height: 30) }
        }
    }

    @AppStorage("editBarY") private var frac: Double = 0
    @AppStorage("editBarMini") private var mini = false
    @State private var barHeight: CGFloat = 0
    @State private var dragStart: Double?
    @State private var all: Float = 0
    @State private var askReset = false   // Reset asks first: one stray tap replaced a pilot's whole arrangement

    private var free: CGFloat { max(room - barHeight - 16, 0) }

    private var dragBar: some Gesture {
        DragGesture().onChanged { v in
            if dragStart == nil { dragStart = frac }
            if free > 0 { frac = min(max((dragStart ?? 0) + Double(v.translation.height / free), 0), 1) }
        }.onEnded { _ in dragStart = nil }
    }

    var body: some View {
        Group {
            if mini { miniBar } else { fullBar }
        }
        .background(GeometryReader { g in Color.clear.onAppear { barHeight = g.size.height }.onChange(of: g.size.height) { barHeight = $0 } })
        .opacity(busy ? 0.2 : 1)
        .padding(.horizontal, 8)
        .frame(maxWidth: .infinity)          // centred (the full bar is no wider than in portrait)
        .offset(y: 8 + CGFloat(frac) * free)
        .tint(Sky.accent)
    }

    private var miniBar: some View {
        HStack(spacing: 4) {
            Button("▴ Expand · \(selected?.inst.label ?? "Edit")") { mini = false }.bold()
            pageNav
            Button("↶") { onAction(.undo) }.disabled(!canUndo)
            Button("Done") { onAction(.done) }.buttonStyle(.borderedProminent).foregroundStyle(.black)
        }
        .padding(.horizontal, 10).padding(.vertical, 4)
        .background(Sky.panelSolid.opacity(0.55), in: RoundedRectangle(cornerRadius: 20))
        .gesture(dragBar)
        .frame(maxWidth: .infinity)
    }

    private var fullBar: some View {
        VStack(alignment: .leading, spacing: 6) {
            // drag handle strip, with Minimise in its top-left corner
            ZStack {
                Capsule().fill(Sky.dim).frame(width: 44, height: 5)
                HStack {
                    Text("▾ Minimise").font(.system(size: 13, weight: .bold)).foregroundStyle(Sky.accent)
                        .padding(.horizontal, 10).padding(.vertical, 3)
                        .background(Sky.accent.opacity(0.18), in: Capsule()).overlay(Capsule().stroke(Sky.accent, lineWidth: 1))
                        .onTapGesture { mini = true }
                    Spacer()
                }
            }
            .frame(height: 30).frame(maxWidth: .infinity).contentShape(Rectangle()).gesture(dragBar)
            HStack(spacing: 10) {
                HStack(spacing: 2) {
                    if pages > 1 { pageNav } else { Text("Edit").bold().foregroundStyle(Sky.text) }
                }.frame(maxWidth: .infinity, alignment: .leading)
                Button("↶ Undo") { onAction(.undo) }.disabled(!canUndo)
                Button("+ Tile") { onAction(.add) }
                Button("+ Page") { onAction(.addPage) }
                Button("Done") { onAction(.done) }.buttonStyle(.borderedProminent).foregroundStyle(.black)
            }
            .contentShape(Rectangle()).gesture(dragBar)
            if let s = selected {
                HStack {
                    Text(s.inst.label).bold().foregroundStyle(Sky.accent).frame(maxWidth: .infinity, alignment: .leading)
                    Button("Change") { onAction(.change) }
                    Button("Delete") { onAction(.delete) }.foregroundStyle(Sky.strongSink)
                }
                Button("Match size: all tiles on this page") { onAction(.matchSize) }.buttonStyle(.bordered)
                HStack {
                    Text("Background").font(.system(size: 13)).foregroundStyle(Sky.text)
                    Slider(value: Binding(get: { Double(s.bg) }, set: { onAction(.opacity(Float($0))) }), in: 0...1)
                }
            } else {
                Text("Tap a tile to select it, then drag near its top-left corner to move it or near its bottom-right corner to resize it · tiles snap to the grid")
                    .font(.system(size: 12)).foregroundStyle(Sky.dim)
                // copy this page; share all pages with other pilots, or bring in theirs
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 14) {
                        Button("⧉ Duplicate page") { onAction(.duplicatePage) }
                        Button("↗ Share pages") { onAction(.sharePages) }
                        Button("↘ Import pages") { onAction(.importPages) }
                    }
                }
                HStack {
                    Text("All backgrounds").font(.system(size: 13)).foregroundStyle(Sky.text)
                    Slider(value: Binding(get: { Double(all) }, set: { all = Float($0); onAction(.opacityAll(Float($0))) }), in: 0...1)
                }
                HStack {
                    Spacer()
                    Button("Delete page") { onAction(.deletePage) }.foregroundStyle(Sky.strongSink)
                    Button("Reset") { askReset = true }
                }
                .alert("Reset all pages?", isPresented: $askReset) {
                    Button("Reset", role: .destructive) { onAction(.reset) }
                    Button("Cancel", role: .cancel) {}
                } message: {
                    Text("Every page goes back to the standard layout and your own arrangement is lost. (Until you tap Done, ↶ still brings it back.)")
                }
            }
        }
        .font(.system(size: 15))
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Sky.panelSolid.opacity(0.7), in: RoundedRectangle(cornerRadius: 14))
        // in landscape no wider than in portrait, so the tiles beside it stay in view
        .frame(maxWidth: min(UIScreen.main.bounds.width, UIScreen.main.bounds.height))
    }
}

/// "Add tiles" (tick several) or "Show in this tile": grouped, alphabetical in each group, with what each shows,
/// its short name, and ✓ when it's already on this page (or the page it's on), as Android's picker.
struct InstrumentPicker: View {
    let adding: Bool
    let current: String?
    let onPage: Set<String>
    let pageOf: [String: Int]
    /// The ticked ones to add, and the names of those on the page that were unticked (to take off).
    let onPick: ([Inst], Set<String>) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var chosen: [Inst] = []
    @State private var unticked: Set<String> = []

    var body: some View {
        NavigationStack {
            List {
                if adding {
                    Text("Ticked = on this page. Tick more to add them, untick one to take it off.").font(.system(size: 12)).foregroundStyle(Sky.dim)
                }
                ForEach(Pages.shared.groups(), id: \.name) { g in
                    Section {
                        ForEach(Pages.shared.inGroup(g: g), id: \.name) { inst in row(inst) }
                    } header: {
                        Text(g.title.uppercased()).font(.system(size: 12, weight: .bold)).foregroundStyle(Sky.accent)
                    }
                }
            }
            .listStyle(.plain)
            .navigationTitle(adding ? "Add tiles" : "Show in this tile")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                if adding {
                    ToolbarItem(placement: .confirmationAction) {
                        Button(confirmTitle) { onPick(chosen, unticked); dismiss() }.disabled(chosen.isEmpty && unticked.isEmpty)
                    }
                }
            }
        }
        .tint(Sky.accent)
        .preferredColorScheme(Sky.sun ? .light : .dark)
    }

    private var confirmTitle: String {
        if unticked.isEmpty { return chosen.isEmpty ? "Add" : "Add \(chosen.count)" }
        return chosen.isEmpty ? "Remove \(unticked.count)" : "Add \(chosen.count), remove \(unticked.count)"
    }

    private func row(_ inst: Inst) -> some View {
        // ticked: on this page already (unless unticked here), or picked to add
        let here = adding && onPage.contains(inst.name)
        let ticked = chosen.contains { $0.name == inst.name } || (here && !unticked.contains(inst.name))
        return Button {
            if adding {
                if here { if unticked.contains(inst.name) { unticked.remove(inst.name) } else { unticked.insert(inst.name) } }
                else if ticked { chosen.removeAll { $0.name == inst.name } } else { chosen.append(inst) }
            }
            else { onPick([inst], []); dismiss() }
        } label: {
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 4) {
                    if adding { Text(ticked ? "☑" : "☐").font(.system(size: 18)).foregroundStyle(ticked ? Sky.accent : Sky.dim) }
                    Text(inst.title).font(.system(size: 16)).foregroundStyle(Sky.text).frame(maxWidth: .infinity, alignment: .leading)
                    if !onPage.contains(inst.name), let p = pageOf[inst.name] { Text("page \(p)").font(.system(size: 11)).foregroundStyle(Sky.dim) }
                    Text(inst.label).font(.system(size: 11)).foregroundStyle(Sky.dim)
                }
                Text(inst.desc).font(.system(size: 12)).foregroundStyle(Sky.dim)
            }
            .padding(.vertical, 3)
        }
        .listRowBackground(inst.name == current || ticked ? Sky.accent.opacity(0.15) : Color.clear)
    }
}

/// The share sheet (WhatsApp, mail, AirDrop…) for these files, over whatever is on screen.
func presentShare(_ items: [Any]) {
    guard let root = UIApplication.shared.connectedScenes.compactMap({ ($0 as? UIWindowScene)?.keyWindow }).first?.rootViewController else { return }
    var top = root
    while let p = top.presentedViewController { top = p }
    let vc = UIActivityViewController(activityItems: items, applicationActivities: nil)
    vc.popoverPresentationController?.sourceView = top.view
    vc.popoverPresentationController?.sourceRect = CGRect(x: top.view.bounds.midX, y: top.view.bounds.midY, width: 1, height: 1)
    top.present(vc, animated: true)
}
