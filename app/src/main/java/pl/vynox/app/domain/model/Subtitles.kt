package pl.vynox.app.domain.model

/** Kwestia napisów gotowa do narysowania: [text] ma już linie złamane przez Vynox (`\n`). */
data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    /** Style autora napisów na fragmentach [text]; puste w napisach automatycznych. */
    val spans: List<CueSpan> = emptyList(),
    /** Miejsce wskazane przez autora; null to dół obrazu, pośrodku. */
    val placement: CuePlacement? = null,
    /** Tyle znaków od początku już widać; reszta zajmuje swoje miejsce i czeka na swoje słowo (tryb „Słowo po słowie”). */
    val shown: Int = text.length,
)

/** Styl autora na znakach [start] (włącznie) do [end] (bez niego); [color] to RGB bez kanału alfa. */
data class CueSpan(val start: Int, val end: Int, val bold: Boolean, val italic: Boolean, val color: Int?)

/**
 * Położenie kwestii: punkt tekstu ([anchorX], [anchorY]: 0 = lewa lub górna krawędź, 0,5 = środek,
 * 1 = prawa lub dolna) przypięty w miejscu obrazu ([x], [y] jako ułamki 0..1).
 */
data class CuePlacement(val anchorX: Float, val anchorY: Float, val x: Float, val y: Float, val align: CueAlign)

enum class CueAlign { START, CENTER, END }

/** Ścieżka audio, która właśnie gra: od niej zależy, czy napisy włączają się same (dubbing). */
data class PlayingAudio(val languageTag: String?, val dubbed: Boolean)
