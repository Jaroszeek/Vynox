package pl.vynox.app.ui.screens.watch

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import kotlinx.coroutines.launch
import pl.vynox.app.domain.model.AppSettings
import pl.vynox.app.player.QueueState
import pl.vynox.app.player.setAudioOnly
import pl.vynox.app.ui.glass.FlatGlass
import pl.vynox.app.ui.glass.OpaquePanel
import pl.vynox.app.ui.theme.VynoxTheme
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.roundToInt

private val PanelSpring = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)

// PrÄ™dkoĹ›ci (px/s), od ktĂłrych rzut palcem przesÄ…dza o zwiniÄ™ciu, rozwiniÄ™ciu albo zamkniÄ™ciu
private const val FLING_VELOCITY = 1_500f

/** Akcje ekranu filmu. */
class WatchActions(
    val onExpandedChange: (Boolean) -> Unit,
    val onClose: () -> Unit,
    val onRetry: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onSkipTo: (Int) -> Unit,
    val onMove: (Int, Int) -> Unit,
    val onRemove: (Int) -> Unit,
)

/**
 * Ekran filmu jako globalna nakĹ‚adka nad nawigacjÄ… (a nie wpis w stosie ekranĂłw), wiÄ™c przejĹ›cia
 * nigdy nie przeĹ‚adowujÄ… odtwarzacza. Zwija siÄ™ w mini-player nad dolnym paskiem: obraz pĹ‚ynnie
 * przesuwa siÄ™ i zmniejsza za palcem (skalowanie warstwy, bez zmiany rozmiaru SurfaceView),
 * a tĹ‚o i opis znikajÄ…. W PiP zostaje sam obraz.
 *
 * @param miniPlayerBottom odlegĹ‚oĹ›Ä‡ dolnej krawÄ™dzi mini-playera od doĹ‚u ekranu (px), zaleĹĽna od paska
 */
@Composable
fun WatchPanel(
    state: WatchUiState,
    queue: QueueState,
    player: Player?,
    settings: AppSettings,
    miniPlayerBottom: () -> Float,
    actions: WatchActions,
) {
    val visible = state.videoId != null
    // Na czas animacji zamykania zostaje treĹ›Ä‡ ostatniego filmu
    var last by remember { mutableStateOf(state) }
    LaunchedEffect(state) { if (visible) last = state }
    val shown = if (visible) state else last

    val playerState = player?.let { rememberPlayerState(it) }
    val inPip = rememberIsInPipMode()
    val expansion = remember { Animatable(if (state.expanded) 1f else 0f) }
    LaunchedEffect(state.expanded) { expansion.animateTo(if (state.expanded) 1f else 0f, PanelSpring) }
    val videoSize = playerState?.videoSize
    val landscapeVideo = videoSize == null || videoSize.width == 0 || videoSize.width >= videoSize.height
    val fullscreen = rememberFullscreenState(visible && state.expanded, settings.fullscreenOnRotate, landscapeVideo)
    PanelBack(visible && state.expanded, fullscreen, expansion, actions)
    var videoBounds by remember { mutableStateOf<Rect?>(null) }
    if (visible && player != null && playerState != null) PictureInPictureEffect(player, playerState, settings.autoPip, videoBounds)
    val activity = LocalActivity.current
    // Odczyty animowanej wartoĹ›ci jako warunki: przebudowa tylko przy zmianie warunku, nie w kaĹĽdej klatce
    val showsExpanded by remember { derivedStateOf { expansion.value > 0f } }
    val showsMini by remember { derivedStateOf { expansion.value < 1f } }

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { it },
        exit = slideOutVertically(spring(stiffness = Spring.StiffnessMedium)) { it / 3 } + fadeOut(),
    ) {
        val expanded = inPip || state.expanded
        val bigVideo = inPip || fullscreen.isFullscreen
        val scope = rememberCoroutineScope()
        val swipe = remember { Animatable(0f) }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val layout = rememberPanelLayout(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), miniPlayerBottom)
            if (expanded || showsExpanded) {
                OpaquePanel(covers = expanded) {
                    ExpandedBackground(
                        content = shown.content,
                        fullscreen = bigVideo,
                        expansion = { if (inPip) 1f else expansion.value },
                        blocksTouches = expanded,
                        audioOnly = playerState?.audioOnly == true,
                        onToggleAudioOnly = { player?.setAudioOnly(playerState?.audioOnly != true) },
                        onSeek = { player?.seekTo(it) },
                        queue = queue,
                        actions = actions,
                    )
                }
            }
            if (!inPip && showsMini) {
                MiniPlayerBackground(
                    Modifier
                        .offset { IntOffset((layout.pillLeft + swipe.value).roundToInt(), layout.pillTop().roundToInt()) }
                        .size(layout.pillWidthDp, MiniPlayerHeight)
                        .graphicsLayer { alpha = (1f - expansion.value) * (1f - abs(swipe.value) / layout.width) },
                )
            }
            if (player != null && playerState != null) {
                FlatGlass {
                    VideoPlayer(
                        player = player,
                        state = playerState,
                        thumbnailUrl = (shown.content as? WatchContent.Ready)?.details?.video?.thumbnailUrl ?: queue.current?.thumbnailUrl,
                        fullscreen = bigVideo,
                        // Gest zwijania musi trwaÄ‡ do koĹ„ca, wiÄ™c o interakcji decyduje stan docelowy, nie animacja
                        interactive = !inPip && state.expanded,
                        showControls = !showsMini,
                        hasPrevious = queue.hasPrevious,
                        hasNext = queue.hasNext,
                        callbacks = VideoPlayerCallbacks(
                            onToggleFullscreen = fullscreen::toggle,
                            onCollapse = { actions.onExpandedChange(false) },
                            onRetry = actions.onRetry,
                            onPrevious = actions.onPrevious,
                            onNext = actions.onNext,
                            onPip = { activity?.let { enterPictureInPicture(it, playerState, videoBounds) } },
                            onPanelDrag = { delta -> scope.launch { expansion.snapTo((expansion.value - delta / layout.travel).coerceIn(0f, 1f)) } },
                            onPanelDragStopped = { velocity ->
                                if (velocity > FLING_VELOCITY || expansion.value < 0.6f) {
                                    actions.onExpandedChange(false)
                                } else {
                                    scope.launch { expansion.animateTo(1f, PanelSpring) }
                                }
                            },
                        ),
                        modifier = Modifier
                            .then(if (bigVideo) Modifier.fillMaxSize() else Modifier.windowInsetsPadding(WindowInsets.statusBars).fillMaxWidth().aspectRatio(16f / 9f))
                            .graphicsLayer {
                                if (bigVideo) return@graphicsLayer
                                val e = expansion.value
                                transformOrigin = TransformOrigin(0f, 0f)
                                val scale = lerp(layout.miniScale, 1f, e)
                                scaleX = scale
                                scaleY = scale
                                translationX = lerp(layout.miniVideoLeft + swipe.value, 0f, e)
                                translationY = lerp(layout.miniVideoTop() - layout.statusTop, 0f, e)
                                alpha = 1f - abs(swipe.value) / layout.width
                            }
                            .onGloballyPositioned { if (!expansion.isRunning) videoBounds = it.boundsInWindow() },
                    )
                }
            }
            if (!inPip && showsMini) {
                MiniPlayerContent(
                    title = queue.current?.title.orEmpty(),
                    channel = queue.current?.channelName,
                    showPlay = playerState?.showPlay != false,
                    onPlayPause = { player?.let(::togglePlayPause) },
                    onClose = actions.onClose,
                    gestures = MiniPlayerGestures(
                        onExpand = { actions.onExpandedChange(true) },
                        onVerticalDrag = { delta -> scope.launch { expansion.snapTo((expansion.value - delta / layout.travel).coerceIn(0f, 1f)) } },
                        onVerticalDragEnd = { velocity ->
                            if (velocity < -FLING_VELOCITY || expansion.value > 0.3f) {
                                actions.onExpandedChange(true)
                            } else {
                                scope.launch { expansion.animateTo(0f, PanelSpring) }
                            }
                        },
                        onHorizontalDrag = { delta -> scope.launch { swipe.snapTo(swipe.value + delta) } },
                        onHorizontalDragEnd = { velocity ->
                            scope.launch {
                                if (abs(swipe.value) > layout.pillWidth * 0.35f || abs(velocity) > FLING_VELOCITY) {
                                    val direction = if (swipe.value + velocity * 0.1f >= 0) 1f else -1f
                                    swipe.animateTo(direction * layout.width, spring(stiffness = Spring.StiffnessMedium))
                                    actions.onClose()
                                    swipe.snapTo(0f)
                                } else {
                                    swipe.animateTo(0f, PanelSpring)
                                }
                            }
                        },
                    ),
                    modifier = Modifier
                        .offset { IntOffset((layout.pillLeft + swipe.value).roundToInt(), layout.pillTop().roundToInt()) }
                        .size(layout.pillWidthDp, MiniPlayerHeight)
                        .graphicsLayer { alpha = (1f - expansion.value) * (1f - abs(swipe.value) / layout.width) },
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
private fun togglePlayPause(player: Player) = Util.handlePlayPauseButtonAction(player)

/** TĹ‚o peĹ‚nego widoku z opisem; przy zwijaniu blednie, a opis zjeĹĽdĹĽa w dĂłĹ‚. */
@Composable
private fun ExpandedBackground(
    content: WatchContent,
    fullscreen: Boolean,
    expansion: () -> Float,
    blocksTouches: Boolean,
    audioOnly: Boolean,
    onToggleAudioOnly: () -> Unit,
    onSeek: (Long) -> Unit,
    queue: QueueState,
    actions: WatchActions,
) {
    var queueOpen by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = expansion() }
            .background(if (fullscreen) Color.Black else VynoxTheme.colors.background)
            // Panel jest nieprzezroczysty, wiÄ™c dotkniÄ™cia nie mogÄ… trafiaÄ‡ do ekranu pod nim
            .then(if (blocksTouches) Modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } } else Modifier),
    ) {
        if (!fullscreen) {
            // Miejsce na obraz, ktĂłry leĹĽy osobno (przesuwa siÄ™ do mini-playera)
            Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars).fillMaxWidth().aspectRatio(16f / 9f))
            VideoInfo(
                content = content,
                audioOnly = audioOnly,
                onToggleAudioOnly = onToggleAudioOnly,
                onOpenQueue = { queueOpen = true },
                onSeek = onSeek,
                onRetry = actions.onRetry,
                modifier = Modifier.weight(1f).graphicsLayer { translationY = (1f - expansion()) * 120.dp.toPx() },
            )
        }
    }
    QueueSheet(
        visible = queueOpen,
        queue = queue,
        onDismiss = { queueOpen = false },
        onSkipTo = actions.onSkipTo,
        onMove = actions.onMove,
        onRemove = actions.onRemove,
    )
}

/**
 * Gest â€žwsteczâ€ť na peĹ‚nym widoku zwija film do mini-playera, a obraz z podglÄ…dem podÄ…ĹĽa za gestem.
 * W peĹ‚nym ekranie gest wychodzi z niego.
 */
@Composable
private fun PanelBack(enabled: Boolean, fullscreen: FullscreenState, expansion: Animatable<Float, AnimationVector1D>, actions: WatchActions) {
    val scope = rememberCoroutineScope()
    PredictiveBackHandler(enabled) { events ->
        if (fullscreen.isFullscreen) {
            events.collect { }
            fullscreen.exit()
            return@PredictiveBackHandler
        }
        try {
            events.collect { expansion.snapTo(1f - 0.3f * it.progress) }
            actions.onExpandedChange(false)
        } catch (cancelled: CancellationException) {
            scope.launch { expansion.animateTo(1f, PanelSpring) }
            throw cancelled
        }
    }
}

/** PoĹ‚oĹĽenie peĹ‚nego obrazu i mini-playera w pikselach. */
private class PanelLayout(
    val width: Float,
    private val height: Float,
    val statusTop: Float,
    private val density: Density,
    private val miniPlayerBottom: () -> Float,
) {
    private fun Dp.px() = with(density) { toPx() }

    val pillWidth = minOf(width - MiniPlayerMargin.px() * 2, MiniPlayerMaxWidth.px())
    val pillWidthDp = with(density) { pillWidth.toDp() }
    val pillLeft = (width - pillWidth) / 2
    val miniVideoLeft = pillLeft + MiniVideoInset.px()
    val miniScale = MiniVideoWidth.px() / width

    fun pillTop() = height - miniPlayerBottom() - MiniPlayerHeight.px()

    fun miniVideoTop() = pillTop() + MiniVideoInset.px()

    /** Droga obrazu miÄ™dzy peĹ‚nym widokiem a mini-playerem: tyle trzeba przeciÄ…gnÄ…Ä‡ palcem. */
    val travel get() = (miniVideoTop() - statusTop).coerceAtLeast(1f)
}

@Composable
private fun rememberPanelLayout(width: Float, height: Float, miniPlayerBottom: () -> Float): PanelLayout {
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.getTop(density).toFloat()
    val bottom by rememberUpdatedState(miniPlayerBottom)
    return remember(width, height, statusTop, density) { PanelLayout(width, height, statusTop, density) { bottom() } }
}
