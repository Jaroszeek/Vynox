package pl.vynox.app.ui.components

import android.icu.text.CompactDecimalFormat
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.ULocale
import androidx.annotation.PluralsRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import pl.vynox.app.R
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.abs

/** Prędkości z menu odtwarzacza i ustawień: od 0.25x do 2x co 0.25. */
val PlaybackSpeeds = (1..8).map { it * 0.25f }

/** Czas jak w odtwarzaczach: „4:05”, a od godziny „1:02:03”. */
fun formatDuration(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val hours = total / 3600
    val minutes = total % 3600 / 60
    val seconds = total % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}

@Composable
@ReadOnlyComposable
fun speedLabel(speed: Float): String {
    val locale = LocalConfiguration.current.locales[0]
    return stringResource(R.string.speed_value, NumberFormat.getInstance(locale).format(speed))
}

/** Liczba w skróconej formie zgodnej z językiem („1,2 tys.”). */
@Composable
@ReadOnlyComposable
fun compactNumber(count: Long): String =
    CompactDecimalFormat.getInstance(LocalConfiguration.current.locales[0], CompactDecimalFormat.CompactStyle.SHORT).format(count)

/** Liczba w skróconej formie zgodnej z językiem, z odmienionym słowem („1,2 tys. wyświetleń”). */
@Composable
@ReadOnlyComposable
fun countLabel(@PluralsRes plural: Int, count: Long): String {
    val compact = compactNumber(count)
    // Po skrócie („tys.”, „mln”) słowo stoi w dopełniaczu jak przy 1000, a nie jak przy ostatniej cyfrze
    val quantity = if (count >= 1000) 1000 else count.toInt()
    return pluralStringResource(plural, quantity, compact)
}

/**
 * Nazwy języków podaje system w języku interfejsu, więc nie trzeba ich tłumaczyć. Jako pozycja listy
 * nazwa zaczyna się wielką literą; [inSentence] zostawia ją tak, jak pisze się w środku zdania („polski”).
 */
@Composable
@ReadOnlyComposable
fun languageName(tag: String, inSentence: Boolean = false): String = languageName(tag, LocalConfiguration.current.locales[0], inSentence)

fun languageName(tag: String, locale: Locale, inSentence: Boolean = false): String {
    val name = Locale.forLanguageTag(tag).getDisplayName(locale)
    return if (inSentence) name else name.replaceFirstChar { it.titlecase(locale) }
}

enum class AgeUnit { YEARS, MONTHS, WEEKS, DAYS, HOURS, MINUTES }

/** Wiek treści w największej pełnej jednostce; null poniżej minuty („teraz”). Ujemny dla dat w przyszłości. */
internal fun ageOf(then: Instant, now: Instant): Pair<AgeUnit, Long>? {
    val seconds = Duration.between(then, now).seconds
    val sign = if (seconds < 0) -1 else 1
    val minutes = abs(seconds) / 60
    val hours = minutes / 60
    val days = hours / 24
    val age = when {
        days >= 365 -> AgeUnit.YEARS to days / 365
        days >= 30 -> AgeUnit.MONTHS to days / 30
        days >= 7 -> AgeUnit.WEEKS to days / 7
        days >= 1 -> AgeUnit.DAYS to days
        hours >= 1 -> AgeUnit.HOURS to hours
        minutes >= 1 -> AgeUnit.MINUTES to minutes
        else -> return null
    }
    return age.first to age.second * sign
}

/** „2 dni temu” w języku aplikacji (YouTube przez NewPipe podaje te teksty zawsze po angielsku). */
@Composable
@ReadOnlyComposable
fun relativeTimeLabel(instant: Instant): String {
    val formatter = RelativeDateTimeFormatter.getInstance(ULocale.forLocale(LocalConfiguration.current.locales[0]))
    val (unit, amount) = ageOf(instant, Instant.now()) ?: return formatter.format(RelativeDateTimeFormatter.Direction.PLAIN, RelativeDateTimeFormatter.AbsoluteUnit.NOW)
    val relativeUnit = when (unit) {
        AgeUnit.YEARS -> RelativeDateTimeFormatter.RelativeUnit.YEARS
        AgeUnit.MONTHS -> RelativeDateTimeFormatter.RelativeUnit.MONTHS
        AgeUnit.WEEKS -> RelativeDateTimeFormatter.RelativeUnit.WEEKS
        AgeUnit.DAYS -> RelativeDateTimeFormatter.RelativeUnit.DAYS
        AgeUnit.HOURS -> RelativeDateTimeFormatter.RelativeUnit.HOURS
        AgeUnit.MINUTES -> RelativeDateTimeFormatter.RelativeUnit.MINUTES
    }
    val direction = if (amount < 0) RelativeDateTimeFormatter.Direction.NEXT else RelativeDateTimeFormatter.Direction.LAST
    return formatter.format(abs(amount).toDouble(), direction, relativeUnit)
}

