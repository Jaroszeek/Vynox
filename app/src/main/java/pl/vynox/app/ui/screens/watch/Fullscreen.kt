package pl.vynox.app.ui.screens.watch

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.provider.Settings
import android.view.OrientationEventListener
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

// Od tej najmniejszej szerokości ekranu urządzenie jest tabletem (systemowy próg sw600dp)
private const val TABLET_MIN_WIDTH_DP = 600

/** Pełny ekran filmu; wejście i wyjście także po obróceniu telefonu (gdy włączone w ustawieniach i w systemie). */
@Stable
class FullscreenState internal constructor(
    private val fullscreen: MutableState<Boolean>,
    private val pendingLock: MutableState<Int?>,
) {
    val isFullscreen: Boolean get() = fullscreen.value

    internal var rotationAllowed = false
    internal var landscapeDevice = false
    internal var landscapeVideo = true

    fun enter() {
        fullscreen.value = true
        // Obracamy do poziomu, a po fizycznym obróceniu telefonu oddajemy sterowanie czujnikowi
        if (rotationAllowed && landscapeVideo && !landscapeDevice) pendingLock.value = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    fun exit() {
        fullscreen.value = false
        // Bez blokady telefon trzymany poziomo od razu wróciłby do pełnego ekranu
        if (rotationAllowed && landscapeDevice) pendingLock.value = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    fun toggle() = if (isFullscreen) exit() else enter()
}

/**
 * @param visible ekran filmu jest otwarty; po zamknięciu aplikacja wraca do zwykłej orientacji
 * @param autoRotate ustawienie „Pełny ekran po obróceniu telefonu”
 */
@Composable
fun rememberFullscreenState(visible: Boolean, autoRotate: Boolean, landscapeVideo: Boolean): FullscreenState {
    val activity = LocalActivity.current
    val fullscreen = rememberSaveable { mutableStateOf(false) }
    val pendingLock = remember { mutableStateOf<Int?>(null) }
    val state = remember { FullscreenState(fullscreen, pendingLock) }
    val landscapeDevice = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val systemRotation = activity?.let { Settings.System.getInt(it.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1 } == true
    // Na tablecie ekran filmu działa w obu orientacjach, więc pełny ekran włącza tylko przycisk,
    // a orientacji nie blokujemy (blokada pionu zabrałaby układ z panelem bocznym)
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= TABLET_MIN_WIDTH_DP
    state.rotationAllowed = autoRotate && systemRotation && !tablet
    state.landscapeDevice = landscapeDevice
    state.landscapeVideo = landscapeVideo

    LaunchedEffect(visible) { if (!visible) fullscreen.value = false }
    LaunchedEffect(landscapeDevice, visible) {
        if (visible && state.rotationAllowed && pendingLock.value == null) fullscreen.value = landscapeDevice
    }
    UnlockWhenRotated(pendingLock)
    ImmersiveMode(fullscreen.value)

    val lock by pendingLock
    val requested = when {
        !visible || tablet -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        state.rotationAllowed -> lock ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        fullscreen.value && landscapeVideo -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }
    LaunchedEffect(activity, requested) { activity?.requestedOrientation = requested }
    DisposableEffect(activity) {
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    return state
}

/** Zdejmuje tymczasową blokadę orientacji, gdy telefon fizycznie znajdzie się w docelowym położeniu. */
@Composable
private fun UnlockWhenRotated(pendingLock: MutableState<Int?>) {
    val activity = LocalActivity.current ?: return
    val target = pendingLock.value ?: return
    DisposableEffect(target) {
        val listener = object : OrientationEventListener(activity) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                val landscape = degrees in 60..120 || degrees in 240..300
                val portrait = degrees <= 30 || degrees >= 330
                val reached = if (target == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) portrait else landscape
                if (reached) pendingLock.value = null
            }
        }
        listener.enable()
        onDispose { listener.disable() }
    }
}

@Composable
private fun ImmersiveMode(enabled: Boolean) {
    val activity = LocalActivity.current ?: return
    DisposableEffect(enabled) {
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (enabled) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
