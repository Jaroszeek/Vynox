package pl.vynox.app.ui.screens.watch

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.PressGestureScope
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.player.SEEK_STEP_MS
import pl.vynox.app.ui.glass.GlassSurface
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import kotlin.math.hypot

// Kolejne dwukliki po tej samej stronie w tym czasie sumują przewinięcie
private const val SEEK_ACCUMULATE_MS = 1_000L
private const val BOOST_SPEED = 2f
private const val INDICATOR_HIDE_MS = 800L

enum class SeekSide { BACK, FORWARD }

/** Przewinięcie dwuklikiem: strona, suma sekund i miejsce, z którego rozlewa się fala. */
data class SeekFeedback(val side: SeekSide, val seconds: Int, val origin: Offset, val id: Int)

/** Stan gestów odtwarzacza i ich wskaźników (fala przewijania, „2x”, jasność). */
@Stable
class PlayerGestureState {
    var seek by mutableStateOf<SeekFeedback?>(null)
        internal set
    var boosting by mutableStateOf(false)
        internal set

    /** Jasność okna 0..1 w trakcie gestu; null, gdy wskaźnik schowany. */
    var brightness by mutableStateOf<Float?>(null)
        internal set
    internal var lastSeekAt = 0L
}

/**
 * Gesty z 5.3: dwuklik po prawej/lewej przewija o 15 s, przytrzymanie gra 2x, a przesunięcie
 * w pionie w lewej ćwiartce (tylko w pełnym ekranie) zmienia jasność okna. W zwykłym widoku pionowe
 * przeciągnięcie zwija film do mini-playera ([onPanelDrag], [onPanelDragStopped]).
 */
@Composable
fun Modifier.playerGestures(
    player: Player,
    state: PlayerGestureState,
    fullscreen: Boolean,
    onTap: () -> Unit,
    onPanelDrag: (Float) -> Unit,
    onPanelDragStopped: (Float) -> Unit,
): Modifier {
    val scope = rememberCoroutineScope()
    val longPress = LocalViewConfiguration.current.longPressTimeoutMillis
    val brightness = rememberWindowBrightness(reset = !fullscreen)
    var dragMode by remember { mutableIntStateOf(DRAG_NONE) }
    var seekIds by remember { mutableIntStateOf(0) }
    var size by remember { mutableStateOf(IntSize(1, 1)) }
    return this
        .onSizeChanged { size = it }
        .pointerInput(player) {
            detectTapGestures(
                onTap = { onTap() },
                onDoubleTap = { offset ->
                    val side = if (offset.x < size.width / 2) SeekSide.BACK else SeekSide.FORWARD
                    val now = System.currentTimeMillis()
                    val previous = state.seek?.takeIf { it.side == side && now - state.lastSeekAt < SEEK_ACCUMULATE_MS }
                    state.lastSeekAt = now
                    state.seek = SeekFeedback(side, (previous?.seconds ?: 0) + (SEEK_STEP_MS / 1000).toInt(), offset, ++seekIds)
                    if (side == SeekSide.BACK) player.seekBack() else player.seekForward()
                },
                // Przytrzymanie nie może skończyć się zwykłym dotknięciem (pokazaniem kontrolek)
                onLongPress = { },
                onPress = { boostWhileHeld(player, state, scope, longPress) },
            )
        }
        .draggable(
            state = rememberDraggableState { delta ->
                when (dragMode) {
                    DRAG_BRIGHTNESS -> state.brightness = brightness.adjust(-delta / (size.height * 0.8f))
                    DRAG_PANEL -> onPanelDrag(delta)
                }
            },
            orientation = Orientation.Vertical,
            onDragStarted = { start ->
                dragMode = when {
                    !fullscreen -> DRAG_PANEL
                    start.x < size.width / 4f -> DRAG_BRIGHTNESS
                    else -> DRAG_NONE
                }
                if (dragMode == DRAG_BRIGHTNESS) state.brightness = brightness.current()
            },
            onDragStopped = { velocity ->
                if (dragMode == DRAG_PANEL) onPanelDragStopped(velocity)
                dragMode = DRAG_NONE
            },
        )
}

/** Przytrzymanie gra 2x, dopóki palec jest na ekranie; po puszczeniu wraca poprzednia prędkość. */
internal suspend fun PressGestureScope.boostWhileHeld(player: Player, state: PlayerGestureState, scope: CoroutineScope, longPressMs: Long) {
    var restoreSpeed: Float? = null
    val boost: Job = scope.launch {
        delay(longPressMs)
        restoreSpeed = player.playbackParameters.speed
        player.setPlaybackSpeed(BOOST_SPEED)
        state.boosting = true
    }
    tryAwaitRelease()
    boost.cancel()
    restoreSpeed?.let(player::setPlaybackSpeed)
    state.boosting = false
}

private const val DRAG_NONE = 0
private const val DRAG_PANEL = 1
private const val DRAG_BRIGHTNESS = 2

/** Jasność tylko tego okna (nie systemowa); po wyjściu z pełnego ekranu wraca systemowa. */
private class WindowBrightness(private val window: android.view.Window?) {
    fun current(): Float = window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f

    fun adjust(delta: Float): Float {
        val value = (current() + delta).coerceIn(0.01f, 1f)
        window?.let { it.attributes = it.attributes.apply { screenBrightness = value } }
        return value
    }

    fun reset() {
        window?.let { it.attributes = it.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
    }
}

@Composable
private fun rememberWindowBrightness(reset: Boolean): WindowBrightness {
    val window = LocalActivity.current?.window
    val brightness = remember(window) { WindowBrightness(window) }
    LaunchedEffect(reset) { if (reset) brightness.reset() }
    DisposableEffect(brightness) { onDispose { brightness.reset() } }
    return brightness
}

/** Wskaźniki gestów nad obrazem: fala przewijania, „2x” i poziom jasności. */
@Composable
fun BoxScope.GestureIndicators(state: PlayerGestureState) {
    state.seek?.let { SeekWave(it) { state.seek = null } }
    AnimatedVisibility(state.boosting, Modifier.align(Alignment.TopCenter).padding(top = 16.dp), enter = fadeIn(), exit = fadeOut()) {
        GlassSurface(shape = VynoxShapes.Pill) {
            Text(stringResource(R.string.player_speed_boost), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
        }
    }
    val level = state.brightness
    LaunchedEffect(level) {
        if (level != null) {
            delay(INDICATOR_HIDE_MS)
            state.brightness = null
        }
    }
    AnimatedVisibility(level != null, Modifier.align(Alignment.CenterStart).padding(start = 32.dp), enter = fadeIn(), exit = fadeOut()) {
        BrightnessIndicator(level ?: 0f)
    }
}

/** Fala „rozlewa się” z miejsca dwukliku po jego stronie obrazu, z sumą przewinięcia. */
@Composable
private fun BoxScope.SeekWave(feedback: SeekFeedback, onFinished: () -> Unit) {
    val progress = remember(feedback.id) { Animatable(0f) }
    LaunchedEffect(feedback.id) {
        progress.animateTo(1f, tween(450))
        delay(INDICATOR_HIDE_MS - 450)
        onFinished()
    }
    val alignment = if (feedback.side == SeekSide.BACK) Alignment.CenterStart else Alignment.CenterEnd
    Box(Modifier.align(alignment).fillMaxHeight().fillMaxWidth(0.4f).clipToBounds(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            // Pole fali zajmuje 40% szerokości, więc po prawej zaczyna się w 60% (1,5 jego szerokości)
            val origin = if (feedback.side == SeekSide.BACK) feedback.origin else feedback.origin.copy(x = feedback.origin.x - size.width * 1.5f)
            val radius = hypot(size.width, size.height) * progress.value
            drawCircle(Color.White.copy(alpha = 0.18f * (1f - progress.value * 0.5f)), radius, origin)
        }
        val label = if (feedback.side == SeekSide.BACK) R.string.player_seek_back else R.string.player_seek_forward
        Text(stringResource(label, feedback.seconds), color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun BrightnessIndicator(level: Float) {
    GlassSurface(shape = VynoxShapes.Pill) {
        Column(
            Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.width(6.dp).height(96.dp), contentAlignment = Alignment.BottomCenter) {
                Canvas(Modifier.fillMaxSize()) {
                    drawRoundRect(Color.White.copy(alpha = 0.2f), cornerRadius = CornerRadius(size.width / 2))
                }
                Canvas(Modifier.fillMaxWidth().fillMaxHeight(level)) {
                    drawRoundRect(Color.White, cornerRadius = CornerRadius(size.width / 2))
                }
            }
            Icon(painterResource(R.drawable.ic_brightness), stringResource(R.string.player_brightness), Modifier.size(20.dp), tint = VynoxTheme.colors.textPrimary)
        }
    }
}

@Preview(backgroundColor = 0xFF303036, showBackground = true, widthDp = 400, heightDp = 225)
@Composable
private fun GestureIndicatorsPreview() {
    VynoxTheme {
        Box(Modifier.fillMaxSize()) {
            GestureIndicators(PlayerGestureState().apply { boosting = true; brightness = 0.6f })
        }
    }
}
