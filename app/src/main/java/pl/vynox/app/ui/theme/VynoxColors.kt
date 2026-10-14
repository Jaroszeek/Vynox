package pl.vynox.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import pl.vynox.app.domain.model.AppTheme

/** Tokeny kolorów Vynox; komponenty biorą kolory wyłącznie stąd. */
@Immutable
data class VynoxColors(
    val background: Color,
    val surface: Color,
    /** Akcent zawsze czytelny na tle (min. 4.5:1); służy też jako kolor poświaty. */
    val accent: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    /** Bazowe zabarwienie szkła; przezroczystość dokłada [GlassStyle]. */
    val glassTint: Color,
    val outline: Color,
    val error: Color,
)

private val OffWhite = Color(0xFFE6E4DF)
private val TextPrimary = Color(0xFFECEAE5)
private val TextSecondary = Color(0xFF9B9993)
private val Error = Color(0xFFF2B8B5)

internal fun vynoxColors(theme: AppTheme, customAccent: Color): VynoxColors = when (theme) {
    AppTheme.DARK -> palette(background = Color(0xFF0A0A0C), accent = OffWhite)
    AppTheme.OLED -> palette(background = Color.Black, accent = OffWhite, glassTint = Color.Black)
    AppTheme.MIDNIGHT -> palette(background = Color(0xFF070A12), accent = Color(0xFFA9C7FF))
    AppTheme.AMBER -> palette(background = Color(0xFF0D0B08), accent = Color(0xFFE2C394))
    AppTheme.SAGE -> palette(background = Color(0xFF090C0A), accent = Color(0xFFB4CBB0))
    AppTheme.AMETHYST -> palette(background = Color(0xFF0B0A10), accent = Color(0xFFC9BEF5))
    AppTheme.CUSTOM -> customPalette(customAccent)
}

private fun customPalette(accent: Color): VynoxColors {
    val (hue, saturation) = accent.toHsl()
    // Tło to prawie czarny odcień barwy akcentu, dzięki czemu każdy wybrany kolor daje spójną paletę
    return palette(background = Color.hsl(hue, saturation * 0.45f, 0.045f), accent = accent)
}

private fun palette(
    background: Color,
    accent: Color,
    glassTint: Color = lerp(background, accent, 0.08f),
): VynoxColors {
    val readableAccent = ensureContrast(accent.copy(alpha = 1f), background)
    val surface = lerp(lerp(background, accent, 0.06f), Color.White, 0.04f)
    return VynoxColors(
        background = background,
        surface = surface,
        accent = readableAccent,
        // Kontrast działa w obie strony: tło jest czytelne na akcencie, skoro akcent jest czytelny na tle
        onAccent = background,
        textPrimary = TextPrimary,
        textSecondary = ensureContrast(lerp(TextSecondary, readableAccent, 0.15f), surface),
        glassTint = glassTint,
        outline = lerp(background, readableAccent, 0.22f),
        error = Error,
    )
}

internal fun VynoxColors.toColorScheme(): ColorScheme = darkColorScheme(
    primary = accent,
    onPrimary = onAccent,
    secondary = accent,
    onSecondary = onAccent,
    background = background,
    onBackground = textPrimary,
    surface = surface,
    onSurface = textPrimary,
    surfaceVariant = surface,
    onSurfaceVariant = textSecondary,
    surfaceContainer = surface,
    outline = outline,
    outlineVariant = outline,
    error = error,
)
