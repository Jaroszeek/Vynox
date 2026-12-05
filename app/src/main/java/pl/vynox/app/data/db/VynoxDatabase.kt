package pl.vynox.app.data.db

import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.RoomDatabase

// Kolejne tabele dochodzą w etapach, które ich potrzebują, zawsze przez migrację
@Database(
    entities = [
        SearchHistoryEntity::class,
        WatchHistoryEntity::class,
        QueueItemEntity::class,
        FavoriteEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        SubscriptionEntity::class,
        DownloadEntity::class,
        ChannelNotificationEntity::class,
        ShortHistoryEntity::class,
    ],
    version = 7,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
    ],
)
abstract class VynoxDatabase : RoomDatabase() {
    abstract fun searchHistoryDao(): SearchHistoryDao

    abstract fun watchHistoryDao(): WatchHistoryDao

    abstract fun queueDao(): QueueDao

    abstract fun favoritesDao(): FavoritesDao

    abstract fun playlistDao(): PlaylistDao

    abstract fun subscriptionDao(): SubscriptionDao

    abstract fun downloadDao(): DownloadDao

    abstract fun channelNotificationDao(): ChannelNotificationDao

    abstract fun shortsHistoryDao(): ShortsHistoryDao
}
