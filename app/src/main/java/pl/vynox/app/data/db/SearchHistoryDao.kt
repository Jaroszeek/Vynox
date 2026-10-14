package pl.vynox.app.data.db

import androidx.room3.Dao
import androidx.room3.Query

@Dao
interface SearchHistoryDao {
    @Query("DELETE FROM search_history")
    suspend fun deleteAll()
}
