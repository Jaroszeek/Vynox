package pl.vynox.app.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.util.lerp
import pl.vynox.app.domain.model.AppSettings
import pl.vynox.app.domain.model.AppTheme

/** Wygląd szkła wyliczony z motywu i suwaka przezroczystości. */
@Immutable
data class GlassStyle(
    /** Wypełnienie szkła z już nałożoną przezroczystością. */
    val tint: Color,
)

// Przy pełnym zabarwieniu szkło wciąż minimalnie prześwituje
private const val MAX_GLASS_ALPHA = 0.94f

internal fun glassStyle(colors: VynoxColors, transparency: Float): GlassStyle {
    val minAlpha = minGlassAlpha(colors.glassTint, colors.textPrimary)
    val alpha = lerp(MAX_GLASS_ALPHA, minAlpha, transparency.coerceIn(0f, 1f))
    return GlassStyle(tint = colors.glassTint.copy(alpha = alpha))
}

private val DefaultSettings = AppSettings()
private val DefaultColors = vynoxColors(DefaultSettings.theme, Color(DefaultSettings.customAccent))

private val LocalVynoxColors = staticCompositionLocalOf { DefaultColors }
private val LocalGlassStyle = staticCompositionLocalOf { glassStyle(DefaultColors, DefaultSettings.glassTransparency) }

@Composable
fun VynoxTheme(
    theme: AppTheme = DefaultSettings.theme,
    customAccent: Color = Color(DefaultSettings.customAccent),
    glassTransparency: Float = DefaultSettings.glassTransparency,
    content: @Composable () -> Unit,
) {
    val colors = remember(theme, customAccent) { vynoxColors(theme, customAccent) }
    val glass = remember(colors, glassTransparency) { glassStyle(colors, glassTransparency) }
    val colorScheme = remember(colors) { colors.toColorScheme() }
    CompositionLocalProvider(LocalVynoxColors provides colors, LocalGlassStyle provides glass) {
        MaterialTheme(colorScheme = colorScheme, typography = VynoxTypography) {
            CompositionLocalProvider(LocalContentColor provides colors.textPrimary, content = content)
        }
    }
}

@Composable
fun VynoxTheme(settings: AppSettings, content: @Composable () -> Unit) {
    VynoxTheme(settings.theme, Color(settings.customAccent), settings.glassTransparency, content)
}

/**
 * Szkło bez rozmycia nad ruchomą, wyraźną treścią (np. arkusz nad ekranem filmu): prawie kryjące,
 * bo bez rozmycia tekst spod spodu nakładałby się na tekst panelu.
 */
@Composable
internal fun DenseGlass(content: @Composable () -> Unit) {
    val glass = LocalGlassStyle.current
    CompositionLocalProvider(LocalGlassStyle provides glass.copy(tint = glass.tint.copy(alpha = MAX_GLASS_ALPHA)), content = content)
}

object VynoxTheme {
    val colors: VynoxColors
        @Composable @ReadOnlyComposable get() = LocalVynoxColors.current

    val glass: GlassStyle
        @Composable @ReadOnlyComposable get() = LocalGlassStyle.current
}
