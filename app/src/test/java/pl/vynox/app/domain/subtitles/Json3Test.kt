package pl.vynox.app.domain.subtitles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.vynox.app.domain.model.CueAlign
import pl.vynox.app.domain.model.CuePlacement
import pl.vynox.app.domain.model.CueSpan
import pl.vynox.app.domain.model.SubtitleCue

/** Próbki w `resources/subtitles` to początki prawdziwych ścieżek YouTube w formacie json3. */
class Json3Test {
    private fun fixture(name: String): String = javaClass.getResource("/subtitles/$name.json")!!.readText()

    // Twarda spacja po jednoliterowych wyrazach ma osobny test (LineBreakerTest); tu porównujemy sam tekst
    private fun parse(json: String, auto: Boolean, options: CueOptions = CueOptions(), translated: Boolean = false): List<SubtitleCue> =
        parseJson3(json, auto, options, translated).map { it.copy(text = it.text.replace(Char(0xA0), ' ')) }

    private fun auto(name: String): List<SubtitleCue> = parse(fixture(name), auto = true)

    private fun assertReadable(cues: List<SubtitleCue>) {
        cues.forEach { cue ->
            val lines = cue.text.lines()
            assertTrue("więcej niż dwie linie: ${cue.text}", lines.size <= 2)
            assertTrue("za długa linia: ${cue.text}", lines.all { displayWidth(it) <= MAX_LINE_WIDTH })
            assertTrue("zły czas: $cue", cue.endMs - cue.startMs in 1_000..7_000)
        }
        cues.zipWithNext { first, second -> assertTrue("kwestie nachodzą na siebie: $first, $second", first.endMs <= second.startMs) }
    }

    @Test
    fun autoCaptionsWithoutPunctuationBecomePhrases() {
        val cues = auto("asr_en_plain")
        assertReadable(cues)
        assertEquals("javascript a high level single threaded\ngarbage collected interpreted or just", cues[0].text)
        assertEquals("in time compiled prototype-based\nmulti-paradigm dynamic language with", cues[1].text)
        // Przewijane okno YouTube pokazuje każdą linię dwa razy; u nas każde słowo pada raz
        val words = cues.joinToString(" ") { it.text.replace('\n', ' ') }
        assertTrue(words.startsWith("javascript a high level single threaded garbage collected interpreted or just in time compiled"))
        assertEquals(1, Regex("brendan ike").findAll(words).count())
    }

    @Test
    fun autoCaptionsEndWithSentenceAndPause() {
        val texts = auto("asr_pl").also(::assertReadable).map { it.text }
        assertEquals("Słuchajcie, ja kandyduję na prezydenta,\na robimy jeszcze w kampanii reality show,", texts[0])
        assertEquals("casting na pierwszą damę.", texts[1])
        assertEquals("Rzeczywiście, jak wystartuje,\nto słuchajcie,", texts[2])
        // „>>” oznacza zmianę mówiącego: zaczyna nową kwestię i nie trafia do tekstu
        assertTrue("Ja sobie pomyślałem, co," in texts)
        assertTrue(texts.none { ">>" in it })
    }

    @Test
    fun translatedAutoCaptionsKeepSpacesBetweenWords() {
        // W tłumaczeniu automatycznym odstęp stoi po słowie, a nie przed nim
        // Słowa są tam rozłożone równo w czasie linii, więc przerw między nimi nie bierzemy za pauzy w mowie
        val cues = parse(fixture("asr_translated_pl"), auto = true, translated = true)
        assertReadable(cues)
        assertTrue(cues[0].text, cues[0].text.startsWith("JavaScript to jednowątkowy,"))
        assertTrue(cues.all { it.text.length > 30 })
        assertTrue(cues.all { cue -> cue.text.split(' ', '\n').all { it.length < 25 } })
    }

    @Test
    fun pauseInSpeechSplitsPhrases() {
        val cues = auto("asr_en_pauses")
        assertReadable(cues)
        // Opis dźwięku bez czasów słów zostaje tak długo, jak podaje YouTube
        assertEquals(SubtitleCue(6_260, 10_140, "[Music]"), cues[0])
        assertEquals(listOf("good morning", "how are you", "it's been great hasn't it"), cues.subList(1, 4).map { it.text })
    }

    @Test
    fun scriptWithoutSpacesBreaksAfterPunctuation() {
        val cues = auto("asr_ja")
        assertReadable(cues)
        assertEquals("同じくゆです。\nこのポッドキャストでは日本と世界の", cues[1].text)
        assertEquals("うん。そうですね。", cues[6].text)
    }

    @Test
    fun manualCaptionsKeepAuthorStyleAndPlacement() {
        val cues = parse(fixture("manual_styled"), auto = false)
        // Ta sama kwestia wpisana dwa razy (obrys i cień) oraz przezroczyste wypełniacze znikają
        assertEquals(listOf("we meet again", "yes"), cues.take(2).map { it.text })
        assertEquals(cues.size, cues.distinctBy { it.startMs }.size)
        val bottomLeft = CuePlacement(anchorX = 0f, anchorY = 1f, x = 0f, y = 1f, align = CueAlign.START)
        assertEquals(SubtitleCue(1, 551, "we meet again", listOf(CueSpan(0, 13, bold = true, italic = false, color = null)), bottomLeft), cues[0])
        assertEquals(listOf(CueSpan(0, 3, bold = true, italic = true, color = 0x8511D3)), cues[1].spans)
        assertEquals("bye bye Windows (C:) drive\ni say gooooodbyeeee :) fat32", cues[4].text)
    }

    @Test
    fun televisionCaptionsLoseColumnGridAndRepeatedLines() {
        val cues = parse(fixture("manual_windows"), auto = false)
        assertTrue(cues.all { it.placement == null })
        assertEquals(">> Stephen: WELCOME TO THE\nLATE SHOWMENT I'M YOUR HOST,", cues[0].text)
        assertEquals("(LAUGHTER)", cues[5].text)
    }

    @Test
    fun manualCueTextIsCleaned() {
        val json = """{"events":[
            {"tStartMs":1000,"dDurationMs":2000,"segs":[{"utf8":"Tom &amp; Jerry&nbsp;&#8211; <i>odcinek</i> 1\nw kinie"}]},
            {"tStartMs":4000,"dDurationMs":1500,"wpWinPosId":1,"segs":[{"utf8":"- Idziesz?\n- Nie."}]},
            {"tStartMs":6000,"segs":[{"utf8":"bez czasu"}]}
        ],"wpWinPositions":[{},{"apPoint":1,"ahHorPos":50,"avVerPos":10}]}"""
        val cues = parse(json, auto = false)
        assertEquals("Tom & Jerry – odcinek 1 w kinie", cues[0].text)
        assertNull(cues[0].placement)
        // Linie dialogu zostają osobno, a pozycja autora (u góry obrazu) przy kwestii
        assertEquals("- Idziesz?\n- Nie.", cues[1].text)
        assertEquals(CuePlacement(anchorX = 0.5f, anchorY = 0f, x = 0.5f, y = 0.1f, align = CueAlign.CENTER), cues[1].placement)
        assertEquals(9_000, cues[2].endMs)
    }

    @Test
    fun wordByWordRevealsTheSamePhrases() {
        listOf("asr_en_plain", "asr_pl", "asr_ja", "asr_en_pauses").forEach { name ->
            val phrases = parseJson3(fixture(name), autoGenerated = true)
            val steps = parseJson3(fixture(name), autoGenerated = true, CueOptions(wordByWord = true))
            steps.zipWithNext { first, second -> assertTrue("$name: kroki nachodzą na siebie", first.endMs <= second.startMs) }
            phrases.forEach { phrase ->
                val own = steps.filter { it.startMs >= phrase.startMs && it.endMs <= phrase.endMs }
                // Układ linii jest od początku taki jak w całej kwestii, więc tekst nie przeskakuje
                assertTrue("$name: $phrase", own.isNotEmpty() && own.all { it.text == phrase.text })
                assertEquals(phrase.startMs, own.first().startMs)
                assertEquals(phrase.endMs, own.last().endMs)
                assertEquals(phrase.text.length, own.last().shown)
                own.zipWithNext { first, second ->
                    assertEquals(first.endMs, second.startMs)
                    assertTrue(first.shown < second.shown)
                }
            }
            assertEquals(steps.size, phrases.sumOf { phrase -> steps.count { it.startMs >= phrase.startMs && it.endMs <= phrase.endMs } })
        }
        val words = parseJson3(fixture("asr_en_pauses"), autoGenerated = true, CueOptions(wordByWord = true))
        assertEquals(listOf(4, 12), words.filter { it.text == "good morning" }.map { it.shown })
    }

    @Test
    fun soundDescriptionsCanBeHidden() {
        val hide = CueOptions(hideSounds = true)
        val auto = parseJson3(fixture("asr_en_pauses"), autoGenerated = true, hide)
        assertEquals("good morning", auto[0].text)
        assertTrue(auto.none { "[" in it.text })
        assertTrue(parseJson3(fixture("manual_windows"), autoGenerated = false, hide).none { "LAUGHTER" in it.text })

        val json = """{"pens":[{},{"bAttr":1}],"events":[
            {"tStartMs":0,"dDurationMs":1000,"segs":[{"utf8":"[drzwi] "},{"utf8":"Stój!","pPenId":1},{"utf8":" (krzyk)"}]},
            {"tStartMs":2000,"dDurationMs":1000,"segs":[{"utf8":"♪ ♪"}]},
            {"tStartMs":4000,"dDurationMs":1000,"segs":[{"utf8":"- [wzdycha]\n- No dobrze."}]},
            {"tStartMs":6000,"dDurationMs":1000,"segs":[{"utf8":"co to [ __ ] jest ♪"}]}
        ]}"""
        val manual = parse(json, auto = false, hide)
        // Styl autora zostaje na swoim słowie, choć przed nim zniknął opis
        assertEquals(SubtitleCue(0, 1_000, "Stój!", listOf(CueSpan(0, 5, bold = true, italic = false, color = null))), manual[0])
        // Nawias bez liter to wykropkowane słowo, a nuta przy tekście to śpiew: oba zostają
        assertEquals(listOf("Stój!", "- No dobrze.", "co to [ __ ] jest ♪"), manual.map { it.text })
        assertEquals(4, parseJson3(json, autoGenerated = false).size)
    }

    @Test
    fun ownStyleDropsAuthorStyleAndPlacement() {
        val cues = parseJson3(fixture("manual_styled"), autoGenerated = false, CueOptions(ownStyle = true))
        assertTrue(cues.isNotEmpty() && cues.all { it.spans.isEmpty() && it.placement == null })
    }

    @Test
    fun stylesFollowTextAfterLineBreaking() {
        val raw = "Ala  ma\nkota"
        val spans = remapSpans(raw, "Ala ma kota", listOf(CueSpan(5, 12, bold = true, italic = false, color = null)))
        assertEquals(listOf(CueSpan(4, 11, bold = true, italic = false, color = null)), spans)
    }
}
