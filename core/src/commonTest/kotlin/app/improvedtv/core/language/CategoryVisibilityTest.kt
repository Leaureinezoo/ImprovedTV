package app.improvedtv.core.language

import kotlin.test.Test
import kotlin.test.assertEquals

class CategoryVisibilityTest {
    private val kept = setOf("fr", "en")

    @Test fun keptLanguageShown() = assertEquals(Visibility.SHOWN, CategoryVisibility.resolve("fr", kept, null))
    @Test fun otherLanguageHidden() = assertEquals(Visibility.HIDDEN, CategoryVisibility.resolve("de", kept, null))
    @Test fun unknownToSort() = assertEquals(Visibility.TO_SORT, CategoryVisibility.resolve(null, kept, null))
    @Test fun userShowWins() = assertEquals(Visibility.SHOWN, CategoryVisibility.resolve("de", kept, true))
    @Test fun userHideWins() = assertEquals(Visibility.HIDDEN, CategoryVisibility.resolve("fr", kept, false))
}
