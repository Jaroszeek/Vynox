package pl.vynox.app.ui.screens.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import pl.vynox.app.R
import pl.vynox.app.domain.model.PlaylistSummary
import pl.vynox.app.ui.components.ErrorMessage
import pl.vynox.app.ui.components.LoadMoreEffect
import pl.vynox.app.ui.components.LoadMoreFooter
import pl.vynox.app.ui.components.LocalContentActions
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.VideoRow
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassSkeleton
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

@Composable
fun PlaylistScreenRoute(playlistId: String, contentPadding: PaddingValues) {
    val viewModel = hiltViewModel<PlaylistViewModel, PlaylistViewModel.Factory>(creationCallback = { it.create(playlistId) })
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PlaylistScreen(state, contentPadding, viewModel::retry, viewModel::loadMore)
}

/** Playlista: nagłówek, „Odtwórz wszystko”, „Losowo” i lista filmów (dotknięcie gra playlistę od niego). */
@Composable
fun PlaylistScreen(
    state: PlaylistUiState,
    contentPadding: PaddingValues,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val actions = LocalContentActions.current
    val listState = rememberLazyListState()
    val videos = state.videos
    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item(key = "header") {
            val summary = state.summary
            when {
                summary != null -> PlaylistHeader(
                    summary = summary,
                    onPlayAll = { actions.playList(videos.items, 0) },
                    onShuffle = { actions.playList(videos.items.shuffled(), 0) },
                    canPlay = videos.items.isNotEmpty(),
                )
                videos.error == null -> HeaderSkeleton()
            }
        }
        when {
            videos.loading -> Unit
            videos.error != null -> item { ErrorMessage(videos.error, onRetry) }
            videos.items.isEmpty() -> item { ScreenMessage(stringResource(R.string.playlist_empty)) }
            else -> {
                itemsIndexed(videos.items, key = { _, video -> video.id }) { index, video ->
                    VideoRow(video, onClick = { actions.playList(videos.items, index) })
                }
                if (!videos.endReached) item { LoadMoreFooter(videos.loadingMore, videos.moreFailed, onLoadMore) }
            }
        }
    }
    LoadMoreEffect(listState, onLoadMore)
}

@Composable
private fun PlaylistHeader(summary: PlaylistSummary, onPlayAll: () -> Unit, onShuffle: () -> Unit, canPlay: Boolean) {
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AsyncImage(
            summary.thumbnailUrl,
            contentDescription = null,
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(VynoxShapes.Card).background(VynoxTheme.colors.surface),
            contentScale = ContentScale.Crop,
        )
        Text(summary.title, style = MaterialTheme.typography.headlineSmall)
        val details = listOfNotNull(
            summary.uploaderName,
            summary.videoCount?.let { pluralStringResource(R.plurals.video_count, it.toInt(), it.toInt()) },
        ).joinToString(" • ")
        Text(details, style = MaterialTheme.typography.bodyMedium, color = VynoxTheme.colors.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton(onClick = onPlayAll, enabled = canPlay, prominent = true, modifier = Modifier.weight(1f)) {
                Icon(painterResource(R.drawable.ic_play), contentDescription = null)
                Text(stringResource(R.string.playlist_play_all))
            }
            GlassButton(onClick = onShuffle, enabled = canPlay, modifier = Modifier.weight(1f)) {
                Icon(painterResource(R.drawable.ic_shuffle), contentDescription = null)
                Text(stringResource(R.string.playlist_shuffle))
            }
        }
    }
}

@Composable
private fun HeaderSkeleton() {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassSkeleton(Modifier.fillMaxWidth().aspectRatio(16f / 9f), VynoxShapes.Card)
        GlassSkeleton(Modifier.fillMaxWidth(0.7f).height(24.dp))
        GlassSkeleton(Modifier.fillMaxWidth(0.4f).height(14.dp))
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 560)
@Composable
private fun PlaylistScreenPreview() {
    VynoxTheme {
        val summary = PlaylistSummary("PL1", "Lofi Girl - Radios", "Lofi Girl", null, 24)
        PlaylistScreen(PlaylistUiState(summary), PaddingValues(vertical = 16.dp), {}, {})
    }
}
