package pl.vynox.app.ui.components

import androidx.compose.runtime.mutableStateOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReorderStateTest {

    private val moves = mutableListOf<Pair<Int, Int>>()
    private var ended = 0
    private val state = ReorderState(
        rowHeight = 100f,
        lastIndex = mutableStateOf(2),
        onMove = mutableStateOf({ from: Int, to: Int -> moves += from to to }),
        onEnd = mutableStateOf({ ended++ }),
    )

    @Test
    fun `swaps with neighbour after passing half of its height`() {
        state.start(0)
        state.drag(40f)
        assertEquals(emptyList<Pair<Int, Int>>(), moves)

        state.drag(20f)
        assertEquals(listOf(0 to 1), moves)
        assertEquals(1, state.dragged)
        // Wiersz jest już na nowym miejscu, więc przesunięcie liczy się od niego
        assertEquals(-40f, state.offset)
    }

    @Test
    fun `stops at the ends of the list`() {
        state.start(0)
        state.drag(-300f)
        state.start(2)
        state.drag(300f)

        assertEquals(emptyList<Pair<Int, Int>>(), moves)
    }

    @Test
    fun `release ends the drag once`() {
        state.start(1)
        state.drag(-60f)
        state.end()
        state.end()

        assertEquals(listOf(1 to 0), moves)
        assertNull(state.dragged)
        assertEquals(1, ended)
    }
}
