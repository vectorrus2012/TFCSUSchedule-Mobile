import SwiftUI

@main
struct TFCSUScheduleWatchApp: App {
    var body: some Scene {
        WindowGroup {
            WatchContentView()
                .tint(.brand)
        }
    }
}

extension Color {
    static let brandHeader = Color(red: 139 / 255, green: 30 / 255, blue: 36 / 255)
    static let brand = Color(red: 1, green: 69 / 255, blue: 58 / 255)
}
