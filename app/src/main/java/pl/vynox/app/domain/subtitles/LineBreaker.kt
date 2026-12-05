package pl.vynox.app.domain.subtitles

/** Długość linii napisów, powyżej której łamiemy (przyjęta norma dla napisów: ok. 42 znaki). */
internal const val MAX_LINE_WIDTH = 42

private const val NBSP = '\u00A0'

// Premia za koniec linii po znaku przestankowym, w jednostkach „kwadratu różnicy długości”: podział po przecinku
// wygrywa z równiejszym podziałem w środku frazy, dopóki linie różnią się od równych o najwyżej ok. 6 znaków
private const val PUNCTUATION_BONUS = 80

// W pismach bez spacji podział poza znakiem przestankowym zwykle rozcina wyraz, więc opłaca się dopiero przy dużej nierówności linii
private const val MID_WORD_PENALTY = 200

// Jednoliterowe spójniki i przyimki zostają przy następnym wyrazie (polska typografia; po angielsku „a”, „I” też na tym zyskują)
private val OneLetterWords = setOf("w", "z", "i", "a", "o", "u")
private val DialogueDash = Regex("""\n\s*(?=[-–—])""")
private val Whitespace = Regex("""\s+""")
private val Entity = Regex("""&(#x?[0-9a-fA-F]+|[a-zA-Z]+);""")
private val NamedEntities = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ")
private val InlineTag = Regex("""</?(?:i|b|u|font)(?:\s[^>]*)?>""", RegexOption.IGNORE_CASE)
private const val CLAUSE_END = ",;:.?!…、。，！？"

/** Sam tekst: bez encji HTML, znaczników i niewidocznych znaków; odstępy i podział na linie zostają jak u autora. */
internal fun cleanCaptionText(raw: String): String = InlineTag.replace(raw, "")
    .replace(Entity) { match ->
        val name = match.groupValues[1]
        when {
            name.startsWith("#x") || name.startsWith("#X") -> name.drop(2).toIntOrNull(16)?.let(::codePoint)
            name.startsWith("#") -> name.drop(1).toIntOrNull()?.let(::codePoint)
            else -> NamedEntities[name]
        } ?: match.value
    }
    // Spacja zerowej szerokości i BOM służą autorom do sztuczek z układem; inne znaki niewidoczne (łączniki pism) są potrzebne
    .filterNot { it == '\u200B' || it == '\uFEFF' }

// Nawias z co najmniej jedną literą; „[ __ ]” to u YouTube wykropkowane słowo, a nie opis dźwięku
private val SoundDescription = Regex("""\[[^\[\]]*\p{L}[^\[\]]*]|\([^()]*\p{L}[^()]*\)|（[^（）]*\p{L}[^（）]*）""")
private const val NOTES_AND_DASHES = "♪♫♬♩-–—"

/**
 * Tekst bez opisów dźwięków („[Muzyka]”, „(śmiech)”) i bez linii z samych nut. Usunięte znaki zastępują
 * spacje, więc długość się nie zmienia i pozycje stylów autora dalej pasują; odstępy sprząta [breakLines].
 */
internal fun blankSoundDescriptions(text: String): String =
    SoundDescription.replace(text) { " ".repeat(it.value.length) }.split('\n').joinToString("\n") { line ->
        if (line.all { it.isWhitespace() || it in NOTES_AND_DASHES }) " ".repeat(line.length) else line
    }

private fun codePoint(code: Int): String? = if (Character.isValidCodePoint(code)) String(Character.toChars(code)) else null

/** Znaki pism bez spacji między wyrazami (chińskie, japońskie, koreańskie): szerokie i łamane w dowolnym miejscu. */
internal fun isWide(char: Char): Boolean = char.code.let {
    it in 0x1100..0x115F || it in 0x2E80..0x303E || it in 0x3041..0xA4CF || it in 0xAC00..0xD7A3 ||
        it in 0xF900..0xFAFF || it in 0xFE30..0xFE4F || it in 0xFF00..0xFF60 || it in 0xFFE0..0xFFE6
}

/** Szerokość tekstu w „znakach”: szerokie znaki liczą się podwójnie, a znaki łączące (akcenty nad literą) wcale. */
internal fun displayWidth(text: String): Int = text.sumOf { char ->
    when {
        isWide(char) -> 2
        Character.getType(char) == Character.NON_SPACING_MARK.toInt() -> 0
        else -> 1
    }
}

/** Kawałek tekstu, którego nie wolno rozdzielić między linie. */
private class Atom(val text: String, val spaceBefore: Boolean) {
    val width = displayWidth(text)
}

/**
 * Tekst kwestii z liniami złamanymi przez Vynox: linie do [maxWidth] znaków i zbliżonej długości, podział raczej
 * po znaku przestankowym, jednoliterowe „w, z, i, a, o, u” przy następnym wyrazie. Z podziału autora zostaje
 * tylko nowa linia przed myślnikiem dialogowym. Wynik różni się od wejścia wyłącznie białymi znakami.
 */
fun breakLines(text: String, maxWidth: Int = MAX_LINE_WIDTH): String =
    text.split(DialogueDash).mapNotNull { paragraph -> breakParagraph(paragraph, maxWidth).ifEmpty { null } }.joinToString("\n")

/** Czy tekst mieści się w dwóch liniach: tyle może mieć jedna kwestia napisów automatycznych. */
internal fun fitsTwoLines(text: String): Boolean = breakLines(text).count { it == '\n' } < 2

private fun breakParagraph(paragraph: String, maxWidth: Int): String {
    val atoms = atoms(paragraph)
    val total = atoms.sumOf { it.width } + atoms.count { it.spaceBefore }
    if (atoms.isEmpty()) return ""
    var lines = maxOf(1, (total + maxWidth - 1) / maxWidth)
    while (true) {
        split(atoms, lines, total.toFloat() / lines, maxWidth)?.let { return it }
        lines++
    }
}

private fun atoms(paragraph: String): List<Atom> {
    val words = paragraph.replace(NBSP, ' ').trim().split(Whitespace).filter { it.isNotEmpty() }
    val atoms = ArrayList<Atom>()
    var glue = false
    words.forEach { word ->
        val pieces = pieces(word)
        pieces.forEachIndexed { index, piece ->
            if (index == 0 && glue) {
                // Twarda spacja: wyraz zostaje w linii z poprzednim także przy zawijaniu na ekranie
                val previous = atoms.removeAt(atoms.lastIndex)
                atoms += Atom(previous.text + NBSP + piece, previous.spaceBefore)
            } else {
                atoms += Atom(piece, spaceBefore = index == 0 && atoms.isNotEmpty())
            }
        }
        glue = word.lowercase() in OneLetterWords || word == "-" || word == "–" || word == "—"
    }
    return atoms
}

/**
 * Wyraz w pismach ze spacjami to jeden kawałek; w pismach bez spacji linię wolno złamać między znakami.
 * ponytail: bez słownika, więc w tekście bez interpunkcji podział może wypaść w środku japońskiego wyrazu;
 * granice wyrazów dałby BreakIterator z ICU (android.icu), którego nie ma w testach na JVM.
 */
private fun pieces(word: String): List<String> {
    if (word.none(::isWide)) return listOf(word)
    val pieces = ArrayList<String>()
    val current = StringBuilder()
    word.forEachIndexed { index, char ->
        val previous = word.getOrNull(index - 1)
        // Znak przestankowy zostaje przy znaku, po którym stoi, a nawias otwierający przy następnym
        val breakable = previous != null && (isWide(char) || isWide(previous)) && char !in CLOSING && previous !in OPENING
        if (breakable) {
            pieces += current.toString()
            current.clear()
        }
        current.append(char)
    }
    pieces += current.toString()
    return pieces
}

internal const val CLOSING = "、。，．！？）」』】〉》ー・,.!?)]"
private const val OPENING = "（「『【〈《(["

/**
 * Podział na dokładnie [lines] linii o długości najbliższej [target] (programowanie dynamiczne po kawałkach);
 * null, gdy któraś linia wyszłaby dłuższa niż [maxWidth]. Kawałek dłuższy niż linia stoi w niej sam.
 */
private fun split(atoms: List<Atom>, lines: Int, target: Float, maxWidth: Int): String? {
    val count = atoms.size
    if (lines > count) return atoms.joinToString("\n") { it.text }
    val impossible = Float.MAX_VALUE
    // best[l][i]: najmniejszy koszt ułożenia pierwszych i kawałków w l liniach
    val best = Array(lines + 1) { FloatArray(count + 1) { impossible } }
    val from = Array(lines + 1) { IntArray(count + 1) }
    best[0][0] = 0f
    for (line in 1..lines) {
        for (end in line..count) {
            var width = 0
            for (start in end - 1 downTo line - 1) {
                width += atoms[start].width + if (start < end - 1 && atoms[start + 1].spaceBefore) 1 else 0
                if (width > maxWidth && start < end - 1) break
                val before = best[line - 1][start]
                if (before == impossible || (width > maxWidth && atoms[start].width <= maxWidth)) continue
                val diff = width - target
                val breakCost = when {
                    end == count -> 0
                    atoms[end - 1].text.last() in CLAUSE_END -> -PUNCTUATION_BONUS
                    atoms[end].spaceBefore -> 0
                    else -> MID_WORD_PENALTY
                }
                val cost = before + diff * diff + breakCost
                if (cost < best[line][end]) {
                    best[line][end] = cost
                    from[line][end] = start
                }
            }
        }
    }
    if (best[lines][count] == impossible) return null
    val starts = IntArray(lines)
    var end = count
    for (line in lines downTo 1) {
        starts[line - 1] = from[line][end]
        end = from[line][end]
    }
    return buildString {
        atoms.forEachIndexed { index, atom ->
            if (index > 0) {
                if (index in starts) append('\n') else if (atom.spaceBefore) append(' ')
            }
            append(atom.text)
        }
    }
}
