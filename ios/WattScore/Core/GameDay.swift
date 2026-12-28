import Foundation

/// Ein Spieltag. Er endet erst um 5 Uhr früh, damit ein langer Kartenabend
/// nicht um Mitternacht auseinanderfällt. Gerechnet wird mit der Uhrzeit, wie
/// sie auf dem Handy stand, also ohne Zeitzonen.
struct GameDay: Hashable {
    private static let startHour = 5
    private static let weekdays = [
        "Donnerstag", "Freitag", "Samstag", "Sonntag", "Montag", "Dienstag", "Mittwoch"
    ]

    /// Tage seit dem 01.01.1970
    let number: Int

    init(number: Int) {
        self.number = number
    }

    init(year: Int, month: Int, day: Int) {
        number = GameDay.dayNumber(year: year, month: month, day: day)
    }

    /// - Parameter minutes: Minuten seit dem 01.01.1970, 00:00 Uhr
    init(minutes: Int) {
        number = Int((Double(minutes - GameDay.startHour * 60) / 1440).rounded(.down))
    }

    static func today(_ now: Date = Date()) -> GameDay {
        GameDay(minutes: minutes(of: now))
    }

    static func minutes(of date: Date) -> Int {
        let c = Calendar(identifier: .gregorian)
            .dateComponents([.year, .month, .day, .hour, .minute], from: date)
        return dayNumber(year: c.year!, month: c.month!, day: c.day!) * 1440 + c.hour! * 60 + c.minute!
    }

    /// Anzahl der Tage seit 1970 nach dem gregorianischen Kalender.
    static func dayNumber(year: Int, month: Int, day: Int) -> Int {
        let y = month <= 2 ? year - 1 : year
        let era = (y >= 0 ? y : y - 399) / 400
        let yearOfEra = y - era * 400
        let dayOfYear = (153 * (month + (month > 2 ? -3 : 9)) + 2) / 5 + day - 1
        return era * 146_097 + yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear - 719_468
    }

    static func label(_ day: GameDay?, today: GameDay) -> String {
        guard let day else { return "Ohne Datum" }
        if day == today { return "Heute" }
        if day.number == today.number - 1 { return "Gestern" }
        let weekday = weekdays[((day.number % 7) + 7) % 7]
        return "\(weekday), \(day.dateText)"
    }

    private var dateText: String {
        let shifted = number + 719_468
        let era = (shifted >= 0 ? shifted : shifted - 146_096) / 146_097
        let dayOfEra = shifted - era * 146_097
        let yearOfEra = (dayOfEra - dayOfEra / 1460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
        let dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
        let shiftedMonth = (5 * dayOfYear + 2) / 153
        let day = dayOfYear - (153 * shiftedMonth + 2) / 5 + 1
        let month = shiftedMonth < 10 ? shiftedMonth + 3 : shiftedMonth - 9
        let year = yearOfEra + era * 400 + (month <= 2 ? 1 : 0)
        return String(format: "%02d.%02d.%04d", day, month, year)
    }
}
