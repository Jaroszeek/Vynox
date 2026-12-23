package pl.vynox.app.data.twitch

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.random.Random

private const val SERVER = "wss://irc-ws.chat.twitch.tv:443"
private const val MAX_RECONNECT_MS = 30_000L
private const val MAX_BACKOFF_STEP = 5
private const val PING_SECONDS = 60L

/** Kawałek wiadomości: tekst albo emotka ([emoteUrl]) z nazwą w [text]. */
data class ChatPart(val text: String, val emoteUrl: String? = null)

/** [color]: kolor nazwy wybrany przez autora (0xRRGGBB). */
data class ChatMessage(val id: String, val userId: String?, val name: String, val color: Int?, val parts: List<ChatPart>)

sealed interface ChatEvent {
    data class Connection(val connected: Boolean) : ChatEvent

    data class Message(val message: ChatMessage) : ChatEvent

    /** Moderacja: usunięta wiadomość, wyciszony użytkownik albo (oba null) wyczyszczony czat. */
    data class Removed(val messageId: String?, val userId: String?) : ChatEvent
}

/** Czat Twitcha tylko do czytania: anonimowe połączenie IRC, bez konta i bez wysyłania czegokolwiek o użytkowniku. */
class TwitchChat @Inject constructor(client: OkHttpClient) {
    // Zerwane po cichu połączenie (np. zmiana sieci) wykrywa dopiero ping
    private val client = client.newBuilder().pingInterval(PING_SECONDS, TimeUnit.SECONDS).build()

    /** Połączenie trwa, dopóki ktoś zbiera zdarzenia; zerwane wraca samo, coraz rzadziej. */
    fun events(login: String): Flow<ChatEvent> = callbackFlow {
        var attempt = 0
        while (true) {
            val closed = CompletableDeferred<Unit>()
            val socket = client.newWebSocket(Request.Builder().url(SERVER).build(), listener(login, closed) { attempt = 0 })
            try {
                closed.await()
            } finally {
                socket.cancel()
            }
            send(ChatEvent.Connection(false))
            delay((1_000L shl attempt.coerceAtMost(MAX_BACKOFF_STEP)).coerceAtMost(MAX_RECONNECT_MS))
            attempt++
        }
    }

    private fun ProducerScope<ChatEvent>.listener(login: String, closed: CompletableDeferred<Unit>, onJoined: () -> Unit) = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send("CAP REQ :twitch.tv/tags twitch.tv/commands")
            webSocket.send("NICK justinfan${Random.nextInt(10_000, 90_000)}")
            webSocket.send("JOIN #$login")
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            text.lineSequence().filter { it.isNotBlank() }.mapNotNull(::parseIrc).forEach { line ->
                when (line.command) {
                    "PING" -> webSocket.send("PONG :${line.text}")
                    "RECONNECT" -> closed.complete(Unit)
                    "ROOMSTATE" -> {
                        onJoined()
                        trySendBlocking(ChatEvent.Connection(true))
                    }
                    else -> line.toEvent()?.let { trySendBlocking(it) }
                }
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            closed.complete(Unit)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            closed.complete(Unit)
        }
    }
}

internal data class IrcLine(val tags: Map<String, String>, val nick: String?, val command: String, val text: String)

private val IrcPattern = Regex("""^(?:@(\S+) )?(?::(\S+) )?(\S+)(?: [^:]*)?(?::(.*))?$""", RegexOption.DOT_MATCHES_ALL)
private val EscapePattern = Regex("""\\(.)""")

/** Wiersz IRC → znaczniki, nadawca, polecenie i treść. */
internal fun parseIrc(line: String): IrcLine? {
    val (tags, sender, command, text) = IrcPattern.matchEntire(line.trimEnd('\r', '\n'))?.destructured ?: return null
    val pairs = tags.split(';').filter { '=' in it }.associate { it.substringBefore('=') to unescape(it.substringAfter('=')) }
    return IrcLine(pairs, sender.substringBefore('!').ifEmpty { null }, command, text)
}

private fun unescape(value: String) = EscapePattern.replace(value) {
    when (val char = it.groupValues[1]) {
        "s", "n" -> " "
        ":" -> ";"
        "r" -> ""
        else -> char
    }
}

internal fun IrcLine.toEvent(): ChatEvent? = when (command) {
    "PRIVMSG" -> ChatEvent.Message(
        ChatMessage(
            id = tags["id"].orEmpty(),
            userId = tags["user-id"],
            name = tags["display-name"]?.ifBlank { null } ?: nick.orEmpty(),
            color = tags["color"]?.removePrefix("#")?.toIntOrNull(16),
            // „/me” przychodzi opakowane w znaki sterujące
            parts = splitEmotes(text.removePrefix("\u0001ACTION ").removeSuffix("\u0001"), tags["emotes"]),
        ),
    )
    "CLEARMSG" -> tags["target-msg-id"]?.let { ChatEvent.Removed(it, null) }
    "CLEARCHAT" -> ChatEvent.Removed(null, tags["target-user-id"])
    else -> null
}

private data class EmoteRange(val id: String, val from: Int, val to: Int)

/** Treść podzielona na tekst i emotki; pozycje w znaczniku (`id:0-4,6-10/id:…`) liczą znaki, a nie jednostki UTF-16. */
internal fun splitEmotes(text: String, emotes: String?): List<ChatPart> {
    val length = text.codePointCount(0, text.length)
    val ranges = emotes.orEmpty().split('/').flatMap { entry ->
        entry.substringAfter(':', "").split(',').mapNotNull { place ->
            val from = place.substringBefore('-').toIntOrNull() ?: return@mapNotNull null
            val to = place.substringAfter('-', "").toIntOrNull() ?: return@mapNotNull null
            EmoteRange(entry.substringBefore(':'), from, to).takeIf { from in 0..to && to < length }
        }
    }.sortedBy { it.from }
    fun slice(from: Int, to: Int) = text.substring(text.offsetByCodePoints(0, from), text.offsetByCodePoints(0, to))
    return buildList {
        var position = 0
        for ((id, from, to) in ranges) {
            if (from < position) continue
            if (from > position) add(ChatPart(slice(position, from)))
            add(ChatPart(slice(from, to + 1), "https://static-cdn.jtvnw.net/emoticons/v2/$id/static/dark/2.0"))
            position = to + 1
        }
        if (position < length) add(ChatPart(slice(position, length)))
    }
}
