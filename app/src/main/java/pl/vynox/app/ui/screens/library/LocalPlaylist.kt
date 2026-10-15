package pl.vynox.app.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.vynox.app.R
import pl.vynox.app.data.db.PlaylistDao
import pl.vynox.app.data.db.PlaylistItemEntity
import pl.vynox.app.domain.model.Video
import pl.vynox.app.ui.components.EditableRowHeight
import pl.vynox.app.ui.components.EditableVideoRow
import pl.vynox.app.ui.components.LocalContentActions
import pl.vynox.app.ui.components.PlaylistNameDialog
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.SwipeToRemove
import pl.vynox.app.ui.components.rememberReorderState
import pl.vynox.app.ui.components.rememberUndoMessage
import pl.vynox.app.ui.components.reorderHandle
import pl.vynox.app.ui.components.reorderItem
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassDialog
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.glass.LocalSnackbarHostState
import pl.vynox.app.ui.theme.VynoxTheme

/** [name] null: playlisty już nie ma (usunięta). */
data class LocalPlaylistUiState(val loading: Boolean = true, val name: String? = null, val videos: List<Video> = emptyList())

/** Własna playlista: odtwarzanie, kolejność przeciąganiem, usuwanie filmów z „Cofnij”, nazwa i usunięcie całej. */
@HiltViewModel(assistedFactory = LocalPlaylistViewModel.Factory::class)
class LocalPlaylistViewModel @AssistedInject constructor(
    @Assisted private val playlistId: Long,
    private val playlists: PlaylistDao,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(playlistId: Long): LocalPlaylistViewModel
    }

    // Kolejność z przeciągania trzymana do czasu, aż baza ją potwierdzi, żeby lista nie skakała
    private val dragOrder = MutableStateFlow<List<Video>?>(null)
    private var items = emptyMap<String, PlaylistItemEntity>()
    private var removed: PlaylistItemEntity? = null

    val uiState: StateFlow<LocalPlaylistUiState> = combine(playlists.playlist(playlistId), playlists.items(playlistId), dragOrder) { playlist, rows, drag ->
        items = rows.associateBy { it.video.videoId }
        LocalPlaylistUiState(loading = false, name = playlist?.name, videos = drag ?: rows.map { it.video.toVideo() })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalPlaylistUiState())

    init {
        viewModelScope.launch {
            playlists.items(playlistId).collect { rows ->
                if (dragOrder.value?.map { it.id } == rows.map { it.video.videoId }) dragOrder.value = null
            }
        }
    }

    fun move(from: Int, to: Int) {
        val order = (dragOrder.value ?: uiState.value.videos).toMutableList()
        if (from !in order.indices || to !in order.indices) return
        order.add(to, order.removeAt(from))
        dragOrder.value = order
    }

    fun saveOrder() {
        val order = dragOrder.value ?: return
        viewModelScope.launch { playlists.reorder(playlistId, order.map { it.id }) }
    }

    fun remove(video: Video) {
        removed = items[video.id]
        dragOrder.value = null
        viewModelScope.launch { playlists.remove(playlistId, video.id) }
    }

    /** Film wraca na swoje miejsce: pozycje pozostałych się nie zmieniły. */
    fun undoRemove() {
        val item = removed ?: return
        removed = null
        viewModelScope.launch { playlists.upsertItems(listOf(item)) }
    }

    fun rename(name: String) {
        viewModelScope.launch { playlists.rename(playlistId, name) }
    }

    // Ekran zamyka się od razu, więc usunięcie nie może przerwać się razem z ViewModelem
    fun delete() {
        viewModelScope.launch { withContext(NonCancellable) { playlists.delete(playlistId) } }
    }
}

@Composable
fun LocalPlaylistScreenRoute(playlistId: Long, contentPadding: PaddingValues, onDeleted: () -> Unit) {
    val viewModel = hiltViewModel<LocalPlaylistViewModel, LocalPlaylistViewModel.Factory>(creationCallback = { it.create(playlistId) })
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LocalPlaylistScreen(
        state = state,
        contentPadding = contentPadding,
        callbacks = LocalPlaylistCallbacks(
            onMove = viewModel::move,
            onMoveEnd = viewModel::saveOrder,
            onRemove = viewModel::remove,
            onUndoRemove = viewModel::undoRemove,
            onRename = viewModel::rename,
            onDelete = {
                viewModel.delete()
                onDeleted()
            },
        ),
    )
}

class LocalPlaylistCallbacks(
    val onMove: (Int, Int) -> Unit,
    val onMoveEnd: () -> Unit,
    val onRemove: (Video) -> Unit,
    val onUndoRemove: () -> Unit,
    val onRename: (String) -> Unit,
    val onDelete: () -> Unit,
)

@Composable
fun LocalPlaylistScreen(state: LocalPlaylistUiState, contentPadding: PaddingValues, callbacks: LocalPlaylistCallbacks, modifier: Modifier = Modifier) {
    val actions = LocalContentActions.current
    val colors = VynoxTheme.colors
    val showUndo = rememberUndoMessage()
    val removedMessage = stringResource(R.string.removed_from_playlist)
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val videos = state.videos
    val reorder = rememberReorderState(EditableRowHeight, videos.lastIndex, callbacks.onMove, callbacks.onMoveEnd)
    LazyColumn(modifier.fillMaxSize(), contentPadding = contentPadding) {
        item(key = "header") {
            PlaylistHeader(
                name = state.name.orEmpty(),
                count = videos.size,
                onPlay = { shuffle -> actions.playList(if (shuffle) videos.shuffled() else videos, 0) },
                onRename = { renaming = true },
                onDelete = { deleting = true },
            )
        }
        if (!state.loading && videos.isEmpty()) item(key = "empty") { ScreenMessage(stringResource(R.string.playlist_empty), icon = R.drawable.ic_playlists) }
        itemsIndexed(videos, key = { _, video -> video.id }) { index, video ->
            SwipeToRemove(
                onRemove = {
                    callbacks.onRemove(video)
                    showUndo(removedMessage, callbacks.onUndoRemove)
                },
                modifier = Modifier.reorderItem(reorder, index),
            ) {
                EditableVideoRow(
                    video = video,
                    onClick = { actions.playList(videos, index) },
                    onMoveUp = {
                        callbacks.onMove(index, index - 1)
                        callbacks.onMoveEnd()
                    }.takeIf { index > 0 },
                    onMoveDown = {
                        callbacks.onMove(index, index + 1)
                        callbacks.onMoveEnd()
                    }.takeIf { index < videos.lastIndex },
                    modifier = Modifier.background(colors.background),
                    handleModifier = Modifier.reorderHandle(reorder, index),
                )
            }
        }
    }
    PlaylistNameDialog(
        visible = renaming,
        title = stringResource(R.string.playlist_rename),
        confirmLabel = stringResource(R.string.action_save),
        initialName = state.name.orEmpty(),
        onConfirm = { name ->
            callbacks.onRename(name)
            renaming = false
        },
        onDismiss = { renaming = false },
    )
    GlassDialog(
        visible = deleting,
        onDismiss = { deleting = false },
        title = stringResource(R.string.playlist_delete),
        text = stringResource(R.string.playlist_delete_confirm, state.name.orEmpty()),
    ) {
        GlassButton(onClick = { deleting = false }) { Text(stringResource(R.string.action_cancel)) }
        GlassButton(
            onClick = {
                deleting = false
                callbacks.onDelete()
            },
            prominent = true,
        ) { Text(stringResource(R.string.action_delete)) }
    }
}

@Composable
private fun PlaylistHeader(name: String, count: Int, onPlay: (shuffle: Boolean) -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(pluralStringResource(R.plurals.video_count, count, count), style = MaterialTheme.typography.bodyMedium, color = VynoxTheme.colors.textSecondary)
            }
            GlassIconButton(onRename, painterResource(R.drawable.ic_edit), stringResource(R.string.playlist_rename), glass = false)
            GlassIconButton(onDelete, painterResource(R.drawable.ic_delete), stringResource(R.string.playlist_delete), glass = false)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton(onClick = { onPlay(false) }, enabled = count > 0, prominent = true) {
                Icon(painterResource(R.drawable.ic_play), contentDescription = null)
                Text(stringResource(R.string.playlist_play_all), maxLines = 1)
            }
            GlassButton(onClick = { onPlay(true) }, modifier = Modifier.weight(1f), enabled = count > 1) {
                Icon(painterResource(R.drawable.ic_shuffle), contentDescription = null)
                Text(stringResource(R.string.playlist_shuffle), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 480)
@Composable
private fun LocalPlaylistScreenPreview() {
    VynoxTheme {
        CompositionLocalProvider(LocalSnackbarHostState provides SnackbarHostState()) {
            val videos = listOf("Never Gonna Give You Up", "Together Forever").mapIndexed { i, title ->
                Video("v$i", title, "Rick Astley", null, null, null, 213, null, null, null, isLive = false, isShort = false)
            }
            LocalPlaylistScreen(
                LocalPlaylistUiState(loading = false, name = "Muzyka", videos = videos),
                PaddingValues(vertical = 16.dp),
                LocalPlaylistCallbacks({ _, _ -> }, {}, {}, {}, {}, {}),
            )
        }
    }
}
