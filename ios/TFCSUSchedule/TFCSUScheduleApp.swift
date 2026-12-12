import SwiftUI
import UIKit

@main
struct TFCSUScheduleApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
                .tint(.brand)
        }
    }
}

extension Color {
    static let brandHeader = Color(red: 139 / 255, green: 30 / 255, blue: 36 / 255)
    static let brand = Color(uiColor: UIColor { traits in
        if traits.userInterfaceStyle == .dark {
            return .systemRed
        }
        return UIColor(red: 139 / 255, green: 30 / 255, blue: 36 / 255, alpha: 1)
    })
}
