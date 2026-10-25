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
import android.icu.text.DateFormat
import android.os.PersistableBundle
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
import pl.vynox.app.domain.model.UpcomingBroadcast
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.repository.BroadcastSource
import pl.vynox.app.domain.repository.SubscriptionFeedSource
import java.time.Duration
import java.time.Instant
import java.util.Date
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val JOB_ID = 1002
private const val CHANNEL_ID = "new_videos"
private const val NOTIFICATION_ID = 3001

// Kanał, który wrzucił naraz kilkanaście filmów, nie zasypie powiadomieniami
private const val MAX_PER_CHECK = 8

// Zadania na start zapowiedzi mają własną przestrzeń numerów (numer z identyfikatora filmu)
private const val BROADCASTS = "broadcasts"
private const val EXTRA_TITLE = "title"
private const val EXTRA_CHANNEL = "channel"
private const val EXTRA_CHANNEL_ID = "channelId"
private const val EXTRA_THUMBNAIL = "thumbnail"
private const val EXTRA_STARTS_AT = "startsAt"

// Spóźniony start sprawdzamy co kilka minut, a po 2 h od planowanego startu dajemy spokój
private val RETRY = Duration.ofMinutes(5)
private val GIVE_UP = Duration.ofHours(2)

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

/** Co zrobić w chwili planowanego startu zapowiedzi. */
internal sealed interface StartCheck {
    data object Notify : StartCheck

    /** Jeszcze się nie zaczęło: sprawdzić ponownie o [checkAt]; [plannedAt] zmienia przełożenie terminu. */
    data class Later(val plannedAt: Instant, val checkAt: Instant) : StartCheck

    /** Zakończone dawno temu, usunięte albo porzucone. */
    data object Drop : StartCheck
}

internal fun startCheck(status: Result<UpcomingBroadcast?>, plannedAt: Instant, now: Instant): StartCheck {
    val late = now > plannedAt + GIVE_UP
    val upcoming = status.getOrElse { return if (late) StartCheck.Drop else StartCheck.Later(plannedAt, now + RETRY) }
    val startsAt = upcoming?.startsAt
    return when {
        upcoming == null -> if (late) StartCheck.Drop else StartCheck.Notify
        startsAt != null && startsAt > now + RETRY -> StartCheck.Later(startsAt, startsAt)
        late -> StartCheck.Drop
        else -> StartCheck.Later(plannedAt, now + RETRY)
    }
}

/**
 * Powiadomienia o nowych filmach kanałów z dzwonkiem: okresowe zadanie w JobScheduler (co tyle, ile
 * wybrano w ustawieniach) czyta RSS tych kanałów, także po zalogowaniu, bo RSS działa bez konta.
 * Zapowiedź premiery lub transmisji daje powiadomienie z terminem i jednorazowe zadanie na chwilę
 * startu, które powiadamia drugi raz. Bez żadnego dzwonka zadań nie ma wcale.
 */
@Singleton
class NewVideoAlerts @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: ChannelNotificationDao,
    private val feed: SubscriptionFeedSource,
    private val broadcasts: BroadcastSource,
    private val settings: SettingsRepository,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val jobs = context.getSystemService(JobScheduler::class.java)
    private val startJobs = jobs.forNamespace(BROADCASTS)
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
            startJobs.cancelAll()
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
        if (manager.areNotificationsEnabled()) fresh.take(MAX_PER_CHECK).forEach { announce(it) }
        newest.forEach { (channelId, at) -> dao.setLastVideoAt(channelId, at) }
    }

    private suspend fun announce(video: Video) {
        val startsAt = upcomingStart(video)
        val status = startsAt?.let { context.getString(R.string.new_videos_scheduled, formatStart(it)) }
        notify(video.id, video.channelName, video.title, status, video.uploadedAt, video.thumbnailUrl)
        if (startsAt == null) return
        val extras = PersistableBundle().apply {
            putString(EXTRA_VIDEO_ID, video.id)
            putString(EXTRA_TITLE, video.title)
            putString(EXTRA_CHANNEL, video.channelName)
            putString(EXTRA_CHANNEL_ID, video.channelId)
            putString(EXTRA_THUMBNAIL, video.thumbnailUrl)
        }
        scheduleStart(extras, startsAt, startsAt)
    }

    // Zapowiedź ma w RSS 0 wyświetleń, więc tylko wtedy pytamy YouTube o termin
    private suspend fun upcomingStart(video: Video): Instant? {
        if ((video.viewCount ?: 0L) > 0L) return null
        val startsAt = broadcasts.upcoming(video.id).getOrNull()?.startsAt ?: return null
        // Zapowiedź dawno po terminie (porzucona transmisja) traktujemy jak zwykły film
        return startsAt.takeIf { it > Instant.now() - GIVE_UP }
    }

    private fun scheduleStart(extras: PersistableBundle, plannedAt: Instant, checkAt: Instant) {
        extras.putLong(EXTRA_STARTS_AT, plannedAt.toEpochMilli())
        val job = JobInfo.Builder(extras.getString(EXTRA_VIDEO_ID).hashCode(), ComponentName(context, NewVideoJobService::class.java))
            .setMinimumLatency(Duration.between(Instant.now(), checkAt).toMillis().coerceAtLeast(0))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .setExtras(extras)
            .build()
        startJobs.schedule(job)
    }

    /**
     * Sprawdza zapowiedź w chwili planowanego startu. [finish] kończy bieżące zadanie przed
     * zaplanowaniem kolejnego o tym samym numerze (inaczej system zatrzymałby bieżące).
     */
    suspend fun checkStart(extras: PersistableBundle, finish: () -> Unit) {
        val videoId = extras.getString(EXTRA_VIDEO_ID) ?: return finish()
        // Dzwonek wyłączony po zapowiedzi: już nie powiadamiamy
        val belled = dao.allOnce().any { it.channelId == extras.getString(EXTRA_CHANNEL_ID) }
        val next = if (belled) startCheck(broadcasts.upcoming(videoId), Instant.ofEpochMilli(extras.getLong(EXTRA_STARTS_AT)), Instant.now()) else StartCheck.Drop
        // Ten sam znacznik co zapowiedź, więc powiadomienie z terminem zmienia się w „już się zaczęło”
        if (next == StartCheck.Notify) {
            notify(videoId, extras.getString(EXTRA_CHANNEL), extras.getString(EXTRA_TITLE).orEmpty(), context.getString(R.string.new_videos_started), thumbnailUrl = extras.getString(EXTRA_THUMBNAIL))
        }
        finish()
        if (next is StartCheck.Later) scheduleStart(extras, next.plannedAt, next.checkAt)
    }

    // Strefa telefonu i język aplikacji; krótko („29 paź, 11:45”), żeby zmieściło się w nagłówku
    private fun formatStart(at: Instant): String =
        DateFormat.getInstanceForSkeleton("MMMdjmm", context.resources.configuration.locales[0]).format(Date.from(at))

    private suspend fun notify(
        videoId: String,
        channelName: String?,
        title: String,
        status: String? = null,
        postedAt: Instant? = null,
        thumbnailUrl: String? = null,
    ) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, context.getString(R.string.new_videos_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context,
            videoId.hashCode(),
            Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_VIDEO).putExtra(EXTRA_VIDEO_ID, videoId).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(channelName)
            .setContentText(title)
            .setSubText(status)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_RECOMMENDATION)
        // Przy zapowiedzi liczy się termin, a czas publikacji tylko zabierałby mu miejsce
        if (status != null) builder.setShowWhen(false) else postedAt?.let { builder.setWhen(it.toEpochMilli()).setShowWhen(true) }
        thumbnail(videoId, thumbnailUrl)?.let { builder.setLargeIcon(it).setStyle(Notification.BigPictureStyle().bigPicture(it).bigLargeIcon(null as Icon?)) }
        manager.notify(videoId, NOTIFICATION_ID, builder.build())
    }

    // RSS podaje miniaturę 4:3 z czarnymi pasami; hq720 jest 16:9, ale nie każdy film ją ma
    private suspend fun thumbnail(videoId: String, fallbackUrl: String?): Bitmap? =
        listOfNotNull("https://i.ytimg.com/vi/$videoId/hq720.jpg", fallbackUrl).firstNotNullOfOrNull { url ->
            // Bitmapa sprzętowa nie przejdzie do procesu systemu
            val request = ImageRequest.Builder(context).data(url).allowHardware(false).build()
            (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
        }
}

/** Jedno sprawdzenie nowych filmów (moment w obrębie okresu wybiera system) albo startu zapowiedzi. */
@AndroidEntryPoint
class NewVideoJobService : JobService() {

    @Inject lateinit var alerts: NewVideoAlerts

    private val scope = MainScope()

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            if (params.jobNamespace == BROADCASTS) {
                alerts.checkStart(params.extras) { jobFinished(params, false) }
            } else {
                alerts.check()
                jobFinished(params, false)
            }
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
