import SwiftUI
import SkyNavCore

/// Free-floating instrument tiles over the map, in pages, as on Android (the instruments, their values and the
/// layouts are the shared SkyNavCore code, so a layout looks the same on both phones). ◀ ▶ change the page; hold a
/// tile for a second on the ground to edit: drag to move, drag the corner to resize, tap to choose what it shows.
struct InstrumentPagesView: View {
    let data: FlightData
    @ObservedObject private var settings = AppSettings.shared
    @State private var page = 0
    @State private var editing = false
    @State private var selected: Int?
    @State private var picking = false
    @State private var drag: CGSize = .zero
    @State private var resizing = false

    private var pages: [[TileSpec]] { Pages.shared.parse(s: settings.pages) }

    var body: some View {
        GeometryReader { geo in
            let all = pages
            let p = min(page, max(all.count - 1, 0))
            let tiles = all.isEmpty ? [] : all[p]
            ZStack(alignment: .topLeading) {
                Color.clear
                ForEach(Array(tiles.enumerated()), id: \.offset) { i, t in
                    tile(t, index: i, in: geo.size)
                }
                if all.count > 1 && !editing {
                    HStack {
                        arrow("chevron.left") { page = (p - 1 + all.count) % all.count }
                        Spacer()
                        arrow("chevron.right") { page = (p + 1) % all.count }
                    }
                    .frame(width: geo.size.width).offset(y: geo.size.height * 0.45)
                }
                if editing { EditBar(page: p, pageCount: all.count, selected: selected, onAction: { act($0, page: p) }) }
            }
        }
        .sheet(isPresented: $picking) { InstrumentPicker { inst in replaceSelected(with: inst) } }
    }

    // MARK: tiles

    @ViewBuilder private func tile(_ t: TileSpec, index i: Int, in size: CGSize) -> some View {
        let isSel = editing && selected == i
        let shown = t.inst.show(d: data, forecast: nil, tzOffsetMin: Int32(TimeZone.current.secondsFromGMT() / 60))
        let w = CGFloat(t.w) * size.width, h = CGFloat(t.h) * size.height
        let off = isSel && !resizing ? drag : .zero
        let grow = isSel && resizing ? drag : .zero
        VStack(spacing: 0) {
            HStack(alignment: .firstTextBaseline, spacing: 2) {
                Text(shown.value)
                    .font(.system(size: max(h * 0.55, 12), weight: .heavy, design: .rounded))
                    .monospacedDigit().minimumScaleFactor(0.3).lineLimit(1)
                    .foregroundStyle(color(shown))
                if !shown.unit.isEmpty {
                    Text(shown.unit).font(.system(size: max(h * 0.18, 8), weight: .bold)).foregroundStyle(.white.opacity(0.85))
                }
            }
            .shadow(color: .black, radius: 1.2)
            Text(t.inst.label).font(.system(size: max(h * 0.15, 8), weight: .bold)).foregroundStyle(.white.opacity(0.85)).lineLimit(1)
                .shadow(color: .black, radius: 1)
        }
        .frame(width: max(w + grow.width, 30), height: max(h + grow.height, 20))
        .background(Color.black.opacity(Double(t.bg)), in: RoundedRectangle(cornerRadius: 8))
        .overlay(RoundedRectangle(cornerRadius: 8).stroke(isSel ? Color.yellow : (editing ? Color.white.opacity(0.5) : .clear), lineWidth: isSel ? 2 : 1))
        .overlay(alignment: .bottomTrailing) {
            if isSel {
                Circle().fill(Color.yellow).frame(width: 22, height: 22).offset(x: 8, y: 8)
                    .gesture(DragGesture()
                        .onChanged { v in resizing = true; drag = v.translation }
                        .onEnded { v in commit(i, size: size, resize: v.translation) })
            }
        }
        .position(x: CGFloat(t.x) * size.width + w / 2 + off.width, y: CGFloat(t.y) * size.height + h / 2 + off.height)
        .onLongPressGesture(minimumDuration: 1.0) {
            guard data.phase != FlightPhase.flying else { return }   // no editing in flight
            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
            editing = true; selected = i
        }
        .simultaneousGesture(TapGesture().onEnded { selected = i }, including: editing ? .all : .none)
        .simultaneousGesture(DragGesture(minimumDistance: 4)
            .onChanged { v in resizing = false; drag = v.translation }
            .onEnded { v in commit(i, size: size, move: v.translation) }, including: isSel ? .all : .none)
    }

    private func color(_ s: Inst.Shown) -> Color {
        switch s.tone {
        case .vario: return s.vario > 0.2 ? .green : (s.vario < -2.0 ? .cyan : .white)
        case .dim: return .gray
        case .warn: return .orange
        case .climb: return .green
        case .strongSink: return .red
        case .accent: return Color(red: 0.75, green: 0.3, blue: 0.9)
        default: return .white
        }
    }

    private func arrow(_ name: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: name).font(.title3.bold()).foregroundStyle(.white)
                .frame(width: 34, height: 54).background(.black.opacity(0.35), in: RoundedRectangle(cornerRadius: 8))
        }
    }

    // MARK: editing

    private func update(_ f: (inout [[TileSpec]]) -> Void) {
        var all = pages
        f(&all)
        settings.pages = Pages.shared.write(p: all.filter { !$0.isEmpty }.isEmpty ? Pages.shared.standard() : all.filter { !$0.isEmpty })
    }

    private func commit(_ i: Int, size: CGSize, move: CGSize? = nil, resize: CGSize? = nil) {
        let p = min(page, max(pages.count - 1, 0))
        update { all in
            guard p < all.count, i < all[p].count else { return }
            let t = all[p][i]
            if let m = move { all[p][i] = Pages.shared.moved(t: t, dx: Float(m.width / size.width), dy: Float(m.height / size.height)) }
            if let r = resize { all[p][i] = Pages.shared.resized(t: t, dw: Float(r.width / size.width), dh: Float(r.height / size.height)) }
        }
        drag = .zero; resizing = false
    }

    private func replaceSelected(with inst: Inst) {
        let p = min(page, max(pages.count - 1, 0))
        update { all in
            if let i = selected, p < all.count, i < all[p].count { all[p][i] = Pages.shared.withInstrument(t: all[p][i], inst: inst) }
            else if p < all.count { all[p].append(Pages.shared.makeTile(inst: inst)); selected = all[p].count - 1 }
        }
    }

    private func act(_ a: EditBar.Action, page p: Int) {
        switch a {
        case .done: editing = false; selected = nil
        case .change: picking = true
        case .add: selected = nil; picking = true
        case .delete:
            update { all in if let i = selected, p < all.count, i < all[p].count { all[p].remove(at: i) } }
            selected = nil
        case .background:
            update { all in
                if let i = selected, p < all.count, i < all[p].count {
                    let bg = all[p][i].bg
                    all[p][i] = Pages.shared.withBackground(t: all[p][i], bg: bg >= 0.74 ? 0 : bg + 0.25)
                }
            }
        case .newPage:
            update { all in all.append([Pages.shared.makeTile(inst: Inst.vario)]) }
            page = pages.count - 1
        case .deletePage:
            update { all in if all.count > 1, p < all.count { all.remove(at: p) } }
            page = max(0, p - 1)
        case .reset:
            settings.pages = Pages.shared.write(p: Pages.shared.standard()); page = 0; selected = nil
        }
    }
}

private struct EditBar: View {
    enum Action { case done, change, add, delete, background, newPage, deletePage, reset }
    let page: Int
    let pageCount: Int
    let selected: Int?
    let onAction: (Action) -> Void

    var body: some View {
        VStack(spacing: 8) {
            Text("Page \(page + 1) of \(pageCount) – drag a tile, drag its yellow corner to resize").font(.caption.bold())
            HStack {
                Button("Change") { onAction(.change) }.disabled(selected == nil)
                Button("Panel") { onAction(.background) }.disabled(selected == nil)
                Button("Delete", role: .destructive) { onAction(.delete) }.disabled(selected == nil)
                Button("+ Tile") { onAction(.add) }
            }
            HStack {
                Button("+ Page") { onAction(.newPage) }
                Button("Delete page", role: .destructive) { onAction(.deletePage) }.disabled(pageCount < 2)
                Button("Standard") { onAction(.reset) }
                Button("Done") { onAction(.done) }.bold()
            }
        }
        .buttonStyle(.bordered).tint(.white)
        .padding(10).background(.black.opacity(0.8), in: RoundedRectangle(cornerRadius: 14))
        .padding(.top, 120).padding(.horizontal, 8)
        .frame(maxWidth: .infinity)
    }
}

/// The instrument list, grouped as on Android, with what each one shows.
struct InstrumentPicker: View {
    let onPick: (Inst) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                ForEach(Pages.shared.groups(), id: \.name) { g in
                    Section(g.title) {
                        ForEach(Pages.shared.instruments().filter { $0.group == g }, id: \.name) { inst in
                            Button {
                                onPick(inst); dismiss()
                            } label: {
                                VStack(alignment: .leading) {
                                    Text(inst.title).foregroundStyle(.primary)
                                    Text(inst.desc).font(.caption).foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Instrument")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
    }
}
