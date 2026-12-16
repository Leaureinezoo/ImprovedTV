package app.improvedtv.core.backup

import app.improvedtv.core.catalog.CatalogKind
import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.TestDatabase
import app.improvedtv.core.epg.EpgStore
import app.improvedtv.core.language.LanguageSettings
import app.improvedtv.core.playlist.PlaylistRepository
import app.improvedtv.core.playlist.PlaylistSecrets
import app.improvedtv.core.playlist.PlaylistService
import app.improvedtv.core.playlist.ProtectionLevel
import app.improvedtv.core.secret.InMemorySecretStore
import app.improvedtv.core.userdata.UserDataStore
import app.improvedtv.core.xtream.XtreamServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Étape 1 Apple TV, tâche 5 : tvOS peut vider le cache où vit la base ; une copie compacte des données de
 * l'utilisateur (≤ 400 Ko, gardée dans les réglages permanents) la reconstruit au lancement.
 */
class UserDataBackupTest {
    private val now = 1_800_000_000L
    private val secrets = InMemorySecretStore()

    private inner class Device {
        val t = TestDatabase()
        val repo = PlaylistRepository(t.db) { now }
        val catalog = CatalogStore(t.db)
        val userData = UserDataStore(t.db) { now }
        val playlists = PlaylistService(repo, secrets, catalog, userData, EpgStore(t.db))
        val languages = LanguageSettings(t.db)
    }

    @Test
    fun restoreKeepsIdsAndSecretsMatch() {
        val before = Device()
        repeat(7) { before.playlists.add("P$it", XtreamServer("http://p$it.tld"), "moi", "secret$it") }
        (1L..7L).filter { it != 3L && it != 7L }.forEach { before.repo.delete(it) }
        before.repo.setActive(7)
        before.repo.setProtection(7, ProtectionLevel.PARENTAL)
        before.userData.setFavorite(7, CatalogKind.LIVE, 42, true)
        before.languages.setKeptLanguages(setOf("fr", "us"))
        before.languages.setNoLanguageShown(true)
        before.catalog.setDecision(3, CatalogKind.MOVIE, "9", true)
        val json = UserDataBackup.export(before.t.db)

        val after = Device() // base vidée par tvOS
        assertTrue(UserDataBackup.restoreIfEmpty(after.t.db, json))
        assertEquals(listOf(3L, 7L), after.repo.all().map { it.id })
        assertEquals(7L, after.repo.active()?.id)
        assertEquals(ProtectionLevel.PARENTAL, after.repo.all().last().protection)
        assertEquals("secret6", after.playlists.credentials(7)?.password) // le trousseau désigne toujours la bonne playlist
        assertEquals(PlaylistSecrets.pinKey(7), "playlist.7.pin")
        assertEquals(listOf(42L), after.userData.favorites(7, CatalogKind.LIVE))
        assertEquals(setOf("fr", "us"), after.languages.keptLanguages())
        assertTrue(after.languages.noLanguageShown())
        // Ajout après restauration : jamais un identifiant déjà utilisé (clés du trousseau).
        assertEquals(8L, after.playlists.add("Nouvelle", XtreamServer("http://n.tld"), "moi", "x"))
    }

    @Test
    fun backupStaysUnderLimitDroppingOldestResumes() {
        val d = Device()
        val p = d.playlists.add("P", XtreamServer("http://p.tld"), "moi", "secret")
        var clock = now
        val store = UserDataStore(d.t.db) { clock }
        (1L..10_000L).forEach { id ->
            clock = now + id
            store.saveMovieProgress(p, id, 60_000, 6_000_000)
        }
        val json = UserDataBackup.export(d.t.db, maxBytes = 400_000)
        assertTrue(json.encodeToByteArray().size <= 400_000, "${json.length}")
        val after = Device()
        UserDataBackup.restoreIfEmpty(after.t.db, json)
        val kept = after.t.db.backupQueries.allProgress().executeAsList().map { it.item_id }
        assertTrue(10_000L in kept && 1L !in kept, "les plus récentes gardées")
    }

    @Test
    fun backupNeverContainsPasswords() {
        val d = Device()
        d.playlists.add("P", XtreamServer("http://p.tld"), "moi", "motdepasse")
        assertFalse("motdepasse" in UserDataBackup.export(d.t.db))
    }

    @Test
    fun restoreIgnoresUnknownVersionAndNonEmptyBase() {
        val d = Device()
        assertFalse(UserDataBackup.restoreIfEmpty(d.t.db, """{"v":99}"""))
        assertFalse(UserDataBackup.restoreIfEmpty(d.t.db, "pas du json"))
        d.playlists.add("P", XtreamServer("http://p.tld"), "moi", "x")
        val json = UserDataBackup.export(d.t.db)
        assertFalse(UserDataBackup.restoreIfEmpty(d.t.db, json)) // base déjà remplie : rien
    }
}
