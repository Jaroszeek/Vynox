package pl.vynox.app.domain.subtitles

import pl.vynox.app.domain.model.SubtitleCue

// Progi dobrane na próbkach napisów automatycznych (angielskie bez interpunkcji, polskie, japońskie)

/** Szacowany czas wymówienia jednego znaku (ok. 15 znaków na sekundę); YouTube podaje tylko początki słów. */
private const val MS_PER_CHAR = 65L

/** Cisza po słowie, od której zaczyna się nowa kwestia. */
private const val PAUSE_MS = 700L

/** Zdanie krótsze niż tyle znaków nie kończy kwestii, żeby pojedyncze „Tak.” nie migało osobno. */
private const val MIN_SENTENCE_WIDTH = 25

/** Najdłuższy odstęp między pierwszym a ostatnim słowem kwestii; z czasem na doczytanie daje do 7 s na ekranie. */
private const val MAX_SPAN_MS = 6_000L
private const val MIN_CUE_MS = 1_000L
private const val MAX_CUE_MS = 7_000L

/** Tyle kwestia zostaje po ostatnim słowie; krótszą przerwę do następnej kwestii wypełnia, żeby napisy nie migały. */
private const val LINGER_MS = 700L
private const val BRIDGE_GAP_MS = 1_000L

private const val SENTENCE_END = ".?!…。！？"
private const val CLAUSE_MARK = ",;:、，"

/**
 * Słowo napisów automatycznych (w pismach bez spacji: fragment zdania) z chwilą, w której pada.
 * [soloEndMs] ma tylko wpis bez czasów słów (np. „[Muzyka]”): YouTube podaje wtedy, jak długo ma być widoczny.
 */
internal class SpokenUnit(
    val text: String,
    val startMs: Long,
    val spaceBefore: Boolean,
    val speakerChange: Boolean = false,
    val soloEndMs: Long? = null,
    /** false w tłumaczeniu automatycznym: YouTube rozkłada tam słowa równo w czasie linii, więc przerwy między nimi nic nie znaczą. */
    val timed: Boolean = true,
) {
    val width = displayWidth(text)
}

/**
 * Składa słowa w kwestie do czytania: najwyżej dwie linie, podział przy pauzie w mowie, na końcu zdania
 * i przy zmianie mówiącego, a gdy tekst nie ma interpunkcji, w najlepszym miejscu przed końcem drugiej linii.
 */
internal fun buildPhrases(spoken: List<SpokenUnit>, wordByWord: Boolean = false): List<SubtitleCue> {
    val units = spoken.flatMapIndexed { index, unit -> sentences(unit, spoken.getOrNull(index + 1)?.startMs) }
    val cues = ArrayList<SubtitleCue>()
    var from = 0
    while (from < units.size) {
        var end = from + 1
        while (end < units.size && !breaksBefore(units, from, end) && !tooLong(units, from, end + 1)) end++
        // Kwestia urosła do końca drugiej linii albo 6 s bez naturalnej przerwy: kończy się w najlepszym miejscu
        if (end < units.size && !breaksBefore(units, from, end)) end = bestCut(units, from, end + 1)
        val cue = cue(units, from, end)
        if (wordByWord) cues += revealSteps(cue, units, from, end) else cues += cue
        from = end
    }
    return cues
}

/**
 * Kwestia w trybie „Słowo po słowie”: ten sam tekst i układ linii w krokach, z których każdy odsłania
 * następne słowo w chwili, gdy ono pada. Miejsce na całą kwestię jest zajęte od początku, więc tekst nie przeskakuje.
 */
private fun revealSteps(cue: SubtitleCue, units: List<SpokenUnit>, from: Int, end: Int): List<SubtitleCue> {
    var shown = 0
    return (from until end).map { index ->
        // Złamany tekst różni się od słów tylko odstępami, więc koniec słowa wyznacza liczba pozostałych znaków
        var left = units[index].text.count { !it.isWhitespace() }
        while (left > 0 && shown < cue.text.length) if (!cue.text[shown++].isWhitespace()) left--
        cue.copy(
            startMs = if (index == from) cue.startMs else units[index].startMs,
            endMs = if (index == end - 1) cue.endMs else units[index + 1].startMs,
            shown = shown,
        )
    }.filter { it.endMs > it.startMs }
}

private fun spokenEnd(units: List<SpokenUnit>, index: Int): Long {
    val estimated = units[index].startMs + units[index].width * MS_PER_CHAR
    val next = units.getOrNull(index + 1)?.startMs ?: return estimated
    // Bez prawdziwych czasów słów pauz nie da się poznać: słowo „trwa” do następnego
    return if (units[index].timed) minOf(estimated, next) else next
}

private fun pauseBefore(units: List<SpokenUnit>, index: Int): Long = units[index].startMs - spokenEnd(units, index - 1)

private fun text(units: List<SpokenUnit>, from: Int, end: Int): String = buildString {
    for (index in from until end) {
        val unit = units[index]
        // W pismach bez spacji kolejne wpisy YouTube stykają się bez odstępu
        if (isNotEmpty() && unit.spaceBefore && !(isWide(last()) || isWide(unit.text.first()))) append(' ')
        append(unit.text)
    }
}

private fun width(units: List<SpokenUnit>, from: Int, end: Int): Int = (from until end).sumOf { units[it].width + 1 } - 1

/** Naturalny koniec kwestii zaczętej w [from] przed słowem [index]: zmiana mówiącego, pauza albo koniec zdania. */
private fun breaksBefore(units: List<SpokenUnit>, from: Int, index: Int): Boolean =
    units[index].speakerChange ||
        pauseBefore(units, index) >= PAUSE_MS ||
        (units[index - 1].text.last() in SENTENCE_END && width(units, from, index) >= MIN_SENTENCE_WIDTH)

private fun tooLong(units: List<SpokenUnit>, from: Int, end: Int): Boolean =
    units[end - 1].startMs - units[from].startMs > MAX_SPAN_MS ||
        (width(units, from, end) > MAX_LINE_WIDTH && !fitsTwoLines(text(units, from, end)))

/** Najlepszy koniec kwestii [from]..[limit]: po pauzie albo znaku przestankowym, możliwie późno, nie po spójniku. */
private fun bestCut(units: List<SpokenUnit>, from: Int, limit: Int): Int = (from + 1 until limit).maxBy { cut ->
    val last = units[cut - 1].text
    val pause = pauseBefore(units, cut).coerceIn(0L, PAUSE_MS) * 3f / PAUSE_MS
    val mark = when {
        last.last() in SENTENCE_END -> 4f
        last.last() in CLAUSE_MARK -> 2f
        else -> 0f
    }
    // Im więcej słów zostaje na następną kwestię, tym gorzej; kwestia z jednego krótkiego słowa też
    val carried = width(units, cut, limit) * 2f / MAX_LINE_WIDTH
    val orphan = if (width(units, from, cut) < MIN_SENTENCE_WIDTH) 3f else 0f
    val dangling = if (last.length == 1 && last.first().isLetter() && !isWide(last.first())) 3f else 0f
    pause + mark - carried - orphan - dangling
}

private fun cue(units: List<SpokenUnit>, from: Int, end: Int): SubtitleCue {
    val start = units[from].startMs
    val next = units.getOrNull(end)?.startMs ?: Long.MAX_VALUE
    val spoken = maxOf(spokenEnd(units, end - 1) + LINGER_MS, units[end - 1].soloEndMs ?: 0L, start + MIN_CUE_MS)
    val shown = if (next - spoken < BRIDGE_GAP_MS) next else spoken
    return SubtitleCue(start, shown.coerceAtMost(minOf(next, start + MAX_CUE_MS)), breakLines(text(units, from, end)))
}

/**
 * W pismach bez spacji YouTube podaje całe zdania jednym wpisem. Dzielimy go po znakach końca zdania,
 * a czas (do [nextStartMs]) rozkładamy proporcjonalnie do długości, żeby kwestie mogły kończyć się razem ze zdaniem.
 */
private fun sentences(unit: SpokenUnit, nextStartMs: Long?): List<SpokenUnit> {
    if (unit.text.none(::isWide)) return listOf(unit)
    val parts = ArrayList<String>()
    var start = 0
    unit.text.forEachIndexed { index, char ->
        val next = unit.text.getOrNull(index + 1)
        if (char in SENTENCE_END && next != null && next !in SENTENCE_END && next !in CLOSING) {
            parts += unit.text.substring(start, index + 1)
            start = index + 1
        }
    }
    parts += unit.text.substring(start)
    if (parts.size == 1) return listOf(unit)
    val perChar = nextStartMs?.let { minOf(MS_PER_CHAR, (it - unit.startMs) / unit.width.coerceAtLeast(1)) } ?: MS_PER_CHAR
    var offset = 0L
    return parts.mapIndexed { index, part ->
        SpokenUnit(
            text = part,
            startMs = unit.startMs + offset,
            spaceBefore = unit.spaceBefore && index == 0,
            speakerChange = unit.speakerChange && index == 0,
            soloEndMs = unit.soloEndMs.takeIf { index == parts.lastIndex },
            timed = unit.timed,
        ).also { offset += it.width * perChar }
    }
}
