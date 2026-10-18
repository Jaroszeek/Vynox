package pl.vynox.app.ui.screens.watch

import android.media.AudioManager
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.PressGestureScope
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.media3.common.DeviceInfo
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
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

// Kolejne dwukliki po tej samej stronie w tym czasie sumują przewinięcie
private const val SEEK_ACCUMULATE_MS = 1_000L
private const val BOOST_SPEED = 2f
private const val INDICATOR_HIDE_MS = 800L

// Wysunięty pasek czeka tyle na osobne przeciągnięcie, zanim się schowa
private const val LEVEL_BAR_HIDE_MS = 2_000L

// Przeciągnięcie przez 80% wysokości zmienia poziom od zera do pełna
private const val LEVEL_DRAG_HEIGHT = 0.8f
private val LevelRevealDistance = 32.dp

enum class SeekSide { BACK, FORWARD }

/** Przewinięcie dwuklikiem: strona, suma sekund i miejsce, z którego rozlewa się fala. */
data class SeekFeedback(val side: SeekSide, val seconds: Int, val origin: Offset, val id: Int)

/** Stan gestów odtwarzacza i ich wskaźników (fala przewijania, „2x”, paski jasności i głośności). */
@Stable
class PlayerGestureState {
    var seek by mutableStateOf<SeekFeedback?>(null)
        internal set
    var boosting by mutableStateOf(false)
        internal set

    /** Jasność okna 0..1, gdy pasek jasności jest wysunięty; null, gdy schowany. */
    var brightness by mutableStateOf<Float?>(null)
        internal set

    /** Głośność 0..1, gdy pasek głośności jest wysunięty; null, gdy schowany. */
    var volume by mutableStateOf<Float?>(null)
        internal set

    /** Palec przesuwa pasek, więc ten się nie chowa. */
    internal var adjusting by mutableStateOf(false)
    internal var lastSeekAt = 0L
}

/**
 * Gesty z 5.3: dwuklik po prawej/lewej przewija o 15 s, a przytrzymanie gra 2x. W pełnym ekranie
 * przesunięcie od krawędzi do środka w skrajnej ćwiartce wysuwa pasek: z lewej jasności okna,
 * z prawej głośności (przy Cast: telewizora); potem ruch w pionie zmienia poziom, a ruch z powrotem
 * do krawędzi chowa pasek. Samo pionowe
 * przesunięcie (np. ściąganie powiadomień) niczego nie zmienia. W zwykłym widoku pionowe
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
    val context = LocalContext.current
    val volume = remember(player) { DeviceVolume(player, context.getSystemService(AudioManager::class.java)) }
    val revealDistance = with(LocalDensity.current) { LevelRevealDistance.toPx() }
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
        .then(
            if (fullscreen) {
                Modifier.pointerInput(player) { detectLevelDrags(state, brightness, volume, revealDistance) }
            } else {
                Modifier.draggable(
                    state = rememberDraggableState(onPanelDrag),
                    orientation = Orientation.Vertical,
                    onDragStopped = { velocity -> onPanelDragStopped(velocity) },
                )
            },
        )
}

private enum class LevelBar { BRIGHTNESS, VOLUME }

/** Wysuwanie pasków w skrajnych ćwiartkach i zmiana poziomu ruchem w pionie (opis w [playerGestures]). */
private suspend fun PointerInputScope.detectLevelDrags(
    state: PlayerGestureState,
    brightness: WindowBrightness,
    volume: DeviceVolume,
    revealDistance: Float,
) {
    var bar: LevelBar? = null
    var revealed = false
    var inward = 0f
    var first = true

    fun shown(target: LevelBar) = if (target == LevelBar.BRIGHTNESS) state.brightness != null else state.volume != null

    fun adjust(target: LevelBar, delta: Float) {
        when (target) {
            LevelBar.BRIGHTNESS -> state.brightness = brightness.adjust(delta)
            LevelBar.VOLUME -> volume.adjust(delta)?.let { state.volume = it }
        }
    }

    fun hide(target: LevelBar) {
        when (target) {
            LevelBar.BRIGHTNESS -> state.brightness = null
            LevelBar.VOLUME -> state.volume = null
        }
    }

    fun reveal(target: LevelBar) {
        when (target) {
            LevelBar.BRIGHTNESS -> state.brightness = brightness.current()
            LevelBar.VOLUME -> state.volume = volume.current()
        }
    }

    detectDragGestures(
        onDragStart = { start ->
            bar = when {
                start.x < size.width / 4f -> LevelBar.BRIGHTNESS
                start.x > size.width * 3 / 4f -> LevelBar.VOLUME
                else -> null
            }
            // Wysunięty pasek można przeciągnąć od razu, bez ponownego wysuwania
            revealed = bar?.let(::shown) == true
            state.adjusting = revealed
            inward = 0f
            first = true
        },
        onDrag = { change, amount ->
            // Każde przeciągnięcie konsumujemy, żeby nie skończyło się dotknięciem (pokazaniem kontrolek)
            change.consume()
            val target = bar ?: return@detectDragGestures
            inward += if (target == LevelBar.BRIGHTNESS) amount.x else -amount.x
            if (revealed) {
                // Ruch z powrotem w stronę krawędzi chowa pasek
                if (inward < -revealDistance) {
                    hide(target)
                    bar = null
                    state.adjusting = false
                } else {
                    adjust(target, -amount.y / (size.height * LEVEL_DRAG_HEIGHT))
                }
                return@detectDragGestures
            }
            // Ruch zaczęty w pionie to nie wysuwanie paska (np. ściąganie powiadomień)
            if (first && abs(amount.y) > abs(amount.x)) {
                bar = null
                return@detectDragGestures
            }
            first = false
            if (inward > revealDistance) {
                reveal(target)
                revealed = shown(target)
                state.adjusting = revealed
                // Od tej chwili liczymy, czy palec nie wraca do krawędzi
                inward = 0f
            }
        },
        onDragEnd = { state.adjusting = false },
        onDragCancel = { state.adjusting = false },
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

/**
 * Głośność multimediów: na telefonie przez [AudioManager] (Media3 nie daje jej kontrolerom przy
 * odtwarzaniu lokalnym), a przy Cast przez odtwarzacz, czyli głośność telewizora. Bez systemowego
 * okna głośności: poziom pokazuje nasz pasek.
 */
private class DeviceVolume(private val player: Player, private val audio: AudioManager) {
    private var level = 0f

    private val remote: Boolean
        get() = player.deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE

    /** Zakres poziomów; null, gdy odbiornik Cast nie pozwala zmieniać głośności. */
    private fun range(): IntRange? = when {
        !remote -> audio.getStreamMinVolume(AudioManager.STREAM_MUSIC)..audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        player.isCommandAvailable(Player.COMMAND_GET_DEVICE_VOLUME) && player.isCommandAvailable(Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS) ->
            player.deviceInfo.minVolume..player.deviceInfo.maxVolume
        else -> null
    }

    fun current(): Float? {
        val range = range() ?: return null
        val volume = if (remote) player.deviceVolume else audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        level = (volume - range.first).toFloat() / (range.last - range.first).coerceAtLeast(1)
        return level
    }

    fun adjust(delta: Float): Float? {
        val range = range() ?: return null
        level = (level + delta).coerceIn(0f, 1f)
        val volume = range.first + (level * (range.last - range.first)).roundToInt()
        if (remote) player.setDeviceVolume(volume, 0) else audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0)
        return level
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

/** Wskaźniki gestów nad obrazem: fala przewijania, „2x” oraz wysuwane paski jasności (z lewej) i głośności (z prawej). */
@Composable
fun BoxScope.GestureIndicators(state: PlayerGestureState) {
    state.seek?.let { SeekWave(it) { state.seek = null } }
    AnimatedVisibility(state.boosting, Modifier.align(Alignment.TopCenter).padding(top = 16.dp), enter = fadeIn(), exit = fadeOut()) {
        GlassSurface(shape = VynoxShapes.Pill) {
            Text(stringResource(R.string.player_speed_boost), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
        }
    }
    LevelBarSlot(state.brightness, state.adjusting, fromStart = true, R.drawable.ic_brightness, R.string.player_brightness) { state.brightness = null }
    LevelBarSlot(state.volume, state.adjusting, fromStart = false, R.drawable.ic_volume, R.string.player_volume) { state.volume = null }
}

/** Pasek wysuwany sprężyście od swojej krawędzi; chowa się chwilę po ostatniej zmianie, gdy palca już nie ma. */
@Composable
private fun BoxScope.LevelBarSlot(level: Float?, adjusting: Boolean, fromStart: Boolean, @DrawableRes icon: Int, @StringRes label: Int, onHide: () -> Unit) {
    LaunchedEffect(level, adjusting) {
        if (level != null && !adjusting) {
            delay(LEVEL_BAR_HIDE_MS)
            onHide()
        }
    }
    // W trakcie chowania poziom jest już null, a pasek wciąż widać
    var shown by remember { mutableFloatStateOf(0f) }
    if (level != null) shown = level
    val edge = if (fromStart) -1 else 1
    AnimatedVisibility(
        visible = level != null,
        modifier = Modifier.align(if (fromStart) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 32.dp),
        enter = slideInHorizontally(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)) { edge * it * 2 } + fadeIn(),
        exit = slideOutHorizontally(spring(stiffness = Spring.StiffnessMedium)) { edge * it * 2 } + fadeOut(),
    ) {
        LevelIndicator(shown, icon, stringResource(label))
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
private fun LevelIndicator(level: Float, @DrawableRes icon: Int, description: String) {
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
            Icon(painterResource(icon), description, Modifier.size(20.dp), tint = VynoxTheme.colors.textPrimary)
        }
    }
}

@Preview(backgroundColor = 0xFF303036, showBackground = true, widthDp = 400, heightDp = 225)
@Composable
private fun GestureIndicatorsPreview() {
    VynoxTheme {
        Box(Modifier.fillMaxSize()) {
            GestureIndicators(PlayerGestureState().apply { boosting = true; brightness = 0.6f; volume = 0.3f })
        }
    }
}
