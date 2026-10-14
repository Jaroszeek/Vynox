package pl.vynox.app.data.db

import androidx.room3.Database
import androidx.room3.RoomDatabase

// Kolejne tabele dochodzą w etapach, które ich potrzebują, zawsze przez migrację
@Database(entities = [SearchHistoryEntity::class], version = 1)
abstract class VynoxDatabase : RoomDatabase() {
    abstract fun searchHistoryDao(): SearchHistoryDao
}
