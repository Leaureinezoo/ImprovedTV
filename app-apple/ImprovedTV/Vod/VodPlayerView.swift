import AVKit
import ImprovedTVCore
import SwiftUI

/// Ce qu'il faut lire : adresse, titre, position de départ.
struct VodPlayback: Identifiable {
    let id = UUID()
    let title: String
    let url: URL
    let startMs: Int64?
    /// Style des sous-titres (Réglages > Lecteur > Sous-titres).
    var subtitles: SubtitleStyle?
    /// Format de l'image (Réglages > Lecteur), appliqué par le second lecteur.
    var aspect: Int32 = 0
}

/// Lecteur de films et d'épisodes. MP4, MOV, M4V : lecteur d'Apple (commandes natives). MKV, AVI et le reste :
/// second lecteur (mpv). Si le lecteur d'Apple échoue, le second reprend à la même position.
struct VodPlayerView: View {
    let playback: VodPlayback
    let onProgress: (Int64, Int64) -> Void
    let onEnded: () -> Void
    @State private var fallback: VodPlayback?

    /// Extensions lues par AVPlayer ; tout le reste passe par mpv.
    static let appleFormats: Set<String> = ["mp4", "m4v", "mov", "m3u8"]

    static func usesMpv(_ url: URL) -> Bool { !appleFormats.contains(url.pathExtension.lowercased()) }

    var body: some View {
        if let fallback {
            MpvPlayerView(playback: fallback, onProgress: onProgress, onEnded: onEnded)
        } else if Self.usesMpv(playback.url) {
            MpvPlayerView(playback: playback, onProgress: onProgress, onEnded: onEnded)
        } else {
            AppleVodPlayerView(playback: playback, onProgress: onProgress, onEnded: onEnded) { positionMs in
                fallback = VodPlayback(title: playback.title, url: playback.url, startMs: positionMs ?? playback.startMs, subtitles: playback.subtitles, aspect: playback.aspect)
            }
        }
    }
}

/// Lecteur d'Apple (MP4…) avec la barre de commandes commune, comme le second lecteur et Google TV.
/// Avancement enregistré toutes les 10 s et en quittant ; fin signalée pour l'épisode suivant.
struct AppleVodPlayerView: View {
    let playback: VodPlayback
    let onProgress: (Int64, Int64) -> Void
    let onEnded: () -> Void
    /// Échec du lecteur d'Apple : position atteinte, pour que le second lecteur reprenne.
    let onFailure: (Int64?) -> Void
    @StateObject private var controller = VodPlayerController()
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            VideoLayerView(player: controller.player).ignoresSafeArea()
            VodControlsView(transport: controller, title: playback.title, message: nil, problem: controller.problem, onClose: { dismiss() })
        }
        .onAppear { controller.start(playback, onProgress: onProgress, onEnded: onEnded, onFailure: onFailure) }
        .onDisappear { controller.finish() }
    }
}

@MainActor
final class VodPlayerController: ObservableObject, VodTransport {
    let player = AVPlayer()
    private var audioGroup: AVMediaSelectionGroup?
    private var subtitleGroup: AVMediaSelectionGroup?

    var currentPosition: Double {
        let seconds = player.currentTime().seconds
        return seconds.isFinite ? seconds : 0
    }

    var currentDuration: Double {
        let seconds = player.currentItem?.duration.seconds ?? 0
        return seconds.isFinite ? seconds : 0
    }

    var isPaused: Bool { player.rate == 0 }

    func togglePause() {
        if player.rate == 0 { player.play() } else { player.pause() }
    }

    func seek(by seconds: Double) {
        let target = max(0, currentPosition + seconds)
        player.seek(to: CMTime(seconds: target, preferredTimescale: 600))
    }

    /// Pistes du fichier (groupes de sélection d'AVFoundation).
    func tracks(audio: Bool) async -> [VodTrack] {
        guard let item = player.currentItem,
              let group = try? await item.asset.loadMediaSelectionGroup(for: audio ? .audible : .legible) else { return [] }
        if audio { audioGroup = group } else { subtitleGroup = group }
        let selected = item.currentMediaSelection.selectedMediaOption(in: group)
        return group.options.enumerated().map { index, option in
            VodTrack(id: String(index), label: option.displayName, selected: option == selected)
        }
    }

    func select(audio: Bool, id: String?) {
        guard let item = player.currentItem, let group = audio ? audioGroup : subtitleGroup else { return }
        guard let id, let index = Int(id), group.options.indices.contains(index) else {
            if !audio { item.select(nil, in: group) }
            return
        }
        item.select(group.options[index], in: group)
    }
    @Published var problem: String?
    private var timeObserver: Any?
    private var statusObservation: NSKeyValueObservation?
    private var endObserver: NSObjectProtocol?
    private var playingObservation: NSKeyValueObservation?
    private var onProgress: ((Int64, Int64) -> Void)?
    /// Coupure du serveur qui ressemble à une fin : réouverture à la même position (règles du cœur).
    private let recovery = PlaybackRecovery(isVod: true, canTryOtherFormat: false)

    func start(_ playback: VodPlayback, onProgress: @escaping (Int64, Int64) -> Void, onEnded: @escaping () -> Void, onFailure: @escaping (Int64?) -> Void) {
        self.onProgress = onProgress
        let item = AVPlayerItem(url: playback.url)
        if let style = playback.subtitles { item.textStyleRules = SubtitleStyling.rules(style) }
        statusObservation = item.observe(\.status) { [weak self] item, _ in
            guard item.status == .failed else { return }
            Task { @MainActor in
                guard let self else { return }
                let seconds = item.currentTime().seconds
                self.finish()
                onFailure(seconds.isFinite && seconds > 0 ? Int64(seconds * 1000) : nil)
            }
        }
        endObserver = NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main) { [weak self] _ in
            Task { @MainActor in
                guard let self else { return }
                let position = item.currentTime().seconds, duration = item.duration.seconds
                let action = self.recovery.onEnded(
                    positionMs: position.isFinite ? Int64(position * 1000) : 0,
                    durationMs: duration.isFinite ? Int64(duration * 1000) : 0
                )
                if action is RecoveryActionReconnect, position.isFinite {
                    try? await Task.sleep(for: .seconds(2))
                    await self.player.seek(to: CMTime(seconds: position, preferredTimescale: 1000))
                    self.player.play()
                } else {
                    onEnded()
                }
            }
        }
        playingObservation = player.observe(\.timeControlStatus) { [weak self] _, _ in
            Task { @MainActor in
                guard let self else { return }
                let status = self.player.timeControlStatus
                ScreenAwake.set(status != .paused, for: self)
                if status == .playing { self.recovery.onFirstFrame() }
            }
        }
        player.replaceCurrentItem(with: item)
        if let start = playback.startMs, start > 0 {
            player.seek(to: CMTime(value: start, timescale: 1000))
        }
        timeObserver = player.addPeriodicTimeObserver(forInterval: CMTime(seconds: 10, preferredTimescale: 1), queue: .main) { [weak self] _ in
            Task { @MainActor in self?.report() }
        }
        player.play()
    }

    func finish() {
        report()
        player.pause()
        if let timeObserver { player.removeTimeObserver(timeObserver) }
        if let endObserver { NotificationCenter.default.removeObserver(endObserver) }
        timeObserver = nil
        endObserver = nil
        statusObservation = nil
        playingObservation = nil
        player.replaceCurrentItem(with: nil)
        ScreenAwake.set(false, for: self)
    }

    private func report() {
        guard let item = player.currentItem else { return }
        let position = item.currentTime().seconds
        let duration = item.duration.seconds
        guard position.isFinite, duration.isFinite, duration > 0 else { return }
        onProgress?(Int64(position * 1000), Int64(duration * 1000))
    }
}

enum DurationText {
    /// 1 h 05, 42 min.
    static func of(milliseconds: Int64) -> String {
        let minutes = Int(milliseconds / 60_000)
        return minutes >= 60 ? "\(minutes / 60) h \(String(format: "%02d", minutes % 60))" : "\(minutes) min"
    }

    /// 1:05:09, 42:07.
    static func clock(_ seconds: Double) -> String {
        guard seconds.isFinite, seconds > 0 else { return "0:00" }
        let total = Int(seconds)
        let (h, m, s) = (total / 3600, total / 60 % 60, total % 60)
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
    }
}
