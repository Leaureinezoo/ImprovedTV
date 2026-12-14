package app.improvedtv.core.catalog

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ZapperTest {
    @Test fun nextWrapsAround() = assertEquals(1L, Zapper.next(listOf(1, 2, 3), 3))
    @Test fun previousWrapsAround() = assertEquals(3L, Zapper.previous(listOf(1, 2, 3), 1))
    @Test fun nextInMiddle() = assertEquals(3L, Zapper.next(listOf(1, 2, 3), 2))
    @Test fun unknownCurrentStartsAtFirst() = assertEquals(1L, Zapper.next(listOf(1, 2, 3), 99))
    @Test fun emptyListHasNoNeighbour() = assertNull(Zapper.next(emptyList(), 1))
}
