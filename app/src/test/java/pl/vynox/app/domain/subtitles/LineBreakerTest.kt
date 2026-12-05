package pl.vynox.app.domain.subtitles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LineBreakerTest {
    private val nbsp = Char(0xA0)

    private fun lines(text: String): List<String> = breakLines(text).replace(nbsp, ' ').lines()

    @Test
    fun shortTextStaysInOneLine() {
        assertEquals("To się zmieści.", breakLines("  To się\nzmieści. "))
    }

    @Test
    fun longTextSplitsIntoBalancedLines() {
        assertEquals(
            listOf("Wczoraj wieczorem długo rozmawialiśmy", "o tym, co zrobić z tą starą szopą"),
            lines("Wczoraj wieczorem długo rozmawialiśmy o tym, co zrobić z tą starą szopą"),
        )
    }

    @Test
    fun oneLetterWordsNeverEndLine() {
        val samples = listOf(
            "Poszedłem wczoraj do sklepu po bułki i w drodze powrotnej spotkałem sąsiada",
            "Mówili długo o pogodzie, o cenach, a potem jeszcze o tym, co słychać u rodziny",
            "Nie wiedziałem, że trzeba tam jechać z dokumentami i z dowodem w kieszeni",
            "Wszyscy czekali na wynik, a w końcu okazało się, że nikt nie wygrał u nas",
        )
        samples.forEach { sample ->
            val broken = lines(sample)
            assertTrue(sample, broken.size == 2 && broken.all { it.length <= MAX_LINE_WIDTH })
            assertTrue(broken.joinToString("|"), broken.none { it.substringAfterLast(' ').length == 1 })
            assertEquals(sample, broken.joinToString(" "))
        }
        // Twarda spacja trzyma spójnik przy następnym wyrazie także wtedy, gdy ekran sam zawinie linię
        assertEquals("kot i${nbsp}pies", breakLines("kot i pies"))
    }

    @Test
    fun breakPrefersPunctuation() {
        assertEquals(listOf("Rzeczywiście, jak wystartuje,", "to słuchajcie,"), lines("Rzeczywiście, jak wystartuje, to słuchajcie,"))
    }

    @Test
    fun dialogueLinesStaySeparate() {
        assertEquals(listOf("- Gdzie byłeś?", "- W domu."), lines("- Gdzie byłeś?\n- W domu."))
        assertEquals(listOf("– Tak.", "– Nie."), lines("– Tak.\n– Nie."))
    }

    @Test
    fun veryLongTextGetsThirdLineInsteadOfOverflow() {
        val text = List(12) { "dwanaście" }.joinToString(" ")
        val broken = lines(text)
        assertEquals(3, broken.size)
        assertTrue(broken.all { it.length <= MAX_LINE_WIDTH })
    }

    @Test
    fun wideScriptsCountDoubleAndBreakBetweenCharacters() {
        assertEquals(8, displayWidth("こんにちは") - 2)
        val broken = breakLines("皆さん、こんにちは。今週のニュース解説へようこそナリティのケ太です。").lines()
        assertEquals(2, broken.size)
        assertTrue(broken.all { displayWidth(it) <= MAX_LINE_WIDTH })
        // Znak przestankowy nie zaczyna linii
        assertTrue(broken.none { it.first() in "、。" })
    }

    @Test
    fun captionTextIsCleaned() {
        assertEquals("a & b < c \"d\" 'e' – f", cleanCaptionText("a &amp; b &lt; c &quot;d&quot; &#39;e&#39; &#x2013; <b>f</b>"))
        assertEquals("ab", cleanCaptionText("a" + Char(0x200B) + "b" + Char(0xFEFF)))
        assertEquals("R&D &nieznane;", cleanCaptionText("R&D &nieznane;"))
    }
}
