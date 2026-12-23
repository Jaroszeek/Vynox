package pl.vynox.app.data.backup

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import pl.vynox.app.core.ApplicationScope
import pl.vynox.app.data.account.AccountSubscriptionImport
import pl.vynox.app.data.db.ChannelNotificationDao
import pl.vynox.app.data.db.FavoritesDao
import pl.vynox.app.data.db.PlaylistDao
import pl.vynox.app.data.db.SearchHistoryDao
import pl.vynox.app.data.db.ShortsHistoryDao
import pl.vynox.app.data.db.SubscriptionDao
import pl.vynox.app.data.db.SubscriptionEntity
import pl.vynox.app.data.db.WatchHistoryDao
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.data.twitch.LiveFollows
import pl.vynox.app.domain.repository.ChannelSource
import javax.inject.Inject
import javax.inject.Singleton

// Avatary dociągane po kilka naraz, żeby duży import nie zalał YouTube zapytaniami
private const val AVATAR_REQUESTS = 3

sealed interface ImportResult {
    data object Restored : ImportResult

    /** [toAccount]: kanały z pliku, które po zalogowaniu subskrybujemy też na koncie (0 bez konta). */
    data class Subscriptions(val added: Int, val toAccount: Int) : ImportResult

    /** Plik nie jest kopią Vynox ani eksportem subskrypcji. */
    data object Unrecognized : ImportResult
}

/**
 * Kopia zapasowa do pliku wybranego przez użytkownika (systemowy wybór pliku, bez uprawnień).
 * Import dokłada dane do istniejących zamiast je kasować: z historii zostaje nowszy wpis,
 * a playlistę z tej samej kopii (ta sama nazwa i data utworzenia) uzupełnia, zamiast dublować.
 */
@Singleton
class BackupManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val history: WatchHistoryDao,
    private val shortsHistory: ShortsHistoryDao,
    private val favorites: FavoritesDao,
    private val playlists: PlaylistDao,
    private val subscriptions: SubscriptionDao,
    private val notifications: ChannelNotificationDao,
    private val searchHistory: SearchHistoryDao,
    private val settings: SettingsRepository,
    private val liveFollows: LiveFollows,
    private val channels: ChannelSource,
    private val accountImport: AccountSubscriptionImport,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    suspend fun export(uri: Uri) = withContext(Dispatchers.IO) {
        val backup = VynoxBackup(
            createdAt = System.currentTimeMillis(),
            settings = settings.settings.first(),
            watchHistory = history.allOnce(),
            shortsHistory = shortsHistory.allOnce(),
            favorites = favorites.allOnce(),
            playlists = playlists.playlistsOnce().map { PlaylistBackup(it, playlists.itemsOnce(it.id)) },
            subscriptions = subscriptions.allOnce(),
            searchHistory = searchHistory.allOnce(),
            channelNotifications = notifications.allOnce(),
            liveFollows = liveFollows.all(),
        )
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot open $uri")
        output.use { it.write(encodeBackup(backup).toByteArray()) }
    }

    suspend fun import(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open $uri")
        when (val file = parseImport(input.use { it.readBytes().decodeToString() })) {
            null -> ImportResult.Unrecognized
            is ImportFile.Backup -> {
                restore(file.backup)
                ImportResult.Restored
            }
            is ImportFile.Subscriptions -> {
                val known = subscriptions.allOnce().mapTo(HashSet()) { it.channelId }
                val now = System.currentTimeMillis()
                val added = file.channels.filter { it.id !in known }.map { SubscriptionEntity(it.id, it.name, avatarUrl = null, subscribedAt = now) }
                subscriptions.upsertAll(added)
                fillAvatars()
                val toAccount = if (accountImport.start(file.channels.map { it.id })) file.channels.size else 0
                ImportResult.Subscriptions(added.size, toAccount)
            }
        }
    }

    private suspend fun restore(backup: VynoxBackup) {
        backup.watchHistory.forEach { entry ->
            val existing = history.get(entry.videoId)
            if (existing == null || existing.watchedAt < entry.watchedAt) history.upsert(entry)
        }
        backup.shortsHistory.forEach { entry ->
            val existing = shortsHistory.get(entry.video.videoId)
            if (existing == null || existing.watchedAt < entry.watchedAt) shortsHistory.upsert(entry)
        }
        favorites.upsertAll(backup.favorites)
        searchHistory.upsertAll(backup.searchHistory)
        val knownChannels = subscriptions.allOnce().mapTo(HashSet()) { it.channelId }
        subscriptions.upsertAll(backup.subscriptions.filter { it.channelId !in knownChannels })
        // Przywrócony dzwonek liczy filmy od teraz, żeby nie powiadomić o wszystkim od daty kopii
        val now = System.currentTimeMillis()
        val bells = notifications.allOnce().mapTo(HashSet()) { it.channelId }
        notifications.upsertAll(backup.channelNotifications.filter { it.channelId !in bells }.map { it.copy(lastVideoAt = now) })
        val existingPlaylists = playlists.playlistsOnce()
        backup.playlists.forEach { (playlist, items) ->
            val same = existingPlaylists.firstOrNull { it.name == playlist.name && it.createdAt == playlist.createdAt }
            val id = same?.id ?: playlists.insert(playlist.copy(id = 0))
            val present = playlists.itemsOnce(id).mapTo(HashSet()) { it.video.videoId }
            val start = (playlists.lastPosition(id) ?: -1) + 1
            val missing = items.sortedBy { it.position }.filter { it.video.videoId !in present }
            playlists.upsertItems(missing.mapIndexed { index, item -> item.copy(playlistId = id, position = start + index) })
        }
        liveFollows.addAll(backup.liveFollows)
        backup.settings?.let { saved -> settings.update { saved } }
        fillAvatars()
    }

    // Takeout i NewPipe nie podają avatarów; dociągamy je w tle z kanałów (zostają w bazie)
    private fun fillAvatars() {
        scope.launch {
            val permits = Semaphore(AVATAR_REQUESTS)
            subscriptions.withoutAvatar().map { id ->
                async {
                    permits.withPermit {
                        channels.channel(id).onSuccess { channel -> subscriptions.setChannelInfo(id, channel.name, channel.avatarUrl) }
                    }
                }
            }.awaitAll()
        }
    }
}
