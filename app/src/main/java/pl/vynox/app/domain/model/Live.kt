package pl.vynox.app.domain.model

import kotlinx.serialization.Serializable
import java.time.Instant

/** Kanał Twitcha: nadający ([isLive]) z danymi transmisji albo taki, który teraz nie nadaje. */
data class LiveChannel(
    val login: String,
    val name: String,
    val avatarUrl: String?,
    val isLive: Boolean,
    val title: String?,
    val viewerCount: Long?,
    val startedAt: Instant?,
    val category: String?,
    val thumbnailUrl: String?,
)

data class LiveCategory(val id: String, val name: String, val viewerCount: Long?, val boxArtUrl: String?)

/** Wynik wyszukiwarki LiveTV; te same listy pokazują zakładki (sama transmisje albo same kategorie). */
data class LiveResults(val channels: List<LiveChannel> = emptyList(), val categories: List<LiveCategory> = emptyList())

/** Kanał obserwowany w aplikacji (bez konta Twitch). */
@Serializable
data class LiveFollow(val login: String, val name: String, val avatarUrl: String? = null)

private const val TWITCH_PREFIX = "twitch:"

/** Identyfikator transmisji Twitcha w kolejce i odtwarzaczu; dwukropek nie występuje w identyfikatorach YouTube. */
fun twitchVideoId(login: String) = TWITCH_PREFIX + login

/** Nazwa kanału z identyfikatora transmisji; null dla filmów z YouTube. */
fun twitchLogin(videoId: String?): String? = videoId?.takeIf { it.startsWith(TWITCH_PREFIX) }?.removePrefix(TWITCH_PREFIX)

fun LiveChannel.toVideo() = Video(
    id = twitchVideoId(login),
    title = title?.ifBlank { null } ?: name,
    channelName = name,
    // Kanał Twitcha nie ma ekranu w aplikacji
    channelId = null,
    channelAvatarUrl = avatarUrl,
    thumbnailUrl = thumbnailUrl,
    durationSeconds = null,
    viewCount = viewerCount,
    uploadedAt = startedAt,
    uploadedText = null,
    isLive = true,
    isShort = false,
)
