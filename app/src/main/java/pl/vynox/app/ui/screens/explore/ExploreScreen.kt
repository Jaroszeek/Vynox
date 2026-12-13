package pl.vynox.app.ui.screens.explore

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import pl.vynox.app.R
import pl.vynox.app.domain.model.ExploreShelf
import pl.vynox.app.domain.model.Video
import pl.vynox.app.player.placeholderVideo
import pl.vynox.app.ui.components.LocalContentActions
import pl.vynox.app.ui.components.PagedState
import pl.vynox.app.ui.components.RefreshableList
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.VideoMenuButton
import pl.vynox.app.ui.components.VideoThumbnail
import pl.vynox.app.ui.components.messageRes
import pl.vynox.app.ui.components.videoMeta
import pl.vynox.app.ui.glass.GlassSkeleton
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

// Półka z jednym rzędem: kafle z dużą miniaturą; kolejny kafel wystaje zza krawędzi, żeby było widać, że jest dalej
private val TileWidth = 240.dp

// Półka z kilkoma rzędami: wiersze z miniaturą po lewej, przewijane kolumnami. Kolumna jest o tyle węższa
// od ekranu, żeby zza krawędzi wystawała następna, ale na szerokim ekranie nie rośnie bez końca.
private val CellPeek = 56.dp
private val MaxCellWidth = 360.dp
private val CellThumbnailWidth = 136.dp
private val CellThumbnailHeight = CellThumbnailWidth * 9 / 16
private val ItemGap = 12.dp
private val TextGap = 2.dp
private val SidePadding = PaddingValues(horizontal = 16.dp)

// Kolejna strona półki doczytuje się, gdy do jej końca zostało tyle filmów
private const val LOAD_MORE_REMAINING = 4

class ExploreActions(
    val onShow: (ExploreShelf) -> Unit,
    val onRefresh: () -> Unit,
    val onRetry: (ExploreShelf) -> Unit,
    val onLoadMore: (ExploreShelf) -> Unit,
)

@Composable
fun ExploreScreenRoute(contentPadding: PaddingValues) {
    val viewModel: ExploreViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ExploreScreen(state, contentPadding, ExploreActions(viewModel::show, viewModel::refresh, viewModel::retry, viewModel::loadMore))
}

/** „Odkryj”: półki ze świeżymi, nieobejrzanymi filmami jedna pod drugą; każdą przewija się w bok. */
@Composable
fun ExploreScreen(state: ExploreUiState, contentPadding: PaddingValues, actions: ExploreActions, modifier: Modifier = Modifier) {
    RefreshableList(state.refreshing, actions.onRefresh, contentPadding, modifier) {
        BoxWithConstraints {
            val cellWidth = (maxWidth - CellPeek).coerceAtMost(MaxCellWidth)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(24.dp)) {
                if (state.shelves.isEmpty()) item { ScreenMessage(stringResource(R.string.explore_empty)) }
                items(state.shelves, key = { it.shelf }) { shelf ->
                    // Półka zaczyna się ładować dopiero, gdy pojawia się na ekranie
                    LaunchedEffect(shelf.shelf) { actions.onShow(shelf.shelf) }
                    Shelf(shelf, cellWidth, onRetry = { actions.onRetry(shelf.shelf) }, onLoadMore = { actions.onLoadMore(shelf.shelf) })
                }
            }
        }
    }
}

@Composable
private fun Shelf(state: ExploreShelfState, cellWidth: Dp, onRetry: () -> Unit, onLoadMore: () -> Unit) {
    val feed = state.feed
    val rows = state.shelf.rows
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(state.shelf.titleRes()), Modifier.padding(SidePadding), style = MaterialTheme.typography.titleLarge)
        when {
            feed.loading -> ShelfSkeleton(rows, cellWidth)
            feed.error != null -> Row(Modifier.fillMaxWidth().padding(SidePadding), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(feed.error.messageRes()),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = VynoxTheme.colors.textSecondary,
                )
                TextButton(onClick = onRetry) {
                    Text(stringResource(R.string.action_retry), color = VynoxTheme.colors.accent, style = MaterialTheme.typography.labelLarge)
                }
            }
            rows == 1 -> TileRow(feed.items, onLoadMore)
            else -> CellGrid(feed.items, rows, cellWidth, onLoadMore)
        }
    }
}

@Composable
private fun TileRow(videos: List<Video>, onLoadMore: () -> Unit) {
    val listState = rememberLazyListState()
    LazyRow(state = listState, contentPadding = SidePadding, horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
        items(videos, key = { it.id }) { VideoTile(it) }
    }
    LoadMoreNearEnd({ listState.layoutInfo.run { (visibleItemsInfo.lastOrNull()?.index ?: -1) to totalItemsCount } }, onLoadMore)
}

@Composable
private fun CellGrid(videos: List<Video>, rows: Int, cellWidth: Dp, onLoadMore: () -> Unit) {
    val gridState = rememberLazyGridState()
    val cellHeight = cellHeight()
    LazyHorizontalGrid(
        rows = GridCells.Fixed(rows),
        modifier = Modifier.fillMaxWidth().height(cellHeight * rows + ItemGap * (rows - 1)),
        state = gridState,
        contentPadding = SidePadding,
        horizontalArrangement = Arrangement.spacedBy(ItemGap),
        verticalArrangement = Arrangement.spacedBy(ItemGap),
    ) {
        items(videos, key = { it.id }) { VideoCell(it, Modifier.width(cellWidth)) }
    }
    LoadMoreNearEnd({ gridState.layoutInfo.run { (visibleItemsInfo.lastOrNull()?.index ?: -1) to totalItemsCount } }, onLoadMore)
}

/** Wysokość wiersza siatki: miniatura albo cztery linie tekstu, gdy system powiększa czcionkę. */
@Composable
private fun cellHeight(): Dp {
    val typography = MaterialTheme.typography
    val text = with(LocalDensity.current) { (typography.titleSmall.lineHeight * 2).toDp() + (typography.bodySmall.lineHeight * 2).toDp() }
    return maxOf(CellThumbnailHeight, text + TextGap * 2)
}

/** Doczytuje kolejną stronę półki pod koniec przewijania w bok; [position] to (ostatni widoczny, wszystkich). */
@Composable
private fun LoadMoreNearEnd(position: () -> Pair<Int, Int>, onLoadMore: () -> Unit) {
    val loadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(Unit) {
        snapshotFlow(position)
            .distinctUntilChanged()
            .filter { (last, total) -> total > 0 && last >= total - LOAD_MORE_REMAINING }
            .collect { loadMore() }
    }
}

/** Kafel z dużą miniaturą, a pod nią tytuł, kanał i „wyświetlenia • kiedy”. */
@Composable
private fun VideoTile(video: Video, modifier: Modifier = Modifier) {
    val actions = LocalContentActions.current
    Column(modifier.width(TileWidth).clip(VynoxShapes.Small).clickable { actions.openVideo(video) }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VideoThumbnail(video, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(VynoxShapes.Small))
        Row {
            VideoText(video, Modifier.weight(1f).padding(start = 4.dp), reserveTitleLines = true)
            VideoMenuButton(video)
        }
    }
}

/** Wiersz do siatki o kilku rzędach: miniatura po lewej, tekst po prawej. */
@Composable
private fun VideoCell(video: Video, modifier: Modifier = Modifier) {
    val actions = LocalContentActions.current
    Row(modifier.clip(VynoxShapes.Small).clickable { actions.openVideo(video) }) {
        VideoThumbnail(video, Modifier.width(CellThumbnailWidth).height(CellThumbnailHeight).clip(VynoxShapes.Small))
        VideoText(video, Modifier.weight(1f).padding(start = ItemGap))
        VideoMenuButton(video)
    }
}

/** [reserveTitleLines]: tytuł zawsze zajmuje dwie linie, żeby kafle w rzędzie miały równą wysokość. */
@Composable
private fun VideoText(video: Video, modifier: Modifier = Modifier, reserveTitleLines: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(TextGap)) {
        Text(
            video.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            minLines = if (reserveTitleLines) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
        // Kanał osobno: w wąskiej kolumnie jedna linia nie mieści kanału, wyświetleń i daty
        listOfNotNull(video.channelName, videoMeta(video, withChannel = false).ifEmpty { null }).forEach { line ->
            Text(line, style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ShelfSkeleton(rows: Int, cellWidth: Dp) {
    Row(Modifier.padding(SidePadding), horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
        repeat(2) {
            Column(verticalArrangement = Arrangement.spacedBy(ItemGap)) {
                if (rows == 1) {
                    GlassSkeleton(Modifier.width(TileWidth).aspectRatio(16f / 9f))
                } else {
                    val height = cellHeight()
                    repeat(rows) { GlassSkeleton(Modifier.width(cellWidth).height(height)) }
                }
            }
        }
    }
}

@StringRes
private fun ExploreShelf.titleRes(): Int = when (this) {
    ExploreShelf.FOR_YOU -> R.string.explore_for_you
    ExploreShelf.YOUTUBE -> R.string.explore_youtube
    ExploreShelf.NEW -> R.string.explore_new
    ExploreShelf.BREAKOUT -> R.string.explore_breakout
    ExploreShelf.TRAVEL -> R.string.explore_travel
    ExploreShelf.SPACE -> R.string.explore_space
    ExploreShelf.SCIENCE -> R.string.explore_science
    ExploreShelf.TECH -> R.string.explore_tech
    ExploreShelf.HISTORY -> R.string.explore_history
    ExploreShelf.STORIES -> R.string.explore_stories
    ExploreShelf.OUTDOORS -> R.string.explore_outdoors
    ExploreShelf.CARS -> R.string.explore_cars
    ExploreShelf.FOOD -> R.string.explore_food
    ExploreShelf.BUILDS -> R.string.explore_builds
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 900)
@Composable
private fun ExploreScreenPreview() {
    val videos = (1..6).map { placeholderVideo("v$it").copy(title = stringResource(R.string.subtitle_preview_text), channelName = "Vynox") }
    val loaded = PagedState(videos, loading = false)
    VynoxTheme {
        ExploreScreen(
            state = ExploreUiState(
                listOf(
                    ExploreShelfState(ExploreShelf.FOR_YOU, loaded),
                    ExploreShelfState(ExploreShelf.TRAVEL, loaded),
                    ExploreShelfState(ExploreShelf.SPACE),
                ),
            ),
            contentPadding = PaddingValues(vertical = 16.dp),
            actions = ExploreActions({}, {}, {}, {}),
        )
    }
}
