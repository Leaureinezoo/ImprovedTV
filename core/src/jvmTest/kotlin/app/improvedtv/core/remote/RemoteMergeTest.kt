package app.improvedtv.core.remote

import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Gestion à distance (tâche R2) : fusion des playlists de l'appareil et du service, par `uid`. Le service ne voit que du
 * chiffré : chaque playlist porte une révision augmentée par celui qui la modifie ; à révision égale, le service gagne.
 */
class RemoteMergeTest {
    private val now = 1_800_000_000L
    private fun p(uid: String, rev: Long, name: String = uid, deleted: Boolean = false, deletedAt: Long? = null) =
        RemotePlaylist(uid = uid, name = name, address = "http://$uid.tld", username = "moi", password = "secret", rev = rev, deleted = deleted, deletedAt = deletedAt)

    @Test
    fun remoteAddAppearsLocally() {
        val r = RemoteMerge.merge(local = emptyList(), remote = listOf(p("a", 1)), nowEpochSeconds = now)
        assertEquals(listOf("a"), r.toApplyLocally.map { it.uid })
        assertFalse(r.needsPublish)
    }

    @Test
    fun higherRevisionWins() {
        val fromRemote = RemoteMerge.merge(listOf(p("a", 2, "local")), listOf(p("a", 3, "page")), now)
        assertEquals("page", fromRemote.merged.single().name)
        assertEquals(listOf("page"), fromRemote.toApplyLocally.map { it.name })
        val fromLocal = RemoteMerge.merge(listOf(p("a", 4, "local")), listOf(p("a", 3, "page")), now)
        assertEquals("local", fromLocal.merged.single().name)
        assertTrue(fromLocal.needsPublish && fromLocal.toApplyLocally.isEmpty())
        val tie = RemoteMerge.merge(listOf(p("a", 3, "local")), listOf(p("a", 3, "page")), now)
        assertEquals("page", tie.merged.single().name) // à égalité, ce qui est déjà publié gagne
    }

    @Test
    fun deleteBeatsOlderEdit() {
        val r = RemoteMerge.merge(listOf(p("a", 2, "renommée")), listOf(p("a", 3, deleted = true, deletedAt = now)), now)
        assertTrue(r.toApplyLocally.single().deleted)
    }

    @Test
    fun tombstonesPurgedAfter30Days() {
        val old = p("a", 3, deleted = true, deletedAt = now - 31 * 86_400)
        val recent = p("b", 3, deleted = true, deletedAt = now - 2 * 86_400)
        val r = RemoteMerge.merge(emptyList(), listOf(old, recent), now)
        assertEquals(listOf("b"), r.merged.map { it.uid })
    }

    @Test
    fun firstActivationMergesByUid() {
        val r = RemoteMerge.merge(listOf(p("a", 1), p("b", 5, "B locale")), listOf(p("b", 2), p("c", 1)), now)
        assertEquals(listOf("a", "b", "c"), r.merged.map { it.uid }.sorted())
        assertEquals("B locale", r.merged.first { it.uid == "b" }.name)
        assertEquals(listOf("c"), r.toApplyLocally.map { it.uid })
        assertTrue(r.needsPublish)
    }

    @Test
    fun protectedDetailsNeverInClear() = runTest {
        val protectedKey = Random.nextBytes(32)
        val sealed = RemotePayloads.protect(p("a", 1).copy(protected = true), protectedKey)
        val json = RemotePayloads.encode(RemotePayload(playlists = listOf(sealed)))
        assertFalse("secret" in json || "a.tld" in json, json)
        assertTrue("\"name\":\"a\"" in json) // le nom reste visible (cadenas)
        assertEquals(p("a", 1).copy(protected = true), RemotePayloads.unprotect(sealed, protectedKey))
    }

    @Test
    fun protectedKeyIsRecoveredOnlyWithTheRightPin() = runTest {
        val protectedKey = Random.nextBytes(32)
        val wrapped = RemotePayloads.wrapProtectedKey(protectedKey, pin = "1234", uid = "a")
        assertEquals(protectedKey.toList(), RemotePayloads.unwrapProtectedKey(wrapped, pin = "1234", uid = "a")?.toList())
        assertEquals(null, RemotePayloads.unwrapProtectedKey(wrapped, pin = "0000", uid = "a"))
    }
}
