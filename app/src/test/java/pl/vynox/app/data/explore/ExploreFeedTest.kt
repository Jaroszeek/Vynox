package pl.vynox.app.data.explore

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.vynox.app.data.innertube.parseSearch
import pl.vynox.app.domain.model.ExploreShelf
import pl.vynox.app.domain.model.Video
import pl.vynox.app.player.placeholderVideo
import java.time.Duration
import java.time.Instant

class ExploreFeedTest {
    private val now = Instant.parse("2026-12-13T12:00:00Z")

    private fun video(id: String, channel: String = "c$id", daysOld: Long? = 1, short: Boolean = false, live: Boolean = false): Video =
        placeholderVideo(id).copy(channelId = channel, uploadedAt = daysOld?.let { now - Duration.ofDays(it) }, isShort = short, isLive = live)

    private fun arrange(shelf: ExploreShelf, vararg videos: Video, watched: Set<String> = emptySet()) =
        arrangeShelf(shelf, videos.toList(), watched, now).map { it.id }

    @Test
    fun shelvesSkipWatchedShortsLiveAndRepeats() {
        val videos = arrayOf(video("a"), video("b"), video("c", short = true), video("d", live = true), video("a"), video("e"))
        ExploreShelf.entries.forEach { shelf ->
            assertEquals("$shelf", listOf("a", "e"), arrange(shelf, *videos, watched = setOf("b")))
        }
    }

    @Test
    fun recommendationsKeepOnlyFreshVideosWhenThereAreEnough() {
        val fresh = (1..6).map { video("f$it", daysOld = it * 5L) }
        val old = listOf(video("old", daysOld = 400), video("undated", daysOld = null))
        assertEquals(fresh.map { it.id }, arrange(ExploreShelf.FOR_YOU, *(old + fresh).toTypedArray()))
        // Za mało świeżych: półka woli starsze propozycje niż pustkę
        assertEquals(listOf("old", "undated", "f1", "f2"), arrange(ExploreShelf.YOUTUBE, *(old + fresh.take(2)).toTypedArray()))
    }

    @Test
    fun topicShelvesMixChannelsAndLimitEachOne() {
        val videos = arrayOf(
            video("a1", "A"), video("a2", "A"), video("a3", "A"), video("b1", "B"), video("a4", "A"), video("c1", "C"), video("b2", "B"),
        )
        // Po jednym z każdego kanału na zmianę, najwyżej dwa z jednego
        assertEquals(listOf("a1", "b1", "c1", "a2", "b2"), arrange(ExploreShelf.TRAVEL, *videos))
        // „Wybiły się” i „Nowe” zostają w kolejności ze źródła
        assertEquals(videos.map { it.id }, arrange(ExploreShelf.BREAKOUT, *videos))
        assertEquals(videos.map { it.id }, arrange(ExploreShelf.NEW, *videos))
    }

    @Test
    fun everyTopicHasQueryInBothLanguages() {
        val fromSearch = ExploreShelf.entries - setOf(ExploreShelf.FOR_YOU, ExploreShelf.YOUTUBE, ExploreShelf.NEW)
        listOf("pl", "en", "de").forEach { language ->
            fromSearch.forEach { shelf -> assertTrue("$shelf/$language", exploreQuery(shelf, language)!!.query.contains('|')) }
            assertNull(exploreQuery(ExploreShelf.FOR_YOU, language))
            assertNull(exploreQuery(ExploreShelf.NEW, language))
        }
        // Inne języki niż polski dostają tematy angielskie
        assertEquals(exploreQuery(ExploreShelf.TRAVEL, "en")!!.query, exploreQuery(ExploreShelf.TRAVEL, "de")!!.query)
        assertTrue("Patecki" in exploreQuery(ExploreShelf.TRAVEL, "pl")!!.query)
        // Tylko „Wybiły się” sortuje po wyświetleniach (i sięga tydzień wstecz zamiast miesiąca)
        val params = fromSearch.map { exploreQuery(it, "pl")!!.params }.toSet()
        assertEquals(2, params.size)
        assertEquals(1, fromSearch.count { exploreQuery(it, "pl")!!.params == exploreQuery(ExploreShelf.BREAKOUT, "pl")!!.params })
    }

    @Test
    fun searchResponseGivesVideosAndNextPage() {
        // Początek prawdziwej odpowiedzi wyszukiwarki (2026-12-13, filtr „ostatni miesiąc”)
        val json = Json.parseToJsonElement(javaClass.getResource("/innertube/search_month.json")!!.readText()).jsonObject
        val (items, continuation) = parseSearch(json)
        assertEquals(3, items.size)
        assertNotNull(continuation)
        val first = items.first() as Video
        assertEquals("3jT0GXiZm2Q", first.id)
        assertEquals("Astrofaza", first.channelName)
        assertTrue(first.title.isNotBlank() && first.thumbnailUrl != null && first.channelId!!.startsWith("UC"))
        assertTrue(first.viewCount!! > 100_000 && first.durationSeconds!! > 60)
        // „6 days ago” daje datę, od której zależy świeżość
        assertNotNull(first.uploadedAt)
    }
}
