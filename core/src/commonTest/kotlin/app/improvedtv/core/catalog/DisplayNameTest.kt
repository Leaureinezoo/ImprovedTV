package app.improvedtv.core.catalog

import app.improvedtv.core.language.LanguageRules
import kotlin.test.Test
import kotlin.test.assertEquals

class DisplayNameTest {
    private fun c(raw: String) = DisplayNames.clean(raw, LanguageRules.DEFAULT)

    @Test fun pipePrefixAndQuality() = assertEquals(DisplayName("TF1", "FHD"), c("FR| TF1 FHD"))
    @Test fun leadingPipe() = assertEquals(DisplayName("France 2", "HD"), c("|FR| France 2 HD"))
    @Test fun keepsPlusOne() = assertEquals(DisplayName("TF1 +1", "HD"), c("FR| TF1 +1 HD"))
    @Test fun flagAndUhd() = assertEquals(DisplayName("Canal+", "UHD"), c("🇫🇷 FR | Canal+ UHD"))
    @Test fun noMarkerNoQuality() = assertEquals(DisplayName("Arte", null), c("Arte"))
    @Test fun englishMarker() = assertEquals(DisplayName("BBC One", "HD"), c("UK: BBC One HD"))
    @Test fun qualityOnlyKeepsRaw() = assertEquals(DisplayName("4K", null), c("4K"))
    @Test fun hevcAndFhd() = assertEquals(DisplayName("M6", "FHD"), c("FR| M6 FHD HEVC")) // la qualité affichée est la résolution
}
