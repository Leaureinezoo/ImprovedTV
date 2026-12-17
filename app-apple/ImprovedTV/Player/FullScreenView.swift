import AVKit
import ImprovedTVCore
import SwiftUI

/// Plein écran du direct, comme sur Android TV : haut = chaîne précédente, bas = suivante (bandeau 3 s) ;
/// OK = liste des chaînes par-dessus l'image ; droite = rangée d'actions (audio et sous-titres, favori, programme) ;
/// lecture/pause ; Menu ferme ce qui est ouvert, puis revient. La fréquence de la télé est calée sur celle du flux
/// au passage en plein écran (réglage), et reste ensuite.
struct FullScreenView: View {
    @EnvironmentObject private var model: AppModel
    @ObservedObject var playback: Playback
    let playlistId: Int64
    let categoryId: String
    let onClose: () -> Void
    @State private var banner: ChannelItem?
    @State private var bannerTask: Task<Void, Never>?
    @FocusState private var focused: Bool
    @State private var overlay: Overlay = .none
    @State private var programmeFor: ChannelItem?

    private enum Overlay { case none, list, actions, tracks }

    var body: some View {
        ZStack(alignment: .bottomLeading) {
            Color.black.ignoresSafeArea()
            AspectVideoView(player: playback.player, aspect: model.core.aspect()).ignoresSafeArea()
            if let status = playback.status {
                Text(status)
                    .padding(28)
                    .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            if let banner {
                ChannelBanner(channel: banner, lines: model.core.nowNext(playlistId: playlistId, epgChannelId: banner.epgChannelId))
                    .padding(60)
            }
            switch overlay {
            case .tracks:
                if let item = playback.player.currentItem {
                    TracksPanel(item: item, onClose: closeOverlay)
                        .padding(60)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                }
            case .list:
                ChannelListOverlay(playlistId: playlistId, categoryId: categoryId, current: playback.current) { channel in
                    closeOverlay()
                    Task { await open(channel) }
                }
                .padding(60)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
            case .actions:
                if let channel = playback.current {
                    ActionsRow(
                        channel: channel,
                        onTracks: { overlay = .tracks },
                        onFavorite: {
                            model.core.setFavorite(playlistId: playlistId, streamId: channel.id, favorite: !channel.isFavorite)
                            closeOverlay()
                        },
                        onProgramme: { closeOverlay(); programmeFor = channel }
                    )
                    .padding(60)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                }
            case .none:
                EmptyView()
            }
        }
        .focusable(overlay == .none)
        .focused($focused)
        .onTapGesture { overlay = .list } // bouton central : liste des chaînes
        .fullScreenCover(item: $programmeFor) { channel in
            ProgrammeView(playlistId: playlistId, channel: channel, onClose: { programmeFor = nil }).environmentObject(model)
        }
        .onAppear {
            focused = true
            showBanner(playback.current)
            matchFrameRate()
        }
        .onMoveCommand { direction in
            guard overlay == .none else { return }
            switch direction {
            case .up: Task { await zap(forward: false) }
            case .down: Task { await zap(forward: true) }
            case .right: overlay = .actions
            default: break
            }
        }
        .onPlayPauseCommand { playback.togglePause() }
        .onExitCommand { if overlay != .none { closeOverlay() } else { onClose() } }
    }

    private func closeOverlay() {
        overlay = .none
        focused = true
    }

    private func open(_ channel: ChannelItem) async {
        showBanner(channel)
        if let address = try? await model.core.liveUrl(playlistId: playlistId, streamId: channel.id), let url = URL(string: address) {
            playback.open(channel, url: url)
        }
    }

    private func zap(forward: Bool) async {
        guard let current = playback.current,
              let next = model.core.zap(playlistId: playlistId, categoryId: categoryId, fromStreamId: current.id, forward: forward) else { return }
        showBanner(next)
        if let address = try? await model.core.liveUrl(playlistId: playlistId, streamId: next.id), let url = URL(string: address) {
            playback.open(next, url: url)
        }
    }

    private func showBanner(_ channel: ChannelItem?) {
        banner = channel
        bannerTask?.cancel()
        bannerTask = Task {
            try? await Task.sleep(for: .seconds(3))
            if !Task.isCancelled { banner = nil }
        }
    }

    private func matchFrameRate() {
        guard model.core.frameRateMatching(), let asset = playback.player.currentItem?.asset else { return }
        // Critères (fréquence, plage dynamique) déduits du flux par AVFoundation.
        let criteria = asset.preferredDisplayCriteria
        let window = UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first
        window?.avDisplayManager.preferredDisplayCriteria = criteria
    }
}

/// Liste des chaînes de la catégorie par-dessus l'image, ouverte sur la chaîne en cours.
private struct ChannelListOverlay: View {
    @EnvironmentObject private var model: AppModel
    let playlistId: Int64
    let categoryId: String
    let current: ChannelItem?
    let onSelect: (ChannelItem) -> Void
    @State private var channels: [ChannelItem] = []
    @FocusState private var focusedId: Int64?

    var body: some View {
        ScrollViewReader { proxy in
            List(channels, id: \.id) { channel in
                Button { onSelect(channel) } label: {
                    HStack(spacing: 16) {
                        ChannelLogo(channel: channel)
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(channel.title).lineLimit(1)
                                if let quality = channel.quality { QualityBadge(text: quality) }
                            }
                            if let now = channel.nowTitle { Text(now).font(.caption).foregroundStyle(.secondary).lineLimit(1) }
                        }
                        Spacer()
                        if channel.id == current?.id { Image(systemName: "play.fill") }
                    }
                }
                .focused($focusedId, equals: channel.id)
                .id(channel.id)
            }
            .frame(width: 720)
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
            .onAppear {
                let id = playlistId
                channels = model.core.channels(playlistId: id, categoryId: categoryId, offset: 0, limit: 500)
                if let current {
                    proxy.scrollTo(current.id, anchor: .center)
                    focusedId = current.id
                }
            }
        }
    }
}

/// Rangée d'actions avec leur nom (comme la rangée d'icônes d'Android TV).
private struct ActionsRow: View {
    let channel: ChannelItem
    let onTracks: () -> Void
    let onFavorite: () -> Void
    let onProgramme: () -> Void

    var body: some View {
        HStack(spacing: 32) {
            Button(action: onTracks) { Label("Audio et sous-titres", systemImage: "captions.bubble") }
            Button(action: onFavorite) {
                Label(channel.isFavorite ? "Retirer des favoris" : "Favori", systemImage: channel.isFavorite ? "star.fill" : "star")
            }
            Button(action: onProgramme) { Label("Programme TV", systemImage: "list.bullet.rectangle") }
        }
        .padding(28)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
    }
}

/// Bandeau : nom, badge, programme en cours et suivant.
struct ChannelBanner: View {
    let channel: ChannelItem
    let lines: [ProgrammeLine]

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 12) {
                Text(channel.title).font(.title2.bold())
                if let quality = channel.quality { QualityBadge(text: quality) }
            }
            ForEach(Array(lines.enumerated()), id: \.offset) { index, line in
                Text("\(index == 0 ? "En ce moment" : "Ensuite") · \(TimeText.hours(line.startEpochSeconds)) \(line.title)")
                    .foregroundStyle(index == 0 ? .primary : .secondary)
            }
        }
        .padding(28)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
    }
}

struct QualityBadge: View {
    let text: String
    var body: some View {
        Text(text)
            .font(.caption.bold())
            .padding(.horizontal, 8)
            .padding(.vertical, 2)
            .overlay(RoundedRectangle(cornerRadius: 6).stroke(.secondary))
    }
}

enum TimeText {
    private static let formatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "fr_FR")
        f.dateFormat = "HH:mm"
        return f
    }()

    static func hours(_ epochSeconds: Int64) -> String {
        formatter.string(from: Date(timeIntervalSince1970: TimeInterval(epochSeconds)))
    }

    /// Avancement du programme en cours (0 à 1).
    static func progress(start: Int64, stop: Int64) -> Double {
        let now = Date().timeIntervalSince1970
        guard stop > start else { return 0 }
        return min(max((now - Double(start)) / Double(stop - start), 0), 1)
    }
}

/// Pistes audio et sous-titres du flux en cours (groupes de sélection d'AVFoundation).
struct TracksPanel: View {
    let item: AVPlayerItem
    let onClose: () -> Void
    @State private var audio: AVMediaSelectionGroup?
    @State private var subtitles: AVMediaSelectionGroup?
    @State private var revision = 0

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("Audio").font(.headline)
            if let audio {
                ForEach(audio.options, id: \.self) { option in
                    choice(option.displayName, selected: item.currentMediaSelection.selectedMediaOption(in: audio) == option) {
                        item.select(option, in: audio)
                    }
                }
            } else {
                Text("Une seule piste").foregroundStyle(.secondary)
            }
            Text("Sous-titres").font(.headline).padding(.top, 8)
            if let subtitles {
                choice("Aucun", selected: item.currentMediaSelection.selectedMediaOption(in: subtitles) == nil) {
                    item.select(nil, in: subtitles)
                }
                ForEach(subtitles.options, id: \.self) { option in
                    choice(option.displayName, selected: item.currentMediaSelection.selectedMediaOption(in: subtitles) == option) {
                        item.select(option, in: subtitles)
                    }
                }
            } else {
                Text("Aucun sous-titre dans ce flux").foregroundStyle(.secondary)
            }
            Button("Fermer", action: onClose)
        }
        .id(revision)
        .padding(32)
        .frame(width: 560, alignment: .leading)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
        .task {
            audio = try? await item.asset.loadMediaSelectionGroup(for: .audible)
            subtitles = try? await item.asset.loadMediaSelectionGroup(for: .legible)
        }
    }

    private func choice(_ title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button {
            action()
            revision += 1
        } label: {
            HStack {
                Text(title)
                Spacer()
                if selected { Image(systemName: "checkmark") }
            }
        }
    }
}
