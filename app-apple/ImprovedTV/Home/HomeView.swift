import ImprovedTVCore
import SwiftUI

/// Accueil : onglets Direct, Films, Séries, Recherche, Réglages (comme les onglets d'Android TV).
struct HomeView: View {
    @EnvironmentObject private var model: AppModel
    let playlist: SavedPlaylist

    var body: some View {
        TabView {
            LiveView(playlist: playlist)
                .tabItem { Label("Direct", systemImage: "play.tv") }
            VodView(playlist: playlist, series: false)
                .tabItem { Label("Films", systemImage: "film") }
            VodView(playlist: playlist, series: true)
                .tabItem { Label("Séries", systemImage: "rectangle.stack") }
            SearchView(playlist: playlist)
                .tabItem { Label("Recherche", systemImage: "magnifyingglass") }
            SettingsView(onClose: nil)
                .tabItem { Label("Réglages", systemImage: "gearshape") }
        }
    }
}
