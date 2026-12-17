package app.improvedtv.core.update

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Mises à jour Android depuis les versions publiées sur GitHub (tag « android-v… », fichier .apk). */
class UpdateCheckerTest {
    private fun release(tag: String, apk: Boolean = true, draft: Boolean = false, notes: String = "") = """
        {"tag_name":"$tag","draft":$draft,"prerelease":false,"body":"$notes",
         "assets":[${if (apk) """{"name":"improvedtv-${tag.removePrefix("android-v")}-release.apk","browser_download_url":"https://github.com/x/$tag.apk","size":3000000}""" else ""}]}
    """

    private fun checker(body: String, status: HttpStatusCode = HttpStatusCode.OK, seen: MutableList<String> = mutableListOf()) =
        UpdateChecker(HttpClient(MockEngine { request ->
            seen += request.url.toString()
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }))

    @Test
    fun offersTheNewestAndroidRelease() = runTest {
        val seen = mutableListOf<String>()
        val body = "[" + listOf(release("apple-tv-23"), release("android-v0.3.2", notes = "Corrections"), release("android-v0.4.0"), release("android-v0.3.1")).joinToString(",") + "]"
        val update = checker(body, seen = seen).latest(currentVersion = "0.3.1")!!
        assertEquals("0.4.0", update.version)
        assertEquals("https://github.com/x/android-v0.4.0.apk", update.downloadUrl)
        assertEquals(3_000_000, update.sizeBytes)
        assertTrue(seen.single().startsWith("https://api.github.com/repos/Leaureinezoo/ImprovedTV/releases"))
    }

    @Test
    fun nothingWhenUpToDateOrNoApk() = runTest {
        assertNull(checker("[" + release("android-v0.3.1") + "]").latest("0.3.1"))
        assertNull(checker("[" + release("android-v0.2.0") + "]").latest("0.3.1"))
        assertNull(checker("[" + release("android-v0.9.0", apk = false) + "]").latest("0.3.1"))
        assertNull(checker("[" + release("android-v0.9.0", draft = true) + "]").latest("0.3.1"))
    }

    @Test
    fun versionsCompareNumerically() {
        assertTrue(Versions.compare("0.10.0", "0.9.9") > 0)
        assertTrue(Versions.compare("1.0", "1.0.1") < 0)
        assertEquals(0, Versions.compare("0.3.1", "0.3.1"))
    }

    @Test
    fun serverErrorIsReported() = runTest {
        val error = assertFailsWith<UpdateException> { checker("{}", HttpStatusCode.Forbidden).latest("0.3.1") }
        assertEquals("GitHub ne répond pas (403). Réessaie plus tard.", error.message)
    }

    @Test
    fun downloadWritesTheFileAndReportsProgress() = runTest {
        val bytes = ByteArray(200_000) { (it % 251).toByte() }
        val client = UpdateChecker(HttpClient(MockEngine { respond(bytes, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, bytes.size.toString())) }))
        val path = kotlinx.io.files.Path(kotlinx.io.files.SystemTemporaryDirectory, "improvedtv-update-test.apk")
        val progress = mutableListOf<Float>()
        client.download(AppUpdate("0.4.0", "https://github.com/x/a.apk", bytes.size.toLong(), ""), path) { progress += it }
        val written = java.io.File(path.toString()).readBytes()
        assertTrue(written.contentEquals(bytes))
        assertEquals(1f, progress.last())
        java.io.File(path.toString()).delete()
    }

    @Test
    fun failedDownloadIsReported() = runTest {
        val client = UpdateChecker(HttpClient(MockEngine { respond("", HttpStatusCode.NotFound) }))
        val path = kotlinx.io.files.Path(kotlinx.io.files.SystemTemporaryDirectory, "improvedtv-update-missing.apk")
        val error = assertFailsWith<UpdateException> { client.download(AppUpdate("0.4.0", "https://github.com/x/a.apk", 1, ""), path) {} }
        assertEquals("Téléchargement impossible (404).", error.message)
    }
}
