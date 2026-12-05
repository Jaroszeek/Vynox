package pl.vynox.app.ui.screens.watch

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.vynox.app.domain.model.SubtitleEdge
import pl.vynox.app.domain.model.SubtitlePreset
import pl.vynox.app.domain.model.SubtitleStyle
import pl.vynox.app.ui.theme.MIN_TEXT_CONTRAST
import pl.vynox.app.ui.theme.contrastRatio

class SubtitleStyleTest {
    @Test
    fun presetsKeepTextReadableOnAnyPicture() {
        SubtitlePreset.entries.forEach { preset ->
            val style = preset.applyTo(SubtitleStyle())
            assertEquals("$preset", 1f, style.opacity, 0f)
            // Litery stykają się z obrysem albo z tłem; tło liczymy w najgorszym razie, czyli nad białym obrazem
            val behind = when {
                style.background > 0f -> style.backingColor().copy(alpha = style.background).compositeOver(Color.White)
                else -> style.backingColor()
            }
            assertTrue("$preset: tekst bez obrysu i bez tła", style.edge == SubtitleEdge.OUTLINE || style.background > 0f)
            assertTrue("$preset: kontrast ${contrastRatio(style.textColor(), behind)}", contrastRatio(style.textColor(), behind) >= MIN_TEXT_CONTRAST)
        }
    }

    @Test
    fun presetIsRecognisedWhateverThePosition() {
        val moved = SubtitleStyle(position = 0.6f)
        assertEquals(SubtitlePreset.CLASSIC, SubtitlePreset.of(moved))
        // Preset nie rusza położenia w pionie
        val large = SubtitlePreset.LARGE.applyTo(moved)
        assertEquals(0.6f, large.position, 0f)
        assertEquals(SubtitlePreset.LARGE, SubtitlePreset.of(large))
        assertNull(SubtitlePreset.of(large.copy(size = 1.3f)))
    }

    @Test
    fun darkTextGetsLightOutline() {
        assertEquals(Color.Black, SubtitleStyle().backingColor())
        assertEquals(Color.Black, SubtitleStyle(color = 0xFFFF00).backingColor())
        assertEquals(Color.White, SubtitleStyle(color = 0x000000).backingColor())
        assertEquals(Color.White, SubtitleStyle(color = 0x0000FF).backingColor())
    }
}
