package pl.vynox.app.ui.components

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.vynox.app.core.AppError
import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged

@OptIn(ExperimentalCoroutinesApi::class)
class PagedLoaderTest {

    // Strony po 3 liczby; druga powtarza ostatni element pierwszej
    private val pages = mapOf(0 to listOf(1, 2, 3), 1 to listOf(3, 4, 5), 2 to listOf(6))
    private var failNext = false

    private suspend fun load(token: PageToken?): Result<Paged<Int>> {
        if (failNext) return Result.failure(AppError.NoInternet())
        val page = token?.value as? Int ?: 0
        return Result.success(Paged(pages.getValue(page), PageToken(page + 1).takeIf { page + 1 in pages }))
    }

    @Test
    fun loadsPagesWithoutDuplicatesUntilEnd() = runTest(UnconfinedTestDispatcher()) {
        val loader = PagedLoader(backgroundScope, { it }, ::load)
        loader.refresh()
        assertEquals(listOf(1, 2, 3), loader.state.value.items)
        assertFalse(loader.state.value.loading)

        loader.loadMore()
        loader.loadMore()
        assertEquals(listOf(1, 2, 3, 4, 5, 6), loader.state.value.items)
        assertTrue(loader.state.value.endReached)
    }

    @Test
    fun errorOnlyWithoutItems() = runTest(UnconfinedTestDispatcher()) {
        val loader = PagedLoader(backgroundScope, { it }, ::load)
        failNext = true
        loader.refresh()
        assertNotNull(loader.state.value.error)

        failNext = false
        loader.refresh()
        failNext = true
        loader.loadMore()
        assertNull(loader.state.value.error)
        assertTrue(loader.state.value.moreFailed)
        assertEquals(3, loader.state.value.items.size)

        loader.refresh(keepItems = true)
        assertEquals(3, loader.state.value.items.size)
        assertFalse(loader.state.value.refreshing)
    }
}
