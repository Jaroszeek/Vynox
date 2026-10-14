package pl.vynox.app.data.home

import org.junit.Assert.assertEquals
import org.junit.Test

class InterleaveTest {

    @Test
    fun takesOneFromEachListInTurn() {
        assertEquals(listOf(1, 10, 100, 2, 20, 3), interleave(listOf(listOf(1, 2, 3), listOf(10, 20), listOf(100))))
        assertEquals(emptyList<Int>(), interleave(emptyList<List<Int>>()))
    }
}
