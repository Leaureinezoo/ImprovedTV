import ImprovedTVCore
import SwiftUI

/// Direct en trois colonnes (comme sur Android TV) : catégories, chaînes, fiche avec aperçu.
/// Premier clic sur une chaîne : aperçu dans la fiche (sans calage de fréquence) ; second clic : plein écran,
/// sans rouvrir le flux. Appui long sur une chaîne : favori.
struct LiveView: View {
    @EnvironmentObject private var model: AppModel
    let playlist: SavedPlaylist
    @State private var categories: [LiveCategoryItem] = []
    @State private var category: LiveCategoryItem?
    @State private var channels: [ChannelItem] = []
    @State private var fullScreen = false
    @State private var programmeFor: ChannelItem?
    @State private var message: String?
    private let pageSize: Int32 = 100

    var body: some View {
        VStack(alignment: .leading, spacing: 20) {
            Text(playlist.name).font(.title3.bold())
            HStack(alignment: .top, spacing: 32) {
                categoryColumn.frame(width: 420)
                channelColumn.frame(width: 640)
                ChannelSheet(playback: model.playback, playlistId: playlist.id, message: message, onFullScreen: { fullScreen = true }, onProgramme: { programmeFor = $0 })
            }
        }
        .padding(48)
        .onAppear(perform: reload)
        .onChange(of: model.catalogVersion) { _, _ in reload() }
        .fullScreenCover(isPresented: $fullScreen) {
            FullScreenView(playback: model.playback, playlistId: playlist.id, categoryId: category?.id ?? "", onClose: { fullScreen = false })
                .environmentObject(model)
        }
        .fullScreenCover(item: $programmeFor) { channel in
            ProgrammeView(playlistId: playlist.id, channel: channel, onClose: { programmeFor = nil }).environmentObject(model)
        }
    }

    private var categoryColumn: some View {
        List(categories, id: \.id) { item in
            Button { select(item) } label: {
                HStack {
                    Text(item.name).lineLimit(1)
                    Spacer()
                    if item.id == category?.id { Image(systemName: "chevron.right") }
                }
            }
        }
    }

    private var channelColumn: some View {
        List {
            ForEach(channels, id: \.id) { channel in
                Button { Task { await choose(channel) } } label: {
                    ChannelRow(channel: channel, playing: channel.id == model.playback.current?.id)
                }
                .contextMenu {
                    Button(channel.isFavorite ? "Retirer des favoris" : "Ajouter aux favoris") { toggleFavorite(channel) }
                }
                .onAppear { if channel.id == channels.last?.id { more() } }
            }
            if channels.isEmpty {
                Text("Aucune chaîne dans cette catégorie.").foregroundStyle(.secondary)
            }
        }
    }

    private func reload() {
        categories = model.core.liveCategories(playlistId: playlist.id)
        if let keep = categories.first(where: { $0.id == category?.id }) ?? categories.first {
            select(keep)
        }
    }

    private func select(_ item: LiveCategoryItem) {
        category = item
        channels = model.core.channels(playlistId: playlist.id, categoryId: item.id, offset: 0, limit: pageSize)
    }

    private func more() {
        guard let category, !channels.isEmpty, channels.count % Int(pageSize) == 0 else { return }
        let next = model.core.channels(playlistId: playlist.id, categoryId: category.id, offset: Int32(channels.count), limit: pageSize)
        if !next.isEmpty { channels += next }
    }

    private func choose(_ channel: ChannelItem) async {
        if model.playback.current?.id == channel.id {
            fullScreen = true
            return
        }
        message = nil
        if let address = try? await model.core.liveUrl(playlistId: playlist.id, streamId: channel.id), let url = URL(string: address) {
            model.playback.open(channel, url: url)
            if !model.core.previewEnabled() { fullScreen = true } // aperçu désactivé : plein écran dès le premier clic
        } else {
            message = "Ce fournisseur ne propose pas de flux lisible par l’Apple TV pour l’instant."
        }
    }

    private func toggleFavorite(_ channel: ChannelItem) {
        model.core.setFavorite(playlistId: playlist.id, streamId: channel.id, favorite: !channel.isFavorite)
        reload()
    }
}

private struct ChannelRow: View {
    let channel: ChannelItem
    let playing: Bool

    var body: some View {
        HStack(spacing: 16) {
            ChannelLogo(channel: channel)
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 10) {
                    Text(channel.title).lineLimit(1)
                    if let quality = channel.quality { QualityBadge(text: quality) }
                    if channel.isFavorite { Image(systemName: "star.fill").font(.caption) }
                    if playing { Image(systemName: "speaker.wave.2.fill").font(.caption) }
                }
                if let now = channel.nowTitle {
                    Text(now).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    if let start = channel.nowStartEpochSeconds?.int64Value, let stop = channel.nowStopEpochSeconds?.int64Value {
                        ProgressView(value: TimeText.progress(start: start, stop: stop)).frame(maxWidth: 260)
                    }
                }
            }
        }
    }
}

/// Logo de la chaîne, ou ses initiales s'il n'y en a pas.
struct ChannelLogo: View {
    let channel: ChannelItem

    var body: some View {
        Group {
            if let logo = channel.logoUrl, let url = URL(string: logo) {
                AsyncImage(url: url) { image in
                    image.resizable().scaledToFit()
                } placeholder: {
                    initials
                }
            } else {
                initials
            }
        }
        .frame(width: 80, height: 54)
    }

    private var initials: some View {
        Text(String(channel.title.prefix(2)).uppercased())
            .font(.headline)
            .frame(width: 80, height: 54)
            .background(Color.secondary.opacity(0.25), in: RoundedRectangle(cornerRadius: 8))
    }
}

/// Fiche de la chaîne en aperçu : vidéo, programme en cours et suivant, plein écran.
private struct ChannelSheet: View {
    @EnvironmentObject private var model: AppModel
    @ObservedObject var playback: Playback
    let playlistId: Int64
    let message: String?
    let onFullScreen: () -> Void
    let onProgramme: (ChannelItem) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 20) {
            if let message { Text(message).foregroundStyle(.red) }
            if let channel = playback.current {
                VideoLayerView(player: playback.player)
                    .aspectRatio(16 / 9, contentMode: .fit)
                    .clipShape(RoundedRectangle(cornerRadius: 16))
                    .overlay {
                        if let status = playback.status {
                            Text(status).font(.caption).padding(16).background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12))
                        }
                    }
                HStack(spacing: 12) {
                    Text(channel.title).font(.title3.bold())
                    if let quality = channel.quality { QualityBadge(text: quality) }
                }
                let lines = model.core.nowNext(playlistId: playlistId, epgChannelId: channel.epgChannelId)
                ForEach(Array(lines.enumerated()), id: \.offset) { index, line in
                    VStack(alignment: .leading, spacing: 4) {
                        Text("\(index == 0 ? "En ce moment" : "Ensuite") · \(TimeText.hours(line.startEpochSeconds))–\(TimeText.hours(line.stopEpochSeconds))")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        Text(line.title)
                        if index == 0, let details = line.description_ {
                            Text(details).font(.caption).foregroundStyle(.secondary).lineLimit(3)
                        }
                    }
                }
                HStack(spacing: 20) {
                    Button("Plein écran", action: onFullScreen)
                    Button("Programme TV") { onProgramme(channel) }
                }
            } else {
                Text("Choisis une chaîne : un premier clic l’affiche ici, un second la met en plein écran.")
                    .foregroundStyle(.secondary)
            }
        }
    }
}

/// Une chaîne s'ouvre dans une feuille (programme) : identifiée par son numéro de flux.
extension ChannelItem: @retroactive Identifiable {}
