package pl.vynox.app.ui.screens.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import pl.vynox.app.R
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.MusicShelf
import pl.vynox.app.domain.model.PlaylistSummary
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.key
import pl.vynox.app.player.placeholderVideo
import pl.vynox.app.ui.components.ErrorMessage
import pl.vynox.app.ui.components.LocalContentActions
import pl.vynox.app.ui.components.PagedState
import pl.vynox.app.ui.components.RefreshableList
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.ShelfItemGap
import pl.vynox.app.ui.components.ShelfPadding
import pl.vynox.app.ui.components.ShelfTextGap
import pl.vynox.app.ui.components.VideoTile
import pl.vynox.app.ui.glass.GlassSkeleton
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

// Okładki albumów i playlist są kwadratowe, więc ich kafle są węższe od kafli filmów
private val CoverWidth = 160.dp
private val SkeletonHeight = 220.dp

@Composable
fun MusicScreenRoute(contentPadding: PaddingValues) {
    val viewModel: MusicViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    MusicScreen(state, contentPadding, onRefresh = viewModel::refresh, onRetry = viewModel::retry)
}

/** Dział Muzyka: półki z YouTube Music (przeboje, nowości, polecane playlisty) jedna pod drugą; każdą przewija się w bok. */
@Composable
fun MusicScreen(
    state: PagedState<MusicShelf>,
    contentPadding: PaddingValues,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    RefreshableList(state.refreshing, onRefresh, contentPadding, modifier) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(24.dp)) {
            when {
                state.loading -> items(3) { GlassSkeleton(Modifier.padding(ShelfPadding).fillMaxWidth().height(SkeletonHeight), VynoxShapes.Card) }
                state.error != null -> item { ErrorMessage(state.error, onRetry) }
                state.items.isEmpty() -> item { ScreenMessage(stringResource(R.string.channel_empty_tab)) }
                else -> items(state.items, key = { it.title }) { Shelf(it) }
            }
        }
    }
}

@Composable
private fun Shelf(shelf: MusicShelf) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(shelf.title, Modifier.padding(ShelfPadding), style = MaterialTheme.typography.titleLarge)
        LazyRow(contentPadding = ShelfPadding, horizontalArrangement = Arrangement.spacedBy(ShelfItemGap)) {
            items(shelf.items, key = { it.key }) { item ->
                when (item) {
                    is Video -> VideoTile(item)
                    is PlaylistSummary -> PlaylistTile(item)
                    // Wykonawców półki nie zawierają: parser zostawia tylko to, co da się odtworzyć
                    is ChannelSummary -> Unit
                }
            }
        }
    }
}

/** Kafel albumu albo playlisty: kwadratowa okładka, a pod nią tytuł i opis od YouTube Music („Album • wykonawca”). */
@Composable
private fun PlaylistTile(playlist: PlaylistSummary, modifier: Modifier = Modifier) {
    val actions = LocalContentActions.current
    Column(
        modifier.width(CoverWidth).clip(VynoxShapes.Small).clickable { actions.openPlaylist(playlist.id) },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AsyncImage(
            model = playlist.thumbnailUrl,
            contentDescription = null,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(VynoxShapes.Small).background(VynoxTheme.colors.surface),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(ShelfTextGap)) {
            Text(playlist.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
            playlist.uploaderName?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 700)
@Composable
private fun MusicScreenPreview() {
    val name = stringResource(R.string.app_name)
    val songs = (1..3).map { placeholderVideo("v$it").copy(title = name, channelName = name) }
    val albums = (1..3).map { PlaylistSummary("p$it", name, name, thumbnailUrl = null, videoCount = null) }
    VynoxTheme {
        MusicScreen(
            state = PagedState(listOf(MusicShelf(stringResource(R.string.nav_music), albums), MusicShelf(name, songs)), loading = false),
            contentPadding = PaddingValues(vertical = 16.dp),
            onRefresh = {},
            onRetry = {},
        )
    }
}
