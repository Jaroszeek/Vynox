package pl.vynox.app.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Test

class ShelfPositionsTest {

    @Test
    fun `no shelf before three cards`() {
        assertEquals(emptyList<Int>(), shelfPositions(2))
    }

    @Test
    fun `first shelf after three cards, then every twelve`() {
        assertEquals(listOf(3), shelfPositions(3))
        assertEquals(listOf(3), shelfPositions(14))
        assertEquals(listOf(3, 15), shelfPositions(15))
        assertEquals(listOf(3, 15, 27), shelfPositions(38))
    }
}
