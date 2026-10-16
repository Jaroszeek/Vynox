package pl.vynox.app.data.account

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import pl.vynox.app.core.ApplicationScope
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.repository.AccountFeedSource
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Kanały subskrybowane na koncie: wspólne dla przycisku „Subskrybuj” i zakładki Subskrypcje.
 * Zmiana działa od razu na liście, a gdy YouTube jej nie przyjmie, lista wraca do poprzedniej.
 */
@Singleton
class AccountSubscriptions @Inject constructor(
    accounts: AccountRepository,
    private val source: AccountFeedSource,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val mutableChannels = MutableStateFlow<List<ChannelSummary>?>(null)

    /** null bez konta albo przed pierwszym odczytem. */
    val channels: StateFlow<List<ChannelSummary>?> = mutableChannels.asStateFlow()

    init {
        scope.launch {
            accounts.signedIn.collectLatest { signedIn ->
                mutableChannels.value = null
                if (signedIn) refresh()
            }
        }
    }

    suspend fun refresh() {
        source.subscribedChannels().onSuccess { mutableChannels.value = it }
    }

    fun toggle(channel: ChannelSummary) {
        val before = mutableChannels.value
        val subscribed = before.orEmpty().any { it.id == channel.id }
        if (before != null) mutableChannels.value = if (subscribed) before.filterNot { it.id == channel.id } else listOf(channel) + before
        scope.launch {
            source.setSubscribed(channel.id, !subscribed)
                .onSuccess { if (before == null) refresh() }
                .onFailure { if (before != null) mutableChannels.value = before }
        }
    }
}
