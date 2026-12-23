package pl.vynox.app.data.twitch

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import pl.vynox.app.domain.model.LiveFollow
import javax.inject.Inject
import javax.inject.Singleton

private val FollowsKey = stringPreferencesKey("live_follows")

/** Kanały obserwowane w LiveTV: tylko w pamięci telefonu, od ostatnio dodanego. Krótka lista, więc bez tabeli w bazie. */
@Singleton
class LiveFollows @Inject constructor(private val dataStore: DataStore<Preferences>) {

    val follows: Flow<List<LiveFollow>> = dataStore.data.map { it.follows() }.distinctUntilChanged()

    suspend fun toggle(channel: LiveFollow) = update { saved ->
        if (saved.any { it.login == channel.login }) saved.filter { it.login != channel.login } else listOf(channel) + saved
    }

    suspend fun all(): List<LiveFollow> = follows.first()

    /** Dokłada kanały z kopii zapasowej do obserwowanych. */
    suspend fun addAll(channels: List<LiveFollow>) = update { saved -> (saved + channels).distinctBy { it.login } }

    private suspend fun update(change: (List<LiveFollow>) -> List<LiveFollow>) {
        dataStore.edit { it[FollowsKey] = Json.encodeToString(change(it.follows())) }
    }

    private fun Preferences.follows(): List<LiveFollow> =
        this[FollowsKey]?.let { runCatching { Json.decodeFromString<List<LiveFollow>>(it) }.getOrNull() }.orEmpty()
}
