package pl.vynox.app.data.db

import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.RoomDatabase

// Kolejne tabele dochodzą w etapach, które ich potrzebują, zawsze przez migrację
@Database(
    entities = [SearchHistoryEntity::class, WatchHistoryEntity::class, QueueItemEntity::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class VynoxDatabase : RoomDatabase() {
    abstract fun searchHistoryDao(): SearchHistoryDao

    abstract fun watchHistoryDao(): WatchHistoryDao

    abstract fun queueDao(): QueueDao
}
