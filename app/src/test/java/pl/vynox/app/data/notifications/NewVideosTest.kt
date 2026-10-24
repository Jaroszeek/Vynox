package pl.vynox.app.data.notifications

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.vynox.app.data.db.ChannelNotificationEntity
import pl.vynox.app.domain.model.Video
import java.time.Instant

class NewVideosTest {

    private fun video(id: String, channelId: String, at: Long?, isShort: Boolean = false) = Video(
        id, "Title $id", "Channel", channelId, null, null, null, null, at?.let(Instant::ofEpochMilli), null, isLive = false, isShort = isShort,
    )

    @Test
    fun onlyVideosNewerThanTheLastKnownOneWithoutShorts() {
        val channels = listOf(ChannelNotificationEntity("UCa", lastVideoAt = 100), ChannelNotificationEntity("UCb", lastVideoAt = 500))
        val videos = listOf(
            video("old", "UCa", 90),
            video("new", "UCa", 200),
            video("short", "UCa", 300, isShort = true),
            video("newest", "UCa", 400),
            video("seen", "UCb", 500),
            video("noDate", "UCb", null),
            // Kanał bez dzwonka (np. z tej samej listy RSS) nie daje powiadomień
            video("other", "UCc", 900),
        )

        val (fresh, newest) = findNewVideos(channels, videos)

        assertEquals(listOf("newest", "new"), fresh.map { it.id })
        // Short też przesuwa datę, a kanał bez nowych filmów zostaje bez zmian
        assertEquals(mapOf("UCa" to 400L), newest)
    }
}
