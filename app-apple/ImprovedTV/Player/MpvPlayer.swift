// Second lecteur : libmpv via MPVKit (https://github.com/mpvkit/MPVKit, LGPL-3.0), pour ce qu'AVPlayer ne lit pas
// (MKV, AVI…). Adapté de la démo tvOS de MPVKit (MPVMetalViewController, MetalLayer).
import AVFoundation
import Libmpv
import ImprovedTVCore
import SwiftUI
import UIKit

/// Contournement MoltenVK (taille 1×1 forcée pendant la présentation), repris de la démo MPVKit.
final class MpvMetalLayer: CAMetalLayer {
    override var drawableSize: CGSize {
        get { super.drawableSize }
        set {
            if Int(newValue.width) > 1 && Int(newValue.height) > 1 { super.drawableSize = newValue }
        }
    }
}

/// Une instance de libmpv : ouverture, lecture, pause, avance, pistes, fin. Les rappels arrivent sur le fil principal.
final class MpvEngine: @unchecked Sendable {
    private var handle: OpaquePointer?
    private let queue = DispatchQueue(label: "improvedtv.mpv", qos: .userInitiated)
    private var context: Unmanaged<MpvEngine>?

    var onTime: ((Double, Double) -> Void)?
    var onPause: ((Bool) -> Void)?
    var onEnded: (() -> Void)?
    var onError: ((String) -> Void)?

    /// Démarre la lecture de [url] dans [layer], à partir de [startSeconds].
    func start(layer: CAMetalLayer, url: URL, startSeconds: Double?, extraOptions: [(String, String)] = []) {
        guard handle == nil, let h = mpv_create() else { return }
        handle = h
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try? AVAudioSession.sharedInstance().setActive(true)
        // mpv attend l'adresse de la couche Metal, transmise comme un entier 64 bits.
        var wid = Int64(Int(bitPattern: Unmanaged.passUnretained(layer).toOpaque()))
        mpv_set_option(h, "wid", MPV_FORMAT_INT64, &wid)
        for (name, value) in [
            ("vo", "gpu-next"), ("gpu-api", "vulkan"), ("gpu-context", "moltenvk"), ("hwdec", "videotoolbox"),
            ("video-rotate", "no"), ("audio-channels", "auto"), ("subs-match-os-language", "yes"), ("subs-fallback", "yes"),
            ("slang", "fr,fre,fra,en,eng"), ("alang", "fr,fre,fra,en,eng"), ("cache", "yes"),
        ] + extraOptions {
            mpv_set_option_string(h, name, value)
        }
        if let startSeconds, startSeconds > 0 { mpv_set_option_string(h, "start", String(format: "%.1f", startSeconds)) }
        guard mpv_initialize(h) >= 0 else {
            report(error: "Le second lecteur n’a pas pu démarrer.")
            return
        }
        mpv_observe_property(h, 1, "time-pos", MPV_FORMAT_DOUBLE)
        mpv_observe_property(h, 2, "duration", MPV_FORMAT_DOUBLE)
        mpv_observe_property(h, 3, "pause", MPV_FORMAT_FLAG)
        let context = Unmanaged.passRetained(self)
        self.context = context
        mpv_set_wakeup_callback(h, { raw in
            guard let raw else { return }
            Unmanaged<MpvEngine>.fromOpaque(raw).takeUnretainedValue().readEvents()
        }, context.toOpaque())
        command(["loadfile", url.absoluteString, "replace"])
    }

    func togglePause() { command(["cycle", "pause"]) }

    /// Rouvre le même fichier à [seconds] (coupure du serveur).
    func reopen(_ url: URL, at seconds: Double) {
        guard let h = handle else { return }
        mpv_set_property_string(h, "start", String(format: "%.1f", seconds))
        command(["loadfile", url.absoluteString, "replace"])
    }
    func seek(by seconds: Double) { command(["seek", String(format: "%.0f", seconds), "relative"]) }

    /// Piste audio suivante ; renvoie son nom pour l'afficher.
    func nextAudio() -> String {
        command(["cycle", "aid"])
        return "Audio : " + (trackName("audio") ?? "piste suivante")
    }

    /// Sous-titres suivants (y compris désactivés).
    func nextSubtitles() -> String {
        command(["cycle", "sid"])
        return trackName("sub").map { "Sous-titres : \($0)" } ?? "Sous-titres désactivés"
    }

    var position: Double { double("time-pos") }
    var duration: Double { double("duration") }

    /// Arrête et libère libmpv. À appeler avant que la couche Metal disparaisse.
    func destroy() {
        guard let h = handle else { return }
        mpv_set_wakeup_callback(h, nil, nil)
        queue.sync {
            mpv_terminate_destroy(h)
            handle = nil
        }
        context?.release()
        context = nil
    }

    private func trackName(_ kind: String) -> String? {
        guard string("current-tracks/\(kind)/id") != nil else { return nil }
        let title = string("current-tracks/\(kind)/title")
        let lang = string("current-tracks/\(kind)/lang")
        return [lang?.uppercased(), title].compactMap { $0 }.joined(separator: " · ").nilIfEmpty ?? "piste \(string("current-tracks/\(kind)/id") ?? "")"
    }

    private func command(_ args: [String]) {
        guard let h = handle else { return }
        var cargs: [UnsafePointer<CChar>?] = args.map { UnsafePointer(strdup($0)) } + [nil]
        defer { cargs.forEach { free(UnsafeMutablePointer(mutating: $0)) } }
        mpv_command(h, &cargs)
    }

    private func double(_ name: String) -> Double {
        guard let h = handle else { return 0 }
        var value = 0.0
        mpv_get_property(h, name, MPV_FORMAT_DOUBLE, &value)
        return value
    }

    private func string(_ name: String) -> String? {
        guard let h = handle, let c = mpv_get_property_string(h, name) else { return nil }
        defer { mpv_free(c) }
        return String(cString: c)
    }

    private func report(error: String) {
        DispatchQueue.main.async { self.onError?(error) }
    }

    private func readEvents() {
        queue.async { [self] in
            while let h = handle {
                guard let event = mpv_wait_event(h, 0)?.pointee, event.event_id != MPV_EVENT_NONE else { break }
                switch event.event_id {
                case MPV_EVENT_PROPERTY_CHANGE:
                    guard let property = event.data?.assumingMemoryBound(to: mpv_event_property.self).pointee,
                          property.format != MPV_FORMAT_NONE, let data = property.data else { break }
                    switch event.reply_userdata {
                    case 1, 2:
                        let position = double("time-pos"), duration = double("duration")
                        DispatchQueue.main.async { self.onTime?(position, duration) }
                    case 3:
                        let paused = data.assumingMemoryBound(to: Int32.self).pointee != 0
                        DispatchQueue.main.async { self.onPause?(paused) }
                    default: break
                    }
                case MPV_EVENT_END_FILE:
                    guard let end = event.data?.assumingMemoryBound(to: mpv_event_end_file.self).pointee else { break }
                    if end.reason == MPV_END_FILE_REASON_EOF {
                        DispatchQueue.main.async { self.onEnded?() }
                    } else if end.reason == MPV_END_FILE_REASON_ERROR {
                        report(error: "Lecture impossible : \(String(cString: mpv_error_string(end.error)))")
                    }
                default: break
                }
            }
        }
    }
}

private extension String {
    var nilIfEmpty: String? { isEmpty ? nil : self }
}

/// Surface vidéo : couche Metal plein écran, libmpv libéré quand la vue disparaît.
struct MpvSurface: UIViewControllerRepresentable {
    let engine: MpvEngine
    let url: URL
    let startSeconds: Double?
    let options: [(String, String)]

    func makeUIViewController(context: Context) -> MpvViewController {
        MpvViewController(engine: engine, url: url, startSeconds: startSeconds, options: options)
    }

    func updateUIViewController(_ controller: MpvViewController, context: Context) {}

    static func dismantleUIViewController(_ controller: MpvViewController, coordinator: ()) {
        controller.engine.destroy()
    }
}

final class MpvViewController: UIViewController {
    let engine: MpvEngine
    private let url: URL
    private let startSeconds: Double?
    private let options: [(String, String)]
    private let metalLayer = MpvMetalLayer()

    init(engine: MpvEngine, url: URL, startSeconds: Double?, options: [(String, String)]) {
        self.engine = engine
        self.url = url
        self.startSeconds = startSeconds
        self.options = options
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) { nil }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        metalLayer.frame = view.bounds
        metalLayer.contentsScale = traitCollection.displayScale
        metalLayer.framebufferOnly = true
        metalLayer.backgroundColor = UIColor.black.cgColor
        view.layer.addSublayer(metalLayer)
        engine.start(layer: metalLayer, url: url, startSeconds: startSeconds, extraOptions: options)
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        metalLayer.frame = view.bounds
    }
}

/// État affiché par-dessus la vidéo mpv.
@MainActor
final class MpvState: ObservableObject {
    let engine = MpvEngine()
    @Published var position = 0.0
    @Published var duration = 0.0
    @Published var paused = false
    @Published var toast: String?
    @Published var problem: String?
    @Published var controlsVisible = true
    private var hideTask: Task<Void, Never>?

    func showControls(_ message: String? = nil) {
        toast = message
        controlsVisible = true
        hideTask?.cancel()
        hideTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(4))
            guard !Task.isCancelled else { return }
            self?.controlsVisible = false
            self?.toast = nil
        }
    }
}

/// Lecteur mpv : OK ou lecture/pause, gauche et droite ±10 s, haut piste audio suivante, bas sous-titres suivants,
/// Menu pour quitter. Avancement remonté toutes les 10 s et en quittant.
struct MpvPlayerView: View {
    let playback: VodPlayback
    let onProgress: (Int64, Int64) -> Void
    let onEnded: () -> Void
    @StateObject private var state = MpvState()
    @State private var lastReported = 0.0
    /// Coupure du serveur qui ressemble à une fin : réouverture à la même position (règles du cœur).
    @State private var recovery = PlaybackRecovery(isVod: true, canTryOtherFormat: false)
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        Button { state.engine.togglePause(); state.showControls() } label: {
            ZStack(alignment: .bottom) {
                MpvSurface(
                    engine: state.engine, url: playback.url, startSeconds: playback.startMs.map { Double($0) / 1000 },
                    options: (playback.subtitles.map(SubtitleStyling.mpvOptions) ?? []) + AspectVideoView.mpvOptions(playback.aspect)
                )
                    .ignoresSafeArea()
                if state.controlsVisible || state.paused {
                    VStack(alignment: .leading, spacing: 12) {
                        if let toast = state.toast { Text(toast).font(.headline) }
                        Text(playback.title).font(.title3.bold()).lineLimit(1)
                        ProgressView(value: state.duration > 0 ? min(state.position / state.duration, 1) : 0)
                        HStack {
                            Text(DurationText.clock(state.position))
                            Spacer()
                            Text("▲ audio · ▼ sous-titres · ◀ ▶ 10 s").foregroundStyle(.secondary)
                            Spacer()
                            Text(DurationText.clock(state.duration))
                        }
                        .font(.caption)
                        .monospacedDigit()
                    }
                    .padding(40)
                    .background(LinearGradient(colors: [.clear, .black.opacity(0.85)], startPoint: .top, endPoint: .bottom))
                    .foregroundStyle(.white) // toujours lisible sur la vidéo, même avec le thème clair
                    .environment(\.colorScheme, .dark)
                }
                if let problem = state.problem {
                    Text(problem)
                        .multilineTextAlignment(.center)
                        .padding(40)
                        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
                        .frame(maxHeight: .infinity)
                }
            }
        }
        .buttonStyle(BareButtonStyle())
        .ignoresSafeArea()
        .onMoveCommand { direction in
            switch direction {
            case .left: state.engine.seek(by: -10); state.showControls("− 10 s")
            case .right: state.engine.seek(by: 10); state.showControls("+ 10 s")
            case .up: state.showControls(state.engine.nextAudio())
            case .down: state.showControls(state.engine.nextSubtitles())
            @unknown default: break
            }
        }
        .onPlayPauseCommand { state.engine.togglePause(); state.showControls() }
        .onExitCommand { close() }
        .onAppear {
            state.engine.onTime = { position, duration in
                if position > 0 && state.position == 0 { recovery.onFirstFrame() }
                state.position = position
                state.duration = duration
                if abs(position - lastReported) >= 10 { report() }
            }
            state.engine.onPause = { state.paused = $0 }
            state.engine.onEnded = {
                let position = state.position
                let action = recovery.onEnded(positionMs: Int64(position * 1000), durationMs: Int64(state.duration * 1000))
                if action is RecoveryActionReconnect {
                    state.showControls("Reconnexion…")
                    Task {
                        try? await Task.sleep(for: .seconds(2))
                        state.engine.reopen(playback.url, at: position)
                    }
                } else {
                    report()
                    onEnded()
                }
            }
            state.engine.onError = { message in
                if recovery.onError() is RecoveryActionReconnect {
                    let position = state.position
                    state.showControls("Reconnexion…")
                    Task {
                        try? await Task.sleep(for: .seconds(2))
                        state.engine.reopen(playback.url, at: position)
                    }
                } else {
                    state.problem = message
                }
            }
            state.showControls()
        }
        .onDisappear { report() }
    }

    private func report() {
        guard state.duration > 0, state.position > 0 else { return }
        lastReported = state.position
        onProgress(Int64(state.position * 1000), Int64(state.duration * 1000))
    }

    private func close() {
        report()
        dismiss()
    }
}

/// Bouton sans habillage : la vidéo occupe tout l'écran, le bouton ne sert qu'à recevoir OK.
struct BareButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View { configuration.label }
}
