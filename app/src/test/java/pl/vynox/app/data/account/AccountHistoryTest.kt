package pl.vynox.app.data.account

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.vynox.app.data.db.WatchHistoryEntity
import pl.vynox.app.data.innertube.AccountWatch
import pl.vynox.app.data.innertube.historyDay
import pl.vynox.app.data.innertube.parseHistory
import pl.vynox.app.domain.model.Video
import java.time.LocalDate
import java.time.ZoneOffset

private const val DAY_MS = 24 * 60 * 60_000L

class AccountHistoryTest {

    // Niedziela
    private val today = LocalDate.of(2026, 11, 29)
    private val todayMs = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    @Test
    fun `history day headers in both regional orders`() {
        assertEquals(today, historyDay("Today", today))
        assertEquals(LocalDate.of(2026, 11, 28), historyDay("Yesterday", today))
        assertEquals(LocalDate.of(2026, 11, 27), historyDay("Friday", today))
        // Dzień tygodnia to nigdy dzisiaj
        assertEquals(LocalDate.of(2026, 11, 22), historyDay("Sunday", today))
        // Telefon pyta po brytyjsku („21 Nov”, „30 Sept”), ale kolejność amerykańska też się zdarza
        assertEquals(LocalDate.of(2026, 11, 21), historyDay("21 Nov", today))
        assertEquals(LocalDate.of(2026, 11, 21), historyDay("Nov 21", today))
        assertEquals(LocalDate.of(2026, 9, 30), historyDay("30 Sept", today))
        assertEquals(LocalDate.of(2025, 12, 24), historyDay("24 Dec", today))
        assertEquals(LocalDate.of(2024, 11, 21), historyDay("21 Nov 2024", today))
        assertEquals(LocalDate.of(2024, 11, 21), historyDay("Nov 21, 2024", today))
        assertNull(historyDay("31 Feb", today))
        assertNull(historyDay(null, today))
    }

    @Test
    fun `history day headers in Polish`() {
        assertEquals(today, historyDay("Dzisiaj", today))
        assertEquals(LocalDate.of(2026, 11, 28), historyDay("Wczoraj", today))
        assertEquals(LocalDate.of(2026, 11, 27), historyDay("piątek", today))
        assertEquals(LocalDate.of(2026, 11, 25), historyDay("Środa", today))
        assertEquals(LocalDate.of(2026, 11, 22), historyDay("niedziela", today))
        assertEquals(LocalDate.of(2026, 11, 21), historyDay("21 lis", today))
        assertEquals(LocalDate.of(2026, 10, 3), historyDay("3 paź", today))
        assertEquals(LocalDate.of(2025, 12, 24), historyDay("24 gru", today))
        assertEquals(LocalDate.of(2024, 11, 21), historyDay("21 lis 2024", today))
        assertEquals(LocalDate.of(2024, 3, 1), historyDay("1 marca 2024", today))
        assertNull(historyDay("Polecane", today))
    }

    @Test
    fun `history parser reads positions and days and skips shorts`() {
        // W historii konta kanał i wyświetlenia stoją w jednym wierszu
        fun lockup(id: String, percent: Int?, start: Int?) =
            """{"lockupViewModel":{"contentId":"$id","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
              "metadata":{"lockupMetadataViewModel":{"title":{"content":"Title $id"},"image":{"decoratedAvatarViewModel":{}},
                "metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"Channel"}},{"text":{"content":"23M views"}}]}]}}}},
              "contentImage":{"thumbnailViewModel":{"overlays":[{"thumbnailBottomOverlayViewModel":{
                ${percent?.let { """"progressBar":{"thumbnailOverlayProgressBarViewModel":{"startPercent":$it}},""" }.orEmpty()}
                "badges":[{"thumbnailBadgeViewModel":{"text":"10:35"}}]}}]}},
              "rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{"watchEndpoint":{"videoId":"$id"${start?.let { ""","startTimeSeconds":$it""" }.orEmpty()}}}}}}}}"""

        fun section(title: String, vararg contents: String) =
            """{"itemSectionRenderer":{"header":{"itemSectionHeaderRenderer":{"title":{"runs":[{"text":"$title"}]}}},"contents":[${contents.joinToString(",")}]}}"""

        val json = Json.parseToJsonElement(
            """{"contents":{"sectionListRenderer":{"contents":[${
                listOf(
                    section(
                        "Today",
                        lockup("a", 29, 187),
                        // Pełny pasek bez sekund: obejrzany do końca
                        lockup("b", 100, null),
                        """{"reelShelfRenderer":{"items":[{"shortsLockupViewModel":{"entityId":"shorts-shelf-item-s1"}}]}}""",
                        """{"videoRenderer":{"videoId":"s2","title":{"simpleText":"Short"},"navigationEndpoint":{"reelWatchEndpoint":{"videoId":"s2"}}}}""",
                    ),
                    section(
                        "21 Nov",
                        // Ten sam film oglądany wcześniej: liczy się najnowszy wpis
                        lockup("a", 10, 5),
                        // Najkrótszy pasek (10%) bez sekund: pozycja nieznana
                        lockup("c", 10, null),
                        """{"videoRenderer":{"videoId":"e","title":{"simpleText":"Old"},"lengthText":{"simpleText":"2:00"},
                          "navigationEndpoint":{"watchEndpoint":{"videoId":"e","startTimeSeconds":61}},
                          "thumbnailOverlays":[{"thumbnailOverlayResumePlaybackRenderer":{"percentDurationWatched":50}}]}}""",
                    ),
                    // Nieznany nagłówek dziedziczy dzień po poprzedniej sekcji
                    section("Dawno temu", lockup("f", null, null)),
                ).joinToString(",")
            }]}}}""",
        ).jsonObject

        val watches = parseHistory(json, today)
        assertEquals(listOf("a", "b", "c", "e", "f"), watches.map { it.video.id })
        assertEquals(listOf(187_000L, 635_000L, 0L, 61_000L, 0L), watches.map { it.positionMs })
        val november21 = LocalDate.of(2026, 11, 21)
        assertEquals(listOf(today, today, november21, november21, november21), watches.map { it.day })
        assertEquals("Channel", watches[0].video.channelName)
        assertEquals(635L, watches[0].video.durationSeconds)
    }

    @Test
    fun `account position wins only when the video was watched elsewhere`() {
        fun entry(id: String, positionMs: Long, watchedAt: Long) = WatchHistoryEntity(id, id, null, null, null, 600_000, positionMs, watchedAt)
        fun watch(id: String, seconds: Long, day: LocalDate) =
            AccountWatch(Video(id, id, null, null, null, null, 600, null, null, null, isLive = false, isShort = false), seconds * 1000, day)

        val local = listOf(
            entry("playing", 200_000, todayMs + 9000),
            entry("kept", 300_500, todayMs + 5000),
            entry("phone", 100_000, todayMs + 1000),
            entry("first-newer", 400_000, todayMs - DAY_MS + 500),
            entry("first-old", 400_000, todayMs - DAY_MS + 100),
        ).associateBy { it.videoId }
        // Konto od najnowszych: „phone” oglądany dalej na telefonie, „removed” usunięty z historii w Vynoxie,
        // „new” tylko na koncie, „first-…” jeszcze nieporównywane z kontem
        val yesterday = today.minusDays(1)
        val remote = listOf(
            watch("phone", 250, today),
            watch("kept", 290, today),
            watch("playing", 150, today),
            watch("removed", 60, today),
            watch("new", 42, yesterday),
            watch("first-old", 30, yesterday),
            watch("first-newer", 30, today.minusDays(3)),
        )
        val known = mapOf("kept" to 290_000L, "phone" to 100_000L, "playing" to 150_000L, "removed" to 60_000L)

        val merged = mergeAccountHistory(local, known, remote, fresh = setOf("playing"), zone = ZoneOffset.UTC)

        // Zmieniają się tylko: wpis oglądany dalej gdzie indziej, wpis nowy i ten, którego jeszcze nie porównano
        assertEquals(
            listOf(
                entry("first-old", 30_000, todayMs - DAY_MS + 501),
                entry("new", 42_000, todayMs - DAY_MS + 502),
                entry("phone", 250_000, todayMs + 9001),
            ),
            merged.changed,
        )
        assertEquals(
            mapOf("first-newer" to 30_000L, "first-old" to 30_000L, "new" to 42_000L, "removed" to 60_000L, "playing" to 150_000L, "kept" to 290_000L, "phone" to 250_000L),
            merged.known,
        )
        // Drugi odczyt tego samego stanu konta niczego nie zmienia
        val again = mergeAccountHistory(local + merged.changed.associateBy { it.videoId }, merged.known, remote, zone = ZoneOffset.UTC)
        assertTrue(again.changed.isEmpty())
        assertEquals(merged.known, again.known)
    }

    @Test
    fun `stats url keeps youtube parameters but never leaves www youtube`() {
        assertEquals(
            "https://www.youtube.com/api/stats/watchtime?docid=abc&ei=x&ver=2&cpn=c&cmt=61.500&final=1",
            statsUrl("https://evil.example/api/stats/watchtime?docid=abc&ei=x", linkedMapOf("cpn" to "c", "cmt" to "61.500", "final" to "1")),
        )
        assertNull(statsUrl("not a url", emptyMap()))
    }
}
