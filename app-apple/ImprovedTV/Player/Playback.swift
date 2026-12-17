import AVFoundation
import ImprovedTVCore
import SwiftUI

/// Lecteur unique de l'app (aperçu et plein écran partagent le même flux, comme sur Android).
@MainActor
final class Playback: ObservableObject {
    let player = AVPlayer()
    @Published private(set) var current: ChannelItem?

    func open(_ channel: ChannelItem, url: URL) {
        current = channel
        player.replaceCurrentItem(with: AVPlayerItem(url: url))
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
