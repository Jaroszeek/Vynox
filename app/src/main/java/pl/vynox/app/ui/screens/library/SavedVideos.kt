package pl.vynox.app.ui.screens.library

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import pl.vynox.app.data.db.FavoriteEntity
import pl.vynox.app.data.db.FavoritesDao
import pl.vynox.app.data.db.WatchHistoryDao
import pl.vynox.app.data.db.WatchHistoryEntity
import pl.vynox.app.data.db.toVideo
import pl.vynox.app.domain.model.Video
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.SwipeToRemove
import pl.vynox.app.ui.components.VideoCard
import pl.vynox.app.ui.components.VideoCardSkeleton
import pl.vynox.app.ui.components.rememberUndoMessage
import pl.vynox.app.ui.glass.LocalSnackbarHostState
import pl.vynox.app.ui.theme.VynoxTheme
import javax.inject.Inject

/** Lista zapisanych filmów (historia, ulubione); [loading] do pierwszego odczytu z bazy. */
data class SavedVideosUiState(val loading: Boolean = true, val videos: List<Video> = emptyList())

/** Historia oglądania od ostatnio oglądanych; usunięty wpis można przywrócić („Cofnij”). */
@HiltViewModel
class HistoryViewModel @Inject constructor(private val history: WatchHistoryDao) : ViewModel() {
    private var entries = emptyMap<String, WatchHistoryEntity>()
    private var removed: WatchHistoryEntity? = null

    val uiState: StateFlow<SavedVideosUiState> = history.all().map { rows ->
        entries = rows.associateBy { it.videoId }
        SavedVideosUiState(loading = false, videos = rows.map { it.toVideo() })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SavedVideosUiState())

    fun remove(video: Video) {
        removed = entries[video.id]
        viewModelScope.launch { history.delete(video.id) }
    }

    fun undoRemove() {
        val entry = removed ?: return
        removed = null
        viewModelScope.launch { history.upsert(entry) }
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
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SavedVideosScreen(
        state = state,
        contentPadding = contentPadding,
        emptyText = R.string.history_empty,
        emptyIcon = R.drawable.ic_history,
        removedText = R.string.removed_from_history,
        onRemove = viewModel::remove,
        onUndo = viewModel::undoRemove,
    )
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

/** Karty filmów usuwane przesunięciem w bok, z „Cofnij” w komunikacie. */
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
) {
    val showUndo = rememberUndoMessage()
    val removedMessage = stringResource(removedText)
    val cardModifier = Modifier.padding(horizontal = 16.dp)
    val listState = rememberLazyListState()
    // Lista trzyma się dotychczasowego pierwszego filmu, więc przywrócony („Cofnij”) wskoczyłby nad ekran
    LaunchedEffect(state.videos.firstOrNull()?.id) { if (listState.firstVisibleItemIndex <= 1) listState.requestScrollToItem(0) }
    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            state.loading -> items(3) { VideoCardSkeleton(cardModifier) }
            state.videos.isEmpty() -> item { ScreenMessage(stringResource(emptyText), icon = emptyIcon) }
            else -> items(state.videos, key = { it.id }) { video ->
                SwipeToRemove(
                    onRemove = {
                        onRemove(video)
                        showUndo(removedMessage, onUndo)
                    },
                    modifier = Modifier.animateItem(),
                ) { VideoCard(video, cardModifier) }
            }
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
