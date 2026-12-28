import XCTest
@testable import WattScore

/// Dieselben Fälle wie in den Tests der Android-App.
final class GameSessionTests: XCTestCase {
    private let target = 15
    private var s = GameSession(id: "id", label: "Spiel 1")

    func testUndoRevertsMovesInReverseOrderAcrossTeams() {
        s.addPoints(3, to: 1, target: target)
        s.addPoints(2, to: 2, target: target)
        s.addPoints(-2, to: 1, target: target)
        XCTAssertEqual(s.score1, 1)
        XCTAssertEqual(s.moves1, ["-2", "+3"])
        XCTAssertTrue(s.undo())
        XCTAssertEqual([s.score1, s.score2], [3, 2])
        XCTAssertTrue(s.undo())
        XCTAssertEqual(s.score2, 0)
        XCTAssertTrue(s.moves2.isEmpty)
        XCTAssertTrue(s.undo())
        XCTAssertEqual(s.score1, 0)
        XCTAssertFalse(s.canUndo)
        XCTAssertFalse(s.undo())
    }

    func testScoreMayExceedTargetAndUndoRestoresIt() {
        for points in [5, 5, 3] { s.addPoints(points, to: 1, target: target) }
        XCTAssertEqual(s.addPoints(4, to: 1, target: target), 4)
        XCTAssertEqual(s.score1, 17)
        s.undo()
        XCTAssertEqual(s.score1, 13)
    }

    func testNoTeamCanScoreAfterTheGameIsOver() {
        for _ in 0..<3 { s.addPoints(5, to: 1, target: target) }
        XCTAssertEqual(s.addPoints(5, to: 2, target: target), 0)
        XCTAssertEqual(s.addPoints(2, to: 1, target: target), 0)
        XCTAssertEqual(s.addPoints(-2, to: 1, target: target), -2)
        XCTAssertEqual(s.addPoints(5, to: 2, target: target), 5)
    }

    func testPenaltyIsLimitedToZeroAndUndoneExactly() {
        s.score2 = 1
        XCTAssertEqual(s.addPoints(-2, to: 2, target: target), -1)
        s.undo()
        XCTAssertEqual(s.score2, 1)
        XCTAssertEqual(s.addPoints(-2, to: 1, target: target), 0)
        XCTAssertFalse(s.canUndo)
    }

    func testNextUndoNamesTheStepThatUndoTakesBack() {
        XCTAssertNil(s.nextUndo)
        s.addPoints(5, to: 1, target: target)
        s.addPoints(1, to: 2, target: target)
        s.addPoints(-2, to: 2, target: target)
        XCTAssertEqual(s.nextUndo?.team, 2)
        XCTAssertEqual(s.nextUndo?.delta, -1)
        s.undo()
        XCTAssertEqual(s.nextUndo?.delta, 1)
        s.undo()
        XCTAssertEqual(s.nextUndo?.team, 1)
    }

    func testCopyRestoresGameAfterReset() {
        s.addPoints(5, to: 1, target: target)
        let before = s
        s.resetScores()
        XCTAssertEqual(s.score1, 0)
        XCTAssertTrue(s.moves1.isEmpty)
        XCTAssertFalse(s.canUndo)
        s.restoreScores(from: before)
        XCTAssertEqual(s, before)
    }

    func testUndoAfterWinAllowsWinToBeAnnouncedAgain() {
        for _ in 0..<3 { s.addPoints(5, to: 2, target: target) }
        s.winAnnounced = true
        s.undo()
        XCTAssertEqual(s.score2, 10)
        XCTAssertFalse(s.winAnnounced)
    }

    func testUndoOfLosersMoveKeepsWinAnnounced() {
        for _ in 0..<3 { s.addPoints(5, to: 1, target: target) }
        s.score2 = 4
        s.winAnnounced = true
        s.addPoints(-2, to: 2, target: target)
        s.undo()
        XCTAssertTrue(s.winAnnounced)
    }

    func testSavingAndLoadingKeepsEverything() {
        s.addPoints(3, to: 1, target: target)
        s.addPoints(4, to: 2, target: target)
        let loaded: [GameSession] = JSONLists.parse(JSONLists.encode([s])).items
        XCTAssertEqual(loaded, [s])
    }

    func testDataFromOlderVersionStillLoads() throws {
        let json = """
        [{"id":"a","label":"Spiel 1","team1Name":"A","team2Name":"B","score1":7,"score2":2,
        "moves1":["+5","+2"],"moves2":["+2"],"active":true}]
        """
        var loaded = try XCTUnwrap(JSONLists.parse(json, as: GameSession.self).items.first)
        XCTAssertEqual(loaded.score1, 7)
        XCTAssertFalse(loaded.canUndo)
        loaded.addPoints(2, to: 1, target: target)
        XCTAssertTrue(loaded.undo())
        XCTAssertEqual(loaded.moves1, ["+5", "+2"])
    }

    func testUndoHistoryIsLimited() {
        for _ in 0..<40 {
            s.addPoints(2, to: 1, target: target)
            s.addPoints(-2, to: 1, target: target)
        }
        XCTAssertEqual(s.undoSteps.count, GameSession.undoLimit)
    }

    /// Ziel 11 gewonnen, danach auf 15 erhöht: der neue Sieg muss gemeldet werden.
    func testWinIsAnnouncedAgainAfterTargetWasRaised() {
        for points in [5, 5, 2] { s.addPoints(points, to: 1, target: 11) }
        s.winAnnounced = true
        s.addPoints(-2, to: 1, target: 11)
        s.undo()
        s.addPoints(4, to: 1, target: target)
        XCTAssertEqual(s.score1, 16)
        XCTAssertFalse(s.winAnnounced)
    }
}

final class HistoryTests: XCTestCase {
    private func entry(_ date: String, _ t1: String = "A", _ s1: Int = 15, _ s2: Int = 3,
                       _ t2: String = "B", label: String = "Spiel 1") -> HistoryEntry {
        HistoryEntry(date: date, team1Name: t1, team2Name: t2, score1: s1, score2: s2,
                     winner: HistoryEntry.winner(t1, s1, t2, s2), sessionLabel: label)
    }

    private func json(_ team1: String, _ score1: String) -> String {
        "{\"date\":\"01.12.26  20:00\",\"team1Name\":\"\(team1)\",\"team2Name\":\"B\",\"score1\":\(score1),\"score2\":3}"
    }

    private func sortedLabels(_ dates: [String]) -> String {
        let entries = zip(dates, "abc").map { entry($0, label: String($1)) }
        return HistoryEntry.sortedNewestFirst(entries).map(\.sessionLabel).joined()
    }

    func testSorting() {
        XCTAssertEqual(sortedLabels(["31.12.25  23:59", "02.03.25  10:00", "01.01.26  00:10"]), "cab")
        XCTAssertEqual(sortedLabels(["01.01.26  12:00", "01.01.26  12:00"]), "ab")
        XCTAssertEqual(sortedLabels(["", "kein Datum", "01.01.26  12:00"]), "cab")
        // Ältere App-Versionen haben das Jahr vierstellig gespeichert.
        XCTAssertEqual(sortedLabels(["23.03.2026  17:22", "22.03.2026  17:33", "24.03.26  19:29"]), "cab")
    }

    func testDamagedEntryDoesNotDestroyTheOthers() {
        let result = JSONLists.parse("[\(json("A", "15")),\(json("A", "\"\"")),null]", as: HistoryEntry.self)
        XCTAssertEqual(result.items.count, 1)
        XCTAssertEqual(result.damaged, 2)
        XCTAssertEqual(JSONLists.parse("[{kaputt", as: HistoryEntry.self).damaged, 1)
        XCTAssertEqual(JSONLists.parse(nil, as: HistoryEntry.self).damaged, 0)
    }

    func testStatsCountBothTeamOrders() {
        let stats = MatchStats([
            entry("01.12.26  20:00", "A", 15, 0, "B"), entry("01.12.26  20:20", "B", 17, 4, "A"),
            entry("01.12.26  20:40", "A", 5, 5, "B"), entry("01.12.26  21:00", "A", 15, 5, "C")
        ], "A", "B")
        XCTAssertEqual(stats.wins, "1 : 1")
        XCTAssertEqual([stats.games, stats.draws, stats.pointsA, stats.pointsB], [3, 1, 24, 22])
        XCTAssertEqual([stats.schneiderA, stats.schneiderB], [1, 0])
        XCTAssertEqual(stats.percentA + stats.percentB, 100)
    }

    func testSchneiderNeedsAFinishedGame() {
        XCTAssertFalse(entry("", "A", 5, 0).isSchneider)
        XCTAssertTrue(entry("", "A", 16, 0).isSchneider)
        var shortGame = entry("", "A", 11, 0)
        XCTAssertFalse(shortGame.isSchneider)
        shortGame.target = 11
        XCTAssertTrue(shortGame.isSchneider)
    }

    func testImportSkipsBrokenAndImplausibleEntries() {
        let entries = [json("A", "15"), json("A", "7.5"), json("A", "999"), json(" ", "15"), json("A", "true")]
        let result = HistoryImport(text: "{\"history\":[\(entries.joined(separator: ","))]}")
        XCTAssertEqual(result.valid.count, 1)
        XCTAssertEqual(result.skipped, 4)
        XCTAssertEqual(result.valid.first?.winner, "A")
        XCTAssertEqual(HistoryImport(text: "[\(json("A", "15.0"))]").valid.count, 1)
        for bad in ["", "hallo", "{}", "[", "42", "{\"history\":5}"] {
            XCTAssertTrue(HistoryImport(text: bad).valid.isEmpty)
        }
    }

    func testImportCleansNamesAndWinnerTheSameWay() {
        let text = #"[{"team1Name":"A|X ","team2Name":"B","score1":15,"score2":3,"winner":"A|X "}]"#
        let entry = HistoryImport(text: text).valid.first
        XCTAssertEqual(entry?.team1Name, "AX")
        XCTAssertEqual(entry?.winner, "AX")
    }

    func testImportingTwiceAddsNothing() {
        let file = HistoryImport(text: "[\(json("A", "15")),\(json("A", "15")),\(json("C", "15"))]")
        var history = file.missing(in: [])
        XCTAssertEqual(history.count, 3)
        XCTAssertTrue(file.missing(in: history).isEmpty)
        history.removeFirst()
        XCTAssertEqual(file.missing(in: history).count, 1)
    }

    func testExportedFileCanBeImportedAgain() throws {
        let history = [entry("05.12.26  21:00", "ÄPFEL/BIRNEN", 15, 0, "\"B\""), entry("01.12.26  20:00")]
        let url = try HistoryExport(history: history).write()
        XCTAssertEqual(try HistoryImport.read(url).valid, history)
    }

    func testSizeLimit() throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("huge.json")
        try Data(count: HistoryImport.maxBytes + 1).write(to: url)
        XCTAssertThrowsError(try HistoryImport.read(url))
    }

    func testNightBelongsToThePreviousDay() {
        let day = GameDay(year: 2026, month: 12, day: 5)
        XCTAssertEqual(entry("06.12.26  01:30").gameDay, day)
        XCTAssertEqual(entry("05.12.2026  19:00").gameDay, day)
        XCTAssertEqual(entry("06.12.26  05:00").gameDay, GameDay(year: 2026, month: 12, day: 6))
        XCTAssertEqual(GameDay.label(day, today: day), "Heute")
        XCTAssertEqual(GameDay.label(day, today: GameDay(number: day.number + 1)), "Gestern")
        XCTAssertEqual(GameDay.label(day, today: GameDay(number: day.number + 2)), "Samstag, 05.12.2026")
        XCTAssertEqual(GameDay.label(entry("").gameDay, today: day), "Ohne Datum")
    }

    /// Die eigene Kalenderrechnung muss mit der des Systems übereinstimmen.
    func testCalendarMatchesSystem() {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "de_DE")
        formatter.timeZone = calendar.timeZone
        formatter.dateFormat = "EEEE, dd.MM.yyyy"
        for number in stride(from: 0, to: 40_000, by: 13) {
            let date = Date(timeIntervalSince1970: Double(number) * 86_400)
            let c = calendar.dateComponents([.year, .month, .day], from: date)
            XCTAssertEqual(GameDay.dayNumber(year: c.year!, month: c.month!, day: c.day!), number)
            XCTAssertEqual(GameDay.label(GameDay(number: number), today: GameDay(number: -10)), formatter.string(from: date))
        }
    }

    func testDateIsWrittenAndReadBack() {
        let date = Date(timeIntervalSince1970: 1_796_500_000)
        let entry = HistoryEntry(session: GameSession(label: "Spiel 1"), target: 15, date: date)
        XCTAssertEqual(entry.minutes, GameDay.minutes(of: date))
    }

    func testShareTextShowsLatestDayAndTotal() {
        let text = ShareText.forPairing([
            entry("05.12.26  21:00", "B", 15, 0, "A"), entry("05.12.26  20:00", "A", 17, 9, "B"),
            entry("01.12.26  20:00", "A", 15, 9, "B")
        ], "A", "B", today: GameDay(year: 2026, month: 12, day: 5))
        XCTAssertEqual(text, "Watten: A vs B\n\nHeute: 1 : 1\n• 17 : 9\n• 0 : 15 (Schneider)\n\nGesamt: 2 : 1 (3 Spiele)")
    }
}
