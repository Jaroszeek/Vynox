package pl.vynox.app.data.home

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.model.Video
import pl.vynox.app.player.placeholderVideo

class FreshPagesTest {
    // Źródło ze stronami po 6 filmów: v0…v5, v6…v11 itd.
    private fun source(pages: Int = 8): suspend (PageToken?) -> Result<Paged<Video>> = { token ->
        val page = token?.value as? Int ?: 0
        val items = (0 until 6).map { placeholderVideo("v${page * 6 + it}") }
        Result.success(Paged(items, PageToken(page + 1).takeIf { page + 1 < pages }))
    }

    private fun ids(page: Paged<Video>) = page.items.map { it.id.removePrefix("v").toInt() }

    @Test
    fun refreshGivesVideosThatWereNotShownBefore() = runTest {
        val fresh = FreshPages()
        // Pierwsza strona ma mniej filmów, niż trzeba na ekran, więc od razu dochodzi następna
        val first = fresh.page(null, source()).getOrThrow()
        assertEquals((0..11).toList(), ids(first))
        val second = fresh.page(null, source()).getOrThrow()
        assertEquals((12..23).toList(), ids(second))
        assertTrue(ids(first).intersect(ids(second).toSet()).isEmpty())
        // Dalsze przewijanie idzie od miejsca, w którym skończyło się odświeżenie
        assertEquals(4, second.next?.value)
    }

    @Test
    fun refreshContinuesWhereScrollingEnded() = runTest {
        val fresh = FreshPages()
        val first = fresh.page(null, source()).getOrThrow()
        // Przewinięcie o dwie strony dalej: to też już było na ekranie
        val scrolled = fresh.page(first.next, source()).getOrThrow()
        assertEquals((12..17).toList(), ids(scrolled))
        fresh.page(scrolled.next, source()).getOrThrow()
        assertEquals((24..35).toList(), ids(fresh.page(null, source()).getOrThrow()))
    }

    @Test
    fun newVideosAtTheTopComeFirst() = runTest {
        val fresh = FreshPages()
        fresh.page(null, source()).getOrThrow()
        // Źródło dostało dwa nowe filmy na początku pierwszej strony
        val updated: suspend (PageToken?) -> Result<Paged<Video>> = { token ->
            source()(token).map { page -> if (token == null) page.copy(items = listOf(placeholderVideo("v100"), placeholderVideo("v101")) + page.items) else page }
        }
        assertEquals(listOf(100, 101) + (12..17), ids(fresh.page(null, updated).getOrThrow()))
    }

    @Test
    fun exhaustedSourceStartsOver() = runTest {
        val fresh = FreshPages()
        val once = fresh.page(null, source(pages = 1)).getOrThrow()
        assertEquals((0..5).toList(), ids(once))
        // Nic nowego: lepiej pokazać to samo niż pusty ekran
        assertEquals((0..5).toList(), ids(fresh.page(null, source(pages = 1)).getOrThrow()))
        // Po końcu dłuższego źródła kolejne odświeżenie też wraca na początek
        val longer = FreshPages()
        assertEquals((0..11).toList(), ids(longer.page(null, source(pages = 2)).getOrThrow()))
        assertEquals((0..5).toList(), ids(longer.page(null, source(pages = 2)).getOrThrow()))
    }

    @Test
    fun failedFirstPageIsAnError() = runTest {
        val error = IllegalStateException("offline")
        assertEquals(error, FreshPages().page(null) { Result.failure(error) }.exceptionOrNull())
    }

    @Test
    fun failedExtraPageKeepsWhatWasLoaded() = runTest {
        val fresh = FreshPages()
        val page = fresh.page(null) { token -> if (token == null) source()(null) else Result.failure(IllegalStateException("offline")) }.getOrThrow()
        assertEquals((0..5).toList(), ids(page))
    }
}
