package pl.vynox.app.ui.screens.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import pl.vynox.app.data.update.UpdateManager
import pl.vynox.app.data.update.UpdateState
import javax.inject.Inject

data class UpdateUiState(
    /** False w buildach bez adresu wydań (debug): aktualizator się nie pokazuje. */
    val enabled: Boolean = false,
    val update: UpdateState = UpdateState.Idle,
    /** Czas ostatniego sprawdzenia, które nie znalazło nowszej wersji (ms od epoki). */
    val lastCheck: Long? = null,
)

/** Aktualizacje w aplikacji dla okna nad całym interfejsem i sekcji w Ustawieniach. */
@HiltViewModel
class UpdateViewModel @Inject constructor(private val updates: UpdateManager) : ViewModel() {

    val state: StateFlow<UpdateUiState> = combine(updates.state, updates.lastCheck) { update, lastCheck ->
        UpdateUiState(updates.enabled, update, lastCheck)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UpdateUiState(updates.enabled))

    fun check() = updates.checkNow()

    fun install() = updates.install()

    fun postpone() = updates.postpone()
}
