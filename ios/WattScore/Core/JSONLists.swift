import Foundation

protocol JSONReadable {
    init(json: JSONFields) throws
}

/// Liest JSON-Listen Eintrag für Eintrag. Ein einzelner kaputter Eintrag wird
/// übersprungen und gezählt, statt die ganze Liste unbrauchbar zu machen.
enum JSONLists {
    static func parse<T: JSONReadable>(_ text: String?, as type: T.Type = T.self) -> (items: [T], damaged: Int) {
        guard let text else { return ([], 0) }
        return parse(list: decode(text), as: type)
    }

    static func decode(_ text: String) -> Any? {
        try? JSONSerialization.jsonObject(with: Data(text.utf8), options: .fragmentsAllowed)
    }

    static func parse<T: JSONReadable>(list: Any?, as type: T.Type = T.self) -> (items: [T], damaged: Int) {
        guard let elements = list as? [Any] else { return ([], 1) }
        let items = elements.compactMap { element -> T? in
            guard let values = element as? [String: Any] else { return nil }
            return try? T(json: JSONFields(values: values))
        }
        return (items, elements.count - items.count)
    }

    static func encode<T: Encodable>(_ value: T) -> String {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys, .withoutEscapingSlashes]
        guard let data = try? encoder.encode(value) else { return "[]" }
        return String(decoding: data, as: UTF8.self)
    }
}

/// Felder eines JSON-Objekts. Fehlende Felder sind erlaubt, falsche Typen nicht.
struct JSONFields {
    struct Damaged: Error {}

    let values: [String: Any]

    private func value(_ key: String) -> Any? {
        let value = values[key]
        return value is NSNull ? nil : value
    }

    func string(_ key: String) throws -> String? {
        guard let value = value(key) else { return nil }
        if let text = value as? String { return text }
        if let number = value as? NSNumber { return number.stringValue }
        throw Damaged()
    }

    /// Krumme Punktzahlen wie 7.5 werden abgelehnt, 15.0 ist in Ordnung.
    func int(_ key: String) throws -> Int {
        guard let value = value(key) else { return 0 }
        var double: Double?
        if let text = value as? String {
            double = Double(text.trimmed)
        } else if let number = value as? NSNumber, CFGetTypeID(number) != CFBooleanGetTypeID() {
            double = number.doubleValue
        }
        guard let double, let int = Int32(exactly: double) else { throw Damaged() }
        return Int(int)
    }

    func bool(_ key: String) throws -> Bool {
        guard let value = value(key) else { return false }
        guard let bool = value as? Bool else { throw Damaged() }
        return bool
    }

    func strings(_ key: String) throws -> [String] {
        guard let value = value(key) else { return [] }
        guard let list = value as? [Any] else { throw Damaged() }
        return list.compactMap { $0 as? String }
    }

    func objects(_ key: String) throws -> [JSONFields] {
        guard let value = value(key) else { return [] }
        guard let list = value as? [Any] else { throw Damaged() }
        return list.compactMap { $0 as? [String: Any] }.map(JSONFields.init(values:))
    }
}

extension String {
    var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }
}
