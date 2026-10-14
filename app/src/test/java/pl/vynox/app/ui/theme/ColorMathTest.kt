package pl.vynox.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorMathTest {

    @Test
    fun blackOnWhiteHasMaximumContrast() {
        assertEquals(21f, contrastRatio(Color.Black, Color.White), 0.01f)
        assertEquals(contrastRatio(Color.White, Color.Black), contrastRatio(Color.Black, Color.White), 0.0001f)
    }

    @Test
    fun ensureContrastLightensOnlyWhenNeeded() {
        val background = Color(0xFF0A0A0C)
        val darkBlue = Color(0xFF1020A0)
        assertTrue(contrastRatio(ensureContrast(darkBlue, background), background) >= MIN_TEXT_CONTRAST)

        val offWhite = Color(0xFFE6E4DF)
        assertEquals(offWhite, ensureContrast(offWhite, background))
    }

    @Test
    fun minGlassAlphaIsTheReadabilityThresholdOverWhite() {
        val tint = Color(0xFF16161A)
        val text = Color(0xFFECEAE5)
        val alpha = minGlassAlpha(tint, text)

        assertTrue(contrastRatio(text, tint.copy(alpha = alpha).compositeOver(Color.White)) >= MIN_TEXT_CONTRAST)
        assertTrue(contrastRatio(text, tint.copy(alpha = alpha - 0.02f).compositeOver(Color.White)) < MIN_TEXT_CONTRAST)
    }

    @Test
    fun hexFormatsAndParses() {
        assertEquals("#E6E4DF", Color(0xFFE6E4DF).toHex())
        assertEquals(Color(0xFFE6E4DF), parseHexColor("#e6e4df"))
        assertEquals(Color(0xFFE6E4DF), parseHexColor(" E6E4DF "))
        listOf("", "#E6E4D", "#E6E4DF0", "#GGGGGG", "-00001", "+12345").forEach { assertNull(it, parseHexColor(it)) }
    }

    @Test
    fun hslMatchesKnownColors() {
        val (hue, saturation, lightness) = Color(0xFFFF0000).toHsl()
        assertEquals(0f, hue, 0.01f)
        assertEquals(1f, saturation, 0.01f)
        assertEquals(0.5f, lightness, 0.01f)
        assertEquals(240f, Color(0xFF0000FF).toHsl()[0], 0.01f)
    }
}
