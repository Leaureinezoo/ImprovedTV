package app.improvedtv.feature.update

import app.improvedtv.MainDispatcherRule
import app.improvedtv.core.update.UpdateChecker
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Réglages > Mises à jour : recherche, téléchargement, vérification du fichier, puis installeur d'Android. */
class UpdateViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private class FakeInstaller(var allowed: Boolean = true, var verifyError: String? = null) : ApkInstaller {
        val installed = mutableListOf<File>()
        var permissionAsked = false
        override fun canInstall() = allowed
        override fun askInstallPermission() { permissionAsked = true }
        override fun verify(file: File, version: String): String? = verifyError
        override fun install(file: File) { installed += file }
    }

    private val apk = ByteArray(10_000) { 1 }
    private val github = """[{"tag_name":"android-v0.4.0","draft":false,"body":"Nouveautés","assets":[{"name":"improvedtv-0.4.0-release.apk","browser_download_url":"https://github.com/x/a.apk","size":10000}]}]"""
    private val checker = UpdateChecker(HttpClient(MockEngine { request ->
        if (request.url.host == "api.github.com") respond(github, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        else respond(apk, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, apk.size.toString()))
    }))
    private val dir = kotlin.io.path.createTempDirectory("updates").toFile()

    @Test
    fun foundUpdateIsDownloadedVerifiedAndHandedToAndroid() = runTest {
        val installer = FakeInstaller()
        val vm = UpdateViewModel(checker, installer, currentVersion = "0.3.1", downloadDir = dir, debugBuild = false)
        vm.check()
        val available = assertIs<UpdateState.Available>(vm.state.first { it is UpdateState.Available })
        assertEquals("0.4.0", available.update.version)
        vm.install(available.update)
        vm.state.first { it is UpdateState.Installing }
        assertEquals(apk.size.toLong(), installer.installed.single().length())
    }

    @Test
    fun withoutPermissionAndroidSettingsAreOpenedFirst() = runTest {
        val installer = FakeInstaller(allowed = false)
        val vm = UpdateViewModel(checker, installer, "0.3.1", dir, debugBuild = false)
        vm.check()
        val available = vm.state.first { it is UpdateState.Available } as UpdateState.Available
        vm.install(available.update)
        vm.state.first { it is UpdateState.NeedsPermission }
        assertTrue(installer.permissionAsked)
        assertTrue(installer.installed.isEmpty())
    }

    @Test
    fun wrongFileIsNeverInstalled() = runTest {
        val installer = FakeInstaller(verifyError = "Ce fichier n'est pas ImprovedTV 0.4.0.")
        val vm = UpdateViewModel(checker, installer, "0.3.1", dir, debugBuild = false)
        vm.check()
        val available = vm.state.first { it is UpdateState.Available } as UpdateState.Available
        vm.install(available.update)
        assertEquals(UpdateState.Failed("Ce fichier n'est pas ImprovedTV 0.4.0."), vm.state.first { it is UpdateState.Failed })
        assertTrue(installer.installed.isEmpty())
    }

    @Test
    fun upToDateAndDebugBuild() = runTest {
        val upToDate = UpdateViewModel(checker, FakeInstaller(), "0.4.0", dir, debugBuild = false)
        upToDate.check()
        assertEquals(UpdateState.UpToDate, upToDate.state.first { it == UpdateState.UpToDate })
        val debug = UpdateViewModel(checker, FakeInstaller(), "0.3.1", dir, debugBuild = true)
        assertEquals(UpdateState.DebugBuild, debug.state.value)
    }
}
