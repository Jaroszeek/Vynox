package pl.vynox.app.data.notifications

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.vynox.app.core.AppError
import pl.vynox.app.data.db.ChannelNotificationEntity
import pl.vynox.app.domain.model.UpcomingBroadcast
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

    private val planned = Instant.parse("2026-10-29T10:45:00Z")
    private fun minutes(amount: Long) = planned.plusSeconds(amount * 60)

    @Test
    fun startedBroadcastNotifiesUnlessLongOver() {
        assertEquals(StartCheck.Notify, startCheck(Result.success(null), planned, minutes(1)))
        assertEquals(StartCheck.Drop, startCheck(Result.success(null), planned, minutes(121)))
    }

    @Test
    fun lateStartIsCheckedAgainUntilGivingUp() {
        val waiting = Result.success(UpcomingBroadcast(planned))
        assertEquals(StartCheck.Later(planned, minutes(6)), startCheck(waiting, planned, minutes(1)))
        assertEquals(StartCheck.Drop, startCheck(waiting, planned, minutes(121)))
        // Błąd sieci: tak samo jak spóźniony start
        val failed = Result.failure<UpcomingBroadcast?>(AppError.NoInternet())
        assertEquals(StartCheck.Later(planned, minutes(5)), startCheck(failed, planned, planned))
        assertEquals(StartCheck.Drop, startCheck(failed, planned, minutes(121)))
    }

    @Test
    fun postponedBroadcastWaitsForNewTime() {
        val moved = minutes(24 * 60)
        assertEquals(StartCheck.Later(moved, moved), startCheck(Result.success(UpcomingBroadcast(moved)), planned, minutes(1)))
        // Przełożona po długim czekaniu też nie przepada
        assertEquals(StartCheck.Later(moved, moved), startCheck(Result.success(UpcomingBroadcast(moved)), planned, minutes(180)))
    }
}
