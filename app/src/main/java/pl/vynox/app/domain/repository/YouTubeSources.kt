package pl.vynox.app.domain.repository

import pl.vynox.app.domain.model.Channel
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.ChannelTab
import pl.vynox.app.domain.model.Comment
import pl.vynox.app.domain.model.CommentSort
import pl.vynox.app.domain.model.CommentsPage
import pl.vynox.app.domain.model.ExploreShelf
import pl.vynox.app.domain.model.HomeCategory
import pl.vynox.app.domain.model.MusicShelf
import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.model.PlaylistDetails
import pl.vynox.app.domain.model.UpcomingBroadcast
import pl.vynox.app.domain.model.SearchFilter
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.domain.model.YouTubeItem

// Źródła danych YouTube za interfejsami: YouTube często zmienia API, więc implementację
// (NewPipe, InnerTube) da się podmienić bez ruszania UI. Błędy to AppError w Result.failure.

interface StreamResolver {
    /** Dane filmu ze strumieniami i podobnymi filmami. */
    suspend fun resolve(videoId: String): Result<VideoDetails>
}

interface SearchSource {
    suspend fun search(query: String, filter: SearchFilter, page: PageToken? = null): Result<Paged<YouTubeItem>>

    suspend fun suggestions(query: String): Result<List<String>>
}

interface ChannelSource {
    /** [channelId] to „UC…” albo „@nazwa”. */
    suspend fun channel(channelId: String): Result<Channel>

    suspend fun tab(channelId: String, tab: ChannelTab, page: PageToken? = null): Result<Paged<YouTubeItem>>
}

interface PlaylistSource {
    suspend fun playlist(playlistId: String): Result<PlaylistDetails>

    suspend fun more(playlistId: String, page: PageToken): Result<Paged<Video>>
}

/** Strony tematyczne YouTube (kioski NewPipe), np. „Na żywo” czy „Muzyka”. */
interface KioskSource {
    suspend fun kiosk(kiosk: HomeCategory, page: PageToken? = null): Result<Paged<Video>>
}

/** Pionowa sekwencja Shorts (bez konta losowa z YouTube). Filmy mają tytuł i miniaturę, resztę daje [StreamResolver]. */
interface ShortsSource {
    suspend fun shorts(page: PageToken? = null): Result<Paged<Video>>
}

/** Najnowsze filmy z subskrybowanych kanałów, od najnowszego ([channelIds] to „UC…”). */
interface SubscriptionFeedSource {
    /** [refresh]: pomija pamięć podręczną (odświeżenie przeciągnięciem). */
    suspend fun latest(channelIds: List<String>, refresh: Boolean = false): Result<List<Video>>
}

/** Ekran główny: proponowane z konta albo (bez konta) złożone z podobnych i stron tematycznych. */
interface HomeFeedSource {
    /** Kategorie do chipsów; „Dla Ciebie” jest zawsze pierwsza. */
    val categories: List<HomeCategory>

    suspend fun feed(category: HomeCategory, page: PageToken? = null): Result<Paged<Video>>
}

/** Półki zakładki „Odkryj”: świeże filmy bez tych, które są w historii oglądania. */
interface ExploreSource {
    /**
     * Pierwsza strona ([page] null) pomija to, co półka już pokazała, więc odświeżenie daje inne filmy.
     * Pusta strona znaczy, że półki teraz nie ma. [language]: język treści, np. „pl”.
     */
    suspend fun shelf(shelf: ExploreShelf, language: String, page: PageToken? = null): Result<Paged<Video>>
}

/** Dział Muzyka: półki YouTube Music (przeboje, nowości, polecane playlisty) z tytułami w języku aplikacji. */
interface MusicSource {
    suspend fun shelves(): Result<List<MusicShelf>>
}

/** Subskrypcje konta YouTube (tylko po zalogowaniu). */
interface AccountFeedSource {
    suspend fun subscribedChannels(): Result<List<ChannelSummary>>

    suspend fun subscriptionFeed(page: PageToken? = null): Result<Paged<Video>>

    suspend fun setSubscribed(channelId: String, subscribed: Boolean): Result<Unit>
}

/** Zapowiedzi premier i transmisji (RSS ich nie odróżnia od zwykłych filmów). */
interface BroadcastSource {
    /** null: zwykły film albo premiera lub transmisja, która już się zaczęła. */
    suspend fun upcoming(videoId: String): Result<UpcomingBroadcast?>
}

/** Komentarze pod filmem i odpowiedzi na nie. */
interface CommentsSource {
    suspend fun comments(videoId: String, sort: CommentSort, page: PageToken? = null): Result<CommentsPage>

    suspend fun replies(videoId: String, page: PageToken): Result<Paged<Comment>>
}

