package pl.vynox.app.data.download

import android.app.job.JobParameters
import android.app.job.JobService
import android.os.SystemClock
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.vynox.app.core.AppError
import pl.vynox.app.core.ApplicationScope
import pl.vynox.app.data.db.DownloadDao
import pl.vynox.app.data.db.DownloadEntity
import pl.vynox.app.data.db.DownloadState
import pl.vynox.app.data.youtube.GoogleVideo
import pl.vynox.app.data.youtube.VideoRepository
import pl.vynox.app.domain.model.StreamSet
import pl.vynox.app.player.DashManifest
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

// YouTube dławi długie zapytania o cały plik, więc pobieramy kawałkami jak odtwarzacz
private const val CHUNK_BYTES = 2L * 1024 * 1024
private const val NOTIFY_INTERVAL_MS = 1_000L

sealed interface TransferResult {
    data object Completed : TransferResult

    /** Pauza albo anulowanie w trakcie. */
    data object Stopped : TransferResult

    /** [retry]: chwilowy problem z siecią, warto spróbować później samemu. */
    data class Failed(val retry: Boolean) : TransferResult
}

/**
 * Pobiera obraz i dźwięk jednego filmu kawałkami (parametr `range`, jak odtwarzacz), dopisując je do plików,
 * więc wznowienie zaczyna się od ich długości. Odrzucony adres (403) pobiera od nowa przez ponowną
 * ekstrakcję, dla tej samej ścieżki (`itag`). Przerywa, gdy w bazie stan przestanie być „pobieranie”.
 */
@Singleton
class DownloadTransfer @Inject constructor(
    private val client: OkHttpClient,
    private val videos: VideoRepository,
    private val dao: DownloadDao,
    private val files: DownloadFiles,
    private val subtitles: DownloadSubtitles,
) {
    private val requestNumber = AtomicInteger()

    // Zatrzymane zadanie może jeszcze kończyć blokujący odczyt, a nowe nie może dopisywać do tego samego pliku
    private val lock = Mutex()

    suspend fun run(entry: DownloadEntity, onProgress: (DownloadEntity) -> Unit): TransferResult = lock.withLock {
        withContext(Dispatchers.IO) { transfer(entry, onProgress) }
    }

    private suspend fun transfer(entry: DownloadEntity, onProgress: (DownloadEntity) -> Unit): TransferResult {
        val id = entry.video.videoId
        return try {
            files.ensureDir()
            var streams = videos.details(id).getOrThrow().streams
            val refresh: suspend () -> Unit = {
                videos.invalidate(id)
                streams = videos.details(id).getOrThrow().streams
            }
            saveThumbnail(entry.video.thumbnailUrl, files.thumbnail(id))
            subtitles.save(id, entry.subtitleKeys, streams.subtitles)
            var current = entry
            entry.videoItag?.let { itag ->
                val done = part(id, files.video(id), entry.videoBytes, { streams.video(itag) }, refresh) { bytes, total ->
                    current = current.copy(videoDone = bytes, videoBytes = total)
                    report(current, onProgress)
                }
                if (!done) return TransferResult.Stopped
            }
            val done = part(id, files.audio(id), entry.audioBytes, { streams.audio(entry.audioItag) }, refresh) { bytes, total ->
                current = current.copy(audioDone = bytes, audioBytes = total)
                report(current, onProgress)
            }
            if (!done) return TransferResult.Stopped
            saveCastManifest(entry, streams)
            TransferResult.Completed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            TransferResult.Failed(retry = error is AppError.NoInternet || (error is IOException && error !is HttpException))
        }
    }

    /**
     * Dopisuje kolejne kawałki do [file]; false, gdy przerwano (pauza, anulowanie). Bez `clen` w adresie
     * rozmiar jest nieznany ([estimate] służy tylko do postępu) i koniec pliku poznajemy po krótszym kawałku.
     */
    private suspend fun part(
        id: String,
        file: File,
        estimate: Long,
        url: () -> String?,
        refresh: suspend () -> Unit,
        onProgress: suspend (Long, Long) -> Unit,
    ): Boolean {
        var total = url()?.let(::contentLength) ?: 0L
        var refreshed = false
        while (total <= 0 || file.length() < total) {
            if (dao.state(id) != DownloadState.RUNNING) return false
            val address = url() ?: throw HttpException("Track gone")
            val start = file.length()
            val end = if (total > 0) minOf(start + CHUNK_BYTES, total) - 1 else start + CHUNK_BYTES - 1
            val written = client.newCall(GoogleVideo.request(address, start..end, requestNumber.getAndIncrement())).execute().use { response ->
                when {
                    response.code == 403 && !refreshed -> null
                    // Poza końcem pliku: rozmiar był nieznany i plik już się skończył
                    response.code == 416 -> 0L
                    !response.isSuccessful -> throw HttpException("HTTP ${response.code}")
                    else -> append(response.body.byteStream(), file)
                }
            }
            if (written == null) {
                refreshed = true
                refresh()
                continue
            }
            refreshed = false
            if (written < end - start + 1) {
                // Pusta odpowiedź przed końcem pliku: kolejne zapytania też nic nie dadzą
                if (file.length() == 0L || (written == 0L && total > 0)) throw HttpException("Empty response")
                // Przy nieznanym rozmiarze krótszy kawałek oznacza koniec pliku
                if (total <= 0) total = file.length()
            }
            onProgress(file.length(), if (total > 0) total else maxOf(estimate, file.length()))
        }
        return true
    }

    // Odczyt z OkHttp blokuje wątek, więc przerwanie sprawdzamy między porcjami danych
    private suspend fun append(input: InputStream, file: File): Long = FileOutputStream(file, true).use { output ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var written = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            written += read
        }
        written
    }

    private suspend fun report(entry: DownloadEntity, onProgress: (DownloadEntity) -> Unit) {
        dao.setSizes(entry.video.videoId, entry.videoBytes, entry.audioBytes)
        dao.setProgress(entry.video.videoId, entry.videoDone, entry.audioDone)
        onProgress(entry)
    }

    // Miniatura na ekran Pobrane i do odtwarzacza bez sieci; jej brak niczego nie blokuje
    private fun saveThumbnail(url: String?, file: File) {
        if (url == null || file.exists()) return
        runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (response.isSuccessful) file.outputStream().use { response.body.byteStream().copyTo(it) }
            }
        }
    }

    // Telewizor gra pobrany film z plików przez pośrednika, a zakresy indeksów w plikach zna tylko ekstrakcja;
    // bez manifestu (np. strumień bez indeksu) telewizor pobiera film z sieci
    private fun saveCastManifest(entry: DownloadEntity, streams: StreamSet) {
        val id = entry.video.videoId
        val video = entry.videoItag?.let { itag ->
            streams.videoOnly.filter { it.itag == itag && it.segmentIndex != null && it.codec != null && it.mimeType != null }.ifEmpty { return }
        }
        val manifest = DashManifest.build(
            streams.copy(
                videoOnly = video.orEmpty().map { it.copy(url = files.video(id).name) },
                audio = streams.audio.filter { it.itag == entry.audioItag }.map { it.copy(url = files.audio(id).name) },
            ),
        ) ?: return
        files.castManifest(id).writeText(manifest)
    }

    private fun StreamSet.video(itag: Int) = videoOnly.firstOrNull { it.itag == itag }?.url

    private fun StreamSet.audio(itag: Int) = audio.firstOrNull { it.itag == itag }?.url
}

/** Odpowiedź serwera inna niż oczekiwana: ponowienie nie pomoże bez działania użytkownika. */
class HttpException(message: String) : IOException(message)

/**
 * Zadanie user-initiated (JobScheduler), które przerabia kolejkę pobierania po kolei. System pokazuje
 * jego powiadomienie, sam wstrzymuje je bez sieci (albo bez Wi-Fi) i wznawia, gdy sieć wróci.
 */
@AndroidEntryPoint
class DownloadJobService : JobService() {

    @Inject lateinit var transfer: DownloadTransfer

    @Inject lateinit var dao: DownloadDao

    @Inject lateinit var notifications: DownloadNotifications

    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    private val scope = MainScope()
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        setNotification(params, DOWNLOAD_NOTIFICATION_ID, notifications.progress(null, 0), JOB_END_NOTIFICATION_POLICY_REMOVE)
        work = scope.launch {
            var completed = 0
            var retryLater = false
            while (isActive) {
                val entry = dao.next() ?: break
                val id = entry.video.videoId
                dao.setState(id, DownloadState.RUNNING)
                val waiting = dao.pendingCount() - 1
                var lastNotified = 0L
                val result = transfer.run(entry.copy(state = DownloadState.RUNNING)) { progress ->
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastNotified >= NOTIFY_INTERVAL_MS) {
                        lastNotified = now
                        setNotification(params, DOWNLOAD_NOTIFICATION_ID, notifications.progress(progress, waiting), JOB_END_NOTIFICATION_POLICY_REMOVE)
                        updateTransferredNetworkBytes(params, progress.doneBytes, 0)
                    }
                }
                when (result) {
                    TransferResult.Completed -> {
                        dao.setState(id, DownloadState.COMPLETED)
                        completed++
                    }
                    TransferResult.Stopped -> Unit
                    is TransferResult.Failed -> if (dao.state(id) == DownloadState.RUNNING) {
                        dao.setState(id, if (result.retry) DownloadState.QUEUED else DownloadState.FAILED)
                        // Chwilowy problem z siecią: system ponowi zadanie z opóźnieniem
                        if (result.retry) retryLater = true
                    }
                }
                if (retryLater) break
            }
            notifications.finished(completed)
            jobFinished(params, retryLater || dao.pendingCount() > 0)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        // Zatrzymane przez użytkownika (menedżer zadań): wstrzymujemy zamiast wznawiać samemu;
        // inaczej (np. brak sieci) film czeka, aż system wznowi zadanie
        val byUser = params.stopReason == JobParameters.STOP_REASON_USER
        appScope.launch { dao.stopRunning(if (byUser) DownloadState.PAUSED else DownloadState.QUEUED) }
        return !byUser
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
