package pl.vynox.app.ui.theme

import androidx.annotation.StringRes
import pl.vynox.app.R
import pl.vynox.app.domain.model.AppTheme

@StringRes
fun AppTheme.labelRes(): Int = when (this) {
    AppTheme.DARK -> R.string.theme_dark
    AppTheme.OLED -> R.string.theme_oled
    AppTheme.MIDNIGHT -> R.string.theme_midnight
    AppTheme.AMBER -> R.string.theme_amber
    AppTheme.SAGE -> R.string.theme_sage
    AppTheme.AMETHYST -> R.string.theme_amethyst
    AppTheme.CUSTOM -> R.string.theme_custom
}
