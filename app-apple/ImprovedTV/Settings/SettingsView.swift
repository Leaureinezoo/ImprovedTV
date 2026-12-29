import ImprovedTVCore
import SwiftUI

/// Réglages : playlists, gestion à distance, lecteur, apparence, rechargement, version.
struct SettingsView: View {
    @EnvironmentObject private var model: AppModel
    /// Null : réglages en onglet (pas de bouton Fermer).
    let onClose: (() -> Void)?
    @State private var frameRate = true
    @State private var aspect: Int32 = 0
    @State private var preview = true
    @State private var page: Page?

    enum Page: Hashable { case remote, languages(Int64), subtitles, cuts }

    var body: some View {
        NavigationStack {
            List {
                Section("Playlists") {
                    Button {
                        model.core.session.openPlaylistsScreen()
                        onClose?()
                    } label: {
                        HStack {
                            Text("Playlists")
                            Spacer()
                            Text(model.activePlaylist?.name ?? "").foregroundStyle(.secondary)
                        }
                    }
                    NavigationLink("Gestion à distance", value: Page.remote)
                    if let active = model.activePlaylist {
                        NavigationLink("Langues", value: Page.languages(active.id))
                    }
                }
                Section("Lecteur") {
                    NavigationLink("Sous-titres", value: Page.subtitles)
                    NavigationLink("Coupures du direct", value: Page.cuts)
                    Picker("Format de l’image", selection: $aspect) {
                        ForEach(Array(model.core.aspectChoices().enumerated()), id: \.offset) { index, label in
                            Text(label).tag(Int32(index))
                        }
                    }
                    .onChange(of: aspect) { _, value in Task { try? await model.core.setAspect(index: value) } }
                    Toggle("Aperçu dans la liste des chaînes", isOn: $preview)
                        .onChange(of: preview) { _, enabled in Task { try? await model.core.setPreviewEnabled(enabled: enabled) } }
                    Toggle("Caler la fréquence de la télé en plein écran", isOn: $frameRate)
                        .onChange(of: frameRate) { _, enabled in model.core.setFrameRateMatching(enabled: enabled) }
                    Text("Sur l’Apple TV, active aussi Réglages > Vidéo et audio > Ajuster le contenu > Fréquence d’images.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Section("Apparence") {
                    Picker("Thème", selection: $model.theme) {
                        Text("Comme l’Apple TV").tag(0)
                        Text("Clair").tag(1)
                        Text("Sombre").tag(2)
                    }
                }
                Section {
                    Button("Recharger maintenant") {
                        _ = model.core.session.reloadNow()
                        onClose?()
                    }
                    Text("Version \(Self.version)").foregroundStyle(.secondary)
                    Text("Lecteur MKV : mpv (MPVKit, licence LGPL-3.0)").font(.caption).foregroundStyle(.secondary)
                }
                if let onClose { Button("Fermer", action: onClose) }
            }
            .navigationTitle("Réglages")
            .navigationDestination(for: Page.self) { page in
                switch page {
                case .remote: RemoteSettingsView()
                case .languages(let id): LanguagesView(playlistId: id)
                case .subtitles: SubtitleSettingsView()
                case .cuts: CutsView(cuts: model.playback.cuts)
                }
            }
        }
        .onAppear {
            frameRate = model.core.frameRateMatching()
            aspect = Int32(model.core.aspect())
            preview = model.core.previewEnabled()
        }
        .onExitCommand(perform: onClose)
    }

    static var version: String {
        let short = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "?"
        let build = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "?"
        return "\(short) (\(build))"
    }
}

/// Journal des dernières coupures du direct depuis l'ouverture de l'app, à photographier pour le diagnostic.
struct CutsView: View {
    let cuts: [String]

    var body: some View {
        VStack(alignment: .leading, spacing: 20) {
            Text("Coupures du direct").font(.title2)
            if cuts.isEmpty { Text("Aucune coupure depuis l’ouverture de l’app.").foregroundStyle(.secondary) }
            ForEach(Array(cuts.enumerated()), id: \.offset) { _, line in Text(line).font(.caption) }
            Spacer()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(60)
    }
}

/// Gestion à distance : identifiant, code et code QR ; changer le code ; désactiver.
struct RemoteSettingsView: View {
    @EnvironmentObject private var model: AppModel
    @State private var busy = false
    @State private var problem: String?
    @State private var confirmDisable = false

    var body: some View {
        HStack(alignment: .top, spacing: 60) {
            VStack(alignment: .leading, spacing: 24) {
                Text("Gestion à distance").font(.title2)
                if let identity = model.remote?.identity, model.remote?.enabled == true {
                    Text("Depuis un téléphone ou un ordinateur, la page de gestion permet d’ajouter, modifier ou supprimer les playlists de cette Apple TV.")
                        .foregroundStyle(.secondary)
                    Text("Identifiant : \(identity.id)").font(.title3.monospaced())
                    Text("Code : \(model.core.formatCode(code: identity.code))").font(.title3.monospaced())
                    if let error = model.remote?.error { Text(error).foregroundStyle(.red) }
                    HStack(spacing: 24) {
                        Button("Changer le code") { Task { await run { _ = try await model.core.resetRemote() } } }
                        Button("Désactiver", role: .destructive) { confirmDisable = true }
                    }
                    .disabled(busy)
                } else {
                    Text("Désactivée. Une fois activée, les playlists de cette Apple TV se gèrent depuis un téléphone.")
                        .foregroundStyle(.secondary)
                    Button("Activer") { Task { await run { _ = try await model.core.enableRemote() } } }
                        .disabled(busy)
                }
                if let problem { Text(problem).foregroundStyle(.red) }
            }
            if let identity = model.remote?.identity, model.remote?.enabled == true,
               let image = QRCode.image(model.core.remotePageUrl(identity: identity)) {
                Image(uiImage: image)
                    .interpolation(.none)
                    .resizable()
                    .frame(width: 380, height: 380)
                    .padding(20)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 16))
            }
        }
        .padding(60)
        .alert("Désactiver la gestion à distance ?", isPresented: $confirmDisable) {
            Button("Désactiver", role: .destructive) { Task { await run { try await model.core.disableRemote() } } }
            Button("Annuler", role: .cancel) {}
        } message: {
            Text("Les playlists restent sur l’Apple TV ; leur copie chiffrée est effacée du service.")
        }
    }

    private func run(_ action: () async throws -> Void) async {
        busy = true
        problem = nil
        defer { busy = false }
        do { try await action() } catch { problem = "Service de gestion à distance injoignable : réessaie dans un instant." }
    }
}
