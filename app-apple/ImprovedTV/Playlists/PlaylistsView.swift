import ImprovedTVCore
import SwiftUI

/// Écran Playlists (central, comme sur Android) : ouvrir une playlist (code si contrôle parental), la modifier,
/// la protéger, la supprimer ; ajouter à distance ou au clavier. Une playlist protégée ne montre que son nom
/// tant que son code n'a pas été saisi.
struct PlaylistsView: View {
    @EnvironmentObject private var model: AppModel
    let onType: () -> Void
    @State private var rows: [PlaylistRowItem] = []
    @State private var sheet: Sheet?
    @State private var toDelete: PlaylistRowItem?

    private enum Sheet: Identifiable {
        case remote
        case openPin(PlaylistRowItem)
        case editPin(PlaylistRowItem)
        case edit(PlaylistRowItem, pin: String?)
        case protection(PlaylistRowItem)

        var id: String {
            switch self {
            case .remote: return "remote"
            case .openPin(let row): return "open-\(row.id)"
            case .editPin(let row): return "editpin-\(row.id)"
            case .edit(let row, _): return "edit-\(row.id)"
            case .protection(let row): return "protect-\(row.id)"
            }
        }
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(rows, id: \.id) { row in
                        Button { open(row) } label: { PlaylistRow(row: row) }
                            .contextMenu {
                                Button("Modifier") { sheet = row.protection == 0 ? .edit(row, pin: nil) : .editPin(row) }
                                Button("Protection par code") { sheet = .protection(row) }
                                Button("Supprimer", role: .destructive) { toDelete = row }
                            }
                    }
                } footer: {
                    Text("Appui long sur une playlist : modifier, protéger, supprimer.")
                }
                Section {
                    Button { sheet = .remote } label: { Label("Ajouter à distance", systemImage: "qrcode") }
                    Button(action: onType) { Label("Ajouter au clavier", systemImage: "keyboard") }
                }
            }
            .navigationTitle("Playlists")
        }
        .onAppear(perform: reload)
        .onChange(of: model.playlists) { _, _ in reload() }
        .onChange(of: model.manualLoad) { _, _ in reload() }
        .onExitCommand {
            // Retour seulement vers une playlist active déjà chargée (comme Android).
            if rows.contains(where: { $0.active && !$0.incomplete }) { model.core.session.closePlaylists() }
        }
        .fullScreenCover(item: $sheet) { sheet in
            content(for: sheet).environmentObject(model)
        }
        .alert("Supprimer « \(toDelete?.name ?? "") » ?", isPresented: Binding(get: { toDelete != nil }, set: { if !$0 { toDelete = nil } })) {
            Button("Supprimer", role: .destructive) {
                if let row = toDelete { model.core.playlistsUi.delete(playlistId: row.id) }
                toDelete = nil
            }
            Button("Annuler", role: .cancel) { toDelete = nil }
        } message: {
            Text("Ses favoris et ses reprises seront effacés de cet appareil.")
        }
    }

    @ViewBuilder
    private func content(for sheet: Sheet) -> some View {
        switch sheet {
        case .remote:
            RemoteAddView(onType: { self.sheet = nil; onType() })
                .onExitCommand { self.sheet = nil }
        case .openPin(let row):
            PinPadView(
                title: row.name,
                subtitle: "Contrôle parental : saisis le code de cette playlist.",
                submit: { model.core.playlistsUi.checkPin(playlistId: row.id, pin: $0) },
                onSuccess: { pin in
                    self.sheet = nil
                    model.core.playlistsUi.open(playlistId: row.id)
                    _ = model.core.playlistsUi.unlockWithPin(playlistId: row.id, pin: pin)
                },
                onCancel: { self.sheet = nil }
            )
        case .editPin(let row):
            PinPadView(
                title: row.name,
                subtitle: "Saisis le code de cette playlist pour la modifier.",
                submit: { model.core.playlistsUi.checkPin(playlistId: row.id, pin: $0) },
                onSuccess: { pin in self.sheet = .edit(row, pin: pin) },
                onCancel: { self.sheet = nil }
            )
        case .edit(let row, _):
            EditPlaylistView(row: row, onDone: { self.sheet = nil })
        case .protection(let row):
            ProtectionView(row: row, onDone: { self.sheet = nil; reload() })
        }
    }

    private func reload() {
        rows = model.core.playlistsUi.rows()
    }

    private func open(_ row: PlaylistRowItem) {
        if row.protection == 2 {
            sheet = .openPin(row)
        } else {
            model.core.playlistsUi.open(playlistId: row.id)
        }
    }
}

private struct PlaylistRow: View {
    let row: PlaylistRowItem

    var body: some View {
        HStack(spacing: 20) {
            Image(systemName: row.active ? "checkmark.circle.fill" : "circle").foregroundStyle(row.active ? Color.accentColor : .secondary)
            VStack(alignment: .leading, spacing: 4) {
                Text(row.name)
                Text(row.status).font(.caption).foregroundStyle(row.incomplete ? .orange : .secondary)
            }
            Spacer()
            if row.protection != 0 { Image(systemName: "lock.fill").foregroundStyle(.secondary) }
        }
    }
}

/// Modification : nom, adresse, identifiant, mot de passe (vide : gardé). Compte changé : vérifié, puis rechargement.
struct EditPlaylistView: View {
    @EnvironmentObject private var model: AppModel
    let row: PlaylistRowItem
    let onDone: () -> Void
    @State private var name = ""
    @State private var address = ""
    @State private var username = ""
    @State private var password = ""
    @State private var message: String?
    @State private var busy = false

    var body: some View {
        VStack(alignment: .leading, spacing: 24) {
            Text("Modifier la playlist").font(.title)
            TextField("Nom", text: $name)
            TextField("Adresse du serveur", text: $address)
            TextField("Identifiant", text: $username)
            SecureField("Nouveau mot de passe (vide : inchangé)", text: $password)
            if let message { Text(message).foregroundStyle(.red) }
            HStack(spacing: 24) {
                Button(busy ? "Vérification…" : "Enregistrer") { Task { await save() } }.disabled(busy)
                Button("Annuler", action: onDone)
            }
        }
        .padding(80)
        .onAppear {
            let defaults = model.core.playlistsUi.editDefaults(playlistId: row.id)
            name = defaults[0]
            address = defaults[1]
            username = defaults[2]
        }
        .onExitCommand(perform: onDone)
    }

    private func save() async {
        busy = true
        defer { busy = false }
        do {
            if let problem = try await model.core.playlistsUi.edit(playlistId: row.id, name: name, address: address, username: username, password: password) {
                message = problem
            } else {
                onDone()
            }
        } catch {
            message = "Erreur inattendue."
        }
    }
}

/// Protection par code : aucune, protégée (code pour voir ou modifier les détails), contrôle parental (code à chaque
/// ouverture). Retirer ou changer de niveau demande le code actuel.
struct ProtectionView: View {
    @EnvironmentObject private var model: AppModel
    let row: PlaylistRowItem
    let onDone: () -> Void
    @State private var verifiedPin: String?
    @State private var choosingNewPinFor: Int32?
    @State private var message: String?

    var body: some View {
        if row.protection != 0 && verifiedPin == nil {
            PinPadView(
                title: row.name,
                subtitle: "Saisis le code actuel de cette playlist.",
                submit: { model.core.playlistsUi.checkPin(playlistId: row.id, pin: $0) },
                onSuccess: { verifiedPin = $0 },
                onCancel: onDone
            )
        } else if let level = choosingNewPinFor {
            NewPinView(title: level == 2 ? "Contrôle parental" : "Playlist protégée", onDone: { pin in
                Task {
                    try? await model.core.playlistsUi.protect(playlistId: row.id, level: level, pin: pin)
                    onDone()
                }
            }, onCancel: { choosingNewPinFor = nil })
        } else {
            VStack(alignment: .leading, spacing: 28) {
                Text("Protection de « \(row.name) »").font(.title2.bold())
                Text("Protégée : le code est demandé pour voir ou modifier ses détails, ici et sur la page de gestion à distance.\nContrôle parental : le code est demandé à chaque ouverture.")
                    .foregroundStyle(.secondary)
                Button(row.protection == 1 ? "Protégée (actuel)" : "Protégée") { choose(level: 1) }
                Button(row.protection == 2 ? "Contrôle parental (actuel)" : "Contrôle parental") { choose(level: 2) }
                if row.protection != 0 {
                    Button("Retirer la protection", role: .destructive) {
                        Task {
                            guard let pin = verifiedPin else { return }
                            let result = try? await model.core.playlistsUi.unprotect(playlistId: row.id, pin: pin)
                            if result?.ok == true { onDone() } else { message = result?.message ?? "Erreur inattendue." }
                        }
                    }
                }
                if let message { Text(message).foregroundStyle(.red) }
                Button("Fermer", action: onDone)
            }
            .padding(80)
            .onExitCommand(perform: onDone)
        }
    }

    /// Changer de niveau garde le code actuel ; une première protection en demande un nouveau.
    private func choose(level: Int32) {
        if let pin = verifiedPin {
            Task {
                try? await model.core.playlistsUi.protect(playlistId: row.id, level: level, pin: pin)
                onDone()
            }
        } else {
            choosingNewPinFor = level
        }
    }
}
