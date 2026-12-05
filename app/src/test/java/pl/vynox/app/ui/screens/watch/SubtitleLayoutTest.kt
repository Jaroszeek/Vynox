package pl.vynox.app.ui.screens.watch

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.vynox.app.domain.model.CueAlign
import pl.vynox.app.domain.model.CuePlacement
import pl.vynox.app.domain.model.SubtitleCue

class SubtitleLayoutTest {
    private val box = Size(1600f, 900f)
    private val wholeBox = Rect(0f, 0f, 1600f, 900f)

    private fun assertRect(expected: Rect, actual: Rect) {
        assertEquals(expected.left, actual.left, 0.01f)
        assertEquals(expected.top, actual.top, 0.01f)
        assertEquals(expected.right, actual.right, 0.01f)
        assertEquals(expected.bottom, actual.bottom, 0.01f)
    }

    @Test
    fun videoFitsInsidePlayer() {
        assertRect(wholeBox, videoRect(box, 16f / 9f))
        assertRect(wholeBox, videoRect(box, null))
        // Pionowy film ma czarne pasy po bokach, panoramiczny u góry i u dołu
        assertRect(Rect(546.875f, 0f, 1053.125f, 900f), videoRect(box, 9f / 16f))
        assertRect(Rect(0f, 100f, 1600f, 800f), videoRect(box, 16f / 7f))
    }

    @Test
    fun areaStaysInsidePictureAndSafeZone() {
        // Wycięcie aparatu z lewej i pasek gestów u dołu
        val safe = Rect(120f, 0f, 1600f, 860f)
        // Obszar zostaje wyśrodkowany na obrazie, więc wycięcie z lewej zwęża go też z prawej
        assertRect(Rect(165f, 45f, 1435f, 815f), subtitleArea(wholeBox, safe, SubtitleMode.FULLSCREEN))
        // Napisy stoją w obrazie, nie na czarnych pasach pod nim
        assertRect(Rect(35f, 135f, 1565f, 765f), subtitleArea(videoRect(box, 16f / 7f), wholeBox, SubtitleMode.FULLSCREEN))
    }

    @Test
    fun verticalVideoLetsTextUseSideBars() {
        val area = subtitleArea(videoRect(box, 9f / 16f), wholeBox, SubtitleMode.EMBEDDED)
        assertRect(Rect(45f, 45f, 1555f, 855f), area)
    }

    @Test
    fun transcriptCopiesOneCuePerLine() {
        val cues = listOf(SubtitleCue(5_000, 7_000, "Dzień dobry," + '\n' + "jak się masz?"), SubtitleCue(3_725_000, 3_727_000, "w" + Char(0xA0) + "kinie"))
        assertEquals("0:05 Dzień dobry, jak się masz?" + '\n' + "1:02:05 w kinie", transcriptText(cues))
    }

    @Test
    fun authorPlacementIsClampedToFreeSpace() {
        val area = Rect(100f, 50f, 1500f, 850f)
        // Kontrolki zajmują górę i dół
        val limits = area.copy(top = 200f, bottom = 700f)
        val block = Size(400f, 100f)
        val topCenter = CuePlacement(anchorX = 0.5f, anchorY = 0f, x = 0.5f, y = 0f, align = CueAlign.CENTER)
        assertEquals(Offset(600f, 200f), placedOffset(topCenter, block, area, limits))
        val bottomRight = CuePlacement(anchorX = 1f, anchorY = 1f, x = 1f, y = 1f, align = CueAlign.END)
        assertEquals(Offset(1100f, 600f), placedOffset(bottomRight, block, area, limits))
        val middleLeft = CuePlacement(anchorX = 0f, anchorY = 0.5f, x = 0f, y = 0.5f, align = CueAlign.START)
        assertEquals(Offset(100f, 400f), placedOffset(middleLeft, block, area, limits))
        // Blok wyższy niż wolne miejsce zaczyna się od góry, zamiast uciekać poza ekran
        assertEquals(200f, placedOffset(bottomRight, Size(400f, 900f), area, limits).y, 0f)
    }
}
