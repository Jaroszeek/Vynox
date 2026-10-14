package pl.vynox.app.data.db

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert

@Dao
interface WatchHistoryDao {
    @Upsert
    suspend fun upsert(entry: WatchHistoryEntity)

    @Query("SELECT * FROM watch_history WHERE video_id = :videoId")
    suspend fun get(videoId: String): WatchHistoryEntity?

    @Query("DELETE FROM watch_history")
    suspend fun deleteAll()
}
