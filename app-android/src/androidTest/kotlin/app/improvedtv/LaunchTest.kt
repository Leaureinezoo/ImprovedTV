package app.improvedtv

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.improvedtv.core.db.DriverFactory
import app.improvedtv.core.db.createDatabase
import app.improvedtv.core.secret.InMemorySecretStore
import app.improvedtv.ui.Root
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Premier lancement : sans playlist, l'app propose d'en ajouter une (base de test dédiée, jamais celle de l'app). */
@RunWith(AndroidJUnit4::class)
class LaunchTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dbName = "launch-test.db"

    @After
    fun cleanup() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun emptyDatabaseShowsAddPlaylist() {
        context.deleteDatabase(dbName)
        val container = AppContainer(createDatabase(DriverFactory(context, dbName)), InMemorySecretStore(), Path(context.cacheDir.path))
        runBlocking { container.reloadPlaylists() }
        compose.setContent { Root(container, television = false) }
        compose.onNodeWithText("Ajouter une playlist").assertExists()
    }
}
