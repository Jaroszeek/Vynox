package pl.vynox.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import pl.vynox.app.R
import pl.vynox.app.domain.link.LinkMatch
import pl.vynox.app.domain.link.YouTubeLinkParser
import pl.vynox.app.ui.glass.BarInsets
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.glass.GlassSurface
import pl.vynox.app.ui.screens.search.SearchField
import pl.vynox.app.ui.screens.search.SearchViewModel
import pl.vynox.app.ui.screens.search.SuggestionRow
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

private val BarMargin = 8.dp
private val BarHeight = 56.dp
private val SearchMaxWidth = 640.dp

// Tyle miejsca po obu stronach pola zostaje na przyciski i tytuł, gdy okno jest wąskie
private val SideMinWidth = 220.dp
private const val MAX_SUGGESTIONS = 10

/**
 * Górny pasek na tablecie (wzór: Vynox na komputer): ☰ zwija panel boczny, pośrodku pole wyszukiwania,
 * po prawej „link ze schowka”. Podpowiedzi i historia rozwijają się pod polem, dopóki ma fokus.
 * Pole należy do całej aplikacji, więc ma własny [SearchViewModel], a nie ten z ekranu wyników.
 */
@Composable
internal fun WideTopBar(
    route: NavKey,
    sidebarCollapsed: Boolean,
    onToggleSidebar: () -> Unit,
    onBack: () -> Unit,
    onPasteLink: () -> Unit,
    onSearch: (String) -> Unit,
    onOpenLink: (LinkMatch) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: SearchViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    // Pole pokazuje frazę ekranu wyników, a na pozostałych ekranach jest puste
    LaunchedEffect(route) {
        focusManager.clearFocus()
        viewModel.onQueryChange((route as? SearchRoute)?.query.orEmpty())
    }
    val openLink: (LinkMatch) -> Unit = { link ->
        focusManager.clearFocus()
        viewModel.onQueryChange("")
        onOpenLink(link)
    }
    val submit: (String) -> Unit = { text ->
        val phrase = text.trim()
        val link = YouTubeLinkParser.find(phrase)
        when {
            link != null -> openLink(link)
            phrase.isNotEmpty() -> {
                focusManager.clearFocus()
                onSearch(phrase)
            }
        }
    }
    val hints = if (state.query.isBlank()) state.history else state.suggestions
    // Dodany dopiero z fokusem, żeby wygrał z obsługą „wstecz” nawigacji
    if (focused) BackHandler { focusManager.clearFocus() }

    BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(BarInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        val searchWidth = (maxWidth - BarMargin * 2 - SideMinWidth * 2).coerceAtMost(SearchMaxWidth)
        if (focused) {
            // Dotknięcie poza polem i podpowiedziami zamyka je, zamiast trafiać w ekran pod spodem
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } })
        }
        BarLayout(
            title = route.titleRes(),
            sidebarCollapsed = sidebarCollapsed,
            onToggleSidebar = onToggleSidebar,
            onBack = onBack,
            onPasteLink = onPasteLink,
        ) {
            SearchBox(Modifier.width(searchWidth).onFocusChanged { focused = it.hasFocus }) {
                SearchField(
                    query = state.query,
                    onQueryChange = { text ->
                        // Wklejony link otwiera się od razu; wklejenie poznajemy po kilku znakach naraz
                        val link = YouTubeLinkParser.find(text)
                        if (text.length - state.query.length > 1 && link != null) openLink(link) else viewModel.onQueryChange(text)
                    },
                    onSubmit = submit,
                    autoFocus = false,
                    hint = if (route.searchesMusic()) R.string.music_search_hint else R.string.search_hint,
                )
            }
        }
        if (focused && hints.isNotEmpty()) {
            SuggestionPanel(
                hints = hints.take(MAX_SUGGESTIONS),
                fromHistory = state.query.isBlank(),
                onPick = submit,
                onDelete = viewModel::deleteFromHistory,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    // Lista kończy się nad klawiaturą i przewija się, gdy się nie mieści
                    .windowInsetsPadding(WindowInsets.ime)
                    .padding(top = BarMargin * 2 + BarHeight, bottom = BarMargin)
                    .width(searchWidth),
            )
        }
    }
}

/** Szklana pigułka paska: po lewej ☰ z logo albo „wstecz” z tytułem ekranu, pośrodku [search], po prawej schowek. */
@Composable
private fun BarLayout(
    @StringRes title: Int?,
    sidebarCollapsed: Boolean,
    onToggleSidebar: () -> Unit,
    onBack: () -> Unit,
    onPasteLink: () -> Unit,
    modifier: Modifier = Modifier,
    search: @Composable () -> Unit,
) {
    GlassSurface(modifier.padding(BarMargin).fillMaxWidth().height(BarHeight), shape = VynoxShapes.Pill) {
        Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(
                    onToggleSidebar,
                    painterResource(R.drawable.ic_menu),
                    stringResource(if (sidebarCollapsed) R.string.sidebar_expand else R.string.sidebar_collapse),
                    glass = false,
                )
                if (title == null) {
                    Icon(painterResource(R.drawable.ic_notification), contentDescription = null, Modifier.padding(start = 8.dp).size(26.dp), tint = VynoxTheme.colors.accent)
                    Text(stringResource(R.string.app_name), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                } else {
                    GlassIconButton(onBack, painterResource(R.drawable.ic_back), stringResource(R.string.action_back), glass = false)
                    Text(
                        stringResource(title),
                        Modifier.padding(horizontal = 8.dp),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            search()
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                GlassIconButton(onPasteLink, painterResource(R.drawable.ic_paste_link), stringResource(R.string.action_paste_link), glass = false)
            }
        }
    }
}

/** Wgłębienie na pole wyszukiwania wewnątrz paska. */
@Composable
private fun SearchBox(modifier: Modifier = Modifier, field: @Composable () -> Unit) {
    val colors = VynoxTheme.colors
    Row(
        modifier.height(44.dp).clip(VynoxShapes.Pill).background(colors.accent.copy(alpha = 0.08f)).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(R.drawable.ic_search), contentDescription = null, Modifier.size(20.dp), tint = colors.textSecondary)
        field()
    }
}

/** Podpowiedzi pod polem: historia wyszukiwań (z usuwaniem wpisów), gdy pole jest puste, inaczej podpowiedzi YouTube. */
@Composable
private fun SuggestionPanel(
    hints: List<String>,
    fromHistory: Boolean,
    onPick: (String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassSurface(modifier) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(8.dp)) {
            hints.forEach { phrase ->
                SuggestionRow(
                    phrase,
                    if (fromHistory) R.drawable.ic_history else R.drawable.ic_search,
                    onClick = { onPick(phrase) },
                    modifier = Modifier.clip(VynoxShapes.Small),
                    onDelete = if (fromHistory) ({ onDelete(phrase) }) else null,
                )
            }
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, widthDp = 1000)
@Composable
private fun WideTopBarPreview() {
    VynoxTheme {
        Column {
            BarLayout(title = null, sidebarCollapsed = false, onToggleSidebar = {}, onBack = {}, onPasteLink = {}) {
                SearchBox(Modifier.width(480.dp)) { SearchField("", onQueryChange = {}, onSubmit = {}, autoFocus = false) }
            }
            BarLayout(title = R.string.title_history, sidebarCollapsed = false, onToggleSidebar = {}, onBack = {}, onPasteLink = {}) {
                SearchBox(Modifier.width(480.dp)) { SearchField("rick astley", onQueryChange = {}, onSubmit = {}, autoFocus = false) }
            }
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, widthDp = 480)
@Composable
private fun SuggestionPanelPreview() {
    VynoxTheme {
        SuggestionPanel(listOf("lofi hip hop", "rick astley"), fromHistory = true, onPick = {}, onDelete = {}, Modifier.padding(8.dp))
    }
}
