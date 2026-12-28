import SwiftUI

/// Kurze Meldung unten mit der Möglichkeit, die Aktion zurückzunehmen.
struct UndoBar: Identifiable {
    let id = UUID()
    let text: String
    let action: String
    let perform: () -> Void
}

/// Die Rückfragen der App. Es ist immer höchstens eine offen.
enum AppAlert {
    case win(GameSession)
    case finish(GameSession, target: Int)
    case deleteSession(GameSession, title: String)
    case deleteEntry(HistoryEntry)
    case deletePairing(String)
    case clearHistory(count: Int)
    case importHistory(HistoryImport, new: Int)

    var title: String {
        switch self {
        case .win(let session):
            return session.leader == HistoryEntry.draw ? session.leader : "\(session.leader) gewinnt!"
        case .finish: return "Spiel beenden?"
        case .deleteSession: return "Spiel löschen?"
        case .deleteEntry: return "Eintrag löschen?"
        case .deletePairing: return "Gruppe löschen?"
        case .clearHistory: return "Historie löschen?"
        case .importHistory: return "Historie importieren"
        }
    }

    var message: String {
        switch self {
        case .win(let session):
            return "\(session.scoreLine)\n\nSpiel speichern und neu beginnen?"
        case .finish(let session, let target):
            if session.isOver(target) { return session.scoreLine }
            let result = session.leader == HistoryEntry.draw
                ? "Das Spiel zählt als unentschieden."
                : "\(session.leader) führt und zählt als Sieger."
            return "\(session.scoreLine)\n\nNoch kein Team hat \(target) Punkte. \(result)"
        case .deleteSession(let session, let title):
            return "\"\(title)\" (\(session.score1) : \(session.score2)) wird entfernt."
        case .deleteEntry(let entry):
            return "\(entry.scoreLine)\n\(entry.date)"
        case .deletePairing(let key):
            let names = HistoryEntry.names(ofPairing: key)
            return "Alle Einträge für \(names.0) vs \(names.1) werden gelöscht."
        case .clearHistory(let count):
            return "Alle \(count) Einträge werden gelöscht."
        case .importHistory(let file, let new):
            var text = "\(MatchStats.gamesText(file.valid.count)) in der Datei, davon \(new) neu."
            if new < file.valid.count {
                text += "\nSchon vorhandene Spiele werden beim Hinzufügen übersprungen."
            }
            if file.skipped > 0 { text += "\nUnlesbar und ausgelassen: \(file.skipped)" }
            return text + "\n\n\"Ersetzen\" löscht die bisherige Historie."
        }
    }
}

enum Route: Hashable {
    case history
    case pairing(String)
}

struct TeamRename: Identifiable {
    let sessionID: String
    let team: Int
    let name: String
    let suggestions: [String]
    var id: String { "\(sessionID)-\(team)" }
}

/// Letzte Punkteänderung, nur für die Animation der Zahl.
struct ScoreChange: Equatable {
    let id = UUID()
    let team: Int
    let positive: Bool
}

@MainActor
final class AppModel: ObservableObject {
    /// Oberflächentests laufen auf langsamen Rechnern und brauchen mehr Zeit.
    static var messageTimeFactor = 1.0
    private static let undoBarSeconds = 8.0
    private static let toastSeconds = 3.0
    /// So lange bleibt der Bildschirm nach der letzten Eingabe an.
    private static let keepAwakeSeconds = 600.0
    private static let maxSuggestions = 8
    /// Damit der Punktestand hinter dem Namen immer lesbar bleibt.
    private static let maxNameInUndo = 14

    @Published private(set) var sessions: [GameSession]
    @Published private(set) var currentIndex: Int
    @Published private(set) var target: Int
    @Published private(set) var history: [HistoryEntry]
    @Published private(set) var undoBar: UndoBar?
    @Published private(set) var toast: String?
    @Published private(set) var lastChange: ScoreChange?
    @Published private(set) var today = GameDay.today()
    @Published var alert: AppAlert?
    @Published var teamRename: TeamRename?
    @Published var sessionRename: GameSession?
    @Published var path: [Route] = [] {
        didSet {
            guard path.isEmpty != oldValue.isEmpty else { return }
            dismissMessages()
            if path.isEmpty { checkWin(after: 0.6) }
        }
    }

    private let storage: Storage
    private let now: () -> Date
    private var undoBarTimer: Task<Void, Never>?
    private var toastTimer: Task<Void, Never>?
    private var sleepTimer: Task<Void, Never>?

    init(storage: Storage = Storage(), now: @escaping () -> Date = Date.init) {
        self.storage = storage
        self.now = now
        var loaded = storage.loadSessions()
        if loaded.isEmpty { loaded = [GameSession(label: "Spiel 1")] }
        let index = storage.loadSessionIndex()
        sessions = loaded
        currentIndex = loaded.indices.contains(index) ? index : 0
        target = storage.loadTarget()
        history = storage.loadHistory()
        today = GameDay.today(now())
    }

    var current: GameSession { sessions[currentIndex] }

    // MARK: App-Zustand

    func resume() {
        today = GameDay.today(now())
        keepAwake()
        checkWin()
    }

    func pause() {
        sleepTimer?.cancel()
        dismissMessages()
        saveSessions()
    }

    /// Hält den Bildschirm an, solange gespielt wird, aber nicht endlos.
    func keepAwake() {
        UIApplication.shared.isIdleTimerDisabled = true
        sleepTimer?.cancel()
        sleepTimer = after(AppModel.keepAwakeSeconds) { _ in
            UIApplication.shared.isIdleTimerDisabled = false
        }
    }

    private func after(_ seconds: Double, _ action: @escaping (AppModel) -> Void) -> Task<Void, Never> {
        Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(seconds * 1_000_000_000))
            if !Task.isCancelled, let self { action(self) }
        }
    }

    private func saveSessions() {
        storage.saveSessions(sessions, index: currentIndex)
    }

    private func update(_ id: String, _ change: (inout GameSession) -> Void) {
        guard let index = sessions.firstIndex(where: { $0.id == id }) else { return }
        change(&sessions[index])
        saveSessions()
    }

    // MARK: Meldungen

    func show(_ text: String) {
        toast = text
        UIAccessibility.post(notification: .announcement, argument: text)
        toastTimer?.cancel()
        toastTimer = after(AppModel.toastSeconds * AppModel.messageTimeFactor) { $0.toast = nil }
    }

    private func showUndoBar(_ text: String, action: String = "Rückgängig", _ perform: @escaping () -> Void) {
        toast = nil
        undoBar = UndoBar(text: text, action: action, perform: perform)
        UIAccessibility.post(notification: .announcement, argument: "\(text). \(action) möglich.")
        undoBarTimer?.cancel()
        undoBarTimer = after(AppModel.undoBarSeconds * AppModel.messageTimeFactor) { $0.undoBar = nil }
    }

    /// Eine schon überholte Leiste darf nichts mehr tun.
    func perform(_ bar: UndoBar) {
        guard undoBar?.id == bar.id else { return }
        undoBar = nil
        bar.perform()
        checkWin()
    }

    private func dismissMessages() {
        undoBar = nil
        toast = nil
    }

    // MARK: Punkte

    func addPoints(_ points: Int, to team: Int) {
        keepAwake()
        var delta = 0
        update(current.id) { delta = $0.addPoints(points, to: team, target: target) }
        if delta == 0 {
            show(points > 0 ? "Das Spiel ist schon entschieden." : "Punktestand ist bereits 0.")
            return
        }
        dismissMessages()
        lastChange = ScoreChange(team: team, positive: delta > 0)
        UIImpactFeedbackGenerator(style: delta > 0 ? .light : .medium).impactOccurred()
        checkWin()
    }

    func performUndo() {
        let before = current
        guard before.canUndo else { return }
        keepAwake()
        dismissMessages()
        update(before.id) { $0.undo() }
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        showUndoBar(undoChange(of: before), action: "Wiederherstellen") { [weak self] in
            guard let self else { return }
            self.update(before.id) {
                $0.restoreScores(from: before)
                // Das Spielziel kann inzwischen höher sein.
                $0.winAnnounced = $0.winAnnounced && $0.isOver(self.target)
            }
        }
    }

    /// Sagt vorab, was Rückgängig ändern würde, ohne etwas zu ändern.
    func previewUndo() {
        guard current.canUndo else { return }
        show("Rückgängig ändert " + undoChange(of: current))
    }

    /// Welches Team Rückgängig trifft, mit Punktestand vorher und nachher.
    private func undoChange(of session: GameSession) -> String {
        guard let step = session.nextUndo else { return "" }
        let score = session.score(of: step.team)
        let name = AppModel.shorten(session.name(of: step.team), AppModel.maxNameInUndo)
        return "\(name): \(score) → \(score - step.delta)"
    }

    /// Für VoiceOver.
    var undoDescription: String {
        guard let step = current.nextUndo else { return "Letzte Eingabe rückgängig machen" }
        let score = current.score(of: step.team)
        return "Rückgängig machen: \(current.name(of: step.team)) von \(score) auf \(score - step.delta)"
    }

    /// Ohne Rückfrage, dafür lässt es sich zurücknehmen.
    func resetPoints() {
        let before = current
        update(before.id) { $0.resetScores() }
        showUndoBar("Punkte zurückgesetzt") { [weak self] in
            self?.update(before.id) { $0.restoreScores(from: before) }
        }
    }

    func setTarget(_ newTarget: Int) {
        target = newTarget
        storage.saveTarget(newTarget)
        // Ein bei 11 beendetes Spiel läuft mit Ziel 15 wieder weiter.
        for index in sessions.indices where !sessions[index].isOver(newTarget) {
            sessions[index].winAnnounced = false
        }
        saveSessions()
        // Verzögert, weil sich das Menü erst noch schließt.
        checkWin(after: 0.6)
    }

    // MARK: Spielende

    private func checkWin(after seconds: Double) {
        _ = after(seconds) { $0.checkWin() }
    }

    /// Zeigt den Gewinner-Dialog, einmal pro erreichtem Sieg.
    func checkWin() {
        guard path.isEmpty, alert == nil, teamRename == nil, sessionRename == nil,
              current.isOver(target), !current.winAnnounced else { return }
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        alert = .win(current)
    }

    func keepWonGame(_ session: GameSession) {
        update(session.id) { $0.winAnnounced = true }
    }

    func finishGame() {
        if current.score1 == 0 && current.score2 == 0 {
            show("Noch keine Punkte, nichts zu speichern.")
        } else {
            alert = .finish(current, target: target)
        }
    }

    func saveAndReset(_ session: GameSession) {
        let entry = HistoryEntry(session: session, target: target, date: now())
        today = GameDay.today(now())
        history.insert(entry, at: 0)
        storage.saveHistory(history)
        update(session.id) { $0.resetScores() }
        showUndoBar("Gespeichert: \(entry.score1) : \(entry.score2)") { [weak self] in
            guard let self else { return }
            if let index = self.history.firstIndex(of: entry) {
                self.history.remove(at: index)
                self.storage.saveHistory(self.history)
            }
            self.update(session.id) {
                $0.restoreScores(from: session)
                // Der Dialog soll nach dem Zurückholen nicht sofort wieder aufgehen.
                $0.winAnnounced = session.isOver(self.target)
            }
        }
    }

    // MARK: Spiele in Tabs

    func select(_ index: Int) {
        guard sessions.indices.contains(index) else { return }
        keepAwake()
        dismissMessages()
        currentIndex = index
        saveSessions()
        checkWin()
    }

    /// Vergibt die nächste freie Nummer, auch wenn zwischendurch gelöscht wurde.
    func addSession() {
        let highest = sessions.compactMap { session in
            session.label.hasPrefix("Spiel ") ? Int(session.label.dropFirst(6).trimmingCharacters(in: .whitespaces)) : nil
        }.max() ?? 0
        sessions.append(GameSession(label: "Spiel \(highest + 1)"))
        select(sessions.count - 1)
    }

    func askToDelete(_ session: GameSession) {
        if sessions.count <= 1 {
            show("Mindestens ein Spiel muss offen bleiben.")
        } else {
            alert = .deleteSession(session, title: title(of: session))
        }
    }

    func delete(_ session: GameSession) {
        guard sessions.count > 1, let index = sessions.firstIndex(where: { $0.id == session.id }) else { return }
        // Das aktive Spiel merken: seine Nummer verschiebt sich, wenn ein Tab
        // links davon verschwindet. Sonst landen Punkte im falschen Spiel.
        let activeID = current.id
        let removed = sessions[index]
        currentIndex = 0
        sessions.remove(at: index)
        select(sessions.firstIndex { $0.id == activeID } ?? min(index, sessions.count - 1))
        showUndoBar("\"\(title(of: removed))\" gelöscht") { [weak self] in
            guard let self else { return }
            self.sessions.insert(removed, at: min(index, self.sessions.count))
            self.currentIndex = self.sessions.firstIndex { $0.id == activeID } ?? 0
            self.saveSessions()
        }
    }

    func rename(_ session: GameSession, to raw: String) {
        let name = HistoryEntry.cleanName(raw)
        if !name.isEmpty { update(session.id) { $0.label = name } }
    }

    /// Ein selbst vergebener Spielname geht vor, sonst stehen die Teams im Tab.
    func title(of session: GameSession) -> String {
        let defaultLabel = session.label.range(of: "^Spiel( [0-9]+)?$", options: .regularExpression) != nil
        let defaultNames = session.team1Name == "TEAM 1" && session.team2Name == "TEAM 2"
        if !defaultLabel || defaultNames { return AppModel.shorten(session.label, 22) }
        return AppModel.shorten(session.team1Name, 10) + " - " + AppModel.shorten(session.team2Name, 10)
    }

    static func shorten(_ name: String, _ max: Int) -> String {
        name.count <= max ? name : String(name.prefix(max)).trimmed + "…"
    }

    // MARK: Teams

    func askToRename(team: Int) {
        teamRename = TeamRename(sessionID: current.id, team: team, name: current.name(of: team),
                                suggestions: recentTeams())
    }

    /// Zuletzt gespielte Teams, ohne die beiden aktuellen.
    private func recentTeams() -> [String] {
        var names: [String] = []
        let skipped = [current.team1Name, current.team2Name, "TEAM 1", "TEAM 2"]
        for name in history.lazy.flatMap({ [$0.team1Name, $0.team2Name] })
        where !skipped.contains(name) && !names.contains(name) {
            names.append(name)
            if names.count == AppModel.maxSuggestions { break }
        }
        return names
    }

    func rename(_ request: TeamRename, to raw: String) {
        let name = HistoryEntry.cleanName(raw).uppercased()
        guard !name.isEmpty, let session = sessions.first(where: { $0.id == request.sessionID }) else { return }
        // Zwei gleich benannte Teams würden in der Historie zu einer einzigen
        // Paarung "X vs X" verschmelzen.
        if name == session.name(of: request.team == 1 ? 2 : 1) {
            show("Beide Teams hätten denselben Namen.")
            return
        }
        update(session.id) {
            if request.team == 1 { $0.team1Name = name } else { $0.team2Name = name }
        }
    }

    // MARK: Historie

    /// Ergebnis des heutigen Abends für die aktuelle Paarung.
    var todayWins: String? {
        let entries = history.prefix { ($0.gameDay ?? today).number >= today.number }.filter { $0.gameDay == today }
        let stats = MatchStats(entries, current.team1Name, current.team2Name)
        return stats.games == 0 ? nil : stats.wins
    }

    func entries(ofPairing key: String) -> [HistoryEntry] {
        history.filter { $0.pairingKey == key }
    }

    /// Paarungen in der Reihenfolge ihres letzten Spiels.
    var pairings: [(key: String, entries: [HistoryEntry])] {
        let groups = Dictionary(grouping: history, by: \.pairingKey)
        var seen = Set<String>()
        return history.map(\.pairingKey).filter { seen.insert($0).inserted }.map { ($0, groups[$0] ?? []) }
    }

    /// Speichert eine geänderte Historie und bietet an, das zurückzunehmen.
    private func changeHistory(_ changed: [HistoryEntry], message: String) {
        let before = history
        applyHistory(changed)
        showUndoBar(message) { [weak self] in self?.applyHistory(before) }
    }

    private func applyHistory(_ entries: [HistoryEntry]) {
        history = HistoryEntry.sortedNewestFirst(entries)
        storage.saveHistory(history)
        // Eine leer gewordene Paarung gibt es nicht mehr.
        if case .pairing(let key) = path.last, self.entries(ofPairing: key).isEmpty { path.removeLast() }
    }

    func delete(_ entry: HistoryEntry) {
        guard let index = history.firstIndex(of: entry) else { return }
        var remaining = history
        remaining.remove(at: index)
        changeHistory(remaining, message: "Spiel gelöscht")
    }

    func deletePairing(_ key: String) {
        changeHistory(history.filter { $0.pairingKey != key }, message: "Gruppe gelöscht")
    }

    func clearHistory() {
        changeHistory([], message: "Historie gelöscht")
    }

    /// Liest im Hintergrund, weil Dateien aus der Cloud langsam sein können.
    func importFile(_ result: Result<URL, Error>) {
        guard case .success(let url) = result else {
            show("Import fehlgeschlagen.")
            return
        }
        Task {
            let file = await Task.detached { Result { try HistoryImport.read(url) } }.value
            // Der Dateiauswahl Zeit geben, sich zu schließen.
            try? await Task.sleep(nanoseconds: 600_000_000)
            switch file {
            case .success(let file): offerImport(file)
            case .failure(let error):
                show(error is HistoryImport.Failure ? "Datei ist zu groß." : "Import fehlgeschlagen.")
            }
        }
    }

    func offerImport(_ file: HistoryImport) {
        if file.valid.isEmpty {
            show("Keine gültige Historie in der Datei gefunden.")
        } else if file.valid.count > HistoryImport.maxEntries {
            show("Zu viele Spiele in der Datei (höchstens \(HistoryImport.maxEntries)).")
        } else {
            alert = .importHistory(file, new: file.missing(in: history).count)
        }
    }

    func addImported(_ file: HistoryImport) {
        let missing = file.missing(in: history)
        if missing.isEmpty {
            show("Alle Spiele sind schon vorhanden.")
        } else {
            changeHistory(history + missing, message: "\(MatchStats.gamesText(missing.count)) hinzugefügt")
        }
    }

    func replaceHistory(with file: HistoryImport) {
        changeHistory(file.valid, message: "Historie ersetzt")
    }
}
