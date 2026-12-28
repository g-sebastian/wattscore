import XCTest

/// Bedient die App wie eine Person und macht dabei Bilder zum Anschauen.
class FlowTests: XCTestCase {
    fileprivate var app: XCUIApplication!

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication()
        app.launchArguments = ["--uitest", "-AppleLanguages", "(de)", "-AppleLocale", "de_DE"]
    }

    fileprivate func launch(withData: Bool = false) {
        if withData {
            app.launchEnvironment["UITEST_history"] = demoHistory()
            app.launchEnvironment["UITEST_sessions"] = """
            [{"id":"1","label":"Spiel 1","team1Name":"DACHSE","team2Name":"FÜCHSE"},
            {"id":"2","label":"Spiel 2","team1Name":"OPA","team2Name":"ENKEL"}]
            """
        }
        app.launch()
    }

    private func demoHistory() -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "de_DE")
        formatter.dateFormat = "dd.MM.yy  HH:mm"
        let games = [("DACHSE", 15, 11, "FÜCHSE"), ("DACHSE", 16, 0, "FÜCHSE"), ("FÜCHSE", 15, 9, "DACHSE"),
                     ("DACHSE", 17, 13, "FÜCHSE"), ("OPA", 15, 12, "ENKEL"), ("DACHSE", 8, 15, "FÜCHSE")]
        let entries = games.enumerated().map { index, game in
            let age = Double(index) * 60 + (index < 4 ? 0 : 3 * 86_400)
            let date = formatter.string(from: Date(timeIntervalSinceNow: -age))
            return """
            {"date":"\(date)","team1Name":"\(game.0)","team2Name":"\(game.3)","score1":\(game.1),\
            "score2":\(game.2),"sessionLabel":"Spiel 1"}
            """
        }
        return "[\(entries.joined(separator: ","))]"
    }

    fileprivate func tap(_ ids: String...) {
        for id in ids { app.buttons[id].firstMatch.tap() }
    }

    fileprivate func score(_ team: Int) -> String {
        app.staticTexts["score\(team)"].label.components(separatedBy: ", ").last ?? ""
    }

    fileprivate func see(_ element: XCUIElement, file: StaticString = #filePath, line: UInt = #line) {
        XCTAssertTrue(element.waitForExistence(timeout: 8), "\(element) fehlt", file: file, line: line)
    }

    fileprivate func picture(_ name: String) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}

final class GameFlowTests: FlowTests {
    func testPlayUndoAndWin() {
        launch(withData: true)
        see(app.staticTexts["Heute  3 : 1"])
        tap("team1.plus3", "team2.plus2", "team1.plus2", "team2.plus3", "team1.plus3", "team2.plus4",
            "team1.plus2", "team1.plus3")
        XCTAssertEqual(score(1), "13 Punkte")
        XCTAssertEqual(score(2), "9 Punkte")
        see(app.staticTexts["GESPANNT"])
        picture("1-spielstand")

        app.buttons["undo"].press(forDuration: 1)
        see(app.staticTexts["Rückgängig ändert DACHSE: 13 → 10"])
        XCTAssertEqual(score(1), "13 Punkte")
        picture("2-vorschau")

        tap("undo")
        see(app.staticTexts["DACHSE: 13 → 10"])
        XCTAssertEqual(score(1), "10 Punkte")
        picture("3-rueckgaengig")
        tap("undoBarAction")
        XCTAssertEqual(score(1), "13 Punkte")

        tap("team1.plus4")
        see(app.alerts["DACHSE gewinnt!"])
        picture("4-gewinner")
        app.alerts.buttons["Schließen"].tap()
        see(app.staticTexts["GEWONNEN"])
        picture("5-gewonnen")
        tap("finish")
        app.alerts.buttons["Speichern"].tap()
        see(app.staticTexts["Gespeichert: 17 : 9"])
        see(app.staticTexts["Heute  4 : 1"])
        XCTAssertEqual(score(1), "0 Punkte")
    }

    func testStateSurvivesRestart() {
        launch()
        tap("team2.plus5", "addSession", "team1.plus4")
        app.terminate()
        app.launchArguments.append("--keep-data")
        app.launch()
        XCTAssertEqual(score(1), "4 Punkte")
        tap("tab0")
        XCTAssertEqual(score(2), "5 Punkte")
        tap("undo")
        XCTAssertEqual(score(2), "0 Punkte")
        picture("11-neues-spiel")
    }
}

final class ManageFlowTests: FlowTests {
    func testHistory() {
        launch(withData: true)
        tap("history")
        see(app.staticTexts["DACHSE vs FÜCHSE"])
        picture("6-historie")
        app.staticTexts["DACHSE vs FÜCHSE"].tap()
        see(app.staticTexts["DACHSE  3:2  FÜCHSE"])
        picture("7-paarung")

        app.descendants(matching: .any).matching(identifier: "entry").firstMatch.press(forDuration: 1.2)
        see(app.buttons["Löschen"])
        app.buttons["Löschen"].firstMatch.tap()
        see(app.alerts["Eintrag löschen?"])
        app.alerts.buttons["Löschen"].tap()
        see(app.staticTexts["Spiel gelöscht"])
        see(app.staticTexts["DACHSE  2:2  FÜCHSE"])
        tap("undoBarAction")
        see(app.staticTexts["DACHSE  3:2  FÜCHSE"])

        app.buttons["Gruppe löschen"].tap()
        app.alerts.buttons["Löschen"].tap()
        see(app.staticTexts["OPA vs ENKEL"].exists ? app.staticTexts["OPA vs ENKEL"] : app.staticTexts["ENKEL vs OPA"])
        XCTAssertFalse(app.staticTexts["DACHSE vs FÜCHSE"].exists)

        app.buttons["Export"].tap()
        XCTAssertTrue(app.otherElements["ActivityListView"].waitForExistence(timeout: 10))
        picture("8-export")
    }

    func testMenuTabsAndRenaming() {
        launch(withData: true)
        app.buttons["team1.name"].tap()
        see(app.buttons["OPA"])
        picture("9-teamauswahl")
        app.buttons["OPA"].tap()
        see(app.buttons["OPA, Team umbenennen"])

        tap("menu")
        see(app.buttons["Punkte zurücksetzen"])
        picture("10-menue")
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Spielziel'")).firstMatch.tap()
        see(app.buttons["11 Punkte (gespannt ab 9)"])
        app.buttons["11 Punkte (gespannt ab 9)"].tap()
        tap("team1.plus5", "team1.plus4")
        see(app.staticTexts["GESPANNT"])

        app.buttons["tab1"].press(forDuration: 1.2)
        see(app.buttons["Umbenennen"])
        app.buttons["Umbenennen"].tap()
        let field = app.alerts.textFields.firstMatch
        see(field)
        field.tap()
        field.typeText(" A")
        app.alerts.buttons["OK"].tap()
        see(app.buttons["Spiel 2 A"])

        app.buttons["tab1"].press(forDuration: 1.2)
        app.buttons["Dieses Spiel löschen"].tap()
        see(app.alerts["Spiel löschen?"])
        app.alerts.buttons["Löschen"].tap()
        see(app.staticTexts["\"Spiel 2 A\" gelöscht"])
        XCTAssertFalse(app.buttons["tab1"].exists)
        tap("undoBarAction")
        see(app.buttons["tab1"])
    }
}
