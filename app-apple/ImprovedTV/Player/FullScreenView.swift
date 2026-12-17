import AVKit
import ImprovedTVCore
import SwiftUI

/// Plein écran du direct : haut = chaîne précédente, bas = suivante (bandeau 3 s) ; lecture/pause ; Menu = retour.
/// La fréquence de la télé est calée sur celle du flux au passage en plein écran (réglage), et reste ensuite.
struct FullScreenView: View {
    @EnvironmentObject private var model: AppModel
    @ObservedObject var playback: Playback
    let playlistId: Int64
    let categoryId: String
    let onClose: () -> Void
    @State private var banner: ChannelItem?
    @State private var bannerTask: Task<Void, Never>?
    @FocusState private var focused: Bool

    var body: some View {
        ZStack(alignment: .bottomLeading) {
            Color.black.ignoresSafeArea()
            VideoLayerView(player: playback.player).ignoresSafeArea()
            if let banner {
                ChannelBanner(channel: banner, lines: model.core.nowNext(playlistId: playlistId, epgChannelId: banner.epgChannelId))
                    .padding(60)
            }
        }
        .focusable()
        .focused($focused)
        .onAppear {
            focused = true
            showBanner(playback.current)
            matchFrameRate()
        }
        .onMoveCommand { direction in
            switch direction {
            case .up: Task { await zap(forward: false) }
            case .down: Task { await zap(forward: true) }
            default: break
            }
        }
        .onPlayPauseCommand { playback.togglePause() }
        .onExitCommand(perform: onClose)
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
