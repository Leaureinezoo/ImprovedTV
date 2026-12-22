import AVFoundation
import SwiftUI

/// Piste audio ou de sous-titres proposée dans un panneau.
struct VodTrack: Hashable {
    let id: String
    let label: String
    let selected: Bool
}

/// Ce que pilote la barre de commandes : le lecteur d'Apple ou le second lecteur (mpv).
@MainActor
protocol VodTransport: AnyObject {
    var currentPosition: Double { get }
    var currentDuration: Double { get }
    var isPaused: Bool { get }
    func togglePause()
    func seek(by seconds: Double)
    func tracks(audio: Bool) async -> [VodTrack]
    /// [id] nul : sous-titres désactivés.
    func select(audio: Bool, id: String?)
}

/// Commandes des films et épisodes, comme sur Google TV et comme le direct (retour du 20/12) :
/// OK = pause / lecture ; gauche / droite = −10 s / +10 s ; haut = barre et boutons (−10 s, lecture, +10 s, Audio,
/// Sous-titres) ; bas = barre seule ; Menu ferme ce qui est ouvert, puis masque la barre, puis quitte
/// (retour du 22/12 : avancer un peu puis masquer vite la barre, sans quitter l'épisode).
struct VodControlsView: View {
    let transport: VodTransport
    let title: String
    /// Message passager (« Reconnexion… »).
    let message: String?
    let problem: String?
    let onClose: () -> Void

    @State private var overlay: Overlay = .bar
    @State private var hideTask: Task<Void, Never>?
    @State private var tracks: [VodTrack] = []
    @FocusState private var focus: Focus?

    enum Overlay: Equatable { case none, bar, controls, audio, subtitles }
    enum Focus: Hashable { case screen, scrubber, control(Int), track(Int) }

    var body: some View {
        ZStack(alignment: .bottom) {
            // Zone qui reçoit les touches quand aucun bouton n'est affiché.
            Color.clear
                .contentShape(Rectangle())
                .focusable(overlay == .none || overlay == .bar)
                .focused($focus, equals: .screen)
                .onTapGesture { transport.togglePause(); showBar() }
                .onMoveCommand { direction in
                    switch direction {
                    case .left: transport.seek(by: -10); showBar()
                    case .right: transport.seek(by: 10); showBar()
                    case .up: openControls()
                    case .down: showBar()
                    @unknown default: break
                    }
                }
                .onPlayPauseCommand { transport.togglePause(); showBar() }
            if overlay != .none {
                bottomPanel
            }
            if overlay == .audio || overlay == .subtitles {
                trackPanel
            }
            if let problem {
                Text(problem)
                    .multilineTextAlignment(.center)
                    .padding(40)
                    .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
                    .frame(maxHeight: .infinity)
            }
        }
        .ignoresSafeArea()
        .environment(\.colorScheme, .dark) // toujours lisible sur la vidéo, même avec le thème clair
        .onExitCommand(perform: back)
        .onAppear {
            focus = .screen
            showBar()
        }
    }

    /// Titre, barre de progression et temps ; les boutons quand ils sont ouverts.
    private var bottomPanel: some View {
        TimelineView(.periodic(from: .now, by: 0.5)) { _ in
            VStack(alignment: .leading, spacing: 14) {
                if let message { Text(message).font(.headline) }
                Text(title).font(.title3.bold()).lineLimit(1)
                scrubber
                HStack {
                    Text(DurationText.clock(transport.currentPosition))
                    Spacer()
                    if overlay == .bar { Text("▲ commandes").foregroundStyle(.secondary) }
                    Spacer()
                    Text(DurationText.clock(transport.currentDuration))
                }
                .font(.caption)
                .monospacedDigit()
                if overlay != .bar {
                    controlsRow
                }
            }
            .padding(.horizontal, 80)
            .padding(.vertical, 50)
            .foregroundStyle(.white)
            .background(LinearGradient(colors: [.clear, .black.opacity(0.85)], startPoint: .top, endPoint: .bottom))
        }
    }

    /// Barre de progression ; avec les boutons ouverts, elle se sélectionne (haut depuis les boutons) : gauche et
    /// droite y avancent de 10 s, bas revient aux boutons (retour du 22/12).
    private var scrubber: some View {
        let fraction = transport.currentDuration > 0 ? min(transport.currentPosition / transport.currentDuration, 1) : 0
        let selected = focus == .scrubber
        return GeometryReader { geometry in
            ZStack(alignment: .leading) {
                Capsule().fill(.white.opacity(0.3))
                Capsule().fill(.white).frame(width: max(0, geometry.size.width * fraction))
            }
        }
        .frame(height: selected ? 14 : 6)
        .padding(.vertical, selected ? 6 : 10)
        .animation(.easeOut(duration: 0.15), value: selected)
        .focusable(overlay == .controls)
        .focused($focus, equals: .scrubber)
        .onMoveCommand { direction in
            switch direction {
            case .left: transport.seek(by: -10)
            case .right: transport.seek(by: 10)
            case .down: focus = .control(1)
            default: break
            }
        }
        .onTapGesture { transport.togglePause() }
    }

    private var controlsRow: some View {
        HStack(spacing: 28) {
            control(0, "gobackward.10", "−10 s") { transport.seek(by: -10) }
            control(1, transport.isPaused ? "play.fill" : "pause.fill", transport.isPaused ? "Lecture" : "Pause") { transport.togglePause() }
            control(2, "goforward.10", "+10 s") { transport.seek(by: 10) }
            control(3, "speaker.wave.2", "Audio") { Task { await openTracks(audio: true) } }
            control(4, "captions.bubble", "Sous-titres") { Task { await openTracks(audio: false) } }
        }
        .focusSection()
    }

    private func control(_ index: Int, _ symbol: String, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) { Label(label, systemImage: symbol) }
            .focused($focus, equals: .control(index))
    }

    /// Panneau à droite : pistes audio, ou sous-titres (avec « Aucun »).
    private var trackPanel: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(overlay == .audio ? "Audio" : "Sous-titres").font(.headline)
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    if overlay == .subtitles {
                        trackButton(-1, label: "Aucun", selected: !tracks.contains { $0.selected }) { choose(nil) }
                    }
                    ForEach(Array(tracks.enumerated()), id: \.offset) { index, track in
                        trackButton(index, label: track.label, selected: track.selected) { choose(track.id) }
                    }
                    if tracks.isEmpty && overlay == .audio {
                        Text("Une seule piste").foregroundStyle(.secondary)
                    }
                }
                .padding(12)
            }
            .scrollClipDisabled()
        }
        .padding(32)
        .frame(width: 620)
        .frame(maxHeight: 700)
        .foregroundStyle(.white)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
        .padding(60)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
        .focusSection()
    }

    private func trackButton(_ index: Int, label: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack {
                Text(label).lineLimit(1)
                Spacer()
                if selected { Image(systemName: "checkmark") }
            }
        }
        .focused($focus, equals: .track(index))
    }

    private func openControls() {
        hideTask?.cancel()
        overlay = .controls
        focus = .control(1) // sur « Pause » : OK met en pause, gauche et droite pour les autres boutons
    }

    private func openTracks(audio: Bool) async {
        tracks = await transport.tracks(audio: audio)
        overlay = audio ? .audio : .subtitles
        let current = tracks.firstIndex { $0.selected }
        focus = .track(current ?? (audio ? 0 : -1))
    }

    private func choose(_ id: String?) {
        let audio = overlay == .audio
        transport.select(audio: audio, id: id)
        overlay = .controls
        focus = .control(audio ? 3 : 4)
    }

    /// Barre seule quelques secondes (elle reste tant que la lecture est en pause).
    private func showBar() {
        guard overlay == .none || overlay == .bar else { return }
        overlay = .bar
        hideTask?.cancel()
        hideTask = Task {
            try? await Task.sleep(for: .seconds(4))
            guard !Task.isCancelled, overlay == .bar, !transport.isPaused else { return }
            overlay = .none
        }
    }

    private func back() {
        switch overlay {
        case .audio, .subtitles:
            overlay = .controls
            focus = .control(1)
        case .controls:
            overlay = .none
            focus = .screen
        case .bar:
            hideTask?.cancel()
            overlay = .none
            focus = .screen
        case .none:
            onClose()
        }
    }
}
