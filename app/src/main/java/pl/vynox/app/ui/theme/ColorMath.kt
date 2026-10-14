package pl.vynox.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import java.util.Locale
import kotlin.math.abs

/** Minimalny kontrast tekstu wg WCAG AA. */
internal const val MIN_TEXT_CONTRAST = 4.5f

/** Współczynnik kontrastu WCAG 2.x, od 1 do 21. */
internal fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance() + 0.05f
    val lb = b.luminance() + 0.05f
    return if (la > lb) la / lb else lb / la
}

/** Rozjaśnia [color] najmniej, jak się da, żeby miał [minRatio] względem ciemnego [background]. */
internal fun ensureContrast(color: Color, background: Color, minRatio: Float = MIN_TEXT_CONTRAST): Color {
    if (contrastRatio(color, background) >= minRatio) return color
    val fraction = smallestPassing { contrastRatio(lerp(color, Color.White, it), background) >= minRatio }
    return lerp(color, Color.White, fraction)
}

/**
 * Najmniejsza nieprzezroczystość zabarwienia szkła, przy której [text] ma [minRatio] nawet nad białym tłem,
 * czyli w najgorszym przypadku (jasna miniatura pod paskiem).
 */
internal fun minGlassAlpha(tint: Color, text: Color, minRatio: Float = MIN_TEXT_CONTRAST): Float =
    smallestPassing { contrastRatio(text, tint.copy(alpha = it).compositeOver(Color.White)) >= minRatio }

// Wyszukiwanie binarne najmniejszego t z 0..1 spełniającego warunek rosnący wraz z t
private inline fun smallestPassing(passes: (Float) -> Boolean): Float {
    var low = 0f
    var high = 1f
    repeat(24) {
        val mid = (low + high) / 2
        if (passes(mid)) high = mid else low = mid
    }
    return high
}

/** Barwa (0..360), nasycenie i jasność w modelu HSL. */
internal fun Color.toHsl(): FloatArray {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val lightness = (max + min) / 2
    val delta = max - min
    if (delta == 0f) return floatArrayOf(0f, 0f, lightness)
    val saturation = delta / (1 - abs(2 * lightness - 1))
    val hue = when (max) {
        red -> 60 * (((green - blue) / delta) % 6)
        green -> 60 * ((blue - red) / delta + 2)
        else -> 60 * ((red - green) / delta + 4)
    }
    return floatArrayOf((hue + 360) % 360, saturation, lightness)
}

internal fun Color.toHex(): String = "#%06X".format(Locale.ROOT, toArgb() and 0xFFFFFF)

/** Przyjmuje „#RRGGBB” albo „RRGGBB”; zwraca null dla każdego innego tekstu. */
internal fun parseHexColor(text: String): Color? {
    val digits = text.trim().removePrefix("#")
    // Sprawdzenie znak po znaku, bo toInt(16) przepuściłoby np. „-00001”
    if (digits.length != 6 || !digits.all { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }) return null
    return Color(0xFF000000.toInt() or digits.toInt(16))
}
