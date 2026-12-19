package app.improvedtv.core.apple

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CategoryRow
import app.improvedtv.core.catalog.ItemRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import platform.Foundation.NSTemporaryDirectory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Étape 1 Apple TV, tâche 4 : la façade utilisée par l'app SwiftUI. */
class AppleCoreTest {
    private fun core() = AppleCore(databaseDirectory = NSTemporaryDirectory() + "improvedtv-test-" + Random.nextLong(), remoteBaseUrl = "", secrets = app.improvedtv.core.secret.InMemorySecretStore())
        .also { it.watchDispatcher = Dispatchers.Default }

    @Test
    fun databaseLivesInCaches() {
        assertTrue("/Library/Caches/" in AppleCore.defaultDatabaseDirectory(), AppleCore.defaultDatabaseDirectory())
    }

    @Test
    fun watchDeliversCurrentThenChanges() = runBlocking {
        val core = core()
        val seen = Channel<Boolean>(Channel.UNLIMITED)
        val watch = core.watchShowPlaylists { seen.trySend(it) }
        withTimeout(5_000) { assertEquals(false, seen.receive()) }
        core.session.openPlaylistsScreen()
        withTimeout(5_000) { assertEquals(true, seen.receive()) }
        watch.cancel()
    }

    @Test
    fun channelsPaginateWithFavoritesFirst() {
        val core = core()
        val p = core.playlists.add("P", app.improvedtv.core.xtream.XtreamServer("http://d.tld"), "moi", "secret")
        val store = core.catalogStore
        val generation = store.beginGeneration(p, CatalogKind.LIVE)
        store.insertCategories(p, CatalogKind.LIVE, generation, listOf(CategoryRow("1", "FR | Généraliste", 0, "fr")))
        store.insertItems(p, CatalogKind.LIVE, generation, (1..5L).map { ItemRow(it, "FR| Chaîne $it HD", "1", null, null, false, null, null, null, it.toInt()) })
        store.commitGeneration(p, CatalogKind.LIVE, generation, 1, 5)
        core.setFavorite(p, 3, true)
        assertEquals(listOf(AppleCore.FAVORITES, "1"), core.liveCategories(p).map { it.id })
        assertEquals(listOf(1L, 2L), core.channels(p, "1", offset = 0, limit = 2).map { it.id })
        assertEquals(listOf(3L, 4L, 5L), core.channels(p, "1", offset = 2, limit = 10).map { it.id })
        assertEquals(1L, core.zap(p, "1", fromStreamId = 5, forward = true)?.id) // en boucle
        assertEquals(4L, core.zap(p, "1", fromStreamId = 5, forward = false)?.id)
        val fav = core.channels(p, AppleCore.FAVORITES, offset = 0, limit = 10).single()
        assertEquals("Chaîne 3", fav.title)
        assertEquals("HD", fav.quality)
        assertTrue(fav.isFavorite)
    }

    @Test
    fun remoteIsOffUntilTheServiceIsConfigured() {
        val core = core()
        kotlin.test.assertFalse(core.remote.state.value.configured)
    }

    /** Étape 2 : Reprendre, Ajoutés récemment, Favoris en tête ; reprise visible sur l'affiche. */
    @Test
    fun filmsCategoriesAndResume() {
        val core = core()
        val p = core.playlists.add("P", app.improvedtv.core.xtream.XtreamServer("http://d.tld"), "moi", "secret")
        val store = core.catalogStore
        val generation = store.beginGeneration(p, CatalogKind.MOVIE)
        store.insertCategories(p, CatalogKind.MOVIE, generation, listOf(CategoryRow("3", "FR | Films", 0, "fr")))
        store.insertItems(p, CatalogKind.MOVIE, generation, (1..3L).map {
            ItemRow(it, "FR| Film $it 4K", "3", null, null, false, null, "mkv", null, it.toInt(), addedAtEpochSeconds = 1000 + it)
        })
        store.commitGeneration(p, CatalogKind.MOVIE, generation, 1, 3)
        assertEquals(listOf(AppleVod.RECENT, "3"), core.vod.categories(p, series = false).map { it.id })
        assertEquals(listOf(3L, 2L, 1L), core.vod.posters(p, false, AppleVod.RECENT, 0, 10).map { it.id })
        core.vod.saveMovieProgress(p, 2, positionMs = 600_000, durationMs = 6_000_000)
        assertEquals(AppleVod.RESUME, core.vod.categories(p, series = false).first().id)
        val resumed = core.vod.posters(p, false, AppleVod.RESUME, 0, 10).single()
        assertEquals("Film 2", resumed.title)
        assertEquals(0.1f, resumed.progress)
    }

    /** Étape 3 : contrôle parental — code demandé, essais comptés, playlist ouverte avec le bon code. */
    @Test
    fun parentalPlaylistNeedsItsPin() = runBlocking {
        val core = core()
        val p = core.playlists.add("Enfants", app.improvedtv.core.xtream.XtreamServer("http://d.tld"), "moi", "secret")
        core.playlistsUi.protect(p, level = 2, pin = "1234")
        assertEquals(2, core.playlistsUi.rows().single().protection)
        core.playlistsUi.parentalLock.lockAll()
        assertTrue(core.playlistsUi.isLocked(p))
        val wrong = core.playlistsUi.unlockWithPin(p, "0000")
        assertEquals("Code faux : encore 4 essais", wrong.message)
        assertTrue(core.playlistsUi.unlockWithPin(p, "1234").ok)
        assertEquals(false, core.playlistsUi.isLocked(p))
    }

    /** Étape 3 : Langues — une langue cochée montre ses catégories ; un choix manuel passe dans la liste manuelle. */
    @Test
    fun languagesDecideThenManualChoiceWins() {
        val core = core()
        val p = core.playlists.add("P", app.improvedtv.core.xtream.XtreamServer("http://d.tld"), "moi", "secret")
        val store = core.catalogStore
        val generation = store.beginGeneration(p, CatalogKind.LIVE)
        store.insertCategories(p, CatalogKind.LIVE, generation, listOf(CategoryRow("1", "FR | Généraliste", 0, "fr"), CategoryRow("2", "DE | Sport", 1, "de")))
        store.commitGeneration(p, CatalogKind.LIVE, generation, 2, 0)
        core.languagesUi.setAllKept(false)
        core.languagesUi.setKept("fr", true)
        assertEquals(listOf("1"), core.languagesUi.categories(p, list = 0, kind = 0, query = "").map { it.id })
        val german = core.languagesUi.categories(p, list = 1, kind = 0, query = "sport").single()
        core.languagesUi.toggle(p, german)
        val manual = core.languagesUi.categories(p, list = 2, kind = 0, query = "").single()
        assertEquals("serait cachée", manual.wouldBe)
        assertEquals(listOf(1, 0, 1, 0), core.languagesUi.summary(p).counts)
    }

    /** Sous-titres : réglage partagé (taille, couleur, fond) traduit pour les lecteurs Apple. */
    @Test
    fun subtitleStyleFollowsSettings() = runBlocking {
        val core = core()
        core.playerSettings.loaded.await()
        assertEquals(100, core.subtitleStyle().relativeSizePercent)
        core.setSubtitle(setting = 0, index = 2)
        core.setSubtitle(setting = 2, index = 3)
        val style = core.subtitleStyle()
        assertEquals(130, style.relativeSizePercent)
        assertEquals(false, style.hasBackground)
        assertEquals(listOf("Petit", "Moyen", "Grand"), core.subtitleChoices(0))
    }

    /** Format de l'image et aperçu : réglages partagés avec Android. */
    @Test
    fun aspectAndPreviewAreShared() = runBlocking {
        val core = core()
        core.playerSettings.loaded.await()
        assertEquals(0, core.aspect())
        core.setAspect(2)
        core.setPreviewEnabled(false)
        assertEquals("16:9", core.aspectChoices()[core.aspect()])
        assertEquals(false, core.previewEnabled())
    }

    /** Recherche Apple TV (retour du 19/12 : rien trouvé, puis plantage) : chaînes et films trouvés sur le simulateur tvOS. */
    @Test
    fun searchFindsChannelsAndMovies() = runBlocking {
        val core = core()
        val p = core.playlists.add("P", app.improvedtv.core.xtream.XtreamServer("http://d.tld"), "moi", "secret")
        val store = core.catalogStore
        for ((kind, name) in listOf(CatalogKind.LIVE to "FR| TF1 HD", CatalogKind.MOVIE to "FR| Titanic (1997)")) {
            val generation = store.beginGeneration(p, kind)
            store.insertCategories(p, kind, generation, listOf(CategoryRow("1", "FR | Tout", 0, "fr")))
            store.insertItems(p, kind, generation, listOf(ItemRow(7, name, "1", null, null, false, null, null, null, 1, addedAtEpochSeconds = 1)))
            store.commitGeneration(p, kind, generation, 1, 1)
        }
        core.languagesUi.setKept("fr", true)
        assertEquals(listOf("TF1"), core.vod.search(p, "tf1").channels.map { it.title })
        assertEquals(listOf(7L), core.vod.search(p, "tita").movies.map { it.id })
        assertTrue(core.vod.search(p, "x").movies.isEmpty()) // moins de deux lettres : rien, sans erreur
    }
}
