package pl.vynox.app.ui.components

import androidx.annotation.StringRes
import androidx.media3.common.PlaybackException
import pl.vynox.app.R
import pl.vynox.app.core.AppError

/** Przyjazny komunikat dla błędu ze źródeł danych. */
@StringRes
fun AppError.messageRes(): Int = when (this) {
    is AppError.NoInternet -> R.string.error_no_internet
    is AppError.Unavailable -> R.string.error_unavailable
    is AppError.AgeRestricted -> R.string.error_age_restricted
    is AppError.BotCheck -> R.string.error_bot_check
    is AppError.Offline -> R.string.live_offline
    is AppError.Unknown -> R.string.error_unknown
}

/** Przyjazny komunikat dla błędu odtwarzacza; brak sieci wyróżniamy, bo użytkownik może go naprawić sam. */
@StringRes
fun PlaybackException.messageRes(): Int = when (errorCode) {
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    -> R.string.error_no_internet
    else -> R.string.error_playback
}
