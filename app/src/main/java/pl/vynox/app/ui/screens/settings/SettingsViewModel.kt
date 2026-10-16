package pl.vynox.app.ui.screens.settings

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.data.account.AccountRepository
import pl.vynox.app.data.settings.AppDataCleaner
import pl.vynox.app.data.settings.AppLanguageStore
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.domain.model.AccountState
import pl.vynox.app.domain.model.AppLanguage
import pl.vynox.app.domain.model.AppSettings
import javax.inject.Inject

data class SettingsUiState(
    val settings: AppSettings,
    val language: AppLanguage,
    val cacheBytes: Long,
    /** Nazwa zalogowanego kanału; null bez konta. */
    val accountName: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val languageStore: AppLanguageStore,
    private val cleaner: AppDataCleaner,
    accounts: AccountRepository,
) : ViewModel() {

    private val language = MutableStateFlow(languageStore.current())
    private val cacheBytes = MutableStateFlow(0L)
    private val messageChannel = Channel<Int>(Channel.BUFFERED)

    /** Komunikaty do pokazania w snackbarze (identyfikatory tekstów). */
    val messages: Flow<Int> = messageChannel.receiveAsFlow()

    val uiState: StateFlow<SettingsUiState?> = combine(settingsRepository.settings, language, cacheBytes, accounts.state) { settings, language, cache, account ->
        SettingsUiState(settings, language, cache, (account as? AccountState.SignedIn)?.profile?.name)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch { cacheBytes.value = cleaner.cacheSize() }
    }

    fun update(transform: (AppSettings) -> AppSettings) = settingsRepository.update(transform)

    fun setLanguage(value: AppLanguage) {
        languageStore.set(value)
        language.value = value
    }

    fun clearSearchHistory() = runAndReport(R.string.settings_clear_search_done) { cleaner.clearSearchHistory() }

    fun clearWatchHistory() = runAndReport(R.string.settings_clear_watch_done) { cleaner.clearWatchHistory() }

    fun clearCache() = runAndReport(R.string.settings_clear_cache_done) {
        cleaner.clearCache()
        cacheBytes.value = cleaner.cacheSize()
    }

    private fun runAndReport(@StringRes message: Int, action: suspend () -> Unit) {
        viewModelScope.launch {
            action()
            messageChannel.send(message)
        }
    }
}
