import ImprovedTVCore
import SwiftUI

/// Recherche (champ de recherche d'Apple, avec son clavier) : chaînes, films et séries, sans accents ni majuscules.
/// La recherche part après une courte pause dans la frappe, en arrière-plan. Une chaîne se lit en plein écran ;
/// un film ou une série ouvre sa fiche.
struct SearchView: View {
    @EnvironmentObject private var model: AppModel
    let playlist: SavedPlaylist
    @State private var query = ""
    @State private var results: SearchResults?
    /// Erreur de la dernière recherche, affichée telle quelle (pour comprendre un cas imprévu).
    @State private var problem: String?
    /// Sous « Aucun résultat » : état de l'index de recherche de l'appareil (pour comprendre pourquoi rien ne sort).
    @State private var diagnostic: String?
    /// Ligne d'état toujours visible : recherche en cours, nombre de résultats et durée, ou délai dépassé.
    @State private var status: String?
    /// Texte de la recherche en cours (le résultat d'une recherche plus ancienne est ignoré).
    @State private var searching: String?
    @State private var fullScreen = false
    @State private var path = NavigationPath()

    private enum Target: Hashable { case movie(Int64), series(Int64) }

    var body: some View {
        NavigationStack(path: $path) {
            ScrollView {
                VStack(alignment: .leading, spacing: 32) {
                    if let status, query.count >= 2 {
                        Text(status).font(.caption2).foregroundStyle(.secondary)
                    }
                    if let problem {
                        Text("Recherche impossible : \(problem)").foregroundStyle(.red)
                    }
                    if let results {
                        if !results.channels.isEmpty {
                            Text("Chaînes").font(.headline)
                            ScrollView(.horizontal) {
                                HStack(spacing: 24) {
                                    ForEach(results.channels, id: \.id) { channel in
                                        Button { Task { await play(channel) } } label: {
                                            HStack(spacing: 12) {
                                                ChannelLogo(channel: channel)
                                                Text(channel.title).lineLimit(1)
                                            }
                                        }
                                    }
                                }
                                .padding(.vertical, 24)
                            }
                            .scrollClipDisabled()
                        }
                        section("Films", results.movies) { .movie($0) }
                        section("Séries", results.series) { .series($0) }
                        if results.channels.isEmpty && results.movies.isEmpty && results.series.isEmpty && query.count >= 2 {
                            Text("Aucun résultat.").foregroundStyle(.secondary)
                            if let diagnostic { Text(diagnostic).font(.caption2).foregroundStyle(.secondary) }
                        }
                    }
                }
                .padding(48)
            }
            .searchable(text: $query, prompt: "Chaîne, film ou série")
            .task(id: query) {
                // Courte pause après la dernière lettre, puis recherche en arrière-plan.
                let text = query
                try? await Task.sleep(for: .milliseconds(350))
                guard text == query else { return }
                await runSearch(text)
            }
            .navigationDestination(for: Target.self) { target in
                switch target {
                case .movie(let id): MovieView(playlistId: playlist.id, movieId: id)
                case .series(let id): SeriesView(playlistId: playlist.id, seriesId: id)
                }
            }
        }
        .fullScreenCover(isPresented: $fullScreen) {
            FullScreenView(playback: model.playback, playlistId: playlist.id, categoryId: "", onClose: { fullScreen = false })
                .environmentObject(model)
        }
    }

    @ViewBuilder
    private func section(_ title: String, _ posters: [PosterItem], target: @escaping (Int64) -> Target) -> some View {
        if !posters.isEmpty {
            Text(title).font(.headline)
            ScrollView(.horizontal) {
                LazyHStack(spacing: 40) {
                    ForEach(posters, id: \.id) { poster in
                        NavigationLink(value: target(poster.id)) { PosterCell(poster: poster) }
                            .buttonStyle(.card)
                    }
                }
                .padding(.vertical, 30)
                .padding(.horizontal, 20)
            }
            .scrollClipDisabled()
        }
    }

    /// Recherche [text] ; son résultat n'est gardé que s'il correspond encore au texte saisi (pas d'abandon silencieux
    /// quand l'écran de recherche d'Apple annule la tâche pendant la frappe).
    private func runSearch(_ text: String) async {
        searching = text
        problem = nil
        diagnostic = nil
        guard text.count >= 2 else {
            results = nil
            status = nil
            return
        }
        status = "Recherche de « \(text) »…"
        let started = Date()
        Task {
            try? await Task.sleep(for: .seconds(10))
            if searching == text && status?.hasPrefix("Recherche de") == true {
                status = "La recherche de « \(text) » ne répond pas depuis 10 s."
            }
        }
        do {
            let found = try await model.core.vod.search(playlistId: playlist.id, query: text)
            guard text == query else { return }
            results = found
            let ms = Int(Date().timeIntervalSince(started) * 1000)
            status = "\(found.channels.count) chaînes · \(found.movies.count) films · \(found.series.count) séries · \(ms) ms"
            if found.channels.isEmpty && found.movies.isEmpty && found.series.isEmpty {
                await loadDiagnostic(text)
            }
        } catch {
            guard text == query else { return }
            problem = error.localizedDescription
            status = nil
            await loadDiagnostic(text)
        }
        if searching == text { searching = nil }
    }

    private func loadDiagnostic(_ text: String) async {
        do {
            diagnostic = try await model.core.vod.searchDiagnostics(playlistId: playlist.id, query: text)
        } catch {
            diagnostic = "Diagnostic impossible : \(error.localizedDescription)"
        }
    }

    private func play(_ channel: ChannelItem) async {
        guard let address = try? await model.core.liveUrl(playlistId: playlist.id, streamId: channel.id), let url = URL(string: address) else { return }
        model.playback.open(channel, url: url)
        fullScreen = true
    }
}
