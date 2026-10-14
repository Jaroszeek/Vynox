package pl.vynox.app.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import pl.vynox.app.ui.theme.DenseGlass
import pl.vynox.app.ui.theme.VynoxTheme

/** Tło do rozmycia; null wewnątrz treści, bo szkło nie może próbkować warstwy, w której samo leży. */
internal val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

internal val LocalOverlayHost = staticCompositionLocalOf<OverlayHost?> { null }

internal class OverlayHost {
    val entries = mutableStateListOf<State<@Composable () -> Unit>>()

    /** Ostatnie dotknięcie ekranu: z tego miejsca „rozlewają się” dialogi i arkusze. */
    var lastPress by mutableStateOf(Offset.Unspecified)

    /** Ekran zasłania [OpaquePanel], więc nakładki nie mają czego rozmywać, a treść znika dla TalkBack. */
    var flatGlass by mutableStateOf(false)
}

/**
 * Korzeń ekranu ze szkłem. [content] to warstwa, którą szkło rozmywa; [chrome] (paski, mini-player)
 * oraz nakładki ([GlassDialog], [GlassBottomSheet], [GlassDrawer]) leżą nad nią.
 */
@Composable
fun GlassScaffold(
    modifier: Modifier = Modifier,
    chrome: @Composable BoxScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val backdrop = rememberLayerBackdrop()
    val host = remember { OverlayHost() }
    Box(modifier.fillMaxSize().trackPresses(host)) {
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
                .background(VynoxTheme.colors.background)
                // Zasłoniętej treści TalkBack nie może czytać
                .then(if (host.flatGlass) Modifier.clearAndSetSemantics { } else Modifier),
        ) {
            CompositionLocalProvider(LocalBackdrop provides null, LocalOverlayHost provides host, content = content)
        }
        StatusBarScrim()
        CompositionLocalProvider(LocalBackdrop provides backdrop, LocalOverlayHost provides host) {
            chrome()
            if (host.flatGlass) {
                CompositionLocalProvider(LocalBackdrop provides null) { DenseGlass { OverlayEntries(host) } }
            } else {
                OverlayEntries(host)
            }
        }
    }
}

@Composable
private fun OverlayEntries(host: OverlayHost) {
    host.entries.forEach { entry -> key(entry) { entry.value() } }
}

// Treść przewijana pod paskiem stanu nie może zlewać się z zegarem i ikonami systemu
@Composable
private fun StatusBarScrim() {
    val background = VynoxTheme.colors.background
    Box(
        Modifier
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars.add(WindowInsets(top = 24.dp)))
            .background(Brush.verticalGradient(listOf(background.copy(alpha = 0.85f), Color.Transparent))),
    )
}

/** Paski systemowe i wycięcie aparatu, ale bez klawiatury: paski i menu nie podskakują nad nią. */
internal val BarInsets: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

/**
 * Nieprzezroczysty panel nad całym ekranem (np. ekran filmu). Gdy [covers], ekran pod nim znika
 * dla TalkBack, a szkło nakładek otwartych nad panelem jest płaskie: rozmycie pokazałoby ekran
 * spod panelu, którego użytkownik nie widzi. Szkło wewnątrz panelu jest płaskie zawsze, bo panel
 * z wideo nie może być tłem do rozmycia (SurfaceView rysowane w kilku miejscach skacze).
 */
@Composable
fun OpaquePanel(covers: Boolean, content: @Composable () -> Unit) {
    val host = LocalOverlayHost.current
    DisposableEffect(host, covers) {
        host?.flatGlass = covers
        onDispose { host?.flatGlass = false }
    }
    FlatGlass(content)
}

/** Szkło bez rozmycia dla [content], np. kontrolki nad wideo, którego żadne szkło nie próbkuje. */
@Composable
fun FlatGlass(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBackdrop provides null, content = content)
}

/** Wyświetla [content] na poziomie [GlassScaffold], nad paskami, dopóki ten composable jest w kompozycji. */
@Composable
internal fun Overlay(content: @Composable () -> Unit) {
    val host = checkNotNull(LocalOverlayHost.current) { "Overlay musi leżeć wewnątrz GlassScaffold" }
    val latest = rememberUpdatedState(content)
    DisposableEffect(host) {
        host.entries += latest
        onDispose { host.entries -= latest }
    }
}

private fun Modifier.trackPresses(host: OverlayHost) = pointerInput(host) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.firstOrNull { it.changedToDownIgnoreConsumed() }?.let { host.lastPress = it.position }
        }
    }
}
