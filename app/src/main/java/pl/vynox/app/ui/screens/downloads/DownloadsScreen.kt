package pl.vynox.app.ui.screens.downloads

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import pl.vynox.app.R
import pl.vynox.app.data.db.DownloadEntity
import pl.vynox.app.data.db.DownloadState
import pl.vynox.app.data.db.toColumns
import pl.vynox.app.data.download.DownloadFiles
import pl.vynox.app.data.download.DownloadQueue
import pl.vynox.app.player.placeholderVideo
import pl.vynox.app.ui.components.LocalContentActions
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.SwipeToRemove
import pl.vynox.app.ui.components.rememberUndoMessage
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.glass.LocalSnackbarHostState
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import javax.inject.Inject

/** Pobrany albo pobierany film; [thumbnail] to plik z dysku, a bez niego adres z YouTube. */
@Immutable
data class DownloadItem(val entry: DownloadEntity, val thumbnail: String?)

/** [loading] do pierwszego odczytu z bazy; [usedBytes] to to, co już leży na dysku. */
data class DownloadsUiState(val loading: Boolean = true, val items: List<DownloadItem> = emptyList(), val usedBytes: Long = 0)

@HiltViewModel
class DownloadsViewModel @Inject constructor(private val queue: DownloadQueue, files: DownloadFiles) : ViewModel() {
    private var removed: DownloadEntity? = null

    val uiState: StateFlow<DownloadsUiState> = queue.downloads.map { rows ->
        val items = rows.map { entry ->
            val thumbnail = files.thumbnail(entry.video.videoId).takeIf { it.exists() }?.toUri()?.toString()
            DownloadItem(entry, thumbnail ?: entry.video.thumbnailUrl)
        }
        DownloadsUiState(loading = false, items = items, usedBytes = rows.sumOf { it.doneBytes })
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DownloadsUiState())

    fun pause(videoId: String) = queue.pause(videoId)

    /** Wznowienie wstrzymanego i ponowienie nieudanego. */
    fun resume(videoId: String) = queue.resume(videoId)

    fun remove(entry: DownloadEntity) {
        removed = entry
        queue.delete(entry.video.videoId)
    }

    fun undoRemove() {
        removed?.let(queue::restore)
        removed = null
    }
}

@Composable
fun DownloadsScreenRoute(contentPadding: PaddingValues, onOpenShort: (String) -> Unit) {
    val viewModel: DownloadsViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DownloadsScreen(state, contentPadding, onOpenShort, viewModel::pause, viewModel::resume, viewModel::remove, viewModel::undoRemove)
}

/**
 * Pobrane: postęp, wstrzymanie i wznowienie, a przesunięcie w bok usuwa film (z „Cofnij”).
 * [onOpenShort]: pobrany Short otwiera pager pobranych Shorts.
 */
@Composable
fun DownloadsScreen(
    state: DownloadsUiState,
    contentPadding: PaddingValues,
    onOpenShort: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRemove: (DownloadEntity) -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val actions = LocalContentActions.current
    val showUndo = rememberUndoMessage()
    val removedMessage = stringResource(R.string.removed_from_downloads)
    LazyColumn(modifier.fillMaxSize(), contentPadding = contentPadding) {
        when {
            state.loading -> Unit
            state.items.isEmpty() -> item { ScreenMessage(stringResource(R.string.downloads_empty), icon = R.drawable.ic_download) }
            else -> {
                item(key = "used") {
                    Text(
                        stringResource(R.string.downloads_used, fileSize(state.usedBytes)),
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = VynoxTheme.colors.textSecondary,
                    )
                }
                items(state.items, key = { it.entry.video.videoId }) { item ->
                    val id = item.entry.video.videoId
                    SwipeToRemove(
                        onRemove = {
                            onRemove(item.entry)
                            showUndo(removedMessage, onUndo)
                        },
                        modifier = Modifier.animateItem(),
                    ) {
                        val video = item.entry.video.toVideo()
                        // Niepobrany jeszcze Short gra z sieci w zwykłym pagerze Shorts
                        val open = { if (video.isShort && item.entry.state == DownloadState.COMPLETED) onOpenShort(id) else actions.openVideo(video) }
                        DownloadRow(item, onClick = open, { onPause(id) }, { onResume(id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(item: DownloadItem, onClick: () -> Unit, onPause: () -> Unit, onResume: () -> Unit) {
    val colors = VynoxTheme.colors
    val entry = item.entry
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            item.thumbnail,
            contentDescription = null,
            Modifier.size(128.dp, 72.dp).clip(VynoxShapes.Small).background(colors.surface),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(entry.video.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                downloadStatus(entry),
                style = MaterialTheme.typography.bodySmall,
                color = if (entry.state == DownloadState.FAILED) colors.error else colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.state != DownloadState.COMPLETED && entry.state != DownloadState.FAILED) {
                LinearProgressIndicator(
                    progress = { entry.progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.accent,
                    trackColor = colors.surface,
                    drawStopIndicator = {},
                )
            }
        }
        when (entry.state) {
            DownloadState.QUEUED, DownloadState.RUNNING ->
                GlassIconButton(onPause, painterResource(R.drawable.ic_pause), stringResource(R.string.download_pause), glass = false)
            DownloadState.PAUSED -> GlassIconButton(onResume, painterResource(R.drawable.ic_play), stringResource(R.string.download_resume), glass = false)
            DownloadState.FAILED -> GlassIconButton(onResume, painterResource(R.drawable.ic_replay), stringResource(R.string.action_retry), glass = false)
            DownloadState.COMPLETED -> Unit
        }
    }
}

/** Stan pobrania jednym wierszem: jakość i rozmiar pobranego albo postęp. */
@Composable
internal fun downloadStatus(entry: DownloadEntity): String {
    val percent = (entry.progress * 100).toInt()
    return when (entry.state) {
        DownloadState.COMPLETED -> listOf(qualityLabel(entry.height), fileSize(entry.totalBytes)).joinToString(" · ")
        DownloadState.RUNNING -> stringResource(R.string.download_progress, percent, fileSize(entry.doneBytes), fileSize(entry.totalBytes))
        DownloadState.QUEUED -> stringResource(R.string.download_state_queued)
        DownloadState.PAUSED -> stringResource(R.string.download_state_paused) + " · " + stringResource(R.string.percent_value, percent)
        DownloadState.FAILED -> stringResource(R.string.download_state_failed)
    }
}

@Composable
internal fun qualityLabel(height: Int?): String =
    height?.let { stringResource(R.string.quality_value, it) } ?: stringResource(R.string.player_audio_only)

@Composable
internal fun fileSize(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 360)
@Composable
private fun DownloadsScreenPreview() {
    VynoxTheme {
        CompositionLocalProvider(LocalSnackbarHostState provides SnackbarHostState()) {
            fun entry(id: String, state: DownloadState, done: Long) = DownloadEntity(
                video = placeholderVideo(id).copy(title = "Never Gonna Give You Up").toColumns(),
                state = state,
                height = 1080,
                videoItag = 137,
                audioItag = 251,
                videoBytes = 120_000_000,
                audioBytes = 4_000_000,
                videoDone = done,
                addedAt = 0,
            )
            val items = listOf(entry("a", DownloadState.RUNNING, 50_000_000), entry("b", DownloadState.PAUSED, 9_000_000), entry("c", DownloadState.COMPLETED, 120_000_000))
            DownloadsScreen(DownloadsUiState(false, items.map { DownloadItem(it, null) }, 179_000_000), PaddingValues(vertical = 16.dp), {}, {}, {}, {}, {})
        }
    }
}
