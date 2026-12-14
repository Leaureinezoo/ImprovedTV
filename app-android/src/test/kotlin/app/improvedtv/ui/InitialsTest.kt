package app.improvedtv.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** Logo absent : tuile de couleur avec les initiales (spec 1c). */
class InitialsTest {
    @Test fun shortNameKeptWhole() = assertEquals("TF1", Initials.of("TF1"))
    @Test fun twoWordsGiveTwoLetters() = assertEquals("F2", Initials.of("France 2"))
    @Test fun longSingleWordGivesTwoLetters() = assertEquals("CA", Initials.of("Canal+"))
    @Test fun threeWordsKeepFirstTwo() = assertEquals("BT", Initials.of("BFM TV Paris"))
    @Test fun emptyGivesPlaceholder() = assertEquals("?", Initials.of("  "))
    @Test fun sameNameSameColour() = assertEquals(Initials.colorIndex("Arte"), Initials.colorIndex("Arte"))
}
