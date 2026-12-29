import ImprovedTVCore
import SwiftUI

/// Direct en trois colonnes (comme sur Android TV) : catégories, chaînes, fiche avec aperçu.
/// Premier clic sur une chaîne : aperçu dans la fiche (sans calage de fréquence) ; second clic : plein écran,
/// sans rouvrir le flux. Droite depuis la liste : boutons de la fiche (plein écran, programme, favori).
/// Appui long sur une chaîne : favori.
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
        HStack(alignment: .top, spacing: 40) {
            categoryColumn
                .frame(width: 460)
                .focusSection()
            channelColumn
                .frame(width: 700)
                .focusSection()
            ChannelSheet(
                playback: model.playback,
                playlistId: playlist.id,
                message: message,
                onFullScreen: { fullScreen = true },
                onProgramme: { programmeFor = $0 },
                onFavorite: toggleFavorite
            )
            .frame(maxWidth: .infinity, alignment: .topLeading)
            .focusSection()
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .padding(.horizontal, Layout.side)
        .ignoresSafeArea(edges: [.horizontal, .bottom]) // mêmes marges que Films et Séries ; listes jusqu'en bas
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
        .scrollClipDisabled() // la ligne choisie grossit sans être coupée sur les bords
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
                Text(category?.id == AppleCore.companion.FAVORITES
                     ? "Aucun favori : bouton étoile de la fiche, ou appui long sur une chaîne."
                     : "Aucune chaîne dans cette catégorie.")
                    .foregroundStyle(.secondary)
            }
        }
        .scrollClipDisabled()
        .id(category?.id ?? "") // nouvelle catégorie : la liste repart du haut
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
            model.playback.resume() // sans effet si la chaîne est en cours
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
        let favorite = !model.core.isFavoriteChannel(playlistId: playlist.id, streamId: channel.id)
        model.core.setFavorite(playlistId: playlist.id, streamId: channel.id, favorite: favorite)
        reload()
    }
}

/// Ligne de chaîne : logo, nom, badge, programme en cours ; favori et son à droite.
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
                }
                if let now = channel.nowTitle {
                    Text(now).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    if let start = channel.nowStartEpochSeconds?.int64Value, let stop = channel.nowStopEpochSeconds?.int64Value {
                        ProgressView(value: TimeText.progress(start: start, stop: stop)).frame(maxWidth: 300)
                    }
                }
            }
            Spacer(minLength: 12)
            if channel.isFavorite { Image(systemName: "star.fill").font(.caption) }
            if playing { Text("En cours").font(.caption2.bold()).foregroundStyle(Color.accentColor) } // chaîne affichée dans la fiche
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

/// Fiche de la chaîne en aperçu : vidéo, programme en cours (horaires, avancement, résumé) et suivant ; boutons.
private struct ChannelSheet: View {
    @EnvironmentObject private var model: AppModel
    @ObservedObject var playback: Playback
    let playlistId: Int64
    let message: String?
    let onFullScreen: () -> Void
    let onProgramme: (ChannelItem) -> Void
    let onFavorite: (ChannelItem) -> Void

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
                ChannelInfo(playlistId: playlistId, channel: channel, showDescription: false)
                HStack(spacing: 20) {
                    Button(action: onFullScreen) { Image(systemName: "arrow.up.left.and.arrow.down.right") }
                        .accessibilityLabel("Plein écran")
                    Button { onProgramme(channel) } label: { Image(systemName: "list.bullet.rectangle") }
                        .accessibilityLabel("Programme TV")
                    Button { onFavorite(channel) } label: {
                        Image(systemName: isFavorite(channel) ? "star.fill" : "star")
                    }
                    .accessibilityLabel("Favori")
                }
            } else {
                Text("Choisis une chaîne : un premier clic l’affiche ici, un second la met en plein écran.")
                    .foregroundStyle(.secondary)
            }
        }
    }

    private func isFavorite(_ channel: ChannelItem) -> Bool {
        _ = model.catalogVersion // relu après un changement
        return model.core.isFavoriteChannel(playlistId: playlistId, streamId: channel.id)
    }
}

/// Programme en cours (horaires, avancement) et suivant, par leur nom ; le résumé seulement si [showDescription].
/// Sans guide pour cette chaîne : guide court du fournisseur (comme le programme TV).
struct ChannelInfo: View {
    @EnvironmentObject private var model: AppModel
    let playlistId: Int64
    let channel: ChannelItem
    var showDescription = false
    @State private var lines: [ProgrammeLine] = []

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            ForEach(Array(lines.prefix(2).enumerated()), id: \.offset) { index, line in
                VStack(alignment: .leading, spacing: 4) {
                    Text("\(index == 0 ? "En ce moment" : "Ensuite") · \(TimeText.hours(line.startEpochSeconds))–\(TimeText.hours(line.stopEpochSeconds))")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text(line.title).font(index == 0 ? .headline : .body)
                    if index == 0 {
                        ProgressView(value: TimeText.progress(start: line.startEpochSeconds, stop: line.stopEpochSeconds)).frame(maxWidth: 420)
                        if showDescription, let details = line.description_ {
                            Text(details).font(.caption).foregroundStyle(.secondary).lineLimit(4)
                        }
                    }
                }
            }
            if lines.isEmpty {
                Text("Pas de programme pour cette chaîne.").font(.caption).foregroundStyle(.secondary)
            }
        }
        .task(id: channel.id) { await load() }
    }

    private func load() async {
        let guide = model.core.nowNext(playlistId: playlistId, epgChannelId: channel.epgChannelId)
        if !guide.isEmpty {
            lines = guide
            return
        }
        let now = Int64(Date().timeIntervalSince1970)
        let programme = (try? await model.core.vod.programme(playlistId: playlistId, streamId: channel.id, epgChannelId: channel.epgChannelId)) ?? []
        lines = Array(programme.filter { $0.stopEpochSeconds > now }.prefix(2))
    }
}

/// Une chaîne s'ouvre dans une feuille (programme) : identifiée par son numéro de flux.
extension ChannelItem: @retroactive Identifiable {}
