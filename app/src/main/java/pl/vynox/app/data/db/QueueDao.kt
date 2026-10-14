package pl.vynox.app.data.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction

@Dao
interface QueueDao {
    @Query("SELECT * FROM queue ORDER BY position")
    suspend fun all(): List<QueueItemEntity>

    // Kolejka jest krótka i zmienia się rzadko, więc zapisujemy ją w całości
    @Transaction
    suspend fun replace(items: List<QueueItemEntity>) {
        deleteAll()
        insert(items)
    }

    @Insert
    suspend fun insert(items: List<QueueItemEntity>)

    @Query("DELETE FROM queue")
    suspend fun deleteAll()
}
