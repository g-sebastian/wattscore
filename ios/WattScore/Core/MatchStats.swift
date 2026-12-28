import Foundation

/// Siege, Punkte und Schneider einer Paarung, immer aus Sicht "A gegen B".
struct MatchStats {
    private(set) var games = 0
    private(set) var winsA = 0
    private(set) var winsB = 0
    private(set) var draws = 0
    private(set) var pointsA = 0
    private(set) var pointsB = 0
    private(set) var schneiderA = 0
    private(set) var schneiderB = 0

    /// Berücksichtigt nur Spiele, in denen genau diese beiden Teams spielten.
    init(_ entries: [HistoryEntry], _ nameA: String, _ nameB: String) {
        let key = HistoryEntry.pairingKey(nameA, nameB)
        for entry in entries where entry.pairingKey == key {
            games += 1
            pointsA += entry.score(of: nameA)
            pointsB += entry.score(of: nameB)
            if entry.winner == nameA {
                winsA += 1
                schneiderA += entry.isSchneider ? 1 : 0
            } else if entry.winner == nameB {
                winsB += 1
                schneiderB += entry.isSchneider ? 1 : 0
            } else {
                draws += 1
            }
        }
    }

    var wins: String { "\(winsA) : \(winsB)" }

    var percentA: Int {
        winsA + winsB == 0 ? 0 : Int((Double(winsA) * 100 / Double(winsA + winsB)).rounded())
    }

    var percentB: Int { winsA + winsB == 0 ? 0 : 100 - percentA }

    static func gamesText(_ count: Int) -> String { count == 1 ? "1 Spiel" : "\(count) Spiele" }
}

/// Der Text, mit dem ein Ergebnis z. B. per Messenger geteilt wird.
enum ShareText {
    /// - Parameter entries: alle Spiele der Paarung, neuestes zuerst
    static func forPairing(_ entries: [HistoryEntry], _ nameA: String, _ nameB: String, today: GameDay) -> String {
        guard let newest = entries.first else { return "" }
        let day = newest.gameDay
        let dayEntries = entries.filter { $0.gameDay == day }
        var text = "Watten: \(nameA) vs \(nameB)\n\n"
        text += "\(GameDay.label(day, today: today)): \(MatchStats(dayEntries, nameA, nameB).wins)\n"
        // Ältestes Spiel zuerst, so liest sich der Abend von oben nach unten.
        for entry in dayEntries.reversed() {
            text += "• \(entry.score(of: nameA)) : \(entry.score(of: nameB))"
            text += entry.isSchneider ? " (Schneider)\n" : "\n"
        }
        let total = MatchStats(entries, nameA, nameB)
        return text + "\nGesamt: \(total.wins) (\(MatchStats.gamesText(entries.count)))"
    }
}
