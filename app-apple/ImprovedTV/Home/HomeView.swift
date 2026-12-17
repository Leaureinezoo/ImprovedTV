import ImprovedTVCore
import SwiftUI

/// Marges communes aux écrans à onglets (direct, films, séries), pour que tout soit aligné.
enum Layout {
    /// Marge à gauche et à droite.
    static let side: CGFloat = 64
    /// Retrait du texte dans les listes de catégories (le nom de la playlist s'aligne dessus).
    static let listInset: CGFloat = 24
}

/// Accueil : onglets Direct, Films, Séries, Recherche, Réglages (comme les onglets d'Android TV). Le nom de la
/// playlist est au niveau de la barre d'onglets, aligné sur les catégories. Quitter l'onglet Direct arrête le direct.
struct HomeView: View {
    @EnvironmentObject private var model: AppModel
    let playlist: SavedPlaylist
    @State private var tab: Tab = .live

    enum Tab: Hashable { case live, movies, series, search, settings }

    var body: some View {
        ZStack(alignment: .topLeading) {
            tabs
            // Nom de la playlist mesuré depuis le haut de l'écran : à la hauteur de la barre d'onglets.
            Text(playlist.name)
                .font(.headline)
                .foregroundStyle(.secondary)
                .padding(.leading, Layout.side + Layout.listInset)
                .padding(.top, 66)
                .allowsHitTesting(false)
        }
        .ignoresSafeArea()
    }

    private var tabs: some View {
        TabView(selection: $tab) {
            LiveView(playlist: playlist)
                .tabItem { Label("Direct", systemImage: "play.tv") }
                .tag(Tab.live)
            VodView(playlist: playlist, series: false)
                .tabItem { Label("Films", systemImage: "film") }
                .tag(Tab.movies)
            VodView(playlist: playlist, series: true)
                .tabItem { Label("Séries", systemImage: "rectangle.stack") }
                .tag(Tab.series)
            SearchView(playlist: playlist)
                .tabItem { Label("Recherche", systemImage: "magnifyingglass") }
                .tag(Tab.search)
            SettingsView(onClose: nil)
                .tabItem { Label("Réglages", systemImage: "gearshape") }
                .tag(Tab.settings)
        }
        .onChange(of: tab) { _, value in
            if value != .live { model.playback.stop() } // un seul flux, et pas de son derrière les films
        }
    }
}
