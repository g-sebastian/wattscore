import SwiftUI

@main
struct WattScoreApp: App {
    @StateObject private var model = AppModel(storage: WattScoreApp.makeStorage())

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .preferredColorScheme(.dark)
        }
    }

    /// Die Oberflächentests starten mit eigenen, leeren Daten.
    @MainActor
    private static func makeStorage() -> Storage {
        #if DEBUG
        let process = ProcessInfo.processInfo
        if process.arguments.contains("--uitest"), let defaults = UserDefaults(suiteName: "uitest") {
            UIView.setAnimationsEnabled(false)
            AppModel.messageTimeFactor = 10
            if !process.arguments.contains("--keep-data") {
                defaults.removePersistentDomain(forName: "uitest")
                for key in ["sessions", "history"] {
                    if let text = process.environment["UITEST_\(key)"] { defaults.set(text, forKey: key) }
                }
            }
            return Storage(defaults: defaults)
        }
        #endif
        return Storage()
    }
}
