package pl.vynox.app.ui.screens.subscriptions

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.core.AppError
import pl.vynox.app.data.account.AccountRepository
import pl.vynox.app.data.account.AccountSubscriptions
import pl.vynox.app.data.db.SubscriptionDao
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.repository.AccountFeedSource
import pl.vynox.app.domain.repository.SubscriptionFeedSource
import pl.vynox.app.ui.components.LoadMoreEffect
import pl.vynox.app.ui.components.LocalContentActions
import pl.vynox.app.ui.components.LocalWindowLayout
import pl.vynox.app.ui.components.PagedLoader
import pl.vynox.app.ui.components.PagedState
import pl.vynox.app.ui.components.RefreshableList
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.ShortsShelf
import pl.vynox.app.ui.components.videoFeed
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import javax.inject.Inject

// Półka Shorts po kilku pierwszych filmach (albo na końcu, gdy filmów jest mniej)
private const val SHELF_AFTER = 3
private const val SHELF_MAX = 12

data class SubscriptionsUiState(
    val channels: List<ChannelSummary> = emptyList(),
    /** Subskrypcje odczytane z bazy (do tego czasu ekran jest pusty, bez komunikatu). */
    val channelsLoaded: Boolean = false,
    val feed: PagedState<Video> = PagedState(),
    val shorts: List<Video> = emptyList(),
)

/**
 * Subskrypcje: po zalogowaniu kanały i feed z konta YouTube (stronami), a bez konta kanały z bazy
 * i ich najnowsze filmy z RSS, od najnowszego. Zmiana zalogowania przełącza źródło od razu.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SubscriptionsViewModel @Inject constructor(
    subscriptions: SubscriptionDao,
    private val source: SubscriptionFeedSource,
    private val accountSubscriptions: AccountSubscriptions,
    accountFeed: AccountFeedSource,
    accounts: AccountRepository,
) : ViewModel() {

    private val signedIn = accounts.signedIn.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val channels = subscriptions.all().map { rows -> rows.map { it.toChannel() } }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val feed = MutableStateFlow(PagedState<Video>())
    private val shorts = MutableStateFlow(emptyList<Video>())
    private val accountLoader = PagedLoader(viewModelScope, Video::id) { page -> accountFeed.subscriptionFeed(page) }
    private var job: Job? = null

    val uiState: StateFlow<SubscriptionsUiState> = signedIn.flatMapLatest { account ->
        when (account) {
            null -> flowOf(SubscriptionsUiState())
            true -> combine(accountSubscriptions.channels, accountLoader.state) { list, page ->
                // Feed konta przeplata Shorts z filmami; Shorts idą na półkę
                SubscriptionsUiState(
                    channels = list.orEmpty(),
                    channelsLoaded = list != null || !page.loading,
                    feed = page.copy(items = page.items.filterNot(Video::isShort)),
                    shorts = page.items.filter(Video::isShort).take(SHELF_MAX),
                )
            }
            false -> combine(channels, feed, shorts) { list, videos, shortVideos ->
                // RSS nie podaje avatarów; bierzemy je z subskrypcji, także te dociągnięte po imporcie
                val avatars = list.orEmpty().associate { it.id to it.avatarUrl }
                val withAvatar = { video: Video -> video.copy(channelAvatarUrl = video.channelAvatarUrl ?: avatars[video.channelId]) }
                SubscriptionsUiState(list.orEmpty(), list != null, videos.copy(items = videos.items.map(withAvatar)), shortVideos.map(withAvatar))
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SubscriptionsUiState())

    init {
        viewModelScope.launch {
            signedIn.filterNotNull().collectLatest { account ->
                if (account) {
                    accountLoader.refresh()
                } else {
                    // Nowa albo usunięta subskrypcja wczytuje filmy od nowa
                    channels.filterNotNull().map { list -> list.map { it.id } }.distinctUntilChanged().collect { loadLocal(refresh = false) }
                }
            }
        }
    }

    fun refresh() {
        if (signedIn.value == true) {
            accountLoader.refresh(keepItems = true)
            viewModelScope.launch { accountSubscriptions.refresh() }
        } else {
            loadLocal(refresh = true)
        }
    }

    fun loadMore() {
        if (signedIn.value == true) accountLoader.loadMore()
    }

    private fun loadLocal(refresh: Boolean) {
        val list = channels.value ?: return
        job?.cancel()
        if (list.isEmpty()) {
            feed.value = PagedState(loading = false, endReached = true)
            shorts.value = emptyList()
            return
        }
        feed.update { if (refresh && it.items.isNotEmpty()) it.copy(refreshing = true) else PagedState() }
        job = viewModelScope.launch {
            source.latest(list.map { it.id }, refresh).fold(
                onSuccess = { videos ->
                    feed.value = PagedState(videos.filterNot { it.isShort }, loading = false, endReached = true)
                    shorts.value = videos.filter { it.isShort }.take(SHELF_MAX)
                },
                onFailure = { error ->
                    val appError = error as? AppError ?: AppError.Unknown(error)
                    feed.update { it.copy(loading = false, refreshing = false, error = if (it.items.isEmpty()) appError else null) }
                },
            )
        }
    }
}

@Composable
fun SubscriptionsScreenRoute(contentPadding: PaddingValues) {
    val viewModel: SubscriptionsViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SubscriptionsScreen(state, contentPadding, viewModel::refresh, viewModel::loadMore)
}

/** Rząd avatarów subskrybowanych kanałów, a pod nim ich najnowsze filmy z półką Shorts. */
@Composable
fun SubscriptionsScreen(
    state: SubscriptionsUiState,
    contentPadding: PaddingValues,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val feed = state.feed
    val columns = LocalWindowLayout.current.cardColumns
    RefreshableList(feed.refreshing, onRefresh, contentPadding, modifier) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                !state.channelsLoaded -> Unit
                // Feed konta może mieć filmy, nawet gdy lista kanałów się nie wczytała
                state.channels.isEmpty() && feed.items.isEmpty() && state.shorts.isEmpty() && !feed.loading && feed.error == null -> item(key = "empty") {
                    ScreenMessage(stringResource(R.string.subscriptions_empty), icon = R.drawable.ic_subscriptions)
                }
                else -> {
                    if (state.channels.isNotEmpty()) item(key = "channels") { ChannelAvatars(state.channels) }
                    if (feed.items.isEmpty() && state.shorts.isNotEmpty() && !feed.loading && feed.error == null) {
                        // Kanały dodały same Shorts
                        item(key = "shorts") { ShortsShelf(state.shorts) }
                    } else {
                        val shelves = if (state.shorts.isEmpty()) emptyMap() else mapOf(minOf(SHELF_AFTER, feed.items.size) to state.shorts)
                        videoFeed(feed, onRetry = onRefresh, onLoadMore = onLoadMore, emptyText = R.string.subscriptions_no_videos, shelves = shelves, columns = columns)
                    }
                }
            }
        }
    }
    LoadMoreEffect(listState, onLoadMore)
}

@Composable
private fun ChannelAvatars(channels: List<ChannelSummary>) {
    val actions = LocalContentActions.current
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items(channels, key = { it.id }) { channel ->
            Column(
                Modifier.width(76.dp).clip(VynoxShapes.Small).clickable { actions.openChannel(channel.id) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AsyncImage(channel.avatarUrl, contentDescription = null, Modifier.size(56.dp).clip(VynoxShapes.Pill).background(VynoxTheme.colors.surface))
                Text(
                    channel.name,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 480)
@Composable
private fun SubscriptionsScreenPreview() {
    VynoxTheme {
        val channels = listOf("Rick Astley", "Make Waves", "Cadel and Mia").mapIndexed { i, name -> ChannelSummary("UC$i", name, null, null, false) }
        SubscriptionsScreen(SubscriptionsUiState(channels, channelsLoaded = true, feed = PagedState(loading = false)), PaddingValues(vertical = 16.dp), onRefresh = {}, onLoadMore = {})
    }
}
