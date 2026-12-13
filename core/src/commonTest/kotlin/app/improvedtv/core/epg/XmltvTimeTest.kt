package app.improvedtv.core.epg

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class XmltvTimeTest {
    @Test fun winterOffset() = assertEquals(1797188400L, XmltvTime.parse("20261213200000 +0100"))
    @Test fun summerOffset() = assertEquals(1784138400L, XmltvTime.parse("20260715200000 +0200"))
    @Test fun noOffsetIsUtc() = assertEquals(1797188400L, XmltvTime.parse("20261213190000"))
    @Test fun noSecondsNegativeOffsetNoSpace() = assertEquals(1797211800L, XmltvTime.parse("202612132030-0500"))
    @Test fun leapDay() = assertEquals(1709251199L, XmltvTime.parse("20240229235959 +0000"))
    @Test fun garbageIsNull() {
        assertNull(XmltvTime.parse(""))
        assertNull(XmltvTime.parse("2026-12-13 20:00"))
        assertNull(XmltvTime.parse("20261332250000 +0100"))
    }
}
