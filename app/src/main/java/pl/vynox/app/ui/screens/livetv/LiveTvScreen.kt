package pl.vynox.app.ui.screens.livetv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import pl.vynox.app.R
import pl.vynox.app.domain.link.LinkMatch
import pl.vynox.app.domain.link.YouTubeLinkParser
import pl.vynox.app.domain.model.LiveCategory
import pl.vynox.app.domain.model.LiveChannel
import pl.vynox.app.domain.model.LiveFollow
import pl.vynox.app.domain.model.LiveResults
import pl.vynox.app.domain.model.toVideo
import pl.vynox.app.ui.components.CardMargin
import pl.vynox.app.ui.components.CardRow
import pl.vynox.app.ui.components.ErrorMessage
import pl.vynox.app.ui.components.LiveFollowButton
import pl.vynox.app.ui.components.LocalContentActions
import pl.vynox.app.ui.components.LocalWindowLayout
import pl.vynox.app.ui.components.RefreshableList
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.VideoThumbnail
import pl.vynox.app.ui.components.cardSkeletons
import pl.vynox.app.ui.components.countLabel
import pl.vynox.app.ui.glass.GlassCard
import pl.vynox.app.ui.glass.GlassChip
import pl.vynox.app.ui.glass.GlassSurface
import pl.vynox.app.ui.screens.search.SearchField
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

// Okładki kategorii są pionowe i wąskie, więc w wierszu mieści się ich więcej niż kart
private const val PHONE_CATEGORY_COLUMNS = 3
private const val CATEGORY_COLUMNS_PER_CARD = 2

/** Akcje ekranu LiveTV. */
class LiveTvCallbacks(
    val onTab: (LiveTab) -> Unit,
    val onQueryChange: (String) -> Unit,
    val onSearch: (String) -> Unit,
    val onOpenCategory: (LiveCategory) -> Unit,
    val onRefresh: () -> Unit,
    val onRetry: () -> Unit,
)

/** Dział LiveTV; z [categoryId] same transmisje tej kategorii pod nagłówkiem [categoryName]. */
@Composable
fun LiveTvScreenRoute(
    contentPadding: PaddingValues,
    onOpenCategory: (LiveCategory) -> Unit,
    onOpenLink: (LinkMatch) -> Unit,
    watchExpanded: Boolean,
    categoryId: String? = null,
    categoryName: String? = null,
) {
    val viewModel: LiveTvViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { viewModel.open(categoryId) }
    // „Wstecz” najpierw zwija odtwarzacz, potem wychodzi z wyników wyszukiwania
    BackHandler(state.submitted != null && !watchExpanded) { viewModel.onQueryChange("") }
    LiveTvScreen(
        state = state,
        categoryName = categoryName,
        contentPadding = contentPadding,
        callbacks = LiveTvCallbacks(
            onTab = viewModel::selectTab,
            onQueryChange = viewModel::onQueryChange,
            onSearch = { text ->
                focusManager.clearFocus()
                YouTubeLinkParser.find(text)?.let(onOpenLink) ?: viewModel.search(text)
            },
            onOpenCategory = onOpenCategory,
            onRefresh = viewModel::refresh,
            onRetry = viewModel::retry,
        ),
    )
}

@Composable
fun LiveTvScreen(
    state: LiveTvUiState,
    categoryName: String?,
    contentPadding: PaddingValues,
    callbacks: LiveTvCallbacks,
    modifier: Modifier = Modifier,
) {
    val columns = LocalWindowLayout.current.cardColumns
    RefreshableList(state.refreshing, callbacks.onRefresh, contentPadding, modifier) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (categoryName != null) {
                item(key = "title") { Text(categoryName, Modifier.padding(horizontal = CardMargin), style = MaterialTheme.typography.headlineSmall) }
            } else {
                item(key = "search") { LiveSearchBox(state.query, callbacks) }
                if (state.submitted == null) item(key = "tabs") { TabChips(state.tab, callbacks.onTab) }
            }
            when {
                state.loading -> cardSkeletons(3, columns)
                state.error != null -> item { ErrorMessage(state.error, callbacks.onRetry) }
                state.results == LiveResults() -> item {
                    val message = when {
                        state.submitted != null -> R.string.search_no_results
                        state.nothingFollowed && state.tab == LiveTab.FOLLOWED -> R.string.live_follow_empty
                        else -> R.string.live_empty
                    }
                    ScreenMessage(stringResource(message), icon = R.drawable.ic_live)
                }
                else -> results(state.results, columns, callbacks.onOpenCategory)
            }
        }
    }
}

/** Nadające kanały w kartach, pod nimi te, które teraz nie nadają, a na końcu kategorie. */
private fun LazyListScope.results(results: LiveResults, columns: Int, onOpenCategory: (LiveCategory) -> Unit) {
    val (online, offline) = results.channels.partition { it.isLive }
    items(online.chunked(columns), key = { "l" + it.first().login }) { row -> CardRow(row, columns) { channel, modifier -> StreamCard(channel, modifier) } }
    items(offline, key = { "o" + it.login }) { OfflineRow(it) }
    if (results.categories.isEmpty()) return
    if (results.channels.isNotEmpty()) {
        item(key = "categories") {
            Text(stringResource(R.string.live_tab_categories), Modifier.padding(horizontal = CardMargin), style = MaterialTheme.typography.titleLarge)
        }
    }
    val perRow = if (columns == 1) PHONE_CATEGORY_COLUMNS else columns * CATEGORY_COLUMNS_PER_CARD
    items(results.categories.chunked(perRow), key = { "c" + it.first().id }) { row ->
        CardRow(row, perRow) { category, modifier -> CategoryTile(category, { onOpenCategory(category) }, modifier) }
    }
}

@Composable
private fun LiveSearchBox(query: String, callbacks: LiveTvCallbacks) {
    GlassSurface(Modifier.padding(horizontal = CardMargin).fillMaxWidth().height(48.dp), shape = VynoxShapes.Pill) {
        Row(
            Modifier.fillMaxSize().padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(painterResource(R.drawable.ic_search), contentDescription = null, Modifier.size(20.dp), tint = VynoxTheme.colors.textSecondary)
            SearchField(query, callbacks.onQueryChange, callbacks.onSearch, autoFocus = false, hint = R.string.live_search_hint)
        }
    }
}

@Composable
private fun TabChips(selected: LiveTab, onTab: (LiveTab) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = CardMargin), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(LiveTab.entries) { tab ->
            val label = when (tab) {
                LiveTab.LIVE -> R.string.live_tab_live
                LiveTab.LOCAL -> R.string.live_tab_local
                LiveTab.CATEGORIES -> R.string.live_tab_categories
                LiveTab.FOLLOWED -> R.string.live_tab_followed
            }
            GlassChip(stringResource(label), selected = tab == selected, onClick = { onTab(tab) })
        }
    }
}

@Composable
private fun StreamCard(channel: LiveChannel, modifier: Modifier = Modifier) {
    val actions = LocalContentActions.current
    val video = channel.toVideo()
    GlassCard(modifier, onClick = { actions.openVideo(video) }) {
        VideoThumbnail(video, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ChannelAvatar(channel.avatarUrl)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(video.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val viewers = channel.viewerCount?.let { countLabel(R.plurals.watching_count, it) }
                listOf(listOfNotNull(channel.name, viewers).joinToString(" • "), channel.category).forEach { line ->
                    if (line != null) {
                        Text(line, style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineRow(channel: LiveChannel) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = CardMargin),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ChannelAvatar(channel.avatarUrl)
        Column(Modifier.weight(1f)) {
            Text(channel.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.live_offline), style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary)
        }
        LiveFollowButton(LiveFollow(channel.login, channel.name, channel.avatarUrl))
    }
}

@Composable
private fun ChannelAvatar(url: String?) {
    AsyncImage(url, contentDescription = null, Modifier.size(36.dp).clip(VynoxShapes.Pill).background(VynoxTheme.colors.surface))
}

@Composable
private fun CategoryTile(category: LiveCategory, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clip(VynoxShapes.Small).clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AsyncImage(
            category.boxArtUrl,
            contentDescription = null,
            Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(VynoxShapes.Small).background(VynoxTheme.colors.surface),
            contentScale = ContentScale.Crop,
        )
        Text(category.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        category.viewerCount?.let {
            Text(countLabel(R.plurals.watching_count, it), style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary)
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 800)
@Composable
private fun LiveTvScreenPreview() {
    val name = stringResource(R.string.app_name)
    val channel = LiveChannel("vynox", name, null, isLive = true, title = name, viewerCount = 12_400, startedAt = null, category = name, thumbnailUrl = null)
    VynoxTheme {
        LiveTvScreen(
            state = LiveTvUiState(
                loading = false,
                results = LiveResults(listOf(channel, channel.copy(login = "offline", isLive = false)), (1..3).map { LiveCategory("$it", name, 1_000, null) }),
            ),
            categoryName = null,
            contentPadding = PaddingValues(vertical = 16.dp),
            callbacks = LiveTvCallbacks({}, {}, {}, {}, {}, {}),
        )
    }
}
