package pl.vynox.app.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchHistoryDao {
    @Upsert
    suspend fun upsert(entry: WatchHistoryEntity)

    @Upsert
    suspend fun upsertAll(entries: List<WatchHistoryEntity>)

    @Query("SELECT * FROM watch_history WHERE video_id = :videoId")
    suspend fun get(videoId: String): WatchHistoryEntity?

    @Query("SELECT * FROM watch_history WHERE video_id IN (:videoIds)")
    suspend fun getAll(videoIds: List<String>): List<WatchHistoryEntity>

    /** Identyfikatory wszystkich filmów z historii: „Odkryj” pokazuje tylko to, czego w niej nie ma. */
    @Query("SELECT video_id FROM watch_history")
    suspend fun ids(): List<String>

    @Query("SELECT * FROM watch_history ORDER BY watched_at DESC LIMIT :limit OFFSET :offset")
    suspend fun recent(limit: Int, offset: Int = 0): List<WatchHistoryEntity>

    // ponytail: cała tabela naraz; przy bardzo długiej historii zapytanie tylko o filmy z ekranu
    @Query("SELECT video_id, position_ms, duration_ms FROM watch_history")
    fun progress(): Flow<List<WatchProgress>>

    @Query("SELECT * FROM watch_history ORDER BY watched_at DESC")
    fun all(): Flow<List<WatchHistoryEntity>>

    @Query("DELETE FROM watch_history WHERE video_id = :videoId")
    suspend fun delete(videoId: String)

    @Query("DELETE FROM watch_history")
    suspend fun deleteAll()

    @Query("SELECT * FROM watch_history")
    suspend fun allOnce(): List<WatchHistoryEntity>
}

/** Ile filmu obejrzano: pasek postępu na kartach. */
data class WatchProgress(
    @ColumnInfo(name = "video_id") val videoId: String,
    @ColumnInfo(name = "position_ms") val positionMs: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long?,
)
