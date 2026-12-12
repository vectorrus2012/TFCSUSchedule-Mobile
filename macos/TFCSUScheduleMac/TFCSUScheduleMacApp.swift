import SwiftUI
import AppKit

@main
struct TFCSUScheduleMacApp: App {
    @StateObject private var store = ScheduleStore()

    var body: some Scene {
        WindowGroup {
            MacContentView(store: store)
                .tint(.brand)
        }
        .defaultSize(width: 1_000, height: 720)
        .windowResizability(.contentMinSize)

        Settings {
            MacSettingsView(store: store)
                .tint(.brand)
        }
    }
}

extension Color {
    static let brandHeader = Color(red: 139 / 255, green: 30 / 255, blue: 36 / 255)
    static let brand = Color(nsColor: NSColor(name: nil) { appearance in
        let match = appearance.bestMatch(from: [.darkAqua, .aqua])
        if match == .darkAqua { return .systemRed }
        return NSColor(red: 139 / 255, green: 30 / 255, blue: 36 / 255, alpha: 1)
    })
}
