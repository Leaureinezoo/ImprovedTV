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
}
