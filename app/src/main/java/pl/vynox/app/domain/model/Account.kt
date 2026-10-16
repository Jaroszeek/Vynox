package pl.vynox.app.domain.model

import pl.vynox.app.core.AppError

/** Zalogowany kanał YouTube (nagłówek menu bocznego, ekran konta). */
data class AccountProfile(val name: String, val handle: String?, val avatarUrl: String?)

sealed interface AccountState {
    /** Odczyt zapisanej sesji przy starcie. */
    data object Loading : AccountState

    data object SignedOut : AccountState

    /** Ciasteczka z logowania są, trwa odczyt danych kanału. */
    data object SigningIn : AccountState

    data class SignedIn(val profile: AccountProfile) : AccountState

    data class Failed(val error: AppError) : AccountState
}
