package app.improvedtv.core.security

import app.improvedtv.core.catalog.CatalogStore
import app.improvedtv.core.catalog.TestDatabase
import app.improvedtv.core.epg.EpgStore
import app.improvedtv.core.playlist.PlaylistRepository
import app.improvedtv.core.playlist.PlaylistSecrets
import app.improvedtv.core.playlist.PlaylistService
import app.improvedtv.core.secret.InMemorySecretStore
import app.improvedtv.core.userdata.UserDataStore
import app.improvedtv.core.playlist.ProtectionLevel
import app.improvedtv.core.xtream.XtreamServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Révision du 15/12 : protection par code (protégée, contrôle parental), essais limités, suppression sans code. */
class PlaylistProtectionTest {
    private val t = TestDatabase()
    private var now = 1_000L
    private val repo = PlaylistRepository(t.db) { now }
    private val secrets = InMemorySecretStore()
    private val protection = PlaylistProtection(repo, secrets) { now }
    private val playlists = PlaylistService(repo, secrets, CatalogStore(t.db), UserDataStore(t.db) { now }, EpgStore(t.db))
    private val id = playlists.add("Enfants", XtreamServer("http://d.tld"), "moi", "secret")

    @Test
    fun levelIsPersisted() {
        protection.protect(id, ProtectionLevel.PARENTAL, "1234")
        assertEquals(ProtectionLevel.PARENTAL, repo.all().single().protection)
        assertEquals(PinCheck.Ok, protection.check(id, "1234"))
    }

    @Test
    fun fiveWrongCodesLockFor30Seconds() {
        protection.protect(id, ProtectionLevel.PROTECTED, "1234")
        assertEquals(PinCheck.Wrong(4), protection.check(id, "0000"))
        assertEquals(PinCheck.Wrong(3), protection.check(id, "0000"))
        assertEquals(PinCheck.Wrong(2), protection.check(id, "0000"))
        assertEquals(PinCheck.Wrong(1), protection.check(id, "0000"))
        assertEquals(PinCheck.Locked(30), protection.check(id, "0000"))
        now += 10
        assertEquals(PinCheck.Locked(20), protection.check(id, "1234")) // même le bon code attend
        now += 20
        assertEquals(PinCheck.Ok, protection.check(id, "1234"))
    }

    /** Review Focus 4 : redémarrer l'app ne remet pas le compteur à zéro. */
    @Test
    fun lockoutSurvivesRestart() {
        protection.protect(id, ProtectionLevel.PARENTAL, "1234")
        repeat(5) { protection.check(id, "0000") }
        val restarted = PlaylistProtection(repo, secrets) { now }
        assertEquals(PinCheck.Locked(30), restarted.check(id, "1234"))
    }

    /** I6 : empreinte illisible (trousseau en panne) → refus, jamais d'accès sans code. */
    @Test
    fun missingStoredCodeRefuses() {
        protection.protect(id, ProtectionLevel.PARENTAL, "1234")
        secrets.remove(PlaylistSecrets.pinKey(id))
        assertEquals(PinCheck.Wrong(4), protection.check(id, "0000"))
    }

    /** M5 : une heure système qui recule ne prolonge pas l'attente au-delà de 30 s. */
    @Test
    fun clockGoingBackDoesNotLockLonger() {
        protection.protect(id, ProtectionLevel.PROTECTED, "1234")
        repeat(5) { protection.check(id, "0000") }
        now -= 86_400 // redémarrage, horloge revenue en arrière
        assertEquals(PinCheck.Locked(30), protection.check(id, "1234"))
    }

    @Test
    fun unprotectNeedsTheCode() {
        protection.protect(id, ProtectionLevel.PROTECTED, "1234")
        assertEquals(PinCheck.Wrong(4), protection.unprotect(id, "9999"))
        assertEquals(ProtectionLevel.PROTECTED, repo.all().single().protection)
        assertEquals(PinCheck.Ok, protection.unprotect(id, "1234"))
        assertEquals(ProtectionLevel.NONE, repo.all().single().protection)
        assertNull(secrets.get(PlaylistSecrets.pinKey(id)))
    }

    @Test
    fun deletingAPlaylistNeedsNoCodeAndForgetsIt() {
        protection.protect(id, ProtectionLevel.PARENTAL, "1234")
        repeat(2) { protection.check(id, "0000") }
        playlists.delete(id)
        assertNull(secrets.get(PlaylistSecrets.pinKey(id)))
        assertNull(secrets.get(PlaylistSecrets.attemptsKey(id)))
    }
}
