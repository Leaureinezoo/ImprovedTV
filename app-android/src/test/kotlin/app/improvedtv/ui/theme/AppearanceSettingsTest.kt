package app.improvedtv.ui.theme

import kotlin.test.Test
import kotlin.test.assertEquals

/** Révision 1c (15/12) : Réglages > Apparence — Système (par défaut), Clair, Sombre, retenu d'un lancement à l'autre. */
class AppearanceSettingsTest {
    private class Store(var value: String? = null) : AppearanceStore {
        override fun read(): String? = value
        override fun write(value: String) {
            this.value = value
        }
    }

    @Test
    fun followsSystemByDefault() {
        assertEquals(ThemeMode.SYSTEM, AppearanceSettings(Store()).mode.value)
    }

    @Test
    fun choiceIsRemembered() {
        val store = Store()
        AppearanceSettings(store).set(ThemeMode.LIGHT)
        assertEquals("LIGHT", store.value)
        assertEquals(ThemeMode.LIGHT, AppearanceSettings(store).mode.value)
    }

    @Test
    fun unknownValueFallsBackToSystem() {
        assertEquals(ThemeMode.SYSTEM, AppearanceSettings(Store("PURPLE")).mode.value)
    }

    @Test
    fun resolvesDarkness() {
        assertEquals(true, ThemeMode.SYSTEM.isDark(systemDark = true))
        assertEquals(false, ThemeMode.SYSTEM.isDark(systemDark = false))
        assertEquals(false, ThemeMode.LIGHT.isDark(systemDark = true))
        assertEquals(true, ThemeMode.DARK.isDark(systemDark = false))
    }
}
