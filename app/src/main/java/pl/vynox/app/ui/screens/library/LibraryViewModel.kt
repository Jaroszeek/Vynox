package pl.vynox.app.ui.screens.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.vynox.app.data.account.AccountRepository
import pl.vynox.app.data.account.AccountSubscriptions
import pl.vynox.app.data.db.ChannelNotificationDao
import pl.vynox.app.data.db.ChannelNotificationEntity
import pl.vynox.app.data.db.FavoriteEntity
import pl.vynox.app.data.db.FavoritesDao
import pl.vynox.app.data.db.PlaylistDao
import pl.vynox.app.data.db.PlaylistEntity
import pl.vynox.app.data.db.PlaylistOverview
import pl.vynox.app.data.db.SubscriptionDao
import pl.vynox.app.data.db.SubscriptionEntity
import pl.vynox.app.data.db.toColumns
import pl.vynox.app.data.twitch.LiveFollows
import pl.vynox.app.domain.model.AccountState
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.LiveFollow
import pl.vynox.app.domain.model.Video
import pl.vynox.app.ui.components.LibraryState
import javax.inject.Inject

/** Film zapisywany do playlisty: wszystkie playlisty i te, w których już jest. */
data class SaveTarget(val video: Video, val playlists: List<PlaylistOverview>, val containing: Set<Long>)

/**
 * Ulubione, subskrypcje i zapisywanie do playlist dla całej aplikacji (karty, ekran filmu, Shorts,
 * kanał). Żyje razem z aktywnością, a arkusz „Zapisz do playlisty” jest jeden, w korzeniu interfejsu.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val favorites: FavoritesDao,
    private val playlists: PlaylistDao,
    private val subscriptions: SubscriptionDao,
    private val notifications: ChannelNotificationDao,
    private val accountSubscriptions: AccountSubscriptions,
    private val accounts: AccountRepository,
    private val liveFollows: LiveFollows,
) : ViewModel() {

    // Stan potrzebny od razu przy pierwszym dotknięciu przycisku, więc zbierany cały czas.
    // Po zalogowaniu „Subskrybuj” dotyczy konta YouTube, a lokalne subskrypcje wracają po wylogowaniu.
    val state: StateFlow<LibraryState> = combine(
        favorites.ids(),
        subscriptions.all(),
        accountSubscriptions.channels,
        accounts.state,
        notifications.ids(),
    ) { favoriteIds, local, account, accountState, notified ->
        val subscribed = if (accountState is AccountState.SignedIn) account.orEmpty().map { it.id } else local.map { it.channelId }
        LibraryState(favoriteIds.toSet(), subscribed.toHashSet(), notified.toHashSet())
    }.combine(liveFollows.follows) { state, live ->
        state.copy(liveFollows = live.mapTo(HashSet()) { it.login })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LibraryState())

    private val saving = MutableStateFlow<Video?>(null)
    val saveTarget: StateFlow<SaveTarget?> = saving.flatMapLatest { video ->
        if (video == null) {
            flowOf(null)
        } else {
            combine(playlists.overviews(), playlists.playlistsWith(video.id)) { all, with -> SaveTarget(video, all, with.toSet()) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun toggleFavorite(video: Video) {
        viewModelScope.launch {
            if (video.id in state.value.favorites) favorites.delete(video.id) else favorites.upsert(FavoriteEntity(video.toColumns(), System.currentTimeMillis()))
        }
    }

    fun toggleSubscription(channel: ChannelSummary) {
        if (channel.id in state.value.subscriptions) viewModelScope.launch { notifications.delete(channel.id) }
        if (accounts.state.value is AccountState.SignedIn) {
            accountSubscriptions.toggle(channel)
            return
        }
        viewModelScope.launch {
            if (channel.id in state.value.subscriptions) {
                subscriptions.delete(channel.id)
            } else {
                subscriptions.upsert(SubscriptionEntity(channel.id, channel.name, channel.avatarUrl, System.currentTimeMillis()))
            }
        }
    }

    /** Nowy dzwonek liczy filmy od teraz, więc nie powiadomi o starszych. */
    fun toggleNotifications(channelId: String) {
        viewModelScope.launch {
            if (channelId in state.value.notified) {
                notifications.delete(channelId)
            } else {
                notifications.upsertAll(listOf(ChannelNotificationEntity(channelId, System.currentTimeMillis())))
            }
        }
    }

    fun toggleLiveFollow(channel: LiveFollow) {
        viewModelScope.launch { liveFollows.toggle(channel) }
    }

    fun openSave(video: Video) {
        saving.value = video
    }

    fun closeSave() {
        saving.value = null
    }

    fun toggleInPlaylist(playlistId: Long) {
        val target = saveTarget.value ?: return
        viewModelScope.launch {
            if (playlistId in target.containing) playlists.remove(playlistId, target.video.id) else playlists.add(playlistId, target.video.toColumns())
        }
    }

    /** Nowa playlista od razu z filmem, który użytkownik zapisuje. */
    fun createPlaylist(name: String) {
        val video = saving.value
        viewModelScope.launch {
            val id = playlists.insert(PlaylistEntity(name = name.trim(), createdAt = System.currentTimeMillis()))
            video?.let { playlists.add(id, it.toColumns()) }
        }
    }
}
