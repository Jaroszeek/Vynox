package pl.vynox.app.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import pl.vynox.app.domain.model.Video
import pl.vynox.app.ui.theme.VynoxTheme

/** Lista z odświeżaniem przeciągnięciem; wskaźnik pojawia się pod górnym paskiem, a nie pod nim schowany. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshableList(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val pullState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
        state = pullState,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullState,
                isRefreshing = refreshing,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = contentPadding.calculateTopPadding()),
                containerColor = VynoxTheme.colors.surface,
                color = VynoxTheme.colors.accent,
            )
        },
    ) { content() }
}

/**
 * Filmy ze stronicowanej listy: szkielety, błąd, pusto, karty i stopka kolejnej strony.
 * [shelves]: półki Shorts po tylu kartach, ile wynosi klucz.
 */
fun LazyListScope.videoFeed(
    feed: PagedState<Video>,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    @StringRes emptyText: Int,
    shelves: Map<Int, List<Video>> = emptyMap(),
) {
    val cardModifier = Modifier.padding(horizontal = 16.dp)
    when {
        feed.loading -> items(3) { VideoCardSkeleton(cardModifier) }
        feed.error != null -> item { ErrorMessage(feed.error, onRetry) }
        feed.items.isEmpty() -> item { ScreenMessage(stringResource(emptyText)) }
        else -> {
            var start = 0
            for ((position, shorts) in shelves.toSortedMap()) {
                if (position > feed.items.size) break
                items(feed.items.subList(start, position), key = { it.id }) { VideoCard(it, cardModifier) }
                item(key = "shorts$position") { ShortsShelf(shorts) }
                start = position
            }
            items(feed.items.subList(start, feed.items.size), key = { it.id }) { VideoCard(it, cardModifier) }
            if (!feed.endReached) item { LoadMoreFooter(feed.loadingMore, feed.moreFailed, onLoadMore) }
        }
    }
}
