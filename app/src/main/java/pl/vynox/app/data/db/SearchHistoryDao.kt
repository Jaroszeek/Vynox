package pl.vynox.app.data.db

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SearchHistoryDao {
    @Upsert
    suspend fun upsert(entry: SearchHistoryEntity)

    @Query("SELECT `query` FROM search_history ORDER BY searched_at DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<String>>

    @Query("DELETE FROM search_history WHERE `query` = :query")
    suspend fun delete(query: String)

    @Query("DELETE FROM search_history")
    suspend fun deleteAll()

    @Query("SELECT * FROM search_history")
    suspend fun allOnce(): List<SearchHistoryEntity>

    @Upsert
    suspend fun upsertAll(entries: List<SearchHistoryEntity>)
}
