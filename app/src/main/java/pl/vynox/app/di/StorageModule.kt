package pl.vynox.app.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import pl.vynox.app.data.db.ChannelNotificationDao
import pl.vynox.app.data.db.DownloadDao
import pl.vynox.app.data.db.FavoritesDao
import pl.vynox.app.data.db.PlaylistDao
import pl.vynox.app.data.db.QueueDao
import pl.vynox.app.data.db.SearchHistoryDao
import pl.vynox.app.data.db.ShortsHistoryDao
import pl.vynox.app.data.db.SubscriptionDao
import pl.vynox.app.data.db.VynoxDatabase
import pl.vynox.app.data.db.WatchHistoryDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object StorageModule {

    @Provides
    @Singleton
    fun provideSettingsDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            // Uszkodzony plik ustawień zastępujemy domyślnymi zamiast crashować
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        ) { context.preferencesDataStoreFile("settings") }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): VynoxDatabase =
        Room.databaseBuilder<VynoxDatabase>(context, "vynox.db")
            // Systemowy SQLite wystarcza (aplikacja tylko na Androida), bez dokładania biblioteki natywnej
            .setDriver(AndroidSQLiteDriver())
            .build()

    @Provides
    fun provideSearchHistoryDao(database: VynoxDatabase): SearchHistoryDao = database.searchHistoryDao()

    @Provides
    fun provideWatchHistoryDao(database: VynoxDatabase): WatchHistoryDao = database.watchHistoryDao()

    @Provides
    fun provideQueueDao(database: VynoxDatabase): QueueDao = database.queueDao()

    @Provides
    fun provideFavoritesDao(database: VynoxDatabase): FavoritesDao = database.favoritesDao()

    @Provides
    fun providePlaylistDao(database: VynoxDatabase): PlaylistDao = database.playlistDao()

    @Provides
    fun provideSubscriptionDao(database: VynoxDatabase): SubscriptionDao = database.subscriptionDao()

    @Provides
    fun provideDownloadDao(database: VynoxDatabase): DownloadDao = database.downloadDao()

    @Provides
    fun provideChannelNotificationDao(database: VynoxDatabase): ChannelNotificationDao = database.channelNotificationDao()

    @Provides
    fun provideShortsHistoryDao(database: VynoxDatabase): ShortsHistoryDao = database.shortsHistoryDao()
}
