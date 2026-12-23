package pl.vynox.app.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.vynox.app.data.db.FavoriteEntity
import pl.vynox.app.data.db.PlaylistEntity
import pl.vynox.app.data.db.PlaylistItemEntity
import pl.vynox.app.data.db.SearchHistoryEntity
import pl.vynox.app.data.db.ShortHistoryEntity
import pl.vynox.app.data.db.SubscriptionEntity
import pl.vynox.app.data.db.VideoColumns
import pl.vynox.app.data.db.WatchHistoryEntity
import pl.vynox.app.domain.model.AppSettings
import pl.vynox.app.domain.model.AppTheme
import pl.vynox.app.domain.model.LiveFollow
import pl.vynox.app.domain.model.SegmentAction
import pl.vynox.app.domain.model.SponsorCategory
import pl.vynox.app.domain.model.SubtitlePreset
import pl.vynox.app.domain.model.SubtitleStyle

class BackupFormatTest {

    private val video = VideoColumns("v1", "Film, „cytat”", "Kanał", "UC1", null, null, 60, isLive = false, isShort = false)

    @Test
    fun `backup survives a round trip`() {
        val settings = AppSettings(
            theme = AppTheme.OLED,
            playbackSpeed = 1.5f,
            sponsorBlockActions = mapOf(SponsorCategory.SPONSOR to SegmentAction.IGNORE),
            subtitleStyle = SubtitlePreset.BOXED.applyTo(SubtitleStyle(position = 0.5f)),
            subtitleHideSounds = true,
        )
        val backup = VynoxBackup(
            createdAt = 42,
            settings = settings,
            watchHistory = listOf(WatchHistoryEntity("v1", "Film", "Kanał", "UC1", null, 60_000, 30_000, 5)),
            shortsHistory = listOf(ShortHistoryEntity(video.copy(videoId = "s1", isShort = true), watchedAt = 6)),
            favorites = listOf(FavoriteEntity(video, addedAt = 3)),
            playlists = listOf(PlaylistBackup(PlaylistEntity(7, "Na później", 1), listOf(PlaylistItemEntity(7, 0, video)))),
            subscriptions = listOf(SubscriptionEntity("UC1", "Kanał", null, 2)),
            searchHistory = listOf(SearchHistoryEntity("lofi", 4)),
            liveFollows = listOf(LiveFollow("ab_c", "Ab_C")),
        )
        val parsed = parseImport(encodeBackup(backup))
        assertEquals(ImportFile.Backup(backup), parsed)
    }

    @Test
    fun `backup from another app version keeps defaults and skips unknown fields`() {
        val parsed = parseImport("""{"app":"Vynox","format":2,"createdAt":1,"settings":{"theme":"SAGE","newOption":true},"somethingNew":[]}""")
        val backup = (parsed as ImportFile.Backup).backup
        assertEquals(AppTheme.SAGE, backup.settings?.theme)
        assertEquals(AppSettings().playbackSpeed, backup.settings?.playbackSpeed)
        assertTrue(backup.favorites.isEmpty())
    }

    @Test
    fun `reads Google Takeout subscriptions csv`() {
        val csv = "\uFEFFChannel Id,Channel Url,Channel Title\n" +
            "UCuAXFkgsw1L7xaCfnd5JJOw,http://www.youtube.com/channel/UCuAXFkgsw1L7xaCfnd5JJOw,Rick Astley\n" +
            "UC-9-kyTW8ZkZNDHQJ6FgpwQ,http://www.youtube.com/channel/UC-9-kyTW8ZkZNDHQJ6FgpwQ,\"Music, \"\"Official\"\"\"\n"
        val parsed = parseImport(csv) as ImportFile.Subscriptions
        assertEquals(
            listOf(ImportedChannel("UCuAXFkgsw1L7xaCfnd5JJOw", "Rick Astley"), ImportedChannel("UC-9-kyTW8ZkZNDHQJ6FgpwQ", "Music, \"Official\"")),
            parsed.channels,
        )
    }

    @Test
    fun `reads translated Takeout header too`() {
        val csv = "Identyfikator kanału,URL kanału,Tytuł kanału\nUCuAXFkgsw1L7xaCfnd5JJOw,http://www.youtube.com/channel/UCuAXFkgsw1L7xaCfnd5JJOw,Rick Astley\n"
        assertEquals(1, (parseImport(csv) as ImportFile.Subscriptions).channels.size)
    }

    @Test
    fun `reads NewPipe subscriptions and skips other services`() {
        val json = """
            {"app_version":"0.27.6","subscriptions":[
              {"service_id":0,"url":"https://www.youtube.com/channel/UCuAXFkgsw1L7xaCfnd5JJOw","name":"Rick Astley"},
              {"service_id":1,"url":"https://soundcloud.com/someone","name":"SoundCloud"},
              {"service_id":0,"url":"https://www.youtube.com/channel/UCuAXFkgsw1L7xaCfnd5JJOw","name":"Duplicate"}
            ]}
        """.trimIndent()
        assertEquals(listOf(ImportedChannel("UCuAXFkgsw1L7xaCfnd5JJOw", "Rick Astley")), (parseImport(json) as ImportFile.Subscriptions).channels)
    }

    @Test
    fun `unknown files are not imported`() {
        assertNull(parseImport("""{"hello":"world"}"""))
        assertNull(parseImport("just some text\nwith lines"))
        assertNull(parseImport(""))
    }
}
