package pl.vynox.app.data.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.vynox.app.MainActivity
import pl.vynox.app.R
import pl.vynox.app.core.ApplicationScope
import pl.vynox.app.data.db.ChannelNotificationDao
import pl.vynox.app.data.db.ChannelNotificationEntity
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.domain.model.CheckInterval
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.repository.SubscriptionFeedSource
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val JOB_ID = 1002
private const val CHANNEL_ID = "new_videos"
private const val NOTIFICATION_ID = 3001

// Kanał, który wrzucił naraz kilkanaście filmów, nie zasypie powiadomieniami
private const val MAX_PER_CHECK = 8

/** Otwiera film z powiadomienia o nowym filmie. */
const val ACTION_OPEN_VIDEO = "pl.vynox.app.OPEN_VIDEO"
const val EXTRA_VIDEO_ID = "videoId"

/**
 * Filmy do powiadomienia (bez Shorts, od najnowszego) i nowe daty najnowszego znanego filmu kanałów.
 * Porównujemy z datą filmu, nie z chwilą sprawdzenia, bo RSS pokazuje nowy film z opóźnieniem.
 */
internal fun findNewVideos(channels: List<ChannelNotificationEntity>, videos: List<Video>): Pair<List<Video>, Map<String, Long>> {
    val byChannel = videos.mapNotNull { video -> video.uploadedAt?.let { video to it.toEpochMilli() } }.groupBy { it.first.channelId }
    val fresh = mutableListOf<Pair<Video, Long>>()
    val newest = mutableMapOf<String, Long>()
    for (channel in channels) {
        val list = byChannel[channel.channelId] ?: continue
        fresh += list.filter { (video, at) -> !video.isShort && at > channel.lastVideoAt }
        val latest = list.maxOf { it.second }
        if (latest > channel.lastVideoAt) newest[channel.channelId] = latest
    }
    return fresh.sortedByDescending { it.second }.map { it.first } to newest
}

/**
 * Powiadomienia o nowych filmach kanałów z dzwonkiem: okresowe zadanie w JobScheduler (co tyle, ile
 * wybrano w ustawieniach) czyta RSS tych kanałów, także po zalogowaniu, bo RSS działa bez konta.
 * Bez żadnego dzwonka zadania nie ma wcale.
 */
@Singleton
class NewVideoAlerts @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: ChannelNotificationDao,
    private val feed: SubscriptionFeedSource,
    private val settings: SettingsRepository,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val jobs = context.getSystemService(JobScheduler::class.java)
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** Planuje albo odwołuje zadanie przy każdej zmianie dzwonków i częstotliwości; raz, przy starcie aplikacji. */
    fun start() {
        scope.launch {
            combine(dao.ids().map { it.isNotEmpty() }, settings.settings.map { it.newVideoCheck }) { any, interval -> interval.takeIf { any } }
                .distinctUntilChanged()
                .collect(::schedule)
        }
    }

    private fun schedule(interval: CheckInterval?) {
        if (interval == null) {
            jobs.cancel(JOB_ID)
            return
        }
        val period = TimeUnit.MINUTES.toMillis(interval.minutes)
        // Ponowne zaplanowanie zeruje odliczanie, więc tylko przy zmianie częstotliwości
        if (jobs.getPendingJob(JOB_ID)?.intervalMillis == period) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, NewVideoJobService::class.java))
            .setPeriodic(period)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build()
        jobs.schedule(job)
    }

    suspend fun check() {
        val channels = dao.allOnce()
        if (channels.isEmpty()) return
        val videos = feed.latest(channels.map { it.channelId }, refresh = true).getOrNull() ?: return
        val (fresh, newest) = findNewVideos(channels, videos)
        // Bez zgody na powiadomienia tylko przesuwamy daty, żeby po jej udzieleniu nie przyszły stare filmy
        if (manager.areNotificationsEnabled()) fresh.take(MAX_PER_CHECK).forEach { notify(it) }
        newest.forEach { (channelId, at) -> dao.setLastVideoAt(channelId, at) }
    }

    private suspend fun notify(video: Video) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, context.getString(R.string.new_videos_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context,
            video.id.hashCode(),
            Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_VIDEO).putExtra(EXTRA_VIDEO_ID, video.id).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(video.channelName)
            .setContentText(video.title)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_RECOMMENDATION)
        video.uploadedAt?.let { builder.setWhen(it.toEpochMilli()).setShowWhen(true) }
        thumbnail(video)?.let { builder.setLargeIcon(it).setStyle(Notification.BigPictureStyle().bigPicture(it).bigLargeIcon(null as Icon?)) }
        manager.notify(video.id, NOTIFICATION_ID, builder.build())
    }

    // RSS podaje miniaturę 4:3 z czarnymi pasami; hq720 jest 16:9, ale nie każdy film ją ma
    private suspend fun thumbnail(video: Video): Bitmap? =
        listOfNotNull("https://i.ytimg.com/vi/${video.id}/hq720.jpg", video.thumbnailUrl).firstNotNullOfOrNull { url ->
            // Bitmapa sprzętowa nie przejdzie do procesu systemu
            val request = ImageRequest.Builder(context).data(url).allowHardware(false).build()
            (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
        }
}

/** Jedno sprawdzenie nowych filmów; moment w obrębie okresu wybiera system. */
@AndroidEntryPoint
class NewVideoJobService : JobService() {

    @Inject lateinit var alerts: NewVideoAlerts

    private val scope = MainScope()

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            alerts.check()
            jobFinished(params, false)
        }
        return true
    }

    // Przerwane (np. brak sieci): spróbujemy w następnym okresie
    override fun onStopJob(params: JobParameters): Boolean {
        scope.coroutineContext.cancelChildren()
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
