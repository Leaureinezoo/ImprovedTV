package app.improvedtv.feature.search

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.improvedtv.DeviceTestApp
import app.improvedtv.TestHostActivity
import app.improvedtv.ui.Root
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Recherche sur téléphone (phase 1c-2) : la loupe ouvre la recherche ; une série trouvée ouvre ses épisodes. */
@RunWith(AndroidJUnit4::class)
class SearchScreenTest {
    @get:Rule val compose = createAndroidComposeRule<TestHostActivity>()
    private val app = DeviceTestApp("search-test.db")

    private fun has(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun searchFromPhoneOpensSeries() {
        runBlocking { app.load() }
        compose.setContent { Root(app.container, television = false) }
        compose.waitUntil(10_000) { has("TF1") }
        compose.onNodeWithContentDescription("Rechercher").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction()).performTextInput("lupin")
        compose.waitUntil(5_000) { has("Lupin") }
        compose.onNodeWithText("Lupin").performClick()
        compose.waitUntil(10_000) { has("Chapitre 1") }
    }
}
