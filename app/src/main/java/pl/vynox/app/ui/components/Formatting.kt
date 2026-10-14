package pl.vynox.app.ui.components

import android.icu.text.CompactDecimalFormat
import androidx.annotation.PluralsRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import pl.vynox.app.R
import java.text.NumberFormat
import java.util.Locale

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

/** Liczba w skróconej formie zgodnej z językiem, z odmienionym słowem („1,2 tys. wyświetleń”). */
@Composable
@ReadOnlyComposable
fun countLabel(@PluralsRes plural: Int, count: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val compact = CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT).format(count)
    // Po skrócie („tys.”, „mln”) słowo stoi w dopełniaczu jak przy 1000, a nie jak przy ostatniej cyfrze
    val quantity = if (count >= 1000) 1000 else count.toInt()
    return pluralStringResource(plural, quantity, compact)
}

// Nazwy języków podaje system w języku interfejsu, więc nie trzeba ich tłumaczyć
@Composable
@ReadOnlyComposable
fun languageName(tag: String): String {
    val locale = LocalConfiguration.current.locales[0]
    return Locale.forLanguageTag(tag).getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
}
