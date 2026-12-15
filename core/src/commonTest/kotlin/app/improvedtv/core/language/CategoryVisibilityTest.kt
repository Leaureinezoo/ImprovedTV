package app.improvedtv.core.language

import kotlin.test.Test
import kotlin.test.assertEquals

/** Révision du 15/12 : plus de « à trier » ; une catégorie sans langue suit le réglage « Catégories sans langue ». */
class CategoryVisibilityTest {
    private val kept = setOf("fr", "us")

    @Test fun keptLanguageShown() = assertEquals(Visibility.SHOWN, CategoryVisibility.resolve("fr", kept, noLanguageShown = false, userDecision = null))
    @Test fun otherLanguageHidden() = assertEquals(Visibility.HIDDEN, CategoryVisibility.resolve("de", kept, noLanguageShown = true, userDecision = null))

    @Test fun noLanguageFollowsTheSetting() {
        assertEquals(Visibility.HIDDEN, CategoryVisibility.resolve(null, kept, noLanguageShown = false, userDecision = null))
        assertEquals(Visibility.SHOWN, CategoryVisibility.resolve(null, kept, noLanguageShown = true, userDecision = null))
    }

    @Test fun manualChoiceWins() {
        assertEquals(Visibility.SHOWN, CategoryVisibility.resolve("de", kept, noLanguageShown = false, userDecision = true))
        assertEquals(Visibility.HIDDEN, CategoryVisibility.resolve("fr", kept, noLanguageShown = true, userDecision = false))
        assertEquals(VisibilitySource.MANUAL, CategoryVisibility.source(true))
        assertEquals(VisibilitySource.AUTO, CategoryVisibility.source(null))
    }
}
