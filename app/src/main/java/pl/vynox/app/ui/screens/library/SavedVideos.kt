package pl.vynox.app.ui.screens.library

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.data.account.AccountHistory
import pl.vynox.app.data.db.FavoriteEntity
import pl.vynox.app.data.db.FavoritesDao
import pl.vynox.app.data.db.ShortHistoryEntity
import pl.vynox.app.data.db.ShortsHistoryDao
import pl.vynox.app.data.db.WatchHistoryDao
import pl.vynox.app.data.db.WatchHistoryEntity
import pl.vynox.app.data.db.toVideo
import pl.vynox.app.domain.model.Video
import pl.vynox.app.ui.components.CardRow
import pl.vynox.app.ui.components.LocalWindowLayout
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.ShortCard
import pl.vynox.app.ui.components.SwipeToRemove
import pl.vynox.app.ui.components.VideoCard
import pl.vynox.app.ui.components.cardSkeletons
import pl.vynox.app.ui.components.rememberUndoMessage
import pl.vynox.app.ui.glass.GlassChip
import pl.vynox.app.ui.glass.GlassSkeleton
import pl.vynox.app.ui.glass.LocalSnackbarHostState
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import javax.inject.Inject

/** Lista zapisanych filmów (historia, ulubione); [loading] do pierwszego odczytu z bazy. */
data class SavedVideosUiState(val loading: Boolean = true, val videos: List<Video> = emptyList())

// Trzy kolumny Shorts na zwykłym telefonie, więcej na szerszym ekranie
private val ShortCellMinWidth = 104.dp

private enum class HistoryTab { VIDEOS, SHORTS }

/** Historia filmów i osobno Shorts, od ostatnio oglądanych; usunięty wpis można przywrócić („Cofnij”). */
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val history: WatchHistoryDao,
    private val shortsHistory: ShortsHistoryDao,
    accountHistory: AccountHistory,
) : ViewModel() {
    private var entries = emptyMap<String, WatchHistoryEntity>()
    private var shortEntries = emptyMap<String, ShortHistoryEntity>()
    private var restore: (suspend () -> Unit)? = null

    init {
        // Filmy oglądane na koncie gdzie indziej dochodzą do listy same, gdy baza się zmieni
        accountHistory.refresh()
    }

    val uiState: StateFlow<SavedVideosUiState> = history.all().map { rows ->
        entries = rows.associateBy { it.videoId }
        SavedVideosUiState(loading = false, videos = rows.map { it.toVideo() })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SavedVideosUiState())

    val shortsState: StateFlow<SavedVideosUiState> = shortsHistory.all().map { rows ->
        shortEntries = rows.associateBy { it.video.videoId }
        SavedVideosUiState(loading = false, videos = rows.map { it.video.toVideo() })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SavedVideosUiState())

    fun remove(video: Video) {
        val entry = entries[video.id] ?: return
        restore = { history.upsert(entry) }
        viewModelScope.launch { history.delete(video.id) }
    }

    fun removeShort(video: Video) {
        val entry = shortEntries[video.id] ?: return
        restore = { shortsHistory.upsert(entry) }
        viewModelScope.launch { shortsHistory.delete(video.id) }
    }

    fun undoRemove() {
        val action = restore ?: return
        restore = null
        viewModelScope.launch { action() }
    }
}

/** Ulubione od ostatnio dodanych; usunięty film można przywrócić („Cofnij”). */
@HiltViewModel
class FavoritesViewModel @Inject constructor(private val favorites: FavoritesDao) : ViewModel() {
    private var entries = emptyMap<String, FavoriteEntity>()
    private var removed: FavoriteEntity? = null

    val uiState: StateFlow<SavedVideosUiState> = favorites.all().map { rows ->
        entries = rows.associateBy { it.video.videoId }
        SavedVideosUiState(loading = false, videos = rows.map { it.video.toVideo() })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SavedVideosUiState())

    fun remove(video: Video) {
        removed = entries[video.id]
        viewModelScope.launch { favorites.delete(video.id) }
    }

    fun undoRemove() {
        val entry = removed ?: return
        removed = null
        viewModelScope.launch { favorites.upsert(entry) }
    }
}

@Composable
fun HistoryScreenRoute(contentPadding: PaddingValues) {
    val viewModel: HistoryViewModel = hiltViewModel()
    val videos by viewModel.uiState.collectAsStateWithLifecycle()
    val shorts by viewModel.shortsState.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(HistoryTab.VIDEOS) }
    val tabs = @Composable { HistoryTabs(tab, onSelect = { tab = it }) }
    when (tab) {
        HistoryTab.VIDEOS -> SavedVideosScreen(
            state = videos,
            contentPadding = contentPadding,
            emptyText = R.string.history_empty,
            emptyIcon = R.drawable.ic_history,
            removedText = R.string.removed_from_history,
            onRemove = viewModel::remove,
            onUndo = viewModel::undoRemove,
            header = tabs,
        )
        HistoryTab.SHORTS -> ShortsHistoryGrid(shorts, contentPadding, tabs, viewModel::removeShort, viewModel::undoRemove)
    }
}

@Composable
private fun HistoryTabs(selected: HistoryTab, onSelect: (HistoryTab) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassChip(stringResource(R.string.channel_tab_videos), selected == HistoryTab.VIDEOS, { onSelect(HistoryTab.VIDEOS) })
        GlassChip(stringResource(R.string.nav_shorts), selected == HistoryTab.SHORTS, { onSelect(HistoryTab.SHORTS) })
    }
}

/** Obejrzane Shorts w siatce pionowych miniatur; dotknięcie otwiera pager od tego Shorta. */
@Composable
private fun ShortsHistoryGrid(
    state: SavedVideosUiState,
    contentPadding: PaddingValues,
    header: @Composable () -> Unit,
    onRemove: (Video) -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showUndo = rememberUndoMessage()
    val removedMessage = stringResource(R.string.removed_from_history)
    // Margines na samej siatce zamiast w contentPadding: obejmuje też nagłówek z zakładkami
    LazyVerticalGrid(
        GridCells.Adaptive(ShortCellMinWidth),
        modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
        when {
            state.loading -> items(6) { GlassSkeleton(Modifier.aspectRatio(9f / 16f), VynoxShapes.Card) }
            state.videos.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                ScreenMessage(stringResource(R.string.history_shorts_empty), icon = R.drawable.ic_shorts)
            }
            else -> items(state.videos, key = { it.id }) { short ->
                SwipeToRemove(
                    onRemove = {
                        onRemove(short)
                        showUndo(removedMessage, onUndo)
                    },
                    modifier = Modifier.animateItem(),
                    inset = 0.dp,
                ) { ShortCard(short, Modifier.fillMaxWidth()) }
            }
        }
    }
}

@Composable
fun FavoritesScreenRoute(contentPadding: PaddingValues) {
    val viewModel: FavoritesViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SavedVideosScreen(
        state = state,
        contentPadding = contentPadding,
        emptyText = R.string.favorites_empty,
        emptyIcon = R.drawable.ic_favorite,
        removedText = R.string.removed_from_favorites,
        onRemove = viewModel::remove,
        onUndo = viewModel::undoRemove,
    )
}

/** Karty filmów usuwane przesunięciem w bok, z „Cofnij” w komunikacie; [header] przewija się nad nimi. */
@Composable
fun SavedVideosScreen(
    state: SavedVideosUiState,
    contentPadding: PaddingValues,
    @StringRes emptyText: Int,
    @DrawableRes emptyIcon: Int,
    @StringRes removedText: Int,
    onRemove: (Video) -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
) {
    val showUndo = rememberUndoMessage()
    val removedMessage = stringResource(removedText)
    val cardModifier = Modifier.padding(horizontal = 16.dp)
    val columns = LocalWindowLayout.current.cardColumns
    val remove: (Video) -> Unit = { video ->
        onRemove(video)
        showUndo(removedMessage, onUndo)
    }
    val listState = rememberLazyListState()
    // Lista trzyma się dotychczasowego pierwszego filmu, więc przywrócony („Cofnij”) wskoczyłby nad ekran
    LaunchedEffect(state.videos.firstOrNull()?.id) { if (listState.firstVisibleItemIndex <= 1) listState.requestScrollToItem(0) }
    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        header?.let { item(key = "header") { Row(cardModifier) { it() } } }
        when {
            state.loading -> cardSkeletons(3, columns)
            state.videos.isEmpty() -> item { ScreenMessage(stringResource(emptyText), icon = emptyIcon) }
            columns == 1 -> items(state.videos, key = { it.id }) { video ->
                SwipeToRemove(onRemove = { remove(video) }, modifier = Modifier.animateItem()) { VideoCard(video, cardModifier) }
            }
            // W siatce każdą kartę usuwa się przesunięciem z osobna
            else -> items(state.videos.chunked(columns), key = { it.first().id }) { row ->
                CardRow(row, columns, Modifier.animateItem()) { video, modifier ->
                    SwipeToRemove(onRemove = { remove(video) }, modifier = modifier, inset = 0.dp) { VideoCard(video) }
                }
            }
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 480)
@Composable
private fun ShortsHistoryGridPreview() {
    val short = Video("s1", "3 YEAR OLD VS NINJA WARRIOR", "Bob Reese", null, null, null, null, null, null, null, isLive = false, isShort = true)
    VynoxTheme {
        CompositionLocalProvider(LocalSnackbarHostState provides SnackbarHostState()) {
            ShortsHistoryGrid(
                SavedVideosUiState(loading = false, videos = List(5) { short.copy(id = "s$it") }),
                PaddingValues(vertical = 16.dp),
                header = { HistoryTabs(HistoryTab.SHORTS, onSelect = {}) },
                onRemove = {},
                onUndo = {},
            )
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 480)
@Composable
private fun SavedVideosScreenEmptyPreview() {
    VynoxTheme {
        CompositionLocalProvider(LocalSnackbarHostState provides SnackbarHostState()) {
            SavedVideosScreen(
                SavedVideosUiState(loading = false),
                PaddingValues(vertical = 16.dp),
                R.string.favorites_empty,
                R.drawable.ic_favorite,
                R.string.removed_from_favorites,
                onRemove = {},
                onUndo = {},
            )
        }
    }
}
