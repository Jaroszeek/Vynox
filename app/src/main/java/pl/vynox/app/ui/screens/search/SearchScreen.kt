package pl.vynox.app.ui.screens.search

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.vynox.app.R
import pl.vynox.app.domain.link.LinkMatch
import pl.vynox.app.domain.link.YouTubeLinkParser
import pl.vynox.app.domain.model.SearchFilter
import pl.vynox.app.domain.model.Video
import pl.vynox.app.ui.components.ErrorMessage
import pl.vynox.app.ui.components.LoadMoreEffect
import pl.vynox.app.ui.components.LoadMoreFooter
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.VideoCardSkeleton
import pl.vynox.app.ui.components.YouTubeItemCard
import pl.vynox.app.ui.glass.GlassChip
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.glass.GlassSurface
import pl.vynox.app.ui.theme.DenseGlass
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/**
 * Wyszukiwarka. Wklejony link YouTube od razu otwiera film, playlistę albo kanał (wklejenie
 * rozpoznajemy po tym, że przybyło naraz więcej niż jeden znak); wpisany ręcznie otwiera „Szukaj”.
 */
private val FieldHeight = 52.dp

@Composable
fun SearchScreenRoute(
    initialQuery: String,
    contentPadding: PaddingValues,
    onOpenLink: (LinkMatch) -> Unit,
    headerHidden: () -> Float,
    onShowHeader: () -> Unit,
) {
    val viewModel: SearchViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    var initialHandled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialHandled && initialQuery.isNotBlank()) viewModel.submit(initialQuery)
        initialHandled = true
    }
    val openLink = { match: LinkMatch ->
        keyboard?.hide()
        onOpenLink(match)
    }
    SearchScreen(
        state = state,
        contentPadding = contentPadding,
        onQueryChange = { text ->
            val pasted = text.length - state.query.length > 1
            val link = YouTubeLinkParser.find(text)
            if (pasted && link != null) openLink(link) else viewModel.onQueryChange(text)
        },
        onSubmit = { text ->
            keyboard?.hide()
            YouTubeLinkParser.find(text)?.let(openLink) ?: viewModel.submit(text)
        },
        onFilter = viewModel::setFilter,
        onDeleteHistory = viewModel::deleteFromHistory,
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore,
        headerHidden = headerHidden,
        onShowHeader = onShowHeader,
    )
}

@Composable
fun SearchScreen(
    state: SearchUiState,
    contentPadding: PaddingValues,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onFilter: (SearchFilter) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    headerHidden: () -> Float = { 0f },
    onShowHeader: () -> Unit = {},
) {
    val listState = rememberLazyListState()
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(top = contentPadding.calculateTopPadding() + FieldHeight + 12.dp, bottom = contentPadding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                state.showsResults -> results(state, onFilter, onRetry, onLoadMore)
                state.query.isBlank() -> items(state.history, key = { "h$it" }) { phrase ->
                    SuggestionRow(phrase, R.drawable.ic_history, onClick = { onSubmit(phrase) }, onDelete = { onDeleteHistory(phrase) })
                }
                else -> items(state.suggestions, key = { "s$it" }) { phrase ->
                    SuggestionRow(phrase, R.drawable.ic_search, onClick = { onSubmit(phrase) })
                }
            }
        }
        SearchHeader(contentPadding, headerHidden, onShowHeader) {
            SearchField(state.query, onQueryChange, onSubmit, autoFocus = state.submitted == null, modifier = it)
        }
    }
    if (state.showsResults) LoadMoreEffect(listState, onLoadMore)
}

private fun LazyListScope.results(state: SearchUiState, onFilter: (SearchFilter) -> Unit, onRetry: () -> Unit, onLoadMore: () -> Unit) {
    item(key = "filters") { FilterChips(state.filter, onFilter) }
    val results = state.results
    when {
        results.loading -> items(3) { VideoCardSkeleton(Modifier.padding(horizontal = 16.dp)) }
        results.error != null -> item { ErrorMessage(results.error, onRetry) }
        results.items.isEmpty() -> item { ScreenMessage(stringResource(R.string.search_no_results), icon = R.drawable.ic_search) }
        else -> {
            items(results.items) { item ->
                YouTubeItemCard(item, if (item is Video) Modifier.padding(horizontal = 16.dp) else Modifier)
            }
            if (!results.endReached) item { LoadMoreFooter(results.loadingMore, results.moreFailed, onLoadMore) }
        }
    }
}

/**
 * Pole wyszukiwania leży nad wynikami i chowa się razem z paskami: gdy górny pasek znika przy przewijaniu,
 * pole podjeżdża do połowy pod krawędź paska stanu, a jego dotknięcie przywraca paski ([onShow]).
 */
@Composable
private fun SearchHeader(contentPadding: PaddingValues, hidden: () -> Float, onShow: () -> Unit, field: @Composable (Modifier) -> Unit) {
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val expandedTop = contentPadding.calculateTopPadding() - statusTop
    val collapsed by remember { derivedStateOf { hidden() > 0.5f } }
    val offset = Modifier.offset { IntOffset(0, lerp(expandedTop, -FieldHeight / 2, hidden()).roundToPx()) }
    // Nad paskiem stanu pole się nie pokazuje: chowa się pod jego krawędź
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).clipToBounds()) {
        // Bez rozmycia (to warstwa treści), więc prawie kryjące, żeby wyniki pod spodem nie mieszały się z tekstem
        DenseGlass { field(Modifier.padding(horizontal = 16.dp).then(offset)) }
        if (collapsed) {
            val label = stringResource(R.string.action_show_bar)
            Box(
                Modifier
                    .padding(horizontal = 16.dp)
                    .then(offset)
                    .fillMaxWidth()
                    .height(FieldHeight)
                    .clickable(onClickLabel = label, onClick = onShow)
                    .semantics { contentDescription = label },
            )
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    autoFocus: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = VynoxTheme.colors
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (autoFocus) focusRequester.requestFocus() }
    GlassSurface(modifier.fillMaxWidth().height(FieldHeight), shape = VynoxShapes.Pill, contentAlignment = Alignment.CenterStart) {
        Row(
            Modifier.padding(start = 20.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = colors.textSecondary)
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(stringResource(R.string.search_hint), style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit(query) }),
                )
            }
            if (query.isNotEmpty()) {
                GlassIconButton({ onQueryChange("") }, painterResource(R.drawable.ic_close), stringResource(R.string.action_clear), glass = false)
            }
        }
    }
}

@Composable
private fun FilterChips(selected: SearchFilter, onFilter: (SearchFilter) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(SearchFilter.entries) { filter ->
            GlassChip(stringResource(filter.labelRes()), selected = filter == selected, onClick = { onFilter(filter) })
        }
    }
}

@StringRes
private fun SearchFilter.labelRes(): Int = when (this) {
    SearchFilter.ALL -> R.string.search_filter_all
    SearchFilter.VIDEOS -> R.string.search_filter_videos
    SearchFilter.CHANNELS -> R.string.search_filter_channels
    SearchFilter.PLAYLISTS -> R.string.search_filter_playlists
}

/** Podpowiedź albo wpis z historii; wpis historii ma krzyżyk do usunięcia. */
@Composable
private fun SuggestionRow(phrase: String, @DrawableRes icon: Int, onClick: () -> Unit, onDelete: (() -> Unit)? = null) {
    val colors = VynoxTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 24.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = colors.textSecondary)
        Text(
            phrase,
            Modifier.weight(1f).padding(vertical = 14.dp),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        onDelete?.let {
            GlassIconButton(it, painterResource(R.drawable.ic_close), stringResource(R.string.search_history_delete), glass = false)
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 480)
@Composable
private fun SearchScreenPreview() {
    VynoxTheme {
        SearchScreen(
            state = SearchUiState(history = listOf("lofi hip hop", "rick astley")),
            contentPadding = PaddingValues(vertical = 16.dp),
            onQueryChange = {},
            onSubmit = {},
            onFilter = {},
            onDeleteHistory = {},
            onRetry = {},
            onLoadMore = {},
        )
    }
}
