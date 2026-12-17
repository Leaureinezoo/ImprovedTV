import ImprovedTVCore
import SwiftUI

/// Réglages > Langues (comme Android) : langues sélectionnées, catégories sans langue, quatre listes, réinitialiser.
/// En quittant l'écran, si les chaînes montrées ont changé, le guide se recharge (écran de chargement).
struct LanguagesView: View {
    @EnvironmentObject private var model: AppModel
    let playlistId: Int64
    @State private var summary: LanguagesSummaryItem?
    @State private var noLanguageShown = false
    @State private var confirmReset = false

    private static let listTitles = ["Montrées automatiquement", "Cachées automatiquement", "Montrées manuellement", "Cachées manuellement"]

    var body: some View {
        List {
            Section {
                NavigationLink {
                    LanguageChoiceView()
                } label: {
                    HStack {
                        Text("Langues sélectionnées")
                        Spacer()
                        Text(summary?.keptLabels ?? "").foregroundStyle(.secondary).lineLimit(1)
                    }
                }
                Toggle("Montrer les catégories sans langue", isOn: $noLanguageShown)
                    .onChange(of: noLanguageShown) { _, shown in
                        if shown != summary?.noLanguageShown { model.core.languagesUi.setNoLanguageShown(shown: shown) }
                    }
            } footer: {
                Text("Les langues décident automatiquement. Une catégorie corrigée à la main passe dans une liste « manuellement ».")
            }
            Section("Catégories") {
                ForEach(0..<4, id: \.self) { index in
                    NavigationLink {
                        LanguageCategoriesView(playlistId: playlistId, list: Int32(index), title: Self.listTitles[index])
                    } label: {
                        HStack {
                            Text(Self.listTitles[index])
                            Spacer()
                            Text("\(summary?.counts[index].intValue ?? 0)").foregroundStyle(.secondary)
                        }
                    }
                }
            }
            Section {
                Button("Réinitialiser…") { confirmReset = true }
            }
        }
        .navigationTitle("Langues")
        .onAppear {
            model.core.languagesUi.open(playlistId: playlistId)
            reload()
        }
        .onChange(of: model.catalogVersion) { _, _ in reload() }
        .onDisappear { _ = model.core.languagesUi.leave(playlistId: playlistId) }
        .confirmationDialog("Réinitialiser", isPresented: $confirmReset) {
            Button("Effacer les choix manuels") { model.core.languagesUi.clearManualChoices(playlistId: playlistId) }
            Button("Revenir aux langues par défaut") { model.core.languagesUi.resetToDefaults() }
            Button("Annuler", role: .cancel) {}
        }
    }

    private func reload() {
        let next = model.core.languagesUi.summary(playlistId: playlistId)
        summary = next
        noLanguageShown = next.noLanguageShown
    }
}

/// Langues à cocher, gardées d'abord ; tout cocher ou tout décocher.
private struct LanguageChoiceView: View {
    @EnvironmentObject private var model: AppModel
    @State private var items: [LanguageItem] = []

    var body: some View {
        List {
            Section {
                Button("Tout cocher") { model.core.languagesUi.setAllKept(all: true); reload() }
                Button("Tout décocher") { model.core.languagesUi.setAllKept(all: false); reload() }
            }
            Section {
                ForEach(items, id: \.code) { item in
                    Button {
                        model.core.languagesUi.setKept(code: item.code, kept: !item.kept)
                        reload()
                    } label: {
                        HStack {
                            Text(item.label)
                            Spacer()
                            if item.kept { Image(systemName: "checkmark") }
                        }
                    }
                }
            }
        }
        .navigationTitle("Langues sélectionnées")
        .onAppear(perform: reload)
    }

    private func reload() {
        items = model.core.languagesUi.languages()
    }
}

/// Une des quatre listes, par sorte (direct, films, séries), avec recherche.
private struct LanguageCategoriesView: View {
    @EnvironmentObject private var model: AppModel
    let playlistId: Int64
    let list: Int32
    let title: String
    @State private var kind: Int32 = 0
    @State private var query = ""
    @State private var items: [LanguageCategoryItem] = []

    var body: some View {
        List {
            Section {
                Picker("Sorte", selection: $kind) {
                    Text("Direct").tag(Int32(0))
                    Text("Films").tag(Int32(1))
                    Text("Séries").tag(Int32(2))
                }
                .pickerStyle(.segmented)
                TextField("Rechercher une catégorie", text: $query)
            }
            Section {
                ForEach(items, id: \.id) { item in
                    HStack(spacing: 20) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(item.name).lineLimit(1)
                            Text([item.language, item.wouldBe].compactMap { $0 }.joined(separator: " · "))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                        Spacer()
                        Button(actionTitle(item)) {
                            if list >= 2 {
                                model.core.languagesUi.cancel(playlistId: playlistId, item: item)
                            } else {
                                model.core.languagesUi.toggle(playlistId: playlistId, item: item)
                            }
                            reload()
                        }
                    }
                }
                if items.isEmpty { Text("Aucune catégorie.").foregroundStyle(.secondary) }
            }
        }
        .navigationTitle(title)
        .onAppear(perform: reload)
        .onChange(of: kind) { _, _ in reload() }
        .onChange(of: query) { _, _ in reload() }
    }

    private func actionTitle(_ item: LanguageCategoryItem) -> String {
        if list >= 2 { return "Annuler" }
        return item.shown ? "Cacher" : "Montrer"
    }

    private func reload() {
        items = model.core.languagesUi.categories(playlistId: playlistId, list: list, kind: kind, query: query)
    }
}
