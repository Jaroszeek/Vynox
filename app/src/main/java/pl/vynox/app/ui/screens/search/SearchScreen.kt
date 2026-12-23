package pl.vynox.app.ui.screens.search

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.vynox.app.R
import pl.vynox.app.domain.link.LinkMatch
import pl.vynox.app.domain.link.YouTubeLinkParser
import pl.vynox.app.domain.model.SearchFilter
import pl.vynox.app.ui.components.ErrorMessage
import pl.vynox.app.ui.components.LoadMoreEffect
import pl.vynox.app.ui.components.LoadMoreFooter
import pl.vynox.app.ui.components.LocalWindowLayout
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.TopBarContent
import pl.vynox.app.ui.components.cardSkeletons
import pl.vynox.app.ui.components.itemCards
import pl.vynox.app.ui.glass.GlassChip
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.glass.GlassTopBar
import pl.vynox.app.ui.theme.VynoxTheme

/**
 * Wyszukiwarka. Pole wyszukiwania leży w górnym pasku zamiast tytułu ([TopBarContent]). Wklejony
 * link YouTube od razu otwiera film, playlistę albo kanał (wklejenie rozpoznajemy po tym, że
 * przybyło naraz więcej niż jeden znak); wpisany ręcznie otwiera „Szukaj”.
 * Na tablecie pole i podpowiedzi ma górny pasek, więc ten ekran pokazuje same wyniki.
 * [music]: wyszukiwarka otwarta z działu Muzyka zaczyna od filtra „Muzyka”, czyli szuka utworów.
 */
@Composable
fun SearchScreenRoute(initialQuery: String, music: Boolean, contentPadding: PaddingValues, onOpenLink: (LinkMatch) -> Unit) {
    val viewModel: SearchViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val wide = LocalWindowLayout.current.wide
    val keyboard = LocalSoftwareKeyboardController.current
    var initialHandled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialHandled) {
            if (music) viewModel.setFilter(SearchFilter.MUSIC)
            if (initialQuery.isNotBlank()) viewModel.submit(initialQuery)
        }
        initialHandled = true
    }
    val openLink: (LinkMatch) -> Unit = { match ->
        keyboard?.hide()
        onOpenLink(match)
    }
    val submit: (String) -> Unit = { text ->
        keyboard?.hide()
        YouTubeLinkParser.find(text)?.let(openLink) ?: viewModel.submit(text)
    }
    val latestOpenLink by rememberUpdatedState(openLink)
    val latestSubmit by rememberUpdatedState(submit)
    // Pole samo czyta stan, więc pisanie w pasku nie czeka na przebudowę ekranu pod nim
    val field: @Composable () -> Unit = remember(viewModel) {
        {
            val fieldState by viewModel.uiState.collectAsStateWithLifecycle()
            SearchField(
                query = fieldState.query,
                onQueryChange = { text ->
                    val pasted = text.length - fieldState.query.length > 1
                    val link = YouTubeLinkParser.find(text)
                    if (pasted && link != null) latestOpenLink(link) else viewModel.onQueryChange(text)
                },
                onSubmit = latestSubmit,
                autoFocus = fieldState.submitted == null,
                hint = if (fieldState.filter == SearchFilter.MUSIC) R.string.music_search_hint else R.string.search_hint,
            )
        }
    }
    if (!wide) TopBarContent(field)
    SearchScreen(
        // Pole w pasku tabletu należy do całej aplikacji i nie zmienia frazy tego ekranu
        state = if (wide) state.copy(query = state.submitted.orEmpty()) else state,
        contentPadding = contentPadding,
        onSubmit = submit,
        onFilter = viewModel::setFilter,
        onDeleteHistory = viewModel::deleteFromHistory,
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore,
    )
}

/** Historia, podpowiedzi albo wyniki z filtrami; pole wyszukiwania jest w górnym pasku. */
@Composable
fun SearchScreen(
    state: SearchUiState,
    contentPadding: PaddingValues,
    onSubmit: (String) -> Unit,
    onFilter: (SearchFilter) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val columns = LocalWindowLayout.current.cardColumns
    LazyColumn(
        modifier.fillMaxSize(),
        state = listState,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when {
            state.showsResults -> results(state, columns, onFilter, onRetry, onLoadMore)
            state.query.isBlank() -> items(state.history, key = { "h$it" }) { phrase ->
                SuggestionRow(phrase, R.drawable.ic_history, onClick = { onSubmit(phrase) }, onDelete = { onDeleteHistory(phrase) })
            }
            else -> items(state.suggestions, key = { "s$it" }) { phrase ->
                SuggestionRow(phrase, R.drawable.ic_search, onClick = { onSubmit(phrase) })
            }
        }
    }
    if (state.showsResults) LoadMoreEffect(listState, onLoadMore)
}

private fun LazyListScope.results(state: SearchUiState, columns: Int, onFilter: (SearchFilter) -> Unit, onRetry: () -> Unit, onLoadMore: () -> Unit) {
    item(key = "filters") { FilterChips(state.filter, onFilter) }
    val results = state.results
    when {
        results.loading -> cardSkeletons(3, columns)
        results.error != null -> item { ErrorMessage(results.error, onRetry) }
        results.items.isEmpty() -> item { ScreenMessage(stringResource(R.string.search_no_results), icon = R.drawable.ic_search) }
        else -> {
            itemCards(results.items, columns)
            if (!results.endReached) item { LoadMoreFooter(results.loadingMore, results.moreFailed, onLoadMore) }
        }
    }
}

/** Pole wyszukiwania w górnym pasku: fraza i „Wyczyść”. [hint]: podpowiedź w pustym polu. */
@Composable
internal fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    autoFocus: Boolean,
    modifier: Modifier = Modifier,
    @StringRes hint: Int = R.string.search_hint,
) {
    val colors = VynoxTheme.colors
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (autoFocus) focusRequester.requestFocus() }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    stringResource(hint),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textSecondary,
                    maxLines = 1,
                )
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

@Composable
private fun FilterChips(selected: SearchFilter, onFilter: (SearchFilter) -> Unit) {
    val listState = rememberLazyListState()
    // Zaznaczony filtr ma być widać: „Muzyka” jest ostatni i na telefonie stoi za krawędzią
    LaunchedEffect(selected) { listState.animateScrollToItem(selected.ordinal) }
    LazyRow(state = listState, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
    SearchFilter.MUSIC -> R.string.nav_music
}

/** Podpowiedź albo wpis z historii; wpis historii ma krzyżyk do usunięcia. */
@Composable
internal fun SuggestionRow(phrase: String, @DrawableRes icon: Int, onClick: () -> Unit, modifier: Modifier = Modifier, onDelete: (() -> Unit)? = null) {
    val colors = VynoxTheme.colors
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 24.dp, end = 8.dp),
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
            onSubmit = {},
            onFilter = {},
            onDeleteHistory = {},
            onRetry = {},
            onLoadMore = {},
        )
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun SearchFieldPreview() {
    VynoxTheme {
        GlassTopBar(
            navigationIcon = { GlassIconButton({}, painterResource(R.drawable.ic_back), stringResource(R.string.action_back), glass = false) },
            title = { SearchField("rick astley", onQueryChange = {}, onSubmit = {}, autoFocus = false) },
        )
    }
}
