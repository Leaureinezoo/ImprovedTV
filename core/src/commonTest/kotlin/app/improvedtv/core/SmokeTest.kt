package app.improvedtv.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SmokeTest {
    @Test
    fun coreVersionIsSet() = assertEquals("0.0.1", ImprovedTV.CORE_VERSION)
}
