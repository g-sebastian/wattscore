import Foundation

/// Eine exportierte Historie, geprüft, bevor etwas gespeichert wird.
struct HistoryImport {
    enum Failure: Error { case tooLarge }

    /// Schützt vor riesigen oder fremden Dateien.
    static let maxBytes = 5 * 1024 * 1024
    static let maxEntries = 5000
    private static let maxScore = 99

    let valid: [HistoryEntry]
    let skipped: Int

    /// Versteht das Export-Format {"history": [...]} und eine nackte Liste [...].
    init(text: String) {
        var json = JSONLists.decode(text)
        if let object = json as? [String: Any] {
            json = object["history"]
        }
        guard json is [Any] else {
            valid = []
            skipped = 0
            return
        }
        let parsed = JSONLists.parse(list: json, as: HistoryEntry.self)
        valid = parsed.items.filter { max($0.score1, $0.score2) <= HistoryImport.maxScore }
        skipped = parsed.damaged + parsed.items.count - valid.count
    }

    static func read(_ url: URL) throws -> HistoryImport {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        // Blockweise, damit eine riesige Datei nie ganz im Speicher landet.
        var data = Data()
        while let part = try handle.read(upToCount: 64 * 1024), !part.isEmpty {
            data.append(part)
            if data.count > maxBytes { throw Failure.tooLarge }
        }
        return HistoryImport(text: String(decoding: data, as: UTF8.self))
    }

    /// Nur die Spiele, die in der bestehenden Historie noch fehlen. Gezählt wird
    /// pro Spiel: zwei echte, völlig gleiche Spiele bleiben zwei.
    func missing(in existing: [HistoryEntry]) -> [HistoryEntry] {
        var known: [String: Int] = [:]
        for entry in existing { known[entry.gameKey, default: 0] += 1 }
        return valid.filter { entry in
            let count = known[entry.gameKey, default: 0]
            if count > 0 { known[entry.gameKey] = count - 1 }
            return count == 0
        }
    }
}

/// Inhalt der Exportdatei, gleich aufgebaut wie in der Android-App.
struct HistoryExport: Encodable {
    static let fileName = "watten_history_export.json"

    let history: [HistoryEntry]
    let pairings: [String: [HistoryEntry]]

    init(history: [HistoryEntry]) {
        self.history = history
        pairings = Dictionary(grouping: history, by: \.pairingKey)
    }

    func write() throws -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(HistoryExport.fileName)
        try Data(JSONLists.encode(self).utf8).write(to: url, options: .atomic)
        return url
    }
}
