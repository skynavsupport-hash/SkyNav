import SwiftUI

/// Help (Android's HelpScreen): the same topics, folded, with a search box; from help.json (ios/make-help.py copies
/// them from the Android app).
struct HelpView: View {
    struct Topic: Decodable { let title: String; let summary: String; let lines: [String] }
    @State private var open = ""
    @State private var q = ""
    private let topics: [Topic] = {
        guard let u = Bundle.main.url(forResource: "help", withExtension: "json"), let d = try? Data(contentsOf: u) else { return [] }
        return (try? JSONDecoder().decode([Topic].self, from: d)) ?? []
    }()

    var body: some View {
        let words = q.lowercased().split(separator: " ").map(String.init)
        let shown = topics.filter { t in words.isEmpty || words.allSatisfy { w in (t.title + " " + t.summary + " " + t.lines.joined(separator: " ")).lowercased().contains(w) } }
        ScrollView {
            VStack(spacing: 8) {
                HStack {
                    Image(systemName: "magnifyingglass").foregroundStyle(Sky.dim)
                    TextField("Search help", text: $q).foregroundStyle(Sky.text).autocorrectionDisabled()
                }
                .padding(.horizontal, 12).frame(height: 44)
                .overlay(RoundedRectangle(cornerRadius: 6).stroke(Sky.dim.opacity(0.6), lineWidth: 1))
                if shown.isEmpty { Text("Nothing found for \"\(q)\".").foregroundStyle(Sky.dim) }
                ForEach(shown, id: \.title) { t in
                    SettingsFold(title: t.title, summary: t.summary, open: Binding(get: { words.isEmpty ? open : t.title }, set: { open = $0 }), id: t.title) {
                        ForEach(Array(t.lines.enumerated()), id: \.offset) { _, l in
                            if l.hasPrefix("• ") {
                                HStack(alignment: .top, spacing: 6) { Text("•"); Text(String(l.dropFirst(2))) }
                                    .font(.system(size: 14)).foregroundStyle(Sky.text).fixedSize(horizontal: false, vertical: true)
                            } else if l == l.uppercased() && l.count < 40 {
                                Text(l).font(.system(size: 13, weight: .bold)).foregroundStyle(Sky.accent)
                            } else {
                                Text(l).font(.system(size: 14)).foregroundStyle(Sky.text).fixedSize(horizontal: false, vertical: true)
                            }
                        }
                    }
                }
                Link("Full guide on skynav.co.in", destination: URL(string: "https://skynav.co.in/guide")!).padding(.top, 8)
            }
            .padding(12)
        }
        .background(Sky.bg.ignoresSafeArea())
        .navigationTitle("Help")
        .preferredColorScheme(Sky.sun ? .light : .dark).tint(Sky.accent)
    }
}
