import AVFoundation
import ImprovedTVCore
import SwiftUI

/// Lecteur unique de l'app (aperçu et plein écran partagent le même flux, comme sur Android).
@MainActor
final class Playback: ObservableObject {
    let player = AVPlayer()
    @Published private(set) var current: ChannelItem?
    /// Style des sous-titres, relu à chaque ouverture (Réglages > Lecteur > Sous-titres).
    var subtitleStyle: (() -> SubtitleStyle)?

    func open(_ channel: ChannelItem, url: URL) {
        current = channel
        let item = AVPlayerItem(url: url)
        if let style = subtitleStyle?() { item.textStyleRules = SubtitleStyling.rules(style) }
        player.replaceCurrentItem(with: item)
        player.play()
    }

    func stop() {
        player.pause()
        player.replaceCurrentItem(with: nil)
        current = nil
    }

    func togglePause() {
        if player.rate == 0 { player.play() } else { player.pause() }
    }
}

/// Vidéo du lecteur partagé, sans commandes (aperçu dans la fiche, plein écran).
struct VideoLayerView: UIViewRepresentable {
    let player: AVPlayer

    func makeUIView(context: Context) -> PlayerLayerView {
        let view = PlayerLayerView()
        view.backgroundColor = .black
        view.playerLayer.videoGravity = .resizeAspect
        view.playerLayer.player = player
        return view
    }

    func updateUIView(_ view: PlayerLayerView, context: Context) {
        view.playerLayer.player = player
    }
}

final class PlayerLayerView: UIView {
    override static var layerClass: AnyClass { AVPlayerLayer.self }
    var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }
}
