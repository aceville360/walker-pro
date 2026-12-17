import SwiftUI

@main
struct WalkerApp: App {
    var body: some Scene {
        WindowGroup { RootView() }
    }
}

struct RootView: View {
    var body: some View {
        TabView {
            HomeView().tabItem { Label("Home", systemImage: "house.fill") }
            StatsView().tabItem { Label("Stats", systemImage: "chart.bar.fill") }
            ChatsView().tabItem { Label("Chats", systemImage: "envelope.fill") }
            AlertsView().tabItem { Label("Alerts", systemImage: "bell.fill") }
            SettingsView().tabItem { Label("Settings", systemImage: "gearshape.fill") }
        }
        .tint(.black)
    }
}

enum Theme {
    static let black = Color(red: 0.043, green: 0.043, blue: 0.043)
    static let yellow = Color(red: 0.988, green: 0.863, blue: 0.016)
    static let red = Color(red: 0.851, green: 0.0, blue: 0.0)
    static let bg = Color(red: 0.965, green: 0.969, blue: 0.973)
}
