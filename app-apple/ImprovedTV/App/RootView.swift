import ImprovedTVCore
import SwiftUI

/// Même ordre qu'Android : chargement bloquant, puis ajout, puis direct.
struct RootView: View {
    @EnvironmentObject private var model: AppModel
    @State private var typing = false

    var body: some View {
        Group {
            if let load = model.manualLoad {
                LoadingView(load: load)
            } else if model.playlists == nil {
                ProgressView()
            } else if let active = model.activePlaylist, !model.showPlaylists, model.core.isComplete(playlistId: active.id) {
                LiveListView(playlist: active)
            } else if typing {
                AddPlaylistView(onDone: { typing = false })
            } else {
                RemoteAddView(onType: { typing = true })
            }
        }
    }
}
