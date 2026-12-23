package pl.vynox.app.domain.model

import java.time.Instant

/** Element listy z YouTube: film, kanał albo playlista (wyniki wyszukiwania, zakładki kanału). */
sealed interface YouTubeItem

/** Klucz unikalny w liście mieszanej (film i playlista mogą mieć ten sam identyfikator tekstowy). */
val YouTubeItem.key: String
    get() = when (this) {
        is Video -> "v$id"
        is ChannelSummary -> "c$id"
        is PlaylistSummary -> "p$id"
    }

data class Video(
    val id: String,
    val title: String,
    val channelName: String?,
    /** „UC…” albo „@nazwa”. */
    val channelId: String?,
    val channelAvatarUrl: String?,
    val thumbnailUrl: String?,
    val durationSeconds: Long?,
    val viewCount: Long?,
    val uploadedAt: Instant?,
    /** Data dodania tak, jak pokazuje ją YouTube (np. „2 dni temu”), gdy dokładna jest nieznana. */
    val uploadedText: String?,
    val isLive: Boolean,
    val isShort: Boolean,
) : YouTubeItem

data class ChannelSummary(
    val id: String,
    val name: String,
    val avatarUrl: String?,
    val subscriberCount: Long?,
    val isVerified: Boolean,
) : YouTubeItem

data class PlaylistSummary(
    val id: String,
    val title: String,
    val uploaderName: String?,
    val thumbnailUrl: String?,
    val videoCount: Long?,
) : YouTubeItem

data class VideoDetails(
    val video: Video,
    val description: String,
    /** Opis z YouTube jest w HTML (linki, znaczniki czasu). */
    val descriptionIsHtml: Boolean,
    val likeCount: Long?,
    val channelSubscriberCount: Long?,
    val ageLimit: Int,
    val streams: StreamSet,
    val related: List<Video>,
    /** Kategoria transmisji z LiveTV (np. gra). */
    val category: String? = null,
)

data class Channel(
    val id: String,
    val name: String,
    val avatarUrl: String?,
    val bannerUrl: String?,
    val subscriberCount: Long?,
    val description: String,
    val isVerified: Boolean,
    val tabs: List<ChannelTab>,
)

enum class ChannelTab { VIDEOS, SHORTS, LIVE, PLAYLISTS }

data class PlaylistDetails(
    val summary: PlaylistSummary,
    val description: String,
    val videos: Paged<Video>,
)

/** [MUSIC]: utwory z YouTube Music zamiast filmów z YouTube. */
enum class SearchFilter { ALL, VIDEOS, CHANNELS, PLAYLISTS, MUSIC }

/** Kategorie ekranu głównego; poza [FOR_YOU] to strony tematyczne YouTube. */
enum class HomeCategory { FOR_YOU, LIVE, MUSIC, GAMING, PODCASTS, MOVIES }

/** Zapowiedziana premiera albo transmisja; [startsAt] null, gdy YouTube nie podał godziny. */
data class UpcomingBroadcast(val startsAt: Instant?)

/** Strona listy; [next] to nieprzezroczysty znacznik kolejnej strony, null gdy to koniec. */
data class Paged<T>(val items: List<T>, val next: PageToken?)

/** Znacznik strony ze źródła danych; warstwa UI tylko go przekazuje dalej. */
class PageToken(val value: Any)
