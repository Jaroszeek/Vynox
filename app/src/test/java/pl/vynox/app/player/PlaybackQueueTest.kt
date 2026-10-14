package pl.vynox.app.player

import androidx.media3.common.C
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.vynox.app.data.db.QueueDao
import pl.vynox.app.data.db.QueueItemEntity

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackQueueTest {

    private class FakeQueueDao(var saved: List<QueueItemEntity> = emptyList()) : QueueDao {
        override suspend fun all() = saved

        override suspend fun insert(items: List<QueueItemEntity>) {
            saved = saved + items
        }

        override suspend fun deleteAll() {
            saved = emptyList()
        }
    }

    private fun queue(dao: QueueDao = FakeQueueDao()) = PlaybackQueue(dao, TestScope(UnconfinedTestDispatcher()))

    private fun videos(vararg ids: String) = ids.map(::placeholderVideo)

    private val PlaybackQueue.ids get() = queue.value.entries.map { it.id }

    @Test
    fun moveKeepsCurrentVideo() {
        val queue = queue().apply { play(videos("a", "b", "c", "d"), startIndex = 1) }

        queue.move(1, 3)
        assertEquals(listOf("a", "c", "d", "b"), queue.ids)
        assertEquals("b", queue.queue.value.current?.id)

        queue.move(0, 2)
        assertEquals(listOf("c", "d", "a", "b"), queue.ids)
        assertEquals("b", queue.queue.value.current?.id)
    }

    @Test
    fun removeSkipsCurrentAndShiftsIndex() {
        val queue = queue().apply { play(videos("a", "b", "c"), startIndex = 1) }

        queue.remove(1)
        assertEquals(3, queue.ids.size)

        queue.remove(0)
        assertEquals(listOf("b", "c"), queue.ids)
        assertEquals(0, queue.queue.value.index)
    }

    @Test
    fun playNextGoesRightAfterCurrent() {
        val queue = queue().apply { play(videos("a", "b"), startIndex = 0) }

        queue.playNext(placeholderVideo("x"))
        queue.add(placeholderVideo("y"))

        assertEquals(listOf("a", "x", "b", "y"), queue.ids)
        assertTrue(queue.queue.value.hasNext)
        assertFalse(queue.queue.value.hasPrevious)
    }

    @Test
    fun autoplayAdvanceAppendsUnknownVideo() {
        val queue = queue().apply { play(videos("a", "b")) }
        val command = queue.queue.value.command

        queue.advanceTo(placeholderVideo("b"))
        queue.advanceTo(placeholderVideo("related"))

        assertEquals(listOf("a", "b", "related"), queue.ids)
        assertEquals(2, queue.queue.value.index)
        // Przejście zrobił już odtwarzacz, więc nie ma nowego polecenia
        assertEquals(command, queue.queue.value.command)
    }

    @Test
    fun everyExplicitStartIsNewCommand() {
        val queue = queue().apply { play(videos("a"), startPositionMs = 30_000) }
        val first = queue.queue.value.command!!
        assertEquals(30_000, first.startPositionMs)

        queue.reload(5_000)
        val reload = queue.queue.value.command!!
        assertNotEquals(first.generation, reload.generation)
        assertTrue(reload.reload)
    }

    @Test
    fun savedQueueIsRestoredPaused() {
        val saved = listOf(
            QueueItemEntity(0, "a", "A", null, null, null, null, isLive = false, isCurrent = false),
            QueueItemEntity(1, "b", "B", null, null, null, null, isLive = false, isCurrent = true),
        )
        val queue = queue(FakeQueueDao(saved))

        assertEquals("b", queue.queue.value.current?.id)
        assertFalse(queue.queue.value.command!!.play)
    }

    @Test
    fun resumesOnlyStartedAndUnfinishedVideos() {
        assertEquals(C.TIME_UNSET, resumePosition(5_000, 200_000))
        assertEquals(60_000, resumePosition(60_000, 200_000))
        assertEquals(C.TIME_UNSET, resumePosition(195_000, 200_000))
        assertEquals(C.TIME_UNSET, resumePosition(60_000, null))
    }
}
