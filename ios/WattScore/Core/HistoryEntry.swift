import Foundation

/// Ein beendetes Spiel. Die Feldnamen sind dieselben wie in der Android-App,
/// damit sich die Historie zwischen beiden austauschen lässt.
struct HistoryEntry: Codable, Equatable {
    static let draw = "Unentschieden"

    var date: String
    var team1Name: String
    var team2Name: String
    var score1: Int
    var score2: Int
    var winner: String
    var sessionLabel: String
    /// Spielziel zum Zeitpunkt des Spiels; 0 bei Spielen aus älteren Versionen.
    var target = 0

    static func winner(_ team1: String, _ score1: Int, _ team2: String, _ score2: Int) -> String {
        score1 > score2 ? team1 : score2 > score1 ? team2 : draw
    }

    /// "|" trennt im Paarungsschlüssel die Teams und darf in Namen nicht vorkommen.
    static func cleanName(_ raw: String?) -> String {
        (raw ?? "").replacingOccurrences(of: "|", with: "").trimmed
    }

    static func format(_ date: Date) -> String {
        let c = Calendar(identifier: .gregorian)
            .dateComponents([.year, .month, .day, .hour, .minute], from: date)
        return String(format: "%02d.%02d.%02d  %02d:%02d",
                      c.day!, c.month!, c.year! % 100, c.hour!, c.minute!)
    }

    // MARK: Paarung

    /// Gleicher Schlüssel für "A gegen B" und "B gegen A".
    static func pairingKey(_ a: String, _ b: String) -> String {
        b.utf16.lexicographicallyPrecedes(a.utf16) ? "\(b)|\(a)" : "\(a)|\(b)"
    }

    static func names(ofPairing key: String) -> (String, String) {
        let parts = key.split(separator: "|", maxSplits: 1, omittingEmptySubsequences: false)
        return (String(parts[0]), parts.count > 1 ? String(parts[1]) : "")
    }

    var pairingKey: String { HistoryEntry.pairingKey(team1Name, team2Name) }

    /// Erkennt dasselbe Spiel wieder, z. B. beim zweiten Import einer Datei.
    var gameKey: String {
        [date, team1Name, team2Name, String(score1), String(score2), sessionLabel].joined(separator: "|")
    }

    func score(of team: String) -> Int { team1Name == team ? score1 : score2 }

    var scoreLine: String { "\(team1Name)  \(score1) : \(score2)  \(team2Name)" }

    /// Schneider: das Spiel ging bis zum Ziel und der Verlierer blieb bei 0.
    var isSchneider: Bool {
        let goal = target > 0 ? target : Storage.defaultTarget
        return min(score1, score2) == 0 && max(score1, score2) >= goal
    }

    // MARK: Datum

    /// Der Spieltag oder nil, wenn das Datum nicht lesbar ist.
    var gameDay: GameDay? { minutes.map(GameDay.init(minutes:)) }

    /// Minuten seit 1970. Liest "05.12.26  20:00" und das alte "05.12.2026  20:00".
    var minutes: Int? {
        var numbers: [Int] = []
        var digits = 0
        for scalar in date.unicodeScalars {
            if let value = Int(String(scalar)), scalar.isASCII {
                if digits == 0 { numbers.append(0) }
                digits += 1
                if digits > 4 { return nil }
                numbers[numbers.count - 1] = numbers[numbers.count - 1] * 10 + value
            } else {
                digits = 0
            }
        }
        guard numbers.count == 5 else { return nil }
        let year = numbers[2] < 100 ? 2000 + numbers[2] : numbers[2]
        guard (1...31).contains(numbers[0]), (1...12).contains(numbers[1]),
              (0...23).contains(numbers[3]), (0...59).contains(numbers[4]) else { return nil }
        return GameDay.dayNumber(year: year, month: numbers[1], day: numbers[0]) * 1440
            + numbers[3] * 60 + numbers[4]
    }

    /// Neuestes Spiel zuerst. Spiele aus derselben Minute behalten ihre
    /// Reihenfolge, Einträge ohne lesbares Datum landen am Ende.
    static func sortedNewestFirst(_ entries: [HistoryEntry]) -> [HistoryEntry] {
        entries.enumerated()
            .map { (index: $0.offset, time: $0.element.minutes ?? Int.min, entry: $0.element) }
            .sorted { $0.time != $1.time ? $0.time > $1.time : $0.index < $1.index }
            .map(\.entry)
    }
}

extension HistoryEntry {
    init(session: GameSession, target: Int, date: Date) {
        self.init(date: HistoryEntry.format(date), team1Name: session.team1Name,
                  team2Name: session.team2Name, score1: session.score1, score2: session.score2,
                  winner: session.leader, sessionLabel: session.label, target: target)
    }
}

extension HistoryEntry: JSONReadable {
    init(json: JSONFields) throws {
        let name1 = HistoryEntry.cleanName(try json.string("team1Name"))
        let name2 = HistoryEntry.cleanName(try json.string("team2Name"))
        // Ohne beide Namen lässt sich das Spiel keiner Paarung zuordnen.
        guard !name1.isEmpty, !name2.isEmpty else { throw JSONFields.Damaged() }
        let score1 = try json.int("score1")
        let score2 = try json.int("score2")
        guard score1 >= 0, score2 >= 0 else { throw JSONFields.Damaged() }
        let winner = HistoryEntry.cleanName(try json.string("winner"))
        self.init(date: try json.string("date") ?? "", team1Name: name1, team2Name: name2,
                  score1: score1, score2: score2,
                  winner: winner.isEmpty ? HistoryEntry.winner(name1, score1, name2, score2) : winner,
                  sessionLabel: try json.string("sessionLabel") ?? "", target: try json.int("target"))
    }
}
