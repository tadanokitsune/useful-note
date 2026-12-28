import SwiftUI

@main
struct UfulNoteApp: App {
    @StateObject private var store = AppStore()

    var body: some Scene {
        WindowGroup {
            ZStack(alignment: .top) {
                if store.currentNotebook != nil {
                    EditorView(store: store)
                } else {
                    HomeView(store: store)
                }

                if let banner = store.statusBanner {
                    Text(banner)
                        .font(.caption.bold())
                        .foregroundStyle(.white)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 8)
                        .background(Color.black.opacity(0.84))
                        .clipShape(Capsule())
                        .shadow(color: .black.opacity(0.2), radius: 8, y: 3)
                        .padding(.top, 54)
                        .transition(.move(edge: .top).combined(with: .opacity))
                        .zIndex(999)
                }
            }
            .preferredColorScheme(store.preferences.darkMode ? .dark : nil)
        }
    }
}
