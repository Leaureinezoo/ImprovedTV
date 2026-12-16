import AVKit
import ImprovedTVCore
import SwiftUI

/// App d'essai (étape 1, tâche 1) : l'adresse de la playlist, puis la première chaîne française en M3U8 lue par AVPlayer.
/// L'URL lue contient les identifiants : elle n'est jamais affichée.
struct ProbeView: View {
    @State private var address = ""
    @State private var status = "Colle l'adresse de ta playlist (get.php?username=…&password=…)."
    @State private var player: AVPlayer?
    @State private var busy = false

    var body: some View {
        if let player {
            VideoPlayer(player: player)
                .ignoresSafeArea()
                .onAppear { player.play() }
                .onExitCommand {
                    player.pause()
                    self.player = nil
                }
        } else {
            VStack(spacing: 40) {
                Text("ImprovedTV — essai").font(.title)
                SecureField("Adresse de la playlist", text: $address)
                Button(busy ? "Connexion…" : "Essayer") {
                    Task { await probe() }
                }
                .disabled(busy || address.isEmpty)
                Text(status).foregroundStyle(.secondary)
            }
            .padding(80)
        }
    }

    @MainActor
    private func probe() async {
        busy = true
        defer { busy = false }
        status = "Connexion…"
        do {
            let result = try await LiveProbe.shared.firstLiveUrl(address: address)
            if let playable = result as? ProbeResultPlayable, let url = URL(string: playable.url) {
                status = playable.channelName
                player = AVPlayer(url: url)
            } else if let failed = result as? ProbeResultFailed {
                status = failed.reason
            }
        } catch {
            status = "Erreur inattendue."
        }
    }
}
