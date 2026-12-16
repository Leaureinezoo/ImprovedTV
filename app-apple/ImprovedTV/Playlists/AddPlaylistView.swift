import ImprovedTVCore
import SwiftUI

/// Ajout à la télécommande (secours) : mêmes champs qu'Android ; une adresse complète remplit le reste.
struct AddPlaylistView: View {
    @EnvironmentObject private var model: AppModel
    let onDone: () -> Void
    @State private var name = ""
    @State private var address = ""
    @State private var username = ""
    @State private var password = ""
    @State private var message: String?
    @State private var busy = false

    var body: some View {
        VStack(alignment: .leading, spacing: 24) {
            Text("Ajouter une playlist").font(.title)
            TextField("Nom (facultatif)", text: $name)
            TextField("Adresse du serveur ou de la playlist", text: $address)
            TextField("Identifiant", text: $username)
            SecureField("Mot de passe", text: $password)
            if let message { Text(message).foregroundStyle(.red) }
            HStack(spacing: 24) {
                Button(busy ? "Vérification…" : "Se connecter") { Task { await submit() } }
                    .disabled(busy)
                Button("Annuler", action: onDone)
            }
        }
        .padding(80)
    }

    private func submit() async {
        busy = true
        defer { busy = false }
        do {
            let result = try await model.core.addPlaylist(name: name, address: address, username: username, password: password)
            if let rejected = result as? AddResultRejected {
                message = rejected.message
            } else {
                onDone()
            }
        } catch {
            message = "Erreur inattendue."
        }
    }
}
