package pl.vynox.app.data.innertube

import org.schabi.newpipe.extractor.localization.Localization
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Język zapytania InnerTube. Listy filmów bierzemy w języku aplikacji, bo w obcym języku YouTube podaje
 * tytuły przetłumaczone zamiast oryginalnych. Odpowiedź odtwarzacza (`player`) zostaje po angielsku, tak jak
 * ekstraktory NewPipe: z niej czytamy powody blokad i nazwy ścieżek, a parser skrótów liczb w NewPipe
 * („1.2M”) innego języka nie zna.
 */
internal fun contentLocalization(endpoint: String): Localization =
    if (endpoint != "player" && Locale.getDefault().language == "pl") Localization("pl") else Localization.DEFAULT

// Skrót liczby: „1.2M”, „12K”, „1,1 mln”, „34 tys.”. Po jednostce nie może być litery („12 min” to nie miliony)
private val ShortCount = Regex("""(\d+(?:[.,]\d+)?)[\s\u00A0]?(tys|mln|mld|[KMB])(?!\p{L})""", RegexOption.IGNORE_CASE)
private val Multipliers = mapOf("k" to 1e3, "tys" to 1e3, "m" to 1e6, "mln" to 1e6, "b" to 1e9, "mld" to 1e9)

// Pełna liczba z separatorami tysięcy: „1,234,567”, „1 129 890” (także z twardą spacją)
private val FullCount = Regex("""\d[\d\s\u00A0.,]*""")

/**
 * Liczba z tekstu YouTube po angielsku albo po polsku: „1,234,567 views”, „1.2M views”,
 * „1 129 890 wyświetleń”, „1,1 mln”, „34 tys. wyświetleń”; null, gdy liczby nie ma („No views”).
 */
internal fun countOf(text: String): Long? {
    ShortCount.find(text)?.let { match ->
        val (number, unit) = match.destructured
        return (number.replace(',', '.').toDouble() * Multipliers.getValue(unit.lowercase())).roundToLong()
    }
    return FullCount.find(text)?.value?.filter(Char::isDigit)?.toLongOrNull()
}

private val Ago = Regex("""(\d+)[\s\u00A0]*(\p{L}+)""")

// Początki nazw jednostek po angielsku i po polsku, także skróconych („min”, „godz.”, „mies.”)
private val AgoUnits = listOf(
    ChronoUnit.SECONDS to listOf("sec", "sek"),
    ChronoUnit.MINUTES to listOf("min"),
    ChronoUnit.HOURS to listOf("hour", "hr", "godz"),
    ChronoUnit.DAYS to listOf("day", "dzie", "dni"),
    ChronoUnit.WEEKS to listOf("week", "wk", "tydz", "tyg"),
    ChronoUnit.MONTHS to listOf("month", "mo", "mies"),
    ChronoUnit.YEARS to listOf("year", "yr", "rok", "lat"),
)

/**
 * Chwila z tekstu „ile temu” po angielsku albo po polsku: „3 days ago”, „Streamed 2 weeks ago”,
 * „6 dni temu”, „5 godz. temu”, „Transmisja odbyła się 2 dni temu”; null, gdy to nie taki tekst.
 */
internal fun timeAgo(text: String, now: Instant = Instant.now()): Instant? {
    for (match in Ago.findAll(text)) {
        val word = match.groupValues[2].lowercase()
        val unit = AgoUnits.firstOrNull { (_, starts) -> starts.any(word::startsWith) }?.first ?: continue
        return runCatching { now.atOffset(ZoneOffset.UTC).minus(match.groupValues[1].toLong(), unit).toInstant() }.getOrNull()
    }
    return null
}
