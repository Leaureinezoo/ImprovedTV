import AVKit
import SwiftUI

/// Ce qu'il faut lire : adresse, titre, position de départ.
struct VodPlayback: Identifiable {
    let id = UUID()
    let title: String
    let url: URL
    let startMs: Int64?
}

/// Lecteur de films et d'épisodes : commandes natives d'Apple (pause, avance et retour, pistes, sous-titres).
/// Avancement enregistré toutes les 10 s et en quittant ; fin signalée pour l'épisode suivant.
struct VodPlayerView: View {
    let playback: VodPlayback
    let onProgress: (Int64, Int64) -> Void
    let onEnded: () -> Void
    @StateObject private var controller = VodPlayerController()

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            VideoPlayer(player: controller.player).ignoresSafeArea()
            if let problem = controller.problem {
                VStack(spacing: 16) {
                    Image(systemName: "exclamationmark.triangle.fill").font(.largeTitle)
                    Text(problem).multilineTextAlignment(.center)
                }
                .padding(40)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
            }
        }
        .onAppear { controller.start(playback, onProgress: onProgress, onEnded: onEnded) }
        .onDisappear { controller.finish() }
    }
}

@MainActor
final class VodPlayerController: ObservableObject {
    let player = AVPlayer()
    @Published var problem: String?
    private var timeObserver: Any?
    private var statusObservation: NSKeyValueObservation?
    private var endObserver: NSObjectProtocol?
    private var onProgress: ((Int64, Int64) -> Void)?

    func start(_ playback: VodPlayback, onProgress: @escaping (Int64, Int64) -> Void, onEnded: @escaping () -> Void) {
        self.onProgress = onProgress
        let item = AVPlayerItem(url: playback.url)
        statusObservation = item.observe(\.status) { [weak self] item, _ in
            guard item.status == .failed else { return }
            Task { @MainActor in
                self?.problem = playback.url.pathExtension.lowercased() == "mkv" || playback.url.pathExtension.lowercased() == "avi"
                    ? "Ce format (\(playback.url.pathExtension.uppercased())) n’est pas encore lisible sur l’Apple TV.\nLa prise en charge arrive avec le second lecteur."
                    : "Lecture impossible : \(item.error?.localizedDescription ?? "erreur inconnue")"
            }
        }
        endObserver = NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main) { _ in
            Task { @MainActor in onEnded() }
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
        player.replaceCurrentItem(with: nil)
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
}
