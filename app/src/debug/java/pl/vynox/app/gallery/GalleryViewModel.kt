package pl.vynox.app.gallery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.domain.model.AppSettings
import javax.inject.Inject

@HiltViewModel
class GalleryViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    // Zmiany widać od razu, a na dysk trafiają z opóźnieniem: suwak i próbnik zmieniają wartość wiele razy na sekundę
    private val draft = MutableStateFlow<AppSettings?>(null)
    private var saveJob: Job? = null

    val settings: StateFlow<AppSettings?> = combine(settingsRepository.settings, draft) { saved, pending -> pending ?: saved }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(settings.value ?: return)
        draft.value = next
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(300)
            settingsRepository.update { next }
        }
    }
}
