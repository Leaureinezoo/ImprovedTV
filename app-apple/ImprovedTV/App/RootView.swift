import ImprovedTVCore
import SwiftUI

/// Même ordre qu'Android : chargement bloquant, saisie, playlist active (code parental d'abord), puis écran Playlists
/// (ou ajout à distance s'il n'y en a aucune).
struct RootView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.scenePhase) private var phase
    @State private var typing = false

    var body: some View {
        content
            .overlay {
                // Contrôle parental : rien de la playlist n'apparaît dans le sélecteur d'apps (comme Android).
                if phase != .active && model.activeIsParental {
                    ZStack {
                        Color.black.ignoresSafeArea()
                        Image(systemName: "lock.fill").font(.system(size: 80)).foregroundStyle(.secondary)
                    }
                }
            }
    }

    @ViewBuilder
    private var content: some View {
        Group {
            if let load = model.manualLoad {
                LoadingView(load: load)
            } else if model.playlists == nil {
                ProgressView()
            } else if typing {
                AddPlaylistView(onDone: { typing = false })
            } else if let active = model.activePlaylist, !model.showPlaylists, model.core.isComplete(playlistId: active.id) {
                if model.activeLocked {
                    PinPadView(
                        title: active.name,
                        subtitle: "Contrôle parental : saisis le code de cette playlist.",
                        submit: { model.core.playlistsUi.unlockWithPin(playlistId: active.id, pin: $0) },
                        onSuccess: { _ in },
                        onCancel: { model.core.session.openPlaylistsScreen() }
                    )
                } else {
                    HomeView(playlist: active)
                }
            } else if model.playlists?.isEmpty ?? true {
                RemoteAddView(onType: { typing = true })
            } else {
                PlaylistsView(onType: { typing = true })
            }
        }
    }
}
