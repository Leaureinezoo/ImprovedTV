import ImprovedTVCore
import SwiftUI

/// Fiche d'une série : informations, « Reprendre S1 E3 » ou « Épisode suivant », saisons, épisodes avec avancement.
/// À la fin d'un épisode, le suivant démarre après 10 s, sauf si on annule.
struct SeriesView: View {
    @EnvironmentObject private var model: AppModel
    let playlistId: Int64
    let seriesId: Int64
    @State private var sheet: SeriesSheet?
    @State private var loading = true
    @State private var season: Int32 = 0
    @State private var playing: VodPlayback?
    @State private var current: EpisodeItem?
    @State private var countdown: EpisodeItem?
    @State private var message: String?

    /// En-tête fixe (affiche, infos, boutons, saisons) ; seule la liste des épisodes défile.
    var body: some View {
        Group {
            if let sheet {
                VStack(alignment: .leading, spacing: 24) {
                    HStack(alignment: .top, spacing: 48) {
                        PosterImage(url: sheet.posterUrl, title: sheet.title, width: 220, height: 330)
                            .clipShape(RoundedRectangle(cornerRadius: 16))
                        VStack(alignment: .leading, spacing: 20) {
                            Text(sheet.title).font(.title.bold())
                            Text(MovieView.facts(sheet.details)).foregroundStyle(.secondary)
                            HStack(spacing: 24) {
                                if let resume = sheet.resume {
                                    Button("Reprendre S\(resume.season) E\(resume.number)") { Task { await play(resume, from: resume.resumeMs?.int64Value) } }
                                } else if let next = sheet.next {
                                    Button("\(next.season == 1 && next.number == 1 && sheet.episodes.first?.id == next.id ? "Regarder" : "Épisode suivant") S\(next.season) E\(next.number)") {
                                        Task { await play(next, from: nil) }
                                    }
                                }
                                Button {
                                    model.core.vod.setFavorite(playlistId: playlistId, series: true, id: seriesId, favorite: !sheet.isFavorite)
                                    Task { await load() }
                                } label: {
                                    Image(systemName: sheet.isFavorite ? "star.fill" : "star")
                                }
                            }
                            if let message { Text(message).foregroundStyle(.red) }
                            if let plot = sheet.details.plot { Text(plot).font(.callout).lineLimit(3) }
                        }
                    }
                    ScrollView(.horizontal) {
                        HStack(spacing: 20) {
                            ForEach(sheet.seasons.map { $0.int32Value }, id: \.self) { number in
                                Button("Saison \(number)") { season = number }
                                    .foregroundStyle(number == season ? Color.accentColor : Color.primary)
                            }
                        }
                        .padding(.vertical, 24) // place pour l'ombre du bouton choisi
                        .padding(.horizontal, 12)
                    }
                    .scrollClipDisabled()
                    .focusSection()
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 16) {
                            ForEach(sheet.episodes.filter { $0.season == season }, id: \.id) { episode in
                                Button { Task { await play(episode, from: episode.resumeMs?.int64Value) } } label: {
                                    EpisodeRow(episode: episode)
                                }
                            }
                        }
                        .padding(.vertical, 20)
                        .padding(.horizontal, 12)
                    }
                    .scrollClipDisabled()
                    .id(season) // nouvelle saison : la liste repart du haut
                    .frame(maxHeight: .infinity)
                    .focusSection()
                }
                .padding(.horizontal, 60)
                .padding(.top, 40)
                .ignoresSafeArea(edges: .bottom)
            } else if loading {
                ProgressView()
            } else {
                Text("Saisons et épisodes indisponibles pour l’instant.").foregroundStyle(.secondary)
            }
        }
        .task { await load() }
        .fullScreenCover(item: $playing) { playback in
            ZStack(alignment: .bottomTrailing) {
                VodPlayerView(
                    playback: playback,
                    onProgress: { position, duration in
                        if let current {
                            model.core.vod.saveEpisodeProgress(playlistId: playlistId, seriesId: seriesId, episode: current, positionMs: position, durationMs: duration)
                        }
                    },
                    onEnded: { Task { await episodeEnded() } }
                )
                if let next = countdown {
                    NextEpisodeCard(episode: next, onPlay: { Task { await play(next, from: nil) } }, onCancel: { countdown = nil; playing = nil })
                        .padding(60)
                }
            }
            .onDisappear { Task { await load() } }
        }
    }

    private func load() async {
        sheet = try? await model.core.vod.series(playlistId: playlistId, seriesId: seriesId)
        loading = false
        if season == 0, let sheet {
            season = sheet.resume?.season ?? sheet.next?.season ?? sheet.seasons.first?.int32Value ?? 1
        }
    }

    private func play(_ episode: EpisodeItem, from start: Int64?) async {
        countdown = nil
        message = nil
        guard let address = try? await model.core.vod.episodeUrl(playlistId: playlistId, episode: episode), let url = URL(string: address) else {
            message = "Lecture impossible : mot de passe introuvable."
            return
        }
        model.playback.stop()
        current = episode
        playing = VodPlayback(title: "S\(episode.season) E\(episode.number) · \(episode.title)", url: url, startMs: start, subtitles: model.core.subtitleStyle(), aspect: model.core.aspect())
    }

    /// Fin d'un épisode : compte à rebours de 10 s vers le suivant.
    private func episodeEnded() async {
        guard let current, let next = try? await model.core.vod.nextEpisode(playlistId: playlistId, seriesId: seriesId, episodeId: current.id) else {
            playing = nil
            return
        }
        countdown = next
        try? await Task.sleep(for: .seconds(10))
        if countdown?.id == next.id { await play(next, from: nil) }
    }
}

private struct EpisodeRow: View {
    let episode: EpisodeItem

    var body: some View {
        HStack(spacing: 20) {
            PosterImage(url: episode.imageUrl, title: "E\(episode.number)", width: 220, height: 124)
                .clipShape(RoundedRectangle(cornerRadius: 10))
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text("E\(episode.number) · \(episode.title)").lineLimit(1)
                    if episode.finished { Image(systemName: "checkmark.circle.fill").foregroundStyle(.secondary) }
                }
                if let minutes = episode.durationMinutes?.intValue { Text("\(minutes) min").font(.caption).foregroundStyle(.secondary) }
                if let progress = episode.progress?.floatValue, !episode.finished {
                    ProgressView(value: Double(progress)).frame(maxWidth: 300)
                }
            }
            Spacer()
        }
    }
}

private struct NextEpisodeCard: View {
    let episode: EpisodeItem
    let onPlay: () -> Void
    let onCancel: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("Épisode suivant dans 10 s").font(.headline)
            Text("S\(episode.season) E\(episode.number) · \(episode.title)")
            HStack(spacing: 20) {
                Button("Lire maintenant", action: onPlay)
                Button("Annuler", action: onCancel)
            }
        }
        .padding(28)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20))
    }
}
