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
    private let columns = [GridItem(.adaptive(minimum: PosterCell.width, maximum: PosterCell.width), spacing: 28)]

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
                .scrollClipDisabled()
                .frame(width: 420)
                .focusSection()
                ScrollView {
                    LazyVGrid(columns: columns, alignment: .leading, spacing: 36) {
                        ForEach(posters, id: \.id) { poster in
                            NavigationLink(value: poster.id) { PosterCell(poster: poster) }
                                .buttonStyle(.card)
                                .onAppear { if poster.id == posters.last?.id { more() } }
                        }
                    }
                    .padding(.vertical, 30)
                    .padding(.horizontal, 30) // place pour l'affiche qui grossit quand elle est choisie
                    if posters.isEmpty {
                        Text(category?.id == AppleCore.companion.FAVORITES
                             ? "Aucun favori : bouton étoile sur la fiche d’un titre."
                             : "Rien ici pour l’instant.")
                            .foregroundStyle(.secondary)
                    }
                }
                .scrollClipDisabled()
                .id(category?.id ?? "") // nouvelle catégorie : la grille repart du haut
                .zIndex(1) // une affiche agrandie passe au-dessus de la liste des catégories, pas dessous
                .focusSection()
            }
            .padding(.horizontal, Layout.side)
            .ignoresSafeArea(edges: [.horizontal, .bottom]) // mêmes marges que le direct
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

/// Affiche : image toujours au même format (2:3), titre sur deux lignes sous l'image, badge, avancement d'une reprise.
struct PosterCell: View {
    static let width: CGFloat = 250
    static let height: CGFloat = 375
    let poster: PosterItem

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ZStack(alignment: .bottomLeading) {
                PosterImage(url: poster.posterUrl, title: poster.title, width: Self.width, height: Self.height)
                if let progress = poster.progress?.floatValue {
                    ProgressView(value: Double(progress)).padding(10)
                }
            }
            VStack(alignment: .leading, spacing: 4) {
                Text(poster.title).font(.caption2).lineLimit(2).multilineTextAlignment(.leading)
                if let quality = poster.quality { QualityBadge(text: quality) }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .frame(width: Self.width, height: 92, alignment: .topLeading)
        }
    }
}

/// Image d'affiche recadrée dans un cadre fixe : toutes les affiches ont la même taille.
struct PosterImage: View {
    let url: String?
    let title: String
    var width: CGFloat = 250
    var height: CGFloat = 375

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
        .frame(width: width, height: height)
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
