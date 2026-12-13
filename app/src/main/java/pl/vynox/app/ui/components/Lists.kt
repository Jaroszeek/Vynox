package pl.vynox.app.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.YouTubeItem
import pl.vynox.app.domain.model.key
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
 * [shelves]: półki Shorts po tylu kartach, ile wynosi klucz. [columns]: kolumny siatki kart (na telefonie jedna).
 */
fun LazyListScope.videoFeed(
    feed: PagedState<Video>,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    @StringRes emptyText: Int,
    shelves: Map<Int, List<Video>> = emptyMap(),
    columns: Int = 1,
) {
    when {
        feed.loading -> cardSkeletons(3, columns)
        feed.error != null -> item { ErrorMessage(feed.error, onRetry) }
        feed.items.isEmpty() -> item { ScreenMessage(stringResource(emptyText)) }
        else -> {
            var start = 0
            for ((position, shorts) in shelves.toSortedMap()) {
                if (position > feed.items.size) break
                // W siatce półka staje pod pełnym wierszem kart
                val end = minOf((position + columns - 1) / columns * columns, feed.items.size)
                itemCards(feed.items.subList(start, end), columns)
                item(key = "shorts$position") { ShortsShelf(shorts) }
                start = end
            }
            itemCards(feed.items.subList(start, feed.items.size), columns)
            if (!feed.endReached) item { LoadMoreFooter(feed.loadingMore, feed.moreFailed, onLoadMore) }
        }
    }
}

/**
 * Elementy z YouTube jako karty. Przy kilku kolumnach kolejne filmy stoją obok siebie,
 * a kanały i playlisty zajmują cały wiersz.
 */
fun LazyListScope.itemCards(items: List<YouTubeItem>, columns: Int) {
    if (columns == 1) {
        items(items, key = { it.key }) { YouTubeItemCard(it, if (it is Video) Modifier.padding(horizontal = CardMargin) else Modifier) }
    } else {
        items(items.cardRows(columns), key = { it.first().key }) { row ->
            if (row.first() is Video) CardRow(row, columns) { item, modifier -> YouTubeItemCard(item, modifier) } else YouTubeItemCard(row.first())
        }
    }
}

/** Szkielety kart: [count] jedna pod drugą, a w siatce dwa pełne wiersze. */
fun LazyListScope.cardSkeletons(count: Int, columns: Int) {
    if (columns == 1) {
        items(count) { VideoCardSkeleton(Modifier.padding(horizontal = CardMargin)) }
    } else {
        items(2) { CardRow(List(columns) { it }, columns) { _, modifier -> VideoCardSkeleton(modifier) } }
    }
}

/**
 * Wiersz siatki kart: karty mają wysokość najwyższej z nich, a ostatni, niepełny wiersz zostawia
 * puste miejsca, żeby karty nie zmieniały szerokości.
 */
@Composable
fun <T> CardRow(items: List<T>, columns: Int, modifier: Modifier = Modifier, card: @Composable (T, Modifier) -> Unit) {
    Row(modifier.padding(horizontal = CardMargin).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(CardGap)) {
        items.forEach { card(it, Modifier.weight(1f).fillMaxHeight()) }
        repeat(columns - items.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** Dzieli listę na wiersze siatki: kolejne filmy po [columns], każdy inny element osobno. */
internal fun List<YouTubeItem>.cardRows(columns: Int): List<List<YouTubeItem>> {
    val rows = mutableListOf<MutableList<YouTubeItem>>()
    for (item in this) {
        val last = rows.lastOrNull()
        if (item is Video && last != null && last.first() is Video && last.size < columns) last += item else rows += mutableListOf(item)
    }
    return rows
}
