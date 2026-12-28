import Foundation

/// Ein Schritt, der rückgängig gemacht werden kann.
struct UndoStep: Codable, Equatable {
    var team: Int                 // 1 oder 2
    var delta: Int                // tatsächlich gutgeschriebene Punkte
    var winAnnouncedBefore: Bool  // Wert von winAnnounced vor dem Schritt
}

/// Ein laufendes Spiel. Die Feldnamen sind dieselben wie in der Android-App.
struct GameSession: Codable, Equatable, Identifiable {
    /// Undo-Verlauf begrenzen, damit er bei langen Abenden nicht endlos wächst.
    static let undoLimit = 50
    private static let maxStoredScore = 99

    var id: String
    var label: String
    var team1Name = "TEAM 1"
    var team2Name = "TEAM 2"
    var score1 = 0
    var score2 = 0
    var moves1: [String] = []   // neuester Eintrag zuerst, z. B. ["+5", "-2"]
    var moves2: [String] = []
    /// Ob der Gewinner-Dialog für den aktuellen Stand schon gezeigt wurde.
    var winAnnounced = false
    /// Neuester Schritt zuletzt.
    var undoSteps: [UndoStep] = []

    init(id: String = UUID().uuidString, label: String) {
        self.id = id
        self.label = label
    }

    func name(of team: Int) -> String { team == 1 ? team1Name : team2Name }
    func score(of team: Int) -> Int { team == 1 ? score1 : score2 }
    func moves(of team: Int) -> [String] { team == 1 ? moves1 : moves2 }

    func isOver(_ target: Int) -> Bool { score1 >= target || score2 >= target }

    /// Name des führenden Teams oder "Unentschieden".
    var leader: String {
        HistoryEntry.winner(team1Name, score1, team2Name, score2)
    }

    var scoreLine: String { "\(team1Name)  \(score1) : \(score2)  \(team2Name)" }

    /// Schreibt Punkte gut oder zieht sie ab, nie unter 0. Das Ziel darf
    /// überschritten werden (13 + 4 = 17). Danach zählen Pluspunkte erst wieder,
    /// wenn der Stand unter das Ziel fällt.
    /// - Returns: die tatsächliche Differenz; 0, wenn sich nichts geändert hat
    @discardableResult
    mutating func addPoints(_ points: Int, to team: Int, target: Int) -> Int {
        if points > 0 && isOver(target) { return 0 }
        let before = score(of: team)
        let after = max(0, before + points)
        let delta = after - before
        if delta == 0 { return 0 }

        // Vor dem Schritt noch nicht entschieden? Dann ist auch kein Sieg
        // gemeldet. Wichtig, wenn zwischendurch das Spielziel geändert wurde.
        if !isOver(target) { winAnnounced = false }
        undoSteps.append(UndoStep(team: team, delta: delta, winAnnouncedBefore: winAnnounced))
        if undoSteps.count > GameSession.undoLimit {
            undoSteps.removeFirst(undoSteps.count - GameSession.undoLimit)
        }

        let entry = (delta > 0 ? "+" : "") + String(delta)
        if team == 1 {
            score1 = after
            moves1.insert(entry, at: 0)
        } else {
            score2 = after
            moves2.insert(entry, at: 0)
        }
        if !isOver(target) { winAnnounced = false }
        return delta
    }

    var canUndo: Bool { !undoSteps.isEmpty }
    /// Der Schritt, den undo() als nächstes zurücknimmt.
    var nextUndo: UndoStep? { undoSteps.last }

    @discardableResult
    mutating func undo() -> Bool {
        guard let step = undoSteps.popLast() else { return false }
        if step.team == 1 {
            score1 -= step.delta
            if !moves1.isEmpty { moves1.removeFirst() }
        } else {
            score2 -= step.delta
            if !moves2.isEmpty { moves2.removeFirst() }
        }
        winAnnounced = step.winAnnouncedBefore
        return true
    }

    /// Übernimmt Punkte, Protokoll und Undo-Verlauf, nicht aber die Namen.
    mutating func restoreScores(from other: GameSession) {
        score1 = other.score1
        score2 = other.score2
        moves1 = other.moves1
        moves2 = other.moves2
        undoSteps = other.undoSteps
        winAnnounced = other.winAnnounced
    }

    mutating func resetScores() {
        restoreScores(from: GameSession(label: label))
    }
}

extension GameSession: JSONReadable {
    /// Fehlende Felder werden aufgefüllt und Werte auf den gültigen Bereich gestutzt.
    init(json: JSONFields) throws {
        let id = try json.string("id") ?? ""
        let label = try json.string("label") ?? ""
        self.init(id: id.trimmed.isEmpty ? UUID().uuidString : id,
                  label: label.trimmed.isEmpty ? "Spiel" : label)
        let name1 = HistoryEntry.cleanName(try json.string("team1Name"))
        let name2 = HistoryEntry.cleanName(try json.string("team2Name"))
        if !name1.isEmpty { team1Name = name1 }
        if !name2.isEmpty { team2Name = name2 }
        score1 = min(GameSession.maxStoredScore, max(0, try json.int("score1")))
        score2 = min(GameSession.maxStoredScore, max(0, try json.int("score2")))
        moves1 = try json.strings("moves1")
        moves2 = try json.strings("moves2")
        winAnnounced = try json.bool("winAnnounced")
        undoSteps = try json.objects("undoSteps").map {
            UndoStep(team: try $0.int("team"), delta: try $0.int("delta"),
                     winAnnouncedBefore: try $0.bool("winAnnouncedBefore"))
        }.filter { $0.team == 1 || $0.team == 2 }
    }
}
