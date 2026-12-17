import SwiftUI

@main
struct ImprovedTVApp: App {
    @StateObject private var model = AppModel()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .preferredColorScheme(model.colorScheme)
        }
        .onChange(of: phase) { _, newPhase in
            // tvOS peut vider le cache où vit la base : la copie des données est gardée dans les réglages.
            // En arrière-plan : plus de son ni de connexion au fournisseur (comme sur Android).
            if newPhase == .background {
                model.core.playlistsUi.onBackground()
            } else if newPhase == .active {
                model.core.playlistsUi.onForeground() // plus d'1 min dehors : contrôle parental reverrouillé
            }
            if newPhase != .active {
                model.saveBackup()
                model.playback.stop()
            }
        }
    }
}
