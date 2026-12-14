package pl.vynox.app.data.innertube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import pl.vynox.app.domain.model.PlaylistSummary
import pl.vynox.app.domain.model.Video

/** Półki i wyszukiwarka YouTube Music na prawdziwych odpowiedziach (próbki z 2026-12-14, `hl=pl`, przycięte). */
class MusicParsingTest {

    private fun fixture(name: String) = Json.parseToJsonElement(javaClass.getResource("/innertube/$name.json")!!.readText()).jsonObject

    @Test
    fun shelvesKeepWhatCanBePlayed() {
        val shelves = parseMusicShelves(fixture("music_explore_pl"))

        // „Nastroje i gatunki” to same przyciski, więc półki nie ma
        assertEquals(listOf("Nowe albumy i\u00A0single", "Na czasie", "Nowe teledyski"), shelves.map { it.title })

        // Album otwiera się playlistą spod przycisku odtwarzania, a nie własną stroną YouTube Music
        val album = shelves[0].items.first() as PlaylistSummary
        assertEquals("OLAK5uy_lnGsmfOjbdDhm-QooNdd9eQ4cvzOt0GBM", album.id)
        assertEquals("IMPREZKI, DOMÓWKI, KLUBY", album.title)
        assertEquals("Singiel • Don Lamborghini", album.uploaderName)
        assertNotNull(album.thumbnailUrl)

        val song = shelves[1].items.first() as Video
        assertEquals("uYffxd1SLkY", song.id)
        assertEquals("Kiedy na to patrzę", song.title)
        assertEquals("Małach", song.channelName)
        assertEquals("UCXU8hnVtartWHH3nIJu5I2w", song.channelId)
        assertEquals(951_000L, song.viewCount)
        assertNull(song.durationSeconds)

        val clip = shelves[2].items.first() as Video
        assertEquals("mwjHAPQH6kE", clip.id)
        assertEquals("LYVANTO", clip.channelName)
        assertEquals(80_000L, clip.viewCount)
    }

    @Test
    fun chartsGivePlaylistsAndSkipArtists() {
        val shelves = parseMusicShelves(fixture("music_charts_pl"))

        assertEquals(listOf("Listy przebojów wideo"), shelves.map { it.title })
        assertEquals(
            listOf("OLAK5uy_kUmlOeSMX6tflypRbym_yaY6idzKhE9sE", "PL4fGSI1pDJn4EB1b0AiAsDBbx3UNs8p9Z"),
            shelves.single().items.map { (it as PlaylistSummary).id },
        )
    }

    @Test
    fun songSearchReadsArtistDurationAndPlays() {
        val (songs, next) = parseSongs(fixture("music_search_pl"))

        assertEquals(listOf("qOnDANmXjMg", "P8ZAP4owjWM", "qc8zCT4_jLY"), songs.map { it.id })
        val song = songs.first()
        assertEquals("tylko to, co znasz", song.title)
        assertEquals("Dawid Podsiadło", song.channelName)
        assertEquals(201L, song.durationSeconds)
        assertEquals(462_000L, song.viewCount)
        // Kwadratowa okładka ustępuje miniaturze filmu
        assertEquals("https://i.ytimg.com/vi/qOnDANmXjMg/mqdefault.jpg", song.thumbnailUrl)
        assertNotNull(next)
    }

    @Test
    fun songSearchContinuation() {
        val (songs, next) = parseSongs(fixture("music_search_more_pl"))

        assertEquals(listOf("VEcn5FmzoAo", "FWmkewNlK0o"), songs.map { it.id })
        assertEquals(375L, songs.last().durationSeconds)
        assertNotNull(next)
    }
}
