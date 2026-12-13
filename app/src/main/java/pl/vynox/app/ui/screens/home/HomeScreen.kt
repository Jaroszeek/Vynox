package pl.vynox.app.ui.screens.home

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.vynox.app.R
import pl.vynox.app.domain.model.HomeCategory
import pl.vynox.app.ui.components.LoadMoreEffect
import pl.vynox.app.ui.components.LocalWindowLayout
import pl.vynox.app.ui.components.RefreshableList
import pl.vynox.app.ui.components.videoFeed
import pl.vynox.app.ui.glass.GlassChip
import pl.vynox.app.ui.theme.VynoxTheme

@Composable
fun HomeRoute(contentPadding: PaddingValues) {
    val viewModel: HomeViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(state, contentPadding, viewModel::select, viewModel::refresh, viewModel::loadMore)
}

/** Ekran główny: chipsy kategorii i karty filmów, przewijane bez końca i odświeżane przeciągnięciem. */
@Composable
fun HomeScreen(
    state: HomeUiState,
    contentPadding: PaddingValues,
    onSelect: (HomeCategory) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val columns = LocalWindowLayout.current.cardColumns
    RefreshableList(state.feed.refreshing, onRefresh, contentPadding, modifier) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "chips") { CategoryChips(state.categories, state.selected, onSelect) }
            videoFeed(state.feed, onRetry = onRefresh, onLoadMore = onLoadMore, emptyText = R.string.home_empty, shelves = state.shelves, columns = columns)
        }
    }
    LoadMoreEffect(listState, onLoadMore)
}

@Composable
private fun CategoryChips(categories: List<HomeCategory>, selected: HomeCategory, onSelect: (HomeCategory) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(categories) { category ->
            GlassChip(stringResource(category.labelRes()), selected = category == selected, onClick = { onSelect(category) })
        }
    }
}

@StringRes
private fun HomeCategory.labelRes(): Int = when (this) {
    HomeCategory.FOR_YOU -> R.string.home_for_you
    HomeCategory.LIVE -> R.string.home_live
    HomeCategory.MUSIC -> R.string.home_music
    HomeCategory.GAMING -> R.string.home_gaming
    HomeCategory.PODCASTS -> R.string.home_podcasts
    HomeCategory.MOVIES -> R.string.home_movies
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 640)
@Composable
private fun HomeScreenPreview() {
    VynoxTheme { HomeScreen(HomeUiState(), PaddingValues(vertical = 16.dp), {}, {}, {}) }
}
