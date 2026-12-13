package pl.vynox.app.ui.screens.shorts

import androidx.annotation.OptIn
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import pl.vynox.app.R
import pl.vynox.app.core.AppError
import pl.vynox.app.domain.model.SubtitleCue
import pl.vynox.app.domain.model.SubtitleStyle
import pl.vynox.app.domain.model.Video
import pl.vynox.app.ui.components.ErrorMessage
import pl.vynox.app.ui.components.LocalContentActions
import pl.vynox.app.ui.components.LocalLibraryState
import pl.vynox.app.ui.components.LocalWindowLayout
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.SubscribeButton
import pl.vynox.app.ui.components.VideoMenuButton
import pl.vynox.app.ui.components.messageRes
import pl.vynox.app.ui.components.rememberCopyLink
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.screens.watch.GestureIndicators
import pl.vynox.app.ui.screens.watch.PlayerGestureState
import pl.vynox.app.ui.screens.watch.PlayerState
import pl.vynox.app.ui.screens.watch.SubtitleMode
import pl.vynox.app.ui.screens.watch.SubtitleObstacles
import pl.vynox.app.ui.screens.watch.SubtitleOverlay
import pl.vynox.app.ui.screens.watch.boostWhileHeld
import pl.vynox.app.ui.screens.watch.rememberActiveCues
import pl.vynox.app.ui.screens.watch.rememberPlayerState
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

private const val SHORT_ASPECT = 9f / 16f
private const val SPINNER_DELAY_MS = 1_000L

// Pionowe Shorts wypełniają ekran (z przycięciem boków), szersze mieszczą się w całości
private const val CROP_MAX_ASPECT = 0.6f

// Kolumna szklanych przycisków po prawej razem z odstępem od krawędzi; napisy zwężają się o tyle z obu stron
private val ButtonColumnWidth = 44.dp
private val SubtitleGap = 8.dp

/** Ustawienia, od których zależy wygląd Shorts: widok minimalistyczny, napisy i ich styl. */
@Immutable
data class ShortsLook(val minimal: Boolean, val subtitles: Boolean, val subtitleStyle: SubtitleStyle)

/** [startId]: Short otwarty z karty albo linku; null to zakładka Shorts. [downloaded]: same pobrane Shorts. */
@Composable
fun ShortsScreenRoute(startId: String?, contentPadding: PaddingValues, look: ShortsLook, downloaded: Boolean = false) {
    val viewModel = hiltViewModel<ShortsViewModel, ShortsViewModel.Factory>(creationCallback = { it.create(startId, downloaded) })
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Wyjście z ekranu albo z aplikacji wstrzymuje Shorts, powrót wznawia
    LifecycleStartEffect(viewModel) {
        viewModel.setActive(true)
        onStopOrDispose { viewModel.setActive(false) }
    }
    ShortsScreen(
        state = state,
        player = viewModel.player,
        contentPadding = contentPadding,
        look = look,
        actions = ShortsActions(viewModel::onPageSelected, viewModel::retry, viewModel::retryShort, viewModel::toggleMinimal, viewModel::toggleSubtitles),
    )
}

class ShortsActions(
    val onPageSelected: (Int) -> Unit,
    val onRetry: () -> Unit,
    val onRetryShort: (String) -> Unit,
    val onToggleMinimal: () -> Unit,
    val onToggleSubtitles: () -> Unit,
)

/** Pełnoekranowy pionowy pager Shorts: przewinięcie zmienia film, dotknięcie wstrzymuje, przytrzymanie gra 2x. */
@Composable
fun ShortsScreen(
    state: ShortsUiState,
    player: Player,
    contentPadding: PaddingValues,
    look: ShortsLook,
    actions: ShortsActions,
    modifier: Modifier = Modifier,
) {
    val feed = state.feed
    val minimal = look.minimal
    Box(modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        when {
            feed.loading -> CircularProgressIndicator(color = VynoxTheme.colors.accent)
            feed.error != null -> ErrorMessage(feed.error, actions.onRetry)
            feed.items.isEmpty() -> ScreenMessage(stringResource(R.string.shorts_empty), icon = R.drawable.ic_shorts)
            else -> {
                // Na tablecie pionowy film stoi pośrodku w swoich proporcjach, zamiast być przyciętym do szerokiego okna
                val column = if (LocalWindowLayout.current.wide) Modifier.fillMaxHeight().aspectRatio(9f / 16f, matchHeightConstraintsFirst = true) else Modifier
                Box(column) { ShortsPager(state, player, contentPadding, look, actions) }
            }
        }
        // Bez filmów nie ma nakładki, a paski są schowane, więc z widoku minimalistycznego wyprowadza sam przełącznik
        if (minimal && (feed.loading || feed.error != null || feed.items.isEmpty())) {
            MinimalToggle(
                minimal = true,
                actions.onToggleMinimal,
                Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = contentPadding.calculateBottomPadding()),
            )
        }
    }
}

@Composable
private fun ShortsPager(
    state: ShortsUiState,
    player: Player,
    contentPadding: PaddingValues,
    look: ShortsLook,
    actions: ShortsActions,
) {
    val items = state.feed.items
    val pagerState = rememberPagerState { items.size }
    val pageSelected by rememberUpdatedState(actions.onPageSelected)
    LaunchedEffect(pagerState) { snapshotFlow { pagerState.settledPage }.collect { pageSelected(it) } }
    val playerState = rememberPlayerState(player)
    // Sąsiednia strona jest gotowa przed przewinięciem, więc w trakcie gestu widać jej pierwszą klatkę
    VerticalPager(pagerState, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { items[it].id }) { page ->
        val short = items[page]
        val current = page == pagerState.settledPage
        ShortPage(
            short = short,
            info = state.resolved[short.id] ?: short,
            error = state.errors[short.id],
            current = current,
            // Obraz dostaje tylko strona, której Short jest już w odtwarzaczu; inaczej mignąłby poprzedni film
            player = player.takeIf { current && playerState.mediaId == short.id },
            playerState = playerState,
            contentPadding = contentPadding,
            look = look,
            cues = state.cues[short.id].orEmpty().takeIf { look.subtitles }.orEmpty(),
            onRetry = { actions.onRetryShort(short.id) },
            onToggleMinimal = actions.onToggleMinimal,
            onToggleSubtitles = actions.onToggleSubtitles,
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ShortPage(
    short: Video,
    info: Video,
    error: AppError?,
    current: Boolean,
    player: Player?,
    playerState: PlayerState?,
    contentPadding: PaddingValues,
    look: ShortsLook,
    cues: List<SubtitleCue>,
    onRetry: () -> Unit,
    onToggleMinimal: () -> Unit,
    onToggleSubtitles: () -> Unit,
) {
    val minimal = look.minimal
    var aspect by remember { mutableFloatStateOf(SHORT_ASPECT) }
    val scale = if (aspect < CROP_MAX_ASPECT) ContentScale.Crop else ContentScale.Fit
    // Pierwsza klatka w proporcjach filmu: zasłania ładowanie, a po starcie obraz nie skacze
    val frame = @Composable {
        AsyncImage(
            short.thumbnailUrl,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = scale,
            onSuccess = { image -> image.painter.intrinsicSize.takeIf { it.height > 0f }?.let { aspect = it.width / it.height } },
        )
    }
    val gestures = remember { PlayerGestureState() }
    Box(Modifier.fillMaxSize()) {
        if (player != null) {
            // TextureView zamiast SurfaceView: szklane paski rozmywają wtedy obraz filmu
            ContentFrame(player, Modifier.fillMaxSize(), SURFACE_TYPE_TEXTURE_VIEW, scale, shutter = frame)
            Box(Modifier.fillMaxSize().shortsGestures(player, gestures))
        } else {
            frame()
        }
        if (!minimal) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(320.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))),
            )
        }
        // Nakładka zjeżdża w dół razem z chowaną wyspą nawigacji
        val bottom by animateDpAsState(contentPadding.calculateBottomPadding(), label = "shortInfoBottom")
        var textHeight by remember { mutableIntStateOf(0) }
        ShortInfo(
            video = info,
            look = look,
            onToggleMinimal = onToggleMinimal,
            onToggleSubtitles = onToggleSubtitles,
            onTextHeight = { textHeight = it },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, end = 8.dp, bottom = bottom),
        )
        if (player != null && cues.isNotEmpty()) {
            // Nad tytułem, a przy widocznych przyciskach węziej, żeby tekst nie wchodził pod ich kolumnę
            SubtitleOverlay(
                cues = rememberActiveCues(player, cues),
                mode = SubtitleMode.SHORTS,
                videoAspect = null,
                obstacles = SubtitleObstacles(
                    bottom = bottom + with(LocalDensity.current) { textHeight.toDp() } + SubtitleGap,
                    sides = if (minimal) 0.dp else ButtonColumnWidth,
                ),
                style = look.subtitleStyle,
            )
        }
        val playbackError = playerState?.error.takeIf { player != null }
        val waiting = current && (player == null || (playerState?.isBuffering == true && !playerState.showPlay))
        // Krótkie czekanie zasłania pierwsza klatka; kółko dopiero, gdy start się przeciąga
        val slow by produceState(false, waiting) {
            value = false
            if (waiting) {
                delay(SPINNER_DELAY_MS)
                value = true
            }
        }
        when {
            error != null -> ShortError(stringResource(error.messageRes()), onRetry)
            playbackError != null -> ShortError(stringResource(playbackError.messageRes()), onRetry)
            slow -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = VynoxTheme.colors.accent)
            current && player != null && playerState?.showPlay == true -> Icon(
                painterResource(R.drawable.ic_play),
                contentDescription = null,
                modifier = Modifier.align(Alignment.Center).size(72.dp),
                tint = Color.White.copy(alpha = 0.85f),
            )
        }
        Box(Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding())) { GestureIndicators(gestures) }
    }
}

/** Dotknięcie wstrzymuje i wznawia (także z TalkBack), przytrzymanie gra 2x. */
@OptIn(UnstableApi::class)
@Composable
private fun Modifier.shortsGestures(player: Player, state: PlayerGestureState): Modifier {
    val scope = rememberCoroutineScope()
    val longPress = LocalViewConfiguration.current.longPressTimeoutMillis
    val label = stringResource(R.string.player_play_pause)
    return this
        .semantics {
            onClick(label) {
                Util.handlePlayPauseButtonAction(player)
                true
            }
        }
        .pointerInput(player) {
            detectTapGestures(
                onTap = { Util.handlePlayPauseButtonAction(player) },
                // Przytrzymanie nie może skończyć się wstrzymaniem
                onLongPress = { },
                onPress = { boostWhileHeld(player, state, scope, longPress) },
            )
        }
}

/** Kanał, tytuł i szklane przyciski po prawej; widok minimalistyczny zostawia tylko kanał, tytuł i swój przełącznik. */
@Composable
private fun ShortInfo(
    video: Video,
    look: ShortsLook,
    onToggleMinimal: () -> Unit,
    onToggleSubtitles: () -> Unit,
    onTextHeight: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val minimal = look.minimal
    val actions = LocalContentActions.current
    val copyLink = rememberCopyLink()
    // Bez gradientu jasny obraz zlewałby się z tekstem, więc cień trzyma kontrast
    val shadow = if (minimal) Shadow(Color.Black.copy(alpha = 0.8f), blurRadius = 8f) else null
    Row(modifier, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier.weight(1f).onSizeChanged { onTextHeight(it.height) }.padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(if (minimal) 4.dp else 8.dp),
        ) {
            video.channelName?.let { name ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier
                            .weight(1f, fill = false)
                            .clip(VynoxShapes.Pill)
                            .clickable(enabled = video.channelId != null) { video.channelId?.let(actions.openChannel) }
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AsyncImage(
                            video.channelAvatarUrl,
                            contentDescription = null,
                            Modifier.size(if (minimal) 24.dp else 32.dp).clip(VynoxShapes.Pill).background(VynoxTheme.colors.surface),
                        )
                        Text(
                            name,
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall.copy(shadow = shadow),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!minimal) SubscribeButton(video.channelId, name, video.channelAvatarUrl)
                }
            }
            Text(
                video.title,
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium.copy(shadow = shadow),
                maxLines = if (minimal) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!minimal) {
                val favorite = video.id in LocalLibraryState.current.favorites
                GlassIconButton(
                    { actions.toggleFavorite(video) },
                    painterResource(if (favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite),
                    stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add),
                )
                GlassIconButton({ copyLink(video) }, painterResource(R.drawable.ic_link), stringResource(R.string.action_copy_link))
                GlassIconButton(
                    onToggleSubtitles,
                    painterResource(if (look.subtitles) R.drawable.ic_subtitles_filled else R.drawable.ic_subtitles),
                    stringResource(if (look.subtitles) R.string.shorts_subtitles_off else R.string.shorts_subtitles_on),
                )
                VideoMenuButton(video, glass = true)
            }
            // Przełącznik zostaje w tym samym miejscu w obu widokach
            MinimalToggle(minimal, onToggleMinimal)
        }
    }
}

@Composable
private fun MinimalToggle(minimal: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    GlassIconButton(
        onToggle,
        painterResource(if (minimal) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen),
        stringResource(if (minimal) R.string.shorts_minimal_off else R.string.shorts_minimal_on),
        modifier,
    )
}

@Composable
private fun ShortError(message: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
        ScreenMessage(message, onRetry = onRetry)
    }
}

private val PreviewShort = Video(
    id = "j582KnsGbPM",
    title = "When I want the Cheetos to myself",
    channelName = "Cadel and Mia",
    channelId = "@CadelandMia",
    channelAvatarUrl = null,
    thumbnailUrl = null,
    durationSeconds = null,
    viewCount = null,
    uploadedAt = null,
    uploadedText = null,
    isLive = false,
    isShort = true,
)

@Preview(backgroundColor = 0xFF000000, showBackground = true, widthDp = 360, heightDp = 720)
@Composable
private fun ShortPagePreview() {
    VynoxTheme {
        val look = ShortsLook(minimal = false, subtitles = true, subtitleStyle = SubtitleStyle())
        ShortPage(PreviewShort, PreviewShort, null, current = false, player = null, playerState = null, PaddingValues(bottom = 104.dp), look, emptyList(), {}, {}, {})
    }
}

@Preview(backgroundColor = 0xFF000000, showBackground = true, widthDp = 360, heightDp = 720)
@Composable
private fun ShortPageMinimalPreview() {
    VynoxTheme {
        val look = ShortsLook(minimal = true, subtitles = false, subtitleStyle = SubtitleStyle())
        ShortPage(PreviewShort, PreviewShort, null, current = false, player = null, playerState = null, PaddingValues(bottom = 16.dp), look, emptyList(), {}, {}, {})
    }
}
