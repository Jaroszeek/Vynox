package pl.vynox.app.ui.screens.watch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import pl.vynox.app.data.twitch.ChatEvent
import pl.vynox.app.data.twitch.ChatMessage
import pl.vynox.app.data.twitch.TwitchChat
import javax.inject.Inject

private const val MAX_MESSAGES = 200

/** [messages] od najnowszej; numer to stały klucz wiadomości na liście. */
data class ChatUiState(val connected: Boolean = false, val messages: List<IndexedValue<ChatMessage>> = emptyList()) {

    fun after(event: ChatEvent): ChatUiState = when (event) {
        is ChatEvent.Connection -> copy(connected = event.connected)
        is ChatEvent.Message -> copy(messages = listOf(IndexedValue((messages.firstOrNull()?.index ?: 0) + 1, event.message)) + messages.take(MAX_MESSAGES - 1))
        is ChatEvent.Removed -> copy(
            messages = when {
                event.messageId != null -> messages.filter { it.value.id != event.messageId }
                event.userId != null -> messages.filter { it.value.userId != event.userId }
                else -> emptyList()
            },
        )
    }
}

/** Czat transmisji z LiveTV; połączony tylko wtedy, gdy go widać. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel @Inject constructor(chat: TwitchChat) : ViewModel() {
    private val login = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ChatUiState> = login.filterNotNull()
        .flatMapLatest { chat.events(it).scan(ChatUiState(), ChatUiState::after) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState())

    fun open(login: String) {
        this.login.value = login
    }
}
