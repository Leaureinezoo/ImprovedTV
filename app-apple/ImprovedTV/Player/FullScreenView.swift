import AVKit
import ImprovedTVCore
import SwiftUI

/// Plein écran du direct : gauche = chaîne précédente, droite = suivante (bandeau) ; OK = programme en cours et
/// suivant, OK de nouveau = leur résumé, puis OK les masque ; haut = rangée d'actions (audio et sous-titres, favori, programme) ;
/// lecture/pause ; Menu ferme ce qui est ouvert, puis revient à la liste. La fréquence de la télé est calée sur celle
/// du flux au passage en plein écran (réglage), et reste ensuite.
struct FullScreenView: View {
    @EnvironmentObject private var model: AppModel
    @ObservedObject var playback: Playback
    let playlistId: Int64
    let categoryId: String
    let onClose: () -> Void
    @State private var banner: ChannelItem?
    @State private var bannerDetails = false
    @State private var bannerTask: Task<Void, Never>?
    @FocusState private var focus: Focus?
    @State private var overlay: Overlay = .none
    @State private var programmeFor: ChannelItem?
    @State private var frameRateMatched = false

    private enum Overlay { case none, actions, tracks }
    enum Focus: Hashable { case screen, action(Int) }

    var body: some View {
        ZStack(alignment: .bottomLeading) {
            screen
            switch overlay {
            case .tracks:
                if let item = playback.player.currentItem {
                    TracksPanel(item: item, onClose: closeOverlay)
                        .padding(60)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                        .focusSection()
                }
            case .actions:
                if let channel = playback.current {
                    ActionsRow(
                        favorite: model.core.isFavoriteChannel(playlistId: playlistId, streamId: channel.id),
                        focus: $focus,
                        onTracks: { overlay = .tracks },
                        onFavorite: {
                            let favorite = !model.core.isFavoriteChannel(playlistId: playlistId, streamId: channel.id)
                            model.core.setFavorite(playlistId: playlistId, streamId: channel.id, favorite: favorite)
                            closeOverlay()
                        },
                        onProgramme: { closeOverlay(); programmeFor = channel }
                    )
                    .padding(60)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
                }
            case .none:
                EmptyView()
            }
        }
        .fullScreenCover(item: $programmeFor) { channel in
            ProgrammeView(playlistId: playlistId, channel: channel, onClose: { programmeFor = nil }).environmentObject(model)
        }
        .onAppear {
            focus = .screen
            showBanner(playback.current)
            matchFrameRate()
        }
        // Aperçu désactivé : le plein écran s'ouvre avant le flux.
        .onChange(of: playback.opening) { _, opening in
            if !opening && !frameRateMatched { matchFrameRate() }
        }
        .onChange(of: overlay) { _, value in
            if value == .actions { focus = .action(0) } // la rangée prend la main : on peut choisir un bouton
        }
        // Retour : ferme ce qui est ouvert, puis le bandeau, puis revient à la liste (comme Google TV).
        .onExitCommand {
            if overlay != .none {
                closeOverlay()
            } else if banner != nil {
                hideBanner()
            } else {
                onClose()
            }
        }
    }

    /// Vidéo, état de la connexion et bandeau ; reçoit les touches quand rien n'est ouvert par-dessus.
    private var screen: some View {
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
                ChannelBanner(playlistId: playlistId, channel: banner, details: bannerDetails).padding(60)
            }
        }
        .focusable(overlay == .none)
        .focused($focus, equals: .screen)
        .onTapGesture { toggleInfo() } // OK : infos complètes du programme
        .onMoveCommand { direction in
            guard overlay == .none else { return }
            switch direction {
            case .left: Task { await zap(forward: false) }
            case .right: Task { await zap(forward: true) }
            case .up: overlay = .actions
            case .down: hideBanner()
            @unknown default: break
            }
        }
        .onPlayPauseCommand { playback.togglePause() }
    }

    private func closeOverlay() {
        overlay = .none
        focus = .screen
    }

    /// OK : noms du programme, puis leur résumé, puis plus rien.
    private func toggleInfo() {
        if banner == nil {
            showBanner(playback.current, seconds: 8)
        } else if !bannerDetails {
            showBanner(banner, seconds: 15, details: true)
        } else {
            hideBanner()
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

    private func showBanner(_ channel: ChannelItem?, seconds: Int = 4, details: Bool = false) {
        banner = channel
        bannerDetails = details
        bannerTask?.cancel()
        bannerTask = Task {
            try? await Task.sleep(for: .seconds(seconds))
            if !Task.isCancelled { banner = nil }
        }
    }

    private func hideBanner() {
        bannerTask?.cancel()
        banner = nil
        bannerDetails = false
    }

    private func matchFrameRate() {
        guard model.core.frameRateMatching(), let asset = playback.player.currentItem?.asset else { return }
        frameRateMatched = true
        // Critères (fréquence, plage dynamique) déduits du flux par AVFoundation.
        let criteria = asset.preferredDisplayCriteria
        let window = UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first
        window?.avDisplayManager.preferredDisplayCriteria = criteria
    }
}

/// Rangée d'actions avec leur nom, en haut de l'image (haut depuis le plein écran) ; gauche et droite pour choisir.
private struct ActionsRow: View {
    let favorite: Bool
    var focus: FocusState<FullScreenView.Focus?>.Binding
    let onTracks: () -> Void
    let onFavorite: () -> Void
    let onProgramme: () -> Void

    var body: some View {
        HStack(spacing: 32) {
            Button(action: onTracks) { Label("Audio et sous-titres", systemImage: "captions.bubble") }
                .focused(focus, equals: .action(0))
            Button(action: onFavorite) {
                Label(favorite ? "Retirer des favoris" : "Favori", systemImage: favorite ? "star.fill" : "star")
            }
            .focused(focus, equals: .action(1))
            Button(action: onProgramme) { Label("Programme TV", systemImage: "list.bullet.rectangle") }
                .focused(focus, equals: .action(2))
        }
        .padding(28)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
        .focusSection()
    }
}

/// Bandeau : nom, badge, programme en cours (horaires, avancement) et suivant ; leur résumé si [details].
struct ChannelBanner: View {
    let playlistId: Int64
    let channel: ChannelItem
    var details = false

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                Text(channel.title).font(.title2.bold())
                if let quality = channel.quality { QualityBadge(text: quality) }
            }
            ChannelInfo(playlistId: playlistId, channel: channel, showDescription: details)
            if !details {
                Text("OK : résumé").font(.caption2).foregroundStyle(.secondary)
            }
        }
        .padding(28)
        .frame(maxWidth: 900, alignment: .leading)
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
