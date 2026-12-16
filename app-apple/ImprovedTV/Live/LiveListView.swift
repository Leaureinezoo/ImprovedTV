import AVKit
import ImprovedTVCore
import SwiftUI

/// Direct (première version) : catégories, chaînes (nom nettoyé, badge, programme en cours), lecture plein écran.
/// L'écran complet en trois colonnes avec aperçu vient à la tâche 7.
struct LiveListView: View {
    @EnvironmentObject private var model: AppModel
    let playlist: SavedPlaylist
    @State private var categories: [LiveCategoryItem] = []
    @State private var selected: String?
    @State private var channels: [ChannelItem] = []
    @State private var player: AVPlayer?
    @State private var message: String?
    private let pageSize: Int32 = 100

    var body: some View {
        VStack(alignment: .leading, spacing: 24) {
            HStack {
                Text(playlist.name).font(.title2)
                Spacer()
                Button("Ajouter une playlist") { model.core.session.openPlaylistsScreen() }
            }
            if let message { Text(message).foregroundStyle(.red) }
            HStack(alignment: .top, spacing: 40) {
                List(categories, id: \.id) { category in
                    Button(category.name) { select(category.id) }
                }
                .frame(width: 520)
                List {
                    ForEach(channels, id: \.id) { channel in
                        Button { Task { await play(channel) } } label: { ChannelRow(channel: channel) }
                    }
                    if channels.count > 0 && channels.count % Int(pageSize) == 0 {
                        Button("Plus de chaînes") { more() }
                    }
                }
            }
        }
        .padding(60)
        .onAppear(perform: reload)
        .fullScreenCover(isPresented: Binding(get: { player != nil }, set: { shown in
            if !shown { player?.pause(); player = nil }
        })) {
            if let player {
                VideoPlayer(player: player)
                    .ignoresSafeArea()
                    .onAppear { player.play() }
            }
        }
    }

    private func reload() {
        categories = model.core.liveCategories(playlistId: playlist.id)
        if let first = categories.first { select(first.id) }
    }

    private func select(_ categoryId: String) {
        selected = categoryId
        channels = model.core.channels(playlistId: playlist.id, categoryId: categoryId, offset: 0, limit: pageSize)
    }

    private func more() {
        guard let selected else { return }
        channels += model.core.channels(playlistId: playlist.id, categoryId: selected, offset: Int32(channels.count), limit: pageSize)
    }

    private func play(_ channel: ChannelItem) async {
        message = nil
        if let address = try? await model.core.liveUrl(playlistId: playlist.id, streamId: channel.id), let url = URL(string: address) {
            player = AVPlayer(url: url)
        } else {
            message = "Ce fournisseur ne propose pas de flux lisible par l’Apple TV pour l’instant."
        }
    }
}

private struct ChannelRow: View {
    let channel: ChannelItem

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 12) {
                Text(channel.title)
                if let quality = channel.quality {
                    Text(quality)
                        .font(.caption)
                        .padding(.horizontal, 6)
                        .overlay(RoundedRectangle(cornerRadius: 4).stroke(.secondary))
                }
            }
            if let now = channel.nowTitle {
                Text(now).font(.caption).foregroundStyle(.secondary)
            }
        }
    }
}
