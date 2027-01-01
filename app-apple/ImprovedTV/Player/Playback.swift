import AVFoundation
import ImprovedTVCore
import SwiftUI

/// Lecteur unique de l'app (aperçu et plein écran partagent le même flux, comme sur Android).
/// Coupure du direct : jusqu'à 3 réouvertures espacées de 2 s (règles du cœur, PlaybackRecovery) ; un flux qui reste
/// bloqué [stallTimeout] compte comme une coupure. La cause de chaque coupure est notée dans [cuts].
/// À chaque ouverture, une seule session est créée chez le fournisseur (LiveSession, dans le cœur) : AVPlayer et les
/// lectures annexes (fréquence, pistes) restent dessus au lieu de s'éjecter. Trois refus HTTP 509 en 3 min malgré cela :
/// l'abonnement est utilisé ailleurs, la lecture s'arrête.
@MainActor
final class Playback: ObservableObject {
    /// Mesuré le 29/12 : le fournisseur laisse jusqu'à 15 s entre deux mises à jour de la liste M3U8. Un délai plus
    /// court rouvrirait un flux sain qu'AVPlayer reprend tout seul.
    static let stallTimeout: TimeInterval = 25
    let player = AVPlayer()
    @Published private(set) var current: ChannelItem?
    /// Message sur l'image : « Reconnexion… », ou l'abandon après plusieurs essais.
    @Published private(set) var status: String?
    /// Lecture abandonnée : `resume()` ou un nouveau choix de la chaîne la relance.
    @Published private(set) var gaveUp = false
    /// Dernières coupures, la plus récente d'abord (Réglages > Lecteur > Coupures du direct).
    @Published private(set) var cuts: [String] = []
    /// Style des sous-titres, relu à chaque ouverture (Réglages > Lecteur > Sous-titres).
    var subtitleStyle: (() -> SubtitleStyle)?
    /// Adresse de session du direct pour une adresse d'origine ; nil : ouvrir l'adresse d'origine.
    var openSession: ((String) async -> String?)?
    /// Flux en cours d'ouverture (pas encore confié au lecteur).
    @Published private(set) var opening = false
    private var url: URL?
    /// L'adresse de session n'a jamais démarré : adresse d'origine jusqu'au prochain choix de chaîne.
    private var useOrigin = false
    private var recovery = PlaybackRecovery(isVod: false, canTryOtherFormat: false)
    private var observations: [NSKeyValueObservation] = []
    private var notifications: [NSObjectProtocol] = []
    private var retry: Task<Void, Never>?
    private var stallWatch: Task<Void, Never>?
    private var loadedAt = Date()
    private var stalledAt: Date?

    func open(_ channel: ChannelItem, url: URL) {
        current = channel
        self.url = url
        useOrigin = false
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
        ScreenAwake.set(false, for: self)
        current = nil
        url = nil
        opening = false
        status = nil
        gaveUp = false
    }

    private func load(_ url: URL) {
        clearWatchers()
        player.replaceCurrentItem(with: nil) // l'ancienne session ne doit plus rien demander
        opening = true
        guard let openSession, !useOrigin else { return start(url) }
        retry = Task { [weak self] in
            let session = await openSession(url.absoluteString).flatMap { URL(string: $0) }
            guard !Task.isCancelled, let self, self.url == url else { return }
            self.start(session ?? url)
        }
    }

    private func start(_ address: URL) {
        loadedAt = Date()
        stalledAt = nil
        // L'adresse de session n'a pas d'extension .m3u8 : le type est donné explicitement.
        let asset = AVURLAsset(url: address, options: [AVURLAssetOverrideMIMETypeKey: "application/vnd.apple.mpegurl"])
        let item = AVPlayerItem(asset: asset)
        if let style = subtitleStyle?() { item.textStyleRules = SubtitleStyling.rules(style) }
        observations.append(item.observe(\.status) { [weak self] item, _ in
            guard item.status == .failed else { return }
            let reason = "échec : " + (CutJournal.text(item.error) ?? "sans détail")
            Task { @MainActor in self?.failed(reason) }
        })
        observations.append(player.observe(\.timeControlStatus) { [weak self] _, _ in
            Task { @MainActor in
                guard let self, self.current != nil, !self.gaveUp else { return }
                let status = self.player.timeControlStatus
                // Pendant une reconnexion, l'écran reste allumé ; seule une vraie pause permet la veille.
                if !self.opening { ScreenAwake.set(status != .paused, for: self) }
                if status == .playing { self.playing() }
            }
        })
        let center = NotificationCenter.default
        // Un direct qui « se termine » ou s'interrompt est une coupure.
        notifications.append(center.addObserver(forName: AVPlayerItem.failedToPlayToEndTimeNotification, object: item, queue: .main) { [weak self] note in
            let error = note.userInfo?[AVPlayerItemFailedToPlayToEndTimeErrorKey] as? Error
            let reason = "interrompu : " + (CutJournal.text(error) ?? "sans détail")
            Task { @MainActor in self?.failed(reason) }
        })
        notifications.append(center.addObserver(forName: AVPlayerItem.didPlayToEndTimeNotification, object: item, queue: .main) { [weak self] _ in
            Task { @MainActor in self?.failed("fin du flux") }
        })
        notifications.append(center.addObserver(forName: AVPlayerItem.playbackStalledNotification, object: item, queue: .main) { [weak self] _ in
            Task { @MainActor in self?.stalled() }
        })
        player.replaceCurrentItem(with: item)
        player.play()
        opening = false
        ScreenAwake.set(true, for: self)
    }

    private func playing() {
        recovery.onFirstFrame()
        status = nil
        stallWatch?.cancel()
        if let stalledAt { note("image figée \(Int(Date().timeIntervalSince(stalledAt))) s, repartie seule") }
        stalledAt = nil
    }

    private func stalled() {
        stallWatch?.cancel()
        stalledAt = Date()
        stallWatch = Task { [weak self] in
            try? await Task.sleep(for: .seconds(Self.stallTimeout))
            guard !Task.isCancelled, let self, self.player.timeControlStatus != .playing else { return }
            self.failed("image figée \(Int(Self.stallTimeout)) s, flux rouvert")
        }
    }

    /// Une ligne du journal : heure, chaîne, durée depuis l'ouverture du flux, cause, dernière erreur HLS d'Apple.
    private func note(_ reason: String) {
        let time = Date().formatted(date: .omitted, time: .standard)
        let hls = player.currentItem?.errorLog()?.events.last.map {
            " · HLS : " + CutJournal.text(domain: $0.errorDomain, status: $0.errorStatusCode, comment: $0.errorComment)
        }
        let line = "\(time) · \(current?.title ?? "?") · après \(Int(Date().timeIntervalSince(loadedAt))) s · \(reason)\(hls ?? "")"
        cuts = Array(([line] + cuts).prefix(CutJournal.limit))
    }

    private func failed(_ reason: String) {
        guard let url, current != nil else { return }
        note(reason)
        stallWatch?.cancel()
        stalledAt = nil
        if !recovery.everPlayed, !useOrigin, openSession != nil {
            useOrigin = true
            return load(url)
        }
        // Seul un refus HTTP 509 compte pour « abonnement utilisé ailleurs » ; le reste est une coupure ordinaire.
        let refused = CutJournal.usedElsewhere(comment: player.currentItem?.errorLog()?.events.last?.errorComment)
        let action = refused ? recovery.onEnded(positionMs: 0, durationMs: 0) : recovery.onError()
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
            opening = false
            ScreenAwake.set(false, for: self)
            status = action is RecoveryActionUsedElsewhere
                ? "Le fournisseur a coupé le direct plusieurs fois : ton abonnement est sans doute utilisé sur un autre appareil. Arrête-le, puis appuie sur Lecture/Pause ou choisis à nouveau la chaîne."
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
