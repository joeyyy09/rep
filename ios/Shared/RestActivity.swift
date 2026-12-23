import ActivityKit
import AppIntents
import Foundation

// In both targets: the app starts the Live Activity, the widget extension draws it.

struct RestActivityAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        var startedAt: Date
        var endsAt: Date
        /// "set 2"
        var next: String
        /// "25 kg × 8–10"
        var detail: String
    }
}

// A LiveActivityIntent runs in the app's process, even from the lock screen, so it reaches the real timer.
// The extension only needs the type to exist (WIDGET_EXTENSION is set in its build settings).

struct AddRestIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Add 15 seconds of rest"
    static var isDiscoverable = false

    func perform() async throws -> some IntentResult {
        #if !WIDGET_EXTENSION
        await RestCenter.shared.adjust(15)
        await RestCenter.shared.settle()
        #endif
        return .result()
    }
}

struct SkipRestIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Skip rest"
    static var isDiscoverable = false

    func perform() async throws -> some IntentResult {
        #if !WIDGET_EXTENSION
        await RestCenter.shared.skip()
        await RestCenter.shared.settle()
        #endif
        return .result()
    }
}
