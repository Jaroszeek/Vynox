package pl.vynox.app.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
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
import coil3.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.data.db.PlaylistDao
import pl.vynox.app.data.db.PlaylistEntity
import pl.vynox.app.data.db.PlaylistItemEntity
import pl.vynox.app.data.db.PlaylistOverview
import pl.vynox.app.ui.components.PlaylistNameDialog
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.SwipeToRemove
import pl.vynox.app.ui.components.rememberUndoMessage
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.LocalSnackbarHostState
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import javax.inject.Inject

data class PlaylistsUiState(val loading: Boolean = true, val playlists: List<PlaylistOverview> = emptyList())

/** Własne playlisty: tworzenie i usuwanie z „Cofnij” (wraca playlista z filmami). */
@HiltViewModel
class PlaylistsViewModel @Inject constructor(private val playlists: PlaylistDao) : ViewModel() {
    private var removed: Pair<PlaylistEntity, List<PlaylistItemEntity>>? = null

    val uiState: StateFlow<PlaylistsUiState> = playlists.overviews()
        .map { PlaylistsUiState(loading = false, playlists = it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistsUiState())

    fun create(name: String) {
        viewModelScope.launch { playlists.insert(PlaylistEntity(name = name, createdAt = System.currentTimeMillis())) }
    }

    fun delete(playlistId: Long) {
        viewModelScope.launch {
            val playlist = playlists.playlistOnce(playlistId) ?: return@launch
            removed = playlist to playlists.itemsOnce(playlistId)
            playlists.delete(playlistId)
        }
    }

    fun undoDelete() {
        val (playlist, items) = removed ?: return
        removed = null
        viewModelScope.launch { playlists.restore(playlist, items) }
    }
}

@Composable
fun PlaylistsScreenRoute(contentPadding: PaddingValues, onOpen: (Long) -> Unit) {
    val viewModel: PlaylistsViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PlaylistsScreen(state, contentPadding, onOpen, viewModel::create, viewModel::delete, viewModel::undoDelete)
}

/** Lista własnych playlist z przyciskiem „Nowa playlista”; playlistę usuwa przesunięcie w bok. */
@Composable
fun PlaylistsScreen(
    state: PlaylistsUiState,
    contentPadding: PaddingValues,
    onOpen: (Long) -> Unit,
    onCreate: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onUndoDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var creating by remember { mutableStateOf(false) }
    val showUndo = rememberUndoMessage()
    val deletedMessage = stringResource(R.string.playlist_deleted)
    LazyColumn(modifier.fillMaxSize(), contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "new") {
            GlassButton(onClick = { creating = true }, modifier = Modifier.padding(horizontal = 16.dp), prominent = true) {
                Icon(painterResource(R.drawable.ic_playlist_add), contentDescription = null)
                Text(stringResource(R.string.playlist_new))
            }
        }
        if (!state.loading && state.playlists.isEmpty()) {
            item(key = "empty") { ScreenMessage(stringResource(R.string.playlists_empty), icon = R.drawable.ic_playlists) }
        }
        items(state.playlists, key = { it.id }) { playlist ->
            SwipeToRemove(
                onRemove = {
                    onDelete(playlist.id)
                    showUndo(deletedMessage, onUndoDelete)
                },
                modifier = Modifier.animateItem(),
            ) { PlaylistRow(playlist, onClick = { onOpen(playlist.id) }) }
        }
    }
    PlaylistNameDialog(
        visible = creating,
        title = stringResource(R.string.playlist_new),
        confirmLabel = stringResource(R.string.action_create),
        onConfirm = { name ->
            onCreate(name)
            creating = false
        },
        onDismiss = { creating = false },
    )
}

@Composable
private fun PlaylistRow(playlist: PlaylistOverview, onClick: () -> Unit) {
    val colors = VynoxTheme.colors
    Row(
        Modifier.fillMaxWidth().background(colors.background).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(140.dp).aspectRatio(16f / 9f).clip(VynoxShapes.Small).background(colors.surface), contentAlignment = Alignment.Center) {
            if (playlist.thumbnailUrl != null) {
                AsyncImage(playlist.thumbnailUrl, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Icon(painterResource(R.drawable.ic_playlists), contentDescription = null, tint = colors.textSecondary)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(playlist.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                pluralStringResource(R.plurals.video_count, playlist.videoCount, playlist.videoCount),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 420)
@Composable
private fun PlaylistsScreenPreview() {
    VynoxTheme {
        CompositionLocalProvider(LocalSnackbarHostState provides SnackbarHostState()) {
            PlaylistsScreen(
                PlaylistsUiState(loading = false, playlists = listOf(PlaylistOverview(1, "Muzyka", 12, null), PlaylistOverview(2, "Na później", 1, null))),
                PaddingValues(vertical = 16.dp),
                onOpen = {},
                onCreate = {},
                onDelete = {},
                onUndoDelete = {},
            )
        }
    }
}
