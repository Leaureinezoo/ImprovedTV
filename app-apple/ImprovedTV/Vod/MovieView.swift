import ImprovedTVCore
import SwiftUI

/// Fiche d'un film (mise en page B, comme sur Android) : affiche, informations, résumé, puis Lecture ou
/// « Reprendre à … » et « Depuis le début », et le favori.
struct MovieView: View {
    @EnvironmentObject private var model: AppModel
    let playlistId: Int64
    let movieId: Int64
    @State private var sheet: MovieSheet?
    @State private var loading = true
    @State private var playing: VodPlayback?
    @State private var message: String?

    var body: some View {
        ScrollView {
            if let sheet {
                HStack(alignment: .top, spacing: 60) {
                    PosterImage(url: sheet.posterUrl, title: sheet.title)
                        .frame(width: 360, height: 540)
                        .clipShape(RoundedRectangle(cornerRadius: 16))
                    VStack(alignment: .leading, spacing: 20) {
                        HStack(spacing: 12) {
                            Text(sheet.title).font(.title.bold())
                            if let quality = sheet.quality { QualityBadge(text: quality) }
                        }
                        Text(Self.facts(sheet.details)).foregroundStyle(.secondary)
                        HStack(spacing: 24) {
                            if let resume = sheet.resumeMs?.int64Value {
                                Button("Reprendre à \(DurationText.of(milliseconds: resume))") { Task { await play(from: resume) } }
                                Button("Depuis le début") { Task { await play(from: nil) } }
                            } else {
                                Button { Task { await play(from: nil) } } label: { Label("Lecture", systemImage: "play.fill") }
                            }
                            Button {
                                model.core.vod.setFavorite(playlistId: playlistId, series: false, id: movieId, favorite: !sheet.isFavorite)
                                Task { await load() }
                            } label: {
                                Image(systemName: sheet.isFavorite ? "star.fill" : "star")
                            }
                        }
                        if let progress = sheet.progress?.floatValue {
                            ProgressView(value: Double(progress)).frame(maxWidth: 500)
                        }
                        if let message { Text(message).foregroundStyle(.red) }
                        if let plot = sheet.details.plot { Text(plot).font(.body) }
                        if let cast = sheet.details.cast { Text("Avec : \(cast)").font(.caption).foregroundStyle(.secondary) }
                        if let director = sheet.details.director { Text("Réalisation : \(director)").font(.caption).foregroundStyle(.secondary) }
                    }
                }
                .padding(60)
            } else if loading {
                ProgressView()
            } else {
                Text("Fiche introuvable.").foregroundStyle(.secondary)
            }
        }
        .task { await load() }
        .fullScreenCover(item: $playing) { playback in
            VodPlayerView(
                playback: playback,
                onProgress: { position, duration in
                    model.core.vod.saveMovieProgress(playlistId: playlistId, movieId: movieId, positionMs: position, durationMs: duration)
                },
                onEnded: { playing = nil }
            )
            .onDisappear { Task { await load() } }
        }
    }

    private func load() async {
        sheet = try? await model.core.vod.movie(playlistId: playlistId, movieId: movieId)
        loading = false
    }

    private func play(from start: Int64?) async {
        message = nil
        guard let sheet, let address = try? await model.core.vod.movieUrl(playlistId: playlistId, movieId: movieId), let url = URL(string: address) else {
            message = "Lecture impossible : mot de passe introuvable."
            return
        }
        model.playback.stop() // un seul flux à la fois
        playing = VodPlayback(title: sheet.title, url: url, startMs: start, subtitles: model.core.subtitleStyle(), aspect: model.core.aspect())
    }

    /// « 2011 · 1 h 52 · Comédie · 7,9/10 »
    static func facts(_ details: TitleDetails) -> String {
        var parts: [String] = []
        if let year = details.year?.intValue { parts.append(String(year)) }
        if let minutes = details.durationMinutes?.intValue { parts.append(DurationText.of(milliseconds: Int64(minutes) * 60_000)) }
        if let genre = details.genre { parts.append(genre) }
        if let rating = details.rating?.doubleValue { parts.append(String(format: "%.1f/10", rating).replacingOccurrences(of: ".", with: ",")) }
        return parts.joined(separator: " · ")
    }
}
