import Foundation

/// Einzige Stelle, die Spielstände, Historie und Einstellungen liest und
/// schreibt. Die Schlüssel dürfen sich nicht ändern, sonst findet die App nach
/// einem Update ihre Daten nicht mehr.
final class Storage {
    static let defaultTarget = 15
    static let targets = [11, 15, 18]

    private static let maxBackups = 3
    private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    func loadSessions() -> [GameSession] { load("sessions") }

    func saveSessions(_ sessions: [GameSession], index: Int) {
        defaults.set(JSONLists.encode(sessions), forKey: "sessions")
        defaults.set(index, forKey: "sessionIndex")
    }

    func loadSessionIndex() -> Int { defaults.integer(forKey: "sessionIndex") }

    /// Neuestes Spiel zuerst.
    func loadHistory() -> [HistoryEntry] {
        HistoryEntry.sortedNewestFirst(load("history"))
    }

    func saveHistory(_ history: [HistoryEntry]) {
        defaults.set(JSONLists.encode(history), forKey: "history")
    }

    func loadTarget() -> Int {
        let target = defaults.integer(forKey: "targetScore")
        return Storage.targets.contains(target) ? target : Storage.defaultTarget
    }

    func saveTarget(_ target: Int) {
        defaults.set(target, forKey: "targetScore")
    }

    private func load<T: JSONReadable>(_ key: String) -> [T] {
        let text = defaults.string(forKey: key)
        let result = JSONLists.parse(text, as: T.self)
        if let text, result.damaged > 0 { backup(text, key: key) }
        return result.items
    }

    /// Sichert die Rohdaten, bevor die App sie mit den lesbaren Resten
    /// überschreibt. Sind alle Plätze belegt, wird die jüngste ersetzt.
    private func backup(_ text: String, key: String) {
        for number in 1...Storage.maxBackups {
            let slot = "\(key)_backup_\(number)"
            let existing = defaults.string(forKey: slot)
            if existing == text { return }
            if existing == nil || number == Storage.maxBackups {
                defaults.set(text, forKey: slot)
                return
            }
        }
    }
}
