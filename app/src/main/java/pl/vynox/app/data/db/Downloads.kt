package pl.vynox.app.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.Query
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

enum class DownloadState { QUEUED, RUNNING, PAUSED, COMPLETED, FAILED }

/**
 * Pobierany albo pobrany film. Obraz i dźwięk leżą w osobnych plikach (odtwarzane razem), a wybrane
 * ścieżki zapamiętujemy po `itag`, bo adresy wygasają i po wznowieniu trzeba je pobrać od nowa.
 */
@Entity(tableName = "downloads", primaryKeys = ["video_id"])
data class DownloadEntity(
    @Embedded val video: VideoColumns,
    val state: DownloadState,
    /** Jakość jak w menu odtwarzacza (np. 1080); null przy „tylko audio”. */
    val height: Int?,
    @ColumnInfo(name = "video_itag") val videoItag: Int?,
    @ColumnInfo(name = "audio_itag") val audioItag: Int,
    @ColumnInfo(name = "video_bytes") val videoBytes: Long,
    @ColumnInfo(name = "audio_bytes") val audioBytes: Long,
    @ColumnInfo(name = "video_done") val videoDone: Long = 0,
    @ColumnInfo(name = "audio_done") val audioDone: Long = 0,
    @ColumnInfo(name = "added_at") val addedAt: Long,
    /** Klucze wybranych ścieżek napisów ([pl.vynox.app.domain.model.SubtitleTrack.key]) po przecinku; pliki leżą obok filmu. */
    @ColumnInfo(defaultValue = "") val subtitles: String = "",
) {
    val subtitleKeys: List<String> get() = subtitles.split(',').filter { it.isNotEmpty() }
    val audioOnly: Boolean get() = videoItag == null
    val totalBytes: Long get() = videoBytes + audioBytes
    val doneBytes: Long get() = videoDone + audioDone
    val progress: Float get() = if (totalBytes > 0) (doneBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY added_at DESC")
    fun all(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE video_id = :videoId")
    fun observe(videoId: String): Flow<DownloadEntity?>

    @Query("SELECT * FROM downloads WHERE video_id = :videoId")
    suspend fun get(videoId: String): DownloadEntity?

    @Query("SELECT state FROM downloads WHERE video_id = :videoId")
    suspend fun state(videoId: String): DownloadState?

    /** Najstarszy czekający; przerwany w trakcie (RUNNING) też, bo wznawia się od zapisanego miejsca. */
    @Query("SELECT * FROM downloads WHERE state IN ('QUEUED', 'RUNNING') ORDER BY added_at LIMIT 1")
    suspend fun next(): DownloadEntity?

    @Query("SELECT COUNT(*) FROM downloads WHERE state IN ('QUEUED', 'RUNNING')")
    suspend fun pendingCount(): Int

    @Query("SELECT COALESCE(SUM(video_bytes + audio_bytes - video_done - audio_done), 0) FROM downloads WHERE state IN ('QUEUED', 'RUNNING')")
    suspend fun pendingBytes(): Long

    @Query("SELECT video_id FROM downloads")
    suspend fun ids(): List<String>

    @Upsert
    suspend fun upsert(entry: DownloadEntity)

    @Query("UPDATE downloads SET state = :state WHERE video_id = :videoId")
    suspend fun setState(videoId: String, state: DownloadState)

    /** Wstrzymuje tylko to, co czeka albo się pobiera (nie pobrany ani nieudany). */
    @Query("UPDATE downloads SET state = 'PAUSED' WHERE video_id = :videoId AND state IN ('QUEUED', 'RUNNING')")
    suspend fun pause(videoId: String)

    /** Zadanie zatrzymane przez system albo użytkownika: przerwane pobieranie czeka albo jest wstrzymane. */
    @Query("UPDATE downloads SET state = :state WHERE state = 'RUNNING'")
    suspend fun stopRunning(state: DownloadState)

    @Query("UPDATE downloads SET video_done = :videoDone, audio_done = :audioDone WHERE video_id = :videoId")
    suspend fun setProgress(videoId: String, videoDone: Long, audioDone: Long)

    @Query("UPDATE downloads SET video_bytes = :videoBytes, audio_bytes = :audioBytes WHERE video_id = :videoId")
    suspend fun setSizes(videoId: String, videoBytes: Long, audioBytes: Long)

    @Query("UPDATE downloads SET subtitles = :subtitles WHERE video_id = :videoId")
    suspend fun setSubtitles(videoId: String, subtitles: String)

    @Query("DELETE FROM downloads WHERE video_id = :videoId")
    suspend fun delete(videoId: String)
}
