package pl.vynox.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import pl.vynox.app.R

// Jeden plik ze zmienną grubością obsługuje wszystkie odmiany
private fun manrope(weight: FontWeight) = Font(
    R.font.manrope,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

private val Manrope = FontFamily(
    manrope(FontWeight.Normal),
    manrope(FontWeight.Medium),
    manrope(FontWeight.SemiBold),
    manrope(FontWeight.Bold),
)

private fun TextStyle.manrope(weight: FontWeight) = copy(fontFamily = Manrope, fontWeight = weight)

internal val VynoxTypography: Typography = Typography().run {
    Typography(
        displayLarge = displayLarge.manrope(FontWeight.SemiBold),
        displayMedium = displayMedium.manrope(FontWeight.SemiBold),
        displaySmall = displaySmall.manrope(FontWeight.SemiBold),
        headlineLarge = headlineLarge.manrope(FontWeight.SemiBold),
        headlineMedium = headlineMedium.manrope(FontWeight.SemiBold),
        headlineSmall = headlineSmall.manrope(FontWeight.SemiBold),
        titleLarge = titleLarge.manrope(FontWeight.Bold),
        titleMedium = titleMedium.manrope(FontWeight.SemiBold),
        titleSmall = titleSmall.manrope(FontWeight.SemiBold),
        bodyLarge = bodyLarge.manrope(FontWeight.Normal),
        bodyMedium = bodyMedium.manrope(FontWeight.Normal),
        bodySmall = bodySmall.manrope(FontWeight.Normal),
        labelLarge = labelLarge.manrope(FontWeight.SemiBold),
        labelMedium = labelMedium.manrope(FontWeight.Medium),
        labelSmall = labelSmall.manrope(FontWeight.Medium),
    )
}
