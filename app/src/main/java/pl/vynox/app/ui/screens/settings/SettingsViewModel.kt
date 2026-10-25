package pl.vynox.app.ui.screens.settings

import android.net.Uri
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
import pl.vynox.app.data.backup.BackupManager
import pl.vynox.app.data.backup.ImportResult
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

/** Komunikat w snackbarze: tekst albo (z [count]) odmiana liczbowa. */
data class SettingsMessage(val res: Int, val count: Int? = null)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val languageStore: AppLanguageStore,
    private val cleaner: AppDataCleaner,
    private val backups: BackupManager,
    private val accounts: AccountRepository,
) : ViewModel() {

    private val language = MutableStateFlow(languageStore.current())
    private val cacheBytes = MutableStateFlow(0L)
    private val messageChannel = Channel<SettingsMessage>(Channel.BUFFERED)

    /** Komunikaty do pokazania w snackbarze. */
    val messages: Flow<SettingsMessage> = messageChannel.receiveAsFlow()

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

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            val message = runCatching { backups.export(uri) }.fold({ R.string.backup_exported }, { R.string.backup_failed })
            messageChannel.send(SettingsMessage(message))
        }
    }

    fun importFile(uri: Uri) {
        viewModelScope.launch {
            val message = runCatching { backups.import(uri) }.fold(
                onSuccess = { result ->
                    when (result) {
                        ImportResult.Restored -> SettingsMessage(R.string.backup_restored)
                        ImportResult.Unrecognized -> SettingsMessage(R.string.backup_unrecognized)
                        // Po zalogowaniu kanały trafiają też na konto, w tle
                        is ImportResult.Subscriptions -> if (result.toAccount > 0) {
                            SettingsMessage(R.plurals.backup_subscriptions_account, result.toAccount)
                        } else {
                            SettingsMessage(R.plurals.backup_subscriptions, result.added)
                        }
                    }
                },
                onFailure = { SettingsMessage(R.string.backup_failed) },
            )
            messageChannel.send(message)
        }
    }

    private fun runAndReport(@StringRes message: Int, action: suspend () -> Unit) {
        viewModelScope.launch {
            action()
            messageChannel.send(SettingsMessage(message))
        }
    }
}
