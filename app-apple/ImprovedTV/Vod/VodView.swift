import ImprovedTVCore
import SwiftUI

/// Films ou séries : catégories (Reprendre, Ajoutés récemment, Favoris, puis celles du fournisseur) et grille d'affiches.
/// Une affiche ouvre la fiche ; rien ne démarre tout seul.
struct VodView: View {
    @EnvironmentObject private var model: AppModel
    let playlist: SavedPlaylist
    let series: Bool
    @State private var categories: [VodCategoryItem] = []
    @State private var category: VodCategoryItem?
    @State private var posters: [PosterItem] = []
    @State private var path = NavigationPath()
    private let pageSize: Int32 = 60
    private let columns = Array(repeating: GridItem(.fixed(240), spacing: 40), count: 5)

    var body: some View {
        NavigationStack(path: $path) {
            HStack(alignment: .top, spacing: 40) {
                List(categories, id: \.id) { item in
                    Button { select(item) } label: {
                        HStack {
                            Text(item.name).lineLimit(1)
                            Spacer()
                            if item.id == category?.id { Image(systemName: "chevron.right") }
                        }
                    }
                }
                .frame(width: 400)
                ScrollView {
                    LazyVGrid(columns: columns, spacing: 48) {
                        ForEach(posters, id: \.id) { poster in
                            NavigationLink(value: poster.id) { PosterCell(poster: poster) }
                                .buttonStyle(.card)
                                .onAppear { if poster.id == posters.last?.id { more() } }
                        }
                    }
                    .padding(.vertical, 20)
                    if posters.isEmpty {
                        Text("Rien ici pour l’instant.").foregroundStyle(.secondary)
                    }
                }
            }
            .padding(.horizontal, 48)
            .navigationDestination(for: Int64.self) { id in
                if series {
                    SeriesView(playlistId: playlist.id, seriesId: id)
                } else {
                    MovieView(playlistId: playlist.id, movieId: id)
                }
            }
        }
        .onAppear(perform: reload)
        .onChange(of: model.catalogVersion) { _, _ in reload() }
    }

    private func reload() {
        categories = model.core.vod.categories(playlistId: playlist.id, series: series)
        if let keep = categories.first(where: { $0.id == category?.id }) ?? categories.first { select(keep) }
    }

    private func select(_ item: VodCategoryItem) {
        category = item
        posters = model.core.vod.posters(playlistId: playlist.id, series: series, categoryId: item.id, offset: 0, limit: pageSize)
    }

    private func more() {
        guard let category, !posters.isEmpty, posters.count % Int(pageSize) == 0 else { return }
        let next = model.core.vod.posters(playlistId: playlist.id, series: series, categoryId: category.id, offset: Int32(posters.count), limit: pageSize)
        if !next.isEmpty { posters += next }
    }
}

/// Affiche : image (ou titre sur fond), badge de qualité, barre d'avancement d'une reprise.
struct PosterCell: View {
    let poster: PosterItem

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ZStack(alignment: .bottomLeading) {
                PosterImage(url: poster.posterUrl, title: poster.title)
                    .frame(width: 240, height: 360)
                if let progress = poster.progress?.floatValue {
                    ProgressView(value: Double(progress)).padding(8)
                }
            }
            HStack(spacing: 8) {
                Text(poster.title).font(.caption).lineLimit(2)
                if let quality = poster.quality { QualityBadge(text: quality) }
            }
            .frame(width: 240, alignment: .leading)
        }
    }
}

struct PosterImage: View {
    let url: String?
    let title: String

    var body: some View {
        Group {
            if let url, let address = URL(string: url) {
                AsyncImage(url: address) { image in
                    image.resizable().scaledToFill()
                } placeholder: {
                    placeholder
                }
            } else {
                placeholder
            }
        }
        .clipped()
    }

    private var placeholder: some View {
        Text(title)
            .font(.headline)
            .multilineTextAlignment(.center)
            .padding()
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Color.secondary.opacity(0.25))
    }
}
