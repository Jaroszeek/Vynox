package pl.vynox.app.data.settings

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.vynox.app.data.db.SearchHistoryDao
import pl.vynox.app.data.db.ShortsHistoryDao
import pl.vynox.app.data.db.WatchHistoryDao
import javax.inject.Inject

/** Akcje z sekcji „Prywatność i dane”. */
class AppDataCleaner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val searchHistoryDao: SearchHistoryDao,
    private val watchHistoryDao: WatchHistoryDao,
    private val shortsHistoryDao: ShortsHistoryDao,
) {
    suspend fun cacheSize(): Long = withContext(Dispatchers.IO) {
        context.cacheDir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
    }

    suspend fun clearCache() = withContext(Dispatchers.IO) {
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    suspend fun clearSearchHistory() = searchHistoryDao.deleteAll()

    suspend fun clearWatchHistory() {
        watchHistoryDao.deleteAll()
        shortsHistoryDao.deleteAll()
    }
}
