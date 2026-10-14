package pl.vynox.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.vynox.app.domain.model.AppSettings
import pl.vynox.app.domain.model.AppTheme

class VynoxColorsTest {

    private val defaultAccent = Color(AppSettings.DEFAULT_ACCENT)

    @Test
    fun presetThemesAreReadable() {
        AppTheme.entries.forEach { assertReadable(vynoxColors(it, defaultAccent), it.name) }
    }

    @Test
    fun anyCustomAccentGivesReadablePalette() {
        for (hue in 0 until 360 step 15) {
            for (saturation in listOf(0f, 0.5f, 1f)) {
                for (lightness in listOf(0f, 0.1f, 0.3f, 0.5f, 0.7f, 0.9f, 1f)) {
                    val accent = Color.hsl(hue.toFloat(), saturation, lightness)
                    assertReadable(vynoxColors(AppTheme.CUSTOM, accent), "hsl($hue, $saturation, $lightness)")
                }
            }
        }
    }

    @Test
    fun glassKeepsTextReadableOverWhiteAtMaximumTransparency() {
        AppTheme.entries.forEach { theme ->
            val colors = vynoxColors(theme, defaultAccent)
            val tint = glassStyle(colors, transparency = 1f).tint
            val ratio = contrastRatio(colors.textPrimary, tint.compositeOver(Color.White))
            assertTrue("$theme: $ratio", ratio >= MIN_TEXT_CONTRAST - 0.01f)
        }
    }

    private fun assertReadable(colors: VynoxColors, label: String) {
        mapOf(
            "textPrimary/background" to contrastRatio(colors.textPrimary, colors.background),
            "textPrimary/surface" to contrastRatio(colors.textPrimary, colors.surface),
            "textSecondary/surface" to contrastRatio(colors.textSecondary, colors.surface),
            "accent/background" to contrastRatio(colors.accent, colors.background),
            "onAccent/accent" to contrastRatio(colors.onAccent, colors.accent),
        ).forEach { (pair, ratio) -> assertTrue("$label $pair = $ratio", ratio >= MIN_TEXT_CONTRAST - 0.01f) }
    }
}
