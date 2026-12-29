import AVFoundation
import ImprovedTVCore
import SwiftUI

/// Lecteur unique de l'app (aperçu et plein écran partagent le même flux, comme sur Android).
/// Coupure du direct : jusqu'à 3 réouvertures espacées de 2 s (règles du cœur, PlaybackRecovery) ; un flux qui reste
/// bloqué 8 s compte comme une coupure. Trois coupures en 3 min : l'abonnement est sans doute utilisé ailleurs, la
/// lecture s'arrête au lieu d'éjecter l'autre appareil sans fin.
@MainActor
final class Playback: ObservableObject {
    let player = AVPlayer()
    @Published private(set) var current: ChannelItem?
    /// Message sur l'image : « Reconnexion… », ou l'abandon après plusieurs essais.
    @Published private(set) var status: String?
    /// Lecture abandonnée : `resume()` ou un nouveau choix de la chaîne la relance.
    @Published private(set) var gaveUp = false
    /// Style des sous-titres, relu à chaque ouverture (Réglages > Lecteur > Sous-titres).
    var subtitleStyle: (() -> SubtitleStyle)?
    private var url: URL?
    private var recovery = PlaybackRecovery(isVod: false, canTryOtherFormat: false)
    private var observations: [NSKeyValueObservation] = []
    private var notifications: [NSObjectProtocol] = []
    private var retry: Task<Void, Never>?
    private var stallWatch: Task<Void, Never>?

    func open(_ channel: ChannelItem, url: URL) {
        current = channel
        self.url = url
        recovery = PlaybackRecovery(isVod: false, canTryOtherFormat: false)
        status = nil
        gaveUp = false
        load(url)
    }

    /// Relance la chaîne abandonnée, à la demande de l'utilisateur.
    func resume() {
        guard gaveUp, let url else { return }
        recovery.restart()
        gaveUp = false
        status = nil
        load(url)
    }

    func stop() {
        clearWatchers()
        player.pause()
        player.replaceCurrentItem(with: nil)
        current = nil
        url = nil
        status = nil
        gaveUp = false
    }

    private func load(_ url: URL) {
        clearWatchers()
        let item = AVPlayerItem(url: url)
        if let style = subtitleStyle?() { item.textStyleRules = SubtitleStyling.rules(style) }
        observations.append(item.observe(\.status) { [weak self] item, _ in
            guard item.status == .failed else { return }
            Task { @MainActor in self?.failed() }
        })
        observations.append(player.observe(\.timeControlStatus) { [weak self] player, _ in
            guard player.timeControlStatus == .playing else { return }
            Task { @MainActor in self?.playing() }
        })
        let center = NotificationCenter.default
        // Un direct qui « se termine » ou s'interrompt est une coupure.
        for name in [AVPlayerItem.failedToPlayToEndTimeNotification, AVPlayerItem.didPlayToEndTimeNotification] {
            notifications.append(center.addObserver(forName: name, object: item, queue: .main) { [weak self] _ in
                Task { @MainActor in self?.failed() }
            })
        }
        notifications.append(center.addObserver(forName: AVPlayerItem.playbackStalledNotification, object: item, queue: .main) { [weak self] _ in
            Task { @MainActor in self?.stalled() }
        })
        player.replaceCurrentItem(with: item)
        player.play()
    }

    private func playing() {
        recovery.onFirstFrame()
        status = nil
        stallWatch?.cancel()
    }

    private func stalled() {
        stallWatch?.cancel()
        stallWatch = Task { [weak self] in
            try? await Task.sleep(for: .seconds(8))
            guard !Task.isCancelled, let self, self.player.timeControlStatus != .playing else { return }
            self.failed()
        }
    }

    private func failed() {
        guard let url, current != nil else { return }
        stallWatch?.cancel()
        let action = recovery.onEnded(positionMs: 0, durationMs: 0)
        if action is RecoveryActionReconnect {
            status = "Reconnexion…"
            retry?.cancel()
            retry = Task { [weak self] in
                try? await Task.sleep(for: .seconds(2))
                guard !Task.isCancelled, let self, self.url == url else { return }
                self.load(url)
            }
        } else {
            // Flux retiré : en pause, il continuerait d'occuper la connexion de l'abonnement.
            clearWatchers()
            player.pause()
            player.replaceCurrentItem(with: nil)
            gaveUp = true
            status = action is RecoveryActionUsedElsewhere
                ? "Le direct a été coupé plusieurs fois de suite. Ton abonnement est sans doute utilisé sur un autre appareil. Arrête-le, puis appuie sur Lecture/Pause ou choisis à nouveau la chaîne."
                : "Le direct ne répond plus. Appuie sur Lecture/Pause ou choisis à nouveau la chaîne pour réessayer."
        }
    }

    private func clearWatchers() {
        retry?.cancel()
        stallWatch?.cancel()
        observations.forEach { $0.invalidate() }
        observations = []
        notifications.forEach { NotificationCenter.default.removeObserver($0) }
        notifications = []
    }

    func togglePause() {
        if gaveUp { resume() } else if player.rate == 0 { player.play() } else { player.pause() }
    }
}

/// Vidéo du lecteur partagé, sans commandes (aperçu dans la fiche, plein écran).
struct VideoLayerView: UIViewRepresentable {
    let player: AVPlayer
    var gravity: AVLayerVideoGravity = .resizeAspect

    func makeUIView(context: Context) -> PlayerLayerView {
        let view = PlayerLayerView()
        view.backgroundColor = .black
        view.playerLayer.videoGravity = gravity
        view.playerLayer.player = player
        return view
    }

    func updateUIView(_ view: PlayerLayerView, context: Context) {
        view.playerLayer.player = player
        view.playerLayer.videoGravity = gravity
    }
}

/// Vidéo au format choisi (Réglages > Lecteur) : 0 ajusté, 1 remplir, 2 16:9, 3 4:3 (partagé avec Android).
struct AspectVideoView: View {
    let player: AVPlayer
    let aspect: Int32

    var body: some View {
        switch aspect {
        case 1: VideoLayerView(player: player, gravity: .resizeAspectFill)
        case 2: VideoLayerView(player: player, gravity: .resize).aspectRatio(16 / 9, contentMode: .fit)
        case 3: VideoLayerView(player: player, gravity: .resize).aspectRatio(4 / 3, contentMode: .fit)
        default: VideoLayerView(player: player, gravity: .resizeAspect)
        }
    }

    /// Options équivalentes pour le second lecteur (mpv).
    static func mpvOptions(_ aspect: Int32) -> [(String, String)] {
        switch aspect {
        case 1: return [("panscan", "1.0")]
        case 2: return [("video-aspect-override", "16:9")]
        case 3: return [("video-aspect-override", "4:3")]
        default: return []
        }
    }
}

final class PlayerLayerView: UIView {
    override static var layerClass: AnyClass { AVPlayerLayer.self }
    var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }
}
