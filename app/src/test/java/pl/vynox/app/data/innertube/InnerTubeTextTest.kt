package pl.vynox.app.data.innertube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.PlaylistSummary
import pl.vynox.app.domain.model.Video
import java.time.Duration
import java.time.Instant

/** Liczby, daty i listy z odpowiedzi YouTube po angielsku i po polsku (próbki z 2026-12-13, `hl=pl`). */
class InnerTubeTextTest {
    private val now = Instant.parse("2026-12-13T12:00:00Z")

    // YouTube rozdziela tysiące i jednostki twardą spacją; w tekstach testu stoi za nią podkreślenie
    private fun String.hard() = replace('_', Char(0xA0))

    private fun fixture(name: String) = Json.parseToJsonElement(javaClass.getResource("/innertube/$name")!!.readText()).jsonObject

    private fun ago(text: String) = timeAgo(text.hard(), now)?.toString()

    @Test
    fun countsInEnglishAndPolish() {
        val counts = mapOf(
            "1,234,567 views" to 1_234_567L, "1.2M views" to 1_200_000L, "12K" to 12_000L, "2.5B views" to 2_500_000_000L,
            "1 view" to 1L, "1.31M subscribers" to 1_310_000L, "2,459,957 Comments" to 2_459_957L,
            "1_129_890 wyświetleń" to 1_129_890L, "179_193 wyświetlenia" to 179_193L, "1,1_mln wyświetleń" to 1_100_000L,
            "179_tys. wyświetleń" to 179_000L, "12_tys." to 12_000L, "3,7_mln" to 3_700_000L, "2 mld wyświetleń" to 2_000_000_000L,
            "1,31_mln_subskrybentów" to 1_310_000L, "468 filmów" to 468L,
        )
        counts.forEach { (text, count) -> assertEquals(text, count, countOf(text.hard())) }
        listOf("No views", "Brak wyświetleń", "Mix").forEach { assertNull(it, countOf(it)) }
    }

    @Test
    fun timeAgoInEnglishAndPolish() {
        val times = mapOf(
            "3 days ago" to "2026-12-10T12:00:00Z", "Streamed 2 weeks ago" to "2026-11-29T12:00:00Z", "1 month ago" to "2026-11-13T12:00:00Z",
            "5 hours ago" to "2026-12-13T07:00:00Z", "11 years ago" to "2015-12-13T12:00:00Z", "30 seconds ago" to "2026-12-13T11:59:30Z",
            "6 dni temu" to "2026-12-07T12:00:00Z", "1 dzień temu" to "2026-12-12T12:00:00Z", "44 minuty temu" to "2026-12-13T11:16:00Z",
            "44 min temu" to "2026-12-13T11:16:00Z", "5 godz. temu" to "2026-12-13T07:00:00Z", "2 tygodnie temu" to "2026-11-29T12:00:00Z",
            "1 tydzień temu" to "2026-12-06T12:00:00Z", "1 mies. temu" to "2026-11-13T12:00:00Z", "3 miesiące temu" to "2026-09-13T12:00:00Z",
            "1 rok temu" to "2025-12-13T12:00:00Z", "2 lata temu" to "2024-12-13T12:00:00Z", "11 lat temu" to "2015-12-13T12:00:00Z",
            "Transmisja odbyła się 2 dni temu" to "2026-12-11T12:00:00Z",
        )
        times.forEach { (text, time) -> assertEquals(text, time, ago(text)) }
        // Liczba wyświetleń stoi w tym samym wierszu co data, więc nie może uchodzić za datę
        listOf("12_tys.", "1,1_mln", "1.2M views", "1_129_890 wyświetleń", "Premiera 14.12.2026, 18:00", "Scheduled for 14/12/2026, 18:00", "ojwojtek")
            .forEach { assertNull(it, ago(it)) }
    }

    @Test
    fun polishSearchGivesOriginalTitlesAndSkipsShelves() {
        val (items, continuation) = parseSearch(fixture("search_pl.json"))
        assertNotNull(continuation)
        // Karta kanału i trzy wyniki; Short z półki i film z karty kanału do wyników nie należą
        assertEquals(listOf("UCH-syFvxNpUB13Qve4-4liA", "MZtIOSlraNE", "6-B36tLeREQ", "y8gvwtXECug"), items.map { (it as? Video)?.id ?: (it as ChannelSummary).id })
        val channel = items.first() as ChannelSummary
        assertEquals("ojwojtek", channel.name)
        assertEquals(1_310_000L, channel.subscriberCount)
        assertTrue(channel.avatarUrl!!.startsWith("https://"))
        val videos = items.filterIsInstance<Video>()
        assertEquals(listOf("Odwiedziłem KOREĘ PÓŁNOCNĄ", "24h w mieście duchów za 100 mld $"), videos.take(2).map { it.title })
        assertEquals(listOf(7_840_909L, 1_883_487L, 5_813_695L), videos.map { it.viewCount })
        assertEquals(listOf(4185L, 1822L, 5205L), videos.map { it.durationSeconds })
        // „1 rok temu”, „9 dni temu”, „3 miesiące temu”: rok i miesiące mają różną długość, zależnie od dnia testu
        val days = videos.map { Duration.between(it.uploadedAt, Instant.now()).toDays() }
        assertTrue("$days", days[0] in 365..366 && days[1] == 9L && days[2] in 89..92)
        assertTrue(videos.all { it.channelName == "ojwojtek" && it.channelId == channel.id && !it.isShort && !it.isLive })
    }

    @Test
    fun polishSearchGivesChannelsAndPlaylists() {
        val (items, _) = parseSearch(fixture("search_playlists_pl.json"))
        val channel = items.first() as ChannelSummary
        // Przy kanale z uchwytem liczba subskrybentów stoi w polu liczby filmów
        assertEquals(ChannelSummary("UCH-syFvxNpUB13Qve4-4liA", "ojwojtek", channel.avatarUrl, 1_310_000L, true), channel)
        val playlists = items.drop(1).map { it as PlaylistSummary }
        assertEquals(listOf("PLe9kk1zCpTY0" to 11L, "PLsw7JcCsccQjFjlmKb2qv92jJdnK1h5oI" to 12L), playlists.map { it.id to it.videoCount })
        assertEquals(listOf("MAKE POLSKA GUROM", "Chiny"), playlists.map { it.title })
        assertTrue(playlists.all { it.uploaderName == "ojwojtek" && it.thumbnailUrl!!.startsWith("https://i.ytimg.com/") })
    }

    @Test
    fun polishRelatedVideosHaveViewsAndDates() {
        val videos = parseFeed(fixture("next_pl.json")).videos
        assertEquals(listOf("fdSvtvJ1dcs", "DEeybMCR5n4", "aIPL02Mz8Bw", "UOrf5t9rU0U", "FZfA-39nno4"), videos.map { it.id })
        assertEquals("Dziewczynki, przed którymi klęka cały kraj", videos.first().title)
        assertEquals(listOf("ojwojtek", "ojwojtek", "BezPlanu", "Vlog Casha", "Patecki"), videos.map { it.channelName })
        // „12 tys.”, „1,1 mln”, „125 tys.”, „248 tys.”, „619 tys.”
        assertEquals(listOf(12_000L, 1_100_000L, 125_000L, 248_000L, 619_000L), videos.map { it.viewCount })
        // „44 min temu”, „2 dni temu”, „5 godz. temu”, „1 dzień temu”, „1 dzień temu”
        assertEquals(listOf(44L, 2 * 24 * 60L, 5 * 60L, 24 * 60L, 24 * 60L), videos.map { Duration.between(it.uploadedAt, Instant.now()).toMinutes() })
        assertEquals(2069L, videos.first().durationSeconds)
        assertTrue(videos.all { it.channelId!!.startsWith("UC") && it.channelAvatarUrl != null && it.thumbnailUrl != null })
    }
}
