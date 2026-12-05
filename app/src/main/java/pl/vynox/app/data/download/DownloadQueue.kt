package pl.vynox.app.data.download

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.vynox.app.core.ApplicationScope
import pl.vynox.app.data.db.DownloadDao
import pl.vynox.app.data.db.DownloadEntity
import pl.vynox.app.data.db.DownloadState
import pl.vynox.app.data.db.toColumns
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.data.youtube.VideoRepository
import pl.vynox.app.domain.model.StreamSet
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.VideoDetails
import javax.inject.Inject
import javax.inject.Singleton

private const val JOB_ID = 1001

// Dłużej niż komunikat z „Cofnij” (także wydłużony przez ustawienia dostępności)
private const val UNDO_WINDOW_MS = 15_000L

/**
 * Pobieranie od strony aplikacji: dodanie do kolejki, pauza, wznowienie i usunięcie. Kolejkę przerabia
 * jedno zadanie user-initiated w JobScheduler ([DownloadJobService]): nie podlega limitom czasu usług
 * w tle z Androida 15, a „tylko przez Wi-Fi” to systemowy warunek sieci. Takie zadanie da się zaplanować
 * tylko przy widocznej aplikacji, więc [enqueue] i [resume] woła interfejs.
 */
@Singleton
class DownloadQueue @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: DownloadDao,
    private val files: DownloadFiles,
    private val settings: SettingsRepository,
    private val videos: VideoRepository,
    private val subtitles: DownloadSubtitles,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    val downloads: Flow<List<DownloadEntity>> = dao.all()

    private val jobs = context.getSystemService(JobScheduler::class.java)

    init {
        scope.launch { files.deleteOrphans(dao.ids().toSet()) }
        // „Tylko przez Wi-Fi” to warunek zadania, więc po zmianie planujemy je od nowa (trwające wznowi się samo)
        scope.launch {
            settings.settings.map { it.downloadWifiOnly }.distinctUntilChanged().drop(1).collect {
                if (jobs.getPendingJob(JOB_ID) != null) schedule(replace = true)
            }
        }
    }

    fun observe(videoId: String): Flow<DownloadEntity?> = dao.observe(videoId)

    /** @param subtitleKeys klucze ścieżek napisów do pobrania razem z filmem */
    fun enqueue(video: Video, option: DownloadOption, subtitleKeys: List<String> = emptyList()) {
        scope.launch {
            files.delete(video.id)
            dao.upsert(
                DownloadEntity(
                    video = video.toColumns(),
                    state = DownloadState.QUEUED,
                    height = option.height,
                    videoItag = option.video?.itag,
                    audioItag = option.audio.itag,
                    videoBytes = option.videoBytes,
                    audioBytes = option.audioBytes,
                    addedAt = System.currentTimeMillis(),
                    subtitles = subtitleKeys.joinToString(","),
                ),
            )
            schedule()
        }
    }

    /**
     * Napisy do filmu, który już jest w Pobranych (także pobranego, zanim Vynox zapisywał napisy).
     * @return czy wszystkie ścieżki udało się zapisać
     */
    suspend fun addSubtitles(videoId: String, keys: List<String>): Boolean {
        val entry = dao.get(videoId) ?: return false
        val wanted = (entry.subtitleKeys + keys).distinct()
        dao.setSubtitles(videoId, wanted.joinToString(","))
        val tracks = videos.details(videoId).getOrNull()?.streams?.subtitles ?: return false
        return subtitles.save(videoId, wanted, tracks)
    }

    fun pause(videoId: String) {
        scope.launch { dao.pause(videoId) }
    }

    /** Wznowienie (także po błędzie) od miejsca, w którym pobieranie stanęło. */
    fun resume(videoId: String) {
        scope.launch {
            dao.setState(videoId, DownloadState.QUEUED)
            schedule()
        }
    }

    /**
     * Anulowanie albo usunięcie pobranego: wpis znika od razu (zadanie przerwie transfer samo), a pliki
     * po [UNDO_WINDOW_MS], o ile wpis nie wrócił przez [restore].
     */
    fun delete(videoId: String) {
        scope.launch {
            dao.delete(videoId)
            delay(UNDO_WINDOW_MS)
            if (dao.get(videoId) == null) files.delete(videoId)
        }
    }

    /** „Cofnij” po [delete]: przerwane pobieranie wraca do kolejki i rusza od miejsca, w którym stanęło. */
    fun restore(entry: DownloadEntity) {
        scope.launch {
            val active = entry.state == DownloadState.RUNNING || entry.state == DownloadState.QUEUED
            dao.upsert(if (active) entry.copy(state = DownloadState.QUEUED) else entry)
            if (active) schedule()
        }
    }

    /** Pobrany w całości film, którego pliki są na miejscu (np. po przywróceniu kopii bazy ich nie ma). */
    suspend fun completed(videoId: String): DownloadEntity? = dao.get(videoId)?.takeIf(::isPlayable)

    /** Pobrane w całości Shorts od ostatnio dodanych (pager pobranych Shorts). */
    suspend fun completedShorts(): List<DownloadEntity> = dao.all().first().filter { it.video.isShort && isPlayable(it) }

    /** Film z miniaturą z pliku, żeby było ją widać bez sieci. */
    fun offlineVideo(entry: DownloadEntity): Video {
        val thumbnail = files.thumbnail(entry.video.videoId).takeIf { it.exists() }?.toUri()?.toString()
        return entry.video.toVideo().copy(thumbnailUrl = thumbnail ?: entry.video.thumbnailUrl)
    }

    /** Dane filmu bez sieci: tylko to, co zapisaliśmy przy pobieraniu (bez opisu i podobnych). */
    suspend fun offlineDetails(videoId: String): VideoDetails? = completed(videoId)?.let { entry ->
        VideoDetails(
            video = offlineVideo(entry),
            description = "",
            descriptionIsHtml = false,
            likeCount = null,
            channelSubscriberCount = null,
            ageLimit = 0,
            streams = StreamSet(emptyList(), emptyList(), emptyList(), null, null, emptyList(), null, null),
            related = emptyList(),
        )
    }

    private fun isPlayable(entry: DownloadEntity): Boolean {
        val id = entry.video.videoId
        return entry.state == DownloadState.COMPLETED && files.audio(id).exists() && (entry.audioOnly || files.video(id).exists())
    }

    /** [replace]: zmienia warunki istniejącego zadania (system zatrzyma trwające i wznowi według nowych). */
    private suspend fun schedule(replace: Boolean = false) {
        // Trwające zadanie samo weźmie kolejny film z kolejki
        if (!replace && jobs.getPendingJob(JOB_ID) != null) return
        val wifiOnly = settings.settings.first().downloadWifiOnly
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, DownloadJobService::class.java))
            .setUserInitiated(true)
            .setRequiredNetworkType(if (wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
            .setEstimatedNetworkBytes(dao.pendingBytes(), 0)
            .setPersisted(true)
            .build()
        jobs.schedule(job)
    }
}
