import XCTest
@testable import WattScore

@MainActor
final class AppModelTests: XCTestCase {
    private var defaults: UserDefaults!
    private var model: AppModel!

    override func setUp() async throws {
        defaults = UserDefaults(suiteName: "unittest")
        defaults.removePersistentDomain(forName: "unittest")
        reload()
    }

    private func reload() {
        model = AppModel(storage: Storage(defaults: defaults))
    }

    private func win(_ team: Int = 1) {
        for _ in 0..<3 { model.addPoints(5, to: team) }
    }

    private func pressUndoBar() throws {
        model.perform(try XCTUnwrap(model.undoBar))
    }

    func testUndoShowsChangeAndCanBeRestoredExactly() throws {
        model.addPoints(5, to: 2)
        model.addPoints(3, to: 1)
        model.addPoints(-2, to: 1)
        let before = model.current
        model.performUndo()
        let bar = try XCTUnwrap(model.undoBar)
        XCTAssertEqual(bar.text, "TEAM 1: 1 → 3")
        XCTAssertEqual(bar.action, "Wiederherstellen")
        XCTAssertEqual(model.current.score1, 3)
        model.perform(bar)
        model.perform(bar)
        XCTAssertEqual(model.current, before)
    }

    func testPreviewChangesNothing() {
        model.addPoints(5, to: 2)
        model.previewUndo()
        XCTAssertEqual(model.toast, "Rückgängig ändert TEAM 2: 5 → 0")
        XCTAssertEqual(model.current.score2, 5)
        XCTAssertEqual(model.undoDescription, "Rückgängig machen: TEAM 2 von 5 auf 0")
    }

    func testOutdatedUndoBarDoesNothing() throws {
        model.addPoints(5, to: 1)
        model.addPoints(3, to: 1)
        model.performUndo()
        let old = try XCTUnwrap(model.undoBar)
        model.addPoints(4, to: 2)
        model.perform(old)
        XCTAssertEqual([model.current.score1, model.current.score2], [5, 4])
    }

    func testWinIsAskedOnceAndSavingCanBeUndone() throws {
        win()
        guard case .win(let session) = model.alert else { return XCTFail("kein Gewinner-Dialog") }
        model.alert = nil
        model.saveAndReset(session)
        XCTAssertEqual(model.history.first?.scoreLine, "TEAM 1  15 : 0  TEAM 2")
        XCTAssertEqual(model.current.score1, 0)
        XCTAssertEqual(model.todayWins, "1 : 0")
        try pressUndoBar()
        XCTAssertTrue(model.history.isEmpty)
        XCTAssertEqual(model.current.score1, 15)
        XCTAssertNil(model.alert)
    }

    func testClosedWinDialogStaysClosedAfterRestart() throws {
        win()
        model.alert = nil
        model.keepWonGame(model.current)
        reload()
        model.resume()
        XCTAssertNil(model.alert)
        // Ein höheres Ziel führt das Spiel fort, ein niedrigeres meldet den Sieg neu.
        model.setTarget(18)
        XCTAssertFalse(model.current.winAnnounced)
        model.setTarget(11)
        model.checkWin()
        XCTAssertNotNil(model.alert)
    }

    func testUndoFromWinDialogCanBeRestoredAndAsksAgain() throws {
        win()
        model.alert = nil
        model.performUndo()
        XCTAssertEqual(model.current.score1, 10)
        XCTAssertNil(model.alert)
        try pressUndoBar()
        XCTAssertEqual(model.current.score1, 15)
        XCTAssertNotNil(model.alert)
    }

    func testDeletingAnotherTabKeepsTheActiveGame() throws {
        model.addSession()
        model.addSession()
        model.addPoints(4, to: 1)
        let active = model.current.id
        model.delete(model.sessions[0])
        XCTAssertEqual(model.current.id, active)
        model.addPoints(2, to: 2)
        XCTAssertEqual(model.current.score2, 2)
        model.delete(model.sessions[0])
        try pressUndoBar()
        XCTAssertEqual(model.sessions.map(\.label), ["Spiel 2", "Spiel 3"])
        XCTAssertEqual(model.current.id, active)
        model.addSession()
        XCTAssertEqual(model.current.label, "Spiel 4")
    }

    func testDeletingTheActiveLastTabAndTheOnlyTab() {
        model.addSession()
        model.delete(model.current)
        XCTAssertEqual(model.currentIndex, 0)
        model.askToDelete(model.current)
        XCTAssertNil(model.alert)
        XCTAssertEqual(model.sessions.count, 1)
    }

    func testStateSurvivesRestart() {
        model.addSession()
        model.addPoints(4, to: 2)
        model.setTarget(18)
        reload()
        XCTAssertEqual(model.currentIndex, 1)
        XCTAssertEqual(model.current.score2, 4)
        XCTAssertTrue(model.current.canUndo)
        XCTAssertEqual(model.target, 18)
    }

    func testRenamingTeams() throws {
        model.askToRename(team: 1)
        let request = try XCTUnwrap(model.teamRename)
        model.rename(request, to: " füch|se ")
        XCTAssertEqual(model.current.team1Name, "FÜCHSE")
        XCTAssertEqual(model.title(of: model.current), "FÜCHSE - TEAM 2")
        model.rename(request, to: "team 2")
        XCTAssertEqual(model.current.team1Name, "FÜCHSE")
        XCTAssertEqual(model.toast, "Beide Teams hätten denselben Namen.")
        model.rename(model.current, to: "Stammtisch")
        XCTAssertEqual(model.title(of: model.current), "Stammtisch")
    }

    func testHistoryChangesCanBeUndoneAndEmptyPairingCloses() throws {
        let text = """
        [{"date":"01.12.26  20:00","team1Name":"A","team2Name":"B","score1":15,"score2":3},
        {"date":"02.12.26  20:00","team1Name":"C","team2Name":"B","score1":15,"score2":3}]
        """
        let file = HistoryImport(text: text)
        model.addImported(file)
        XCTAssertEqual(model.pairings.map(\.key), ["B|C", "A|B"])
        model.addImported(file)
        XCTAssertEqual(model.history.count, 2)
        model.path = [.history, .pairing("A|B")]
        model.delete(try XCTUnwrap(model.entries(ofPairing: "A|B").first))
        XCTAssertEqual(model.path, [.history])
        try pressUndoBar()
        XCTAssertEqual(model.history.count, 2)
        model.clearHistory()
        reload()
        XCTAssertTrue(model.history.isEmpty)
    }

    func testDamagedDataIsBackedUp() {
        let text = "[{\"team1Name\":\"A\",\"team2Name\":\"B\",\"score1\":15},{\"kaputt\":1}]"
        defaults.set(text, forKey: "history")
        reload()
        XCTAssertEqual(model.history.count, 1)
        XCTAssertEqual(defaults.string(forKey: "history_backup_1"), text)
    }
}
