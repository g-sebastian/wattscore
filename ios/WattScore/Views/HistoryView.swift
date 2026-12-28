import SwiftUI
import UniformTypeIdentifiers

private struct SmallButton: View {
    let title: String
    var destructive = false

    var body: some View {
        Text(title)
            .font(13, .bold)
            .foregroundColor(destructive ? .danger : Color(hex: 0xDDDDDD))
            .padding(.horizontal, 12)
            .frame(minHeight: 44)
    }
}

private struct HistoryPage<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) { content }
                .padding(.horizontal, 12)
                .padding(.top, 4)
                .padding(.bottom, 80) // Platz für die Rückgängig-Leiste
        }
        .background(Color.background.ignoresSafeArea())
        .navigationTitle("SPIELHISTORIE")
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(Color.background, for: .navigationBar)
        .dynamicTypeSize(...DynamicTypeSize.accessibility2)
    }
}

/// Alle Paarungen im Überblick.
struct HistoryView: View {
    @EnvironmentObject private var model: AppModel
    @State private var importing = false
    @State private var exportFile: ExportFile?

    private struct ExportFile: Identifiable {
        let url: URL
        var id: URL { url }
    }

    var body: some View {
        HistoryPage {
            HStack(spacing: 6) {
                Spacer(minLength: 0)
                Button { importing = true } label: { SmallButton(title: "Import") }
                    .fileImporter(isPresented: $importing, allowedContentTypes: [.json, .plainText, .data]) {
                        model.importFile($0)
                    }
                if !model.history.isEmpty {
                    Button { export() } label: { SmallButton(title: "Export") }
                    Button { model.alert = .clearHistory(count: model.history.count) } label: {
                        SmallButton(title: "Alles löschen", destructive: true)
                    }
                }
            }
            .buttonStyle(FlatButtonStyle(radius: 8))
            .padding(.bottom, 10)

            if model.history.isEmpty {
                Text("Noch keine Spiele gespeichert.")
                    .font(16)
                    .foregroundColor(Color(hex: 0xAAAAAA))
                    .frame(maxWidth: .infinity)
                    .padding(.top, 80)
            } else {
                Hint("Tippen = Paarung öffnen   |   Export/Import = gesamte Historie")
                ForEach(model.pairings, id: \.key) { pairing in
                    Button { model.path.append(.pairing(pairing.key)) } label: {
                        PairingCard(pairing: pairing.key, entries: pairing.entries)
                    }
                    .buttonStyle(.plain)
                    .padding(.bottom, 12)
                }
            }
        }
        .sheet(item: $exportFile) { ShareSheet(url: $0.url).presentationDetents([.medium, .large]) }
    }

    private func export() {
        do {
            exportFile = ExportFile(url: try HistoryExport(history: model.history).write())
        } catch {
            model.show("Export fehlgeschlagen.")
        }
    }
}

private struct ShareSheet: UIViewControllerRepresentable {
    let url: URL

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: [url], applicationActivities: nil)
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

private struct Hint: View {
    let text: String

    init(_ text: String) { self.text = text }

    var body: some View {
        Text(text)
            .font(13)
            .foregroundColor(.hint)
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity)
            .padding(.bottom, 8)
    }
}

private struct PairingCard: View {
    let pairing: String
    let entries: [HistoryEntry]

    var body: some View {
        let names = HistoryEntry.names(ofPairing: pairing)
        let stats = MatchStats(entries, names.0, names.1)
        VStack(alignment: .leading, spacing: 5) {
            Text("\(names.0) vs \(names.1)").font(18, .bold)
            HStack {
                Text(stats.wins).font(28, .bold, .monospaced)
                Spacer()
                Text(MatchStats.gamesText(stats.games)).font(15, .bold).foregroundColor(Color(hex: 0xDDDDDD))
            }
            Text("Punkte gesamt  \(stats.pointsA) : \(stats.pointsB)")
                .font(15).foregroundColor(Color(hex: 0xE0E0E0))
            Text("Siegquote  \(stats.percentA)% : \(stats.percentB)%" + (stats.draws > 0 ? "   |   X \(stats.draws)" : ""))
                .font(14).foregroundColor(Color(hex: 0xBBBBBB))
            if let date = entries.first?.date, !date.isEmpty {
                Text("Zuletzt gespielt: \(date)").font(13).foregroundColor(Color(hex: 0xA8A8A8))
            }
        }
        .foregroundColor(.white)
        .multilineTextAlignment(.leading)
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .card()
        .contentShape(Rectangle())
    }
}

/// Alle Spiele einer Paarung, nach Tagen gruppiert.
struct PairingView: View {
    @EnvironmentObject private var model: AppModel
    let pairing: String

    /// Eine Zeile des Zeitstrahls, mit Tageszeile, wenn ein neuer Tag beginnt.
    private struct Row {
        let entry: HistoryEntry
        let header: (day: String, wins: String)?
    }

    var body: some View {
        let entries = model.entries(ofPairing: pairing)
        let names = HistoryEntry.names(ofPairing: pairing)
        let rows = rows(entries, names)
        HistoryPage {
            Text("\(names.0) vs \(names.1)").font(18, .bold).tracking(1.4).foregroundColor(.white)
            HStack(spacing: 6) {
                Spacer(minLength: 0)
                ShareLink(item: ShareText.forPairing(entries, names.0, names.1, today: model.today)) {
                    SmallButton(title: "Ergebnis teilen")
                }
                Button { model.alert = .deletePairing(pairing) } label: {
                    SmallButton(title: "Gruppe löschen", destructive: true)
                }
            }
            .buttonStyle(FlatButtonStyle(radius: 8))
            .padding(.vertical, 8)
            Hint("Lang drücken auf ein Spiel = löschen")
            summary(MatchStats(entries, names.0, names.1), names)

            ForEach(Array(rows.enumerated()), id: \.offset) { index, row in
                if let header = row.header {
                    dayHeader(header.day, header.wins, first: index == 0)
                }
                entryRow(row.entry, newest: index == 0, oldest: index == rows.count - 1)
            }
        }
    }

    private func rows(_ entries: [HistoryEntry], _ names: (String, String)) -> [Row] {
        let days = entries.map(\.gameDay)
        let groups = Dictionary(grouping: entries.indices, by: { days[$0] })
        return entries.indices.map { index in
            guard index == 0 || days[index] != days[index - 1] else {
                return Row(entry: entries[index], header: nil)
            }
            let dayEntries = (groups[days[index]] ?? []).map { entries[$0] }
            return Row(entry: entries[index], header: (GameDay.label(days[index], today: model.today),
                                                       MatchStats(dayEntries, names.0, names.1).wins))
        }
    }

    private func summary(_ stats: MatchStats, _ names: (String, String)) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            Text("\(names.0)  \(stats.winsA):\(stats.winsB)  \(names.1)")
                .font(20, .bold, .monospaced)
                .foregroundColor(.lightGold)
            Text("\(MatchStats.gamesText(stats.games))   |   \(stats.percentA)% : \(stats.percentB)%   |   Punkte \(stats.pointsA) : \(stats.pointsB)")
            if stats.schneiderA + stats.schneiderB > 0 {
                Text("Schneider  \(stats.schneiderA) : \(stats.schneiderB)")
            }
            if stats.draws > 0 { Text("Unentschieden: \(stats.draws)") }
        }
        .font(14)
        .foregroundColor(Color(hex: 0xFFE8AE))
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(fill: Color(hex: 0x120E00), border: .gold, width: 1.5)
        .padding(.bottom, 6)
    }

    private func dayHeader(_ day: String, _ wins: String, first: Bool) -> some View {
        HStack {
            Text(day).font(15, .bold).foregroundColor(Color(hex: 0xDDDDDD))
            Spacer()
            Text(wins).font(17, .bold, .monospaced).foregroundColor(.lightGold)
        }
        .padding(.vertical, 8)
        .padding(.leading, 22)
        .padding(.trailing, 4)
        .background(alignment: .leading) {
            // Der Zeitstrahl läuft auch neben der Tageszeile weiter.
            if !first { timeline }
        }
    }

    private var timeline: some View {
        Rectangle().fill(Color(hex: 0x444444)).frame(width: 2).padding(.leading, 5)
    }

    private func entryRow(_ entry: HistoryEntry, newest: Bool, oldest: Bool) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            // Bei nur einem Spiel gibt es keine Reihenfolge zu erklären.
            if newest != oldest {
                Text(newest ? "NEUESTES SPIEL" : "ÄLTESTES SPIEL")
                    .font(11, .bold).tracking(1.3)
                    .foregroundColor(newest ? .gold : .hint)
            }
            Text(entry.scoreLine).font(18, .bold, .monospaced).foregroundColor(.white)
            Text((entry.winner == HistoryEntry.draw ? entry.winner : "Gewinner: \(entry.winner)")
                 + (entry.isSchneider ? "  ·  Schneider" : ""))
                .font(14).foregroundColor(.gold)
            Text(entry.date + (entry.sessionLabel.isEmpty ? "" : "   |   \(entry.sessionLabel)"))
                .font(13).foregroundColor(Color(hex: 0xA8A8A8))
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .card()
        .contentShape(.contextMenuPreview, RoundedRectangle(cornerRadius: 18, style: .continuous))
        .contextMenu {
            Button("Löschen", role: .destructive) { model.alert = .deleteEntry(entry) }
        }
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("entry")
        .padding(.leading, 22)
        .padding(.bottom, 8)
        .background(alignment: .topLeading) { marker(newest: newest, oldest: oldest) }
    }

    /// Goldener Punkt = neuestes Spiel, von dort läuft die Linie zu den älteren.
    private func marker(newest: Bool, oldest: Bool) -> some View {
        let size: CGFloat = newest ? 12 : 8
        return ZStack(alignment: .topLeading) {
            if !(newest && oldest) {
                timeline
                    .frame(maxHeight: oldest ? 22 : .infinity)
                    .padding(.top, newest ? 22 : 0)
            }
            Circle().fill(newest ? Color.gold : Color(hex: 0x777777))
                .frame(width: size, height: size)
                .offset(x: 6 - size / 2, y: 22 - size / 2)
        }
        .accessibilityHidden(true)
    }
}
