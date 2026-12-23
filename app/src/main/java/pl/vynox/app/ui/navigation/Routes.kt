package pl.vynox.app.ui.navigation

import androidx.annotation.StringRes
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import pl.vynox.app.R
import pl.vynox.app.ui.glass.GlassBarItem

// Klucze muszą być serializowalne: stos ekranów przetrwa wtedy obrót i śmierć procesu

@Serializable
data object HomeRoute : NavKey

@Serializable
data object SubscriptionsRoute : NavKey

@Serializable
data object ExploreRoute : NavKey

@Serializable
data object ShortsRoute : NavKey

/** Shorts otwarte z karty albo linku: [videoId] gra pierwszy, potem sekwencja z YouTube albo, gdy [downloaded], pobrane Shorts. */
@Serializable
data class ShortsPlayerRoute(val videoId: String, val downloaded: Boolean = false) : NavKey

/** Dział Muzyka: półki z YouTube Music. */
@Serializable
data object MusicRoute : NavKey

/** Dział LiveTV: transmisje z Twitcha. */
@Serializable
data object LiveTvRoute : NavKey

/** Transmisje jednej kategorii (gry) z LiveTV. */
@Serializable
data class LiveCategoryRoute(val id: String, val name: String) : NavKey

/** [music]: wyszukiwarka otwarta z działu Muzyka szuka utworów. */
@Serializable
data class SearchRoute(val query: String = "", val music: Boolean = false) : NavKey

@Serializable
data class ChannelRoute(val channelId: String) : NavKey

@Serializable
data class PlaylistRoute(val playlistId: String) : NavKey

@Serializable
data object HistoryRoute : NavKey

@Serializable
data object FavoritesRoute : NavKey

@Serializable
data object PlaylistsRoute : NavKey

/** Własna playlista z bazy (w odróżnieniu od playlisty YouTube, [PlaylistRoute]). */
@Serializable
data class LocalPlaylistRoute(val playlistId: Long) : NavKey

@Serializable
data object DownloadsRoute : NavKey

@Serializable
data object SettingsRoute : NavKey

@Serializable
data object AboutRoute : NavKey

/** Wygląd napisów z podglądem; osobny ekran, żeby podgląd był widoczny przy każdym suwaku. */
@Serializable
data object SubtitleStyleRoute : NavKey

@Serializable
data object AccountRoute : NavKey

/** Strona logowania Google w WebView. */
@Serializable
data object LoginRoute : NavKey

/** Zakładki dolnej wyspy; każda ma własny stos ekranów. */
enum class Tab(val root: NavKey, val barItem: GlassBarItem) {
    SUBSCRIPTIONS(SubscriptionsRoute, GlassBarItem(R.string.nav_subscriptions, R.drawable.ic_subscriptions, R.drawable.ic_subscriptions_filled)),
    HOME(HomeRoute, GlassBarItem(R.string.nav_home, R.drawable.ic_home, R.drawable.ic_home_filled)),
    EXPLORE(ExploreRoute, GlassBarItem(R.string.nav_explore, R.drawable.ic_explore, R.drawable.ic_explore_filled)),
    SHORTS(ShortsRoute, GlassBarItem(R.string.nav_shorts, R.drawable.ic_shorts, R.drawable.ic_shorts_filled)),
}

/** Działy panelu bocznego na tablecie poza zakładkami: otwarty dział zastępuje poprzedni, zamiast się na nim układać. */
internal val SidebarSections: Set<NavKey> =
    setOf(MusicRoute, LiveTvRoute, HistoryRoute, FavoritesRoute, PlaylistsRoute, DownloadsRoute, SettingsRoute, AboutRoute, AccountRoute)

/** W dziale Muzyka i w wynikach otwartych z niego wyszukiwarka szuka utworów. */
internal fun NavKey.searchesMusic(): Boolean = this == MusicRoute || (this as? SearchRoute)?.music == true

/** Tytuł w pasku z przyciskiem „wstecz”; null dla korzeni zakładek, które mają główny pasek. */
@StringRes
internal fun NavKey.titleRes(): Int? = when (this) {
    is SearchRoute -> R.string.title_search
    is ChannelRoute -> R.string.title_channel
    is PlaylistRoute, is LocalPlaylistRoute -> R.string.title_playlist
    is ShortsPlayerRoute -> R.string.nav_shorts
    MusicRoute -> R.string.nav_music
    LiveTvRoute, is LiveCategoryRoute -> R.string.nav_livetv
    HistoryRoute -> R.string.title_history
    FavoritesRoute -> R.string.title_favorites
    PlaylistsRoute -> R.string.title_playlists
    DownloadsRoute -> R.string.title_downloads
    SettingsRoute -> R.string.title_settings
    AboutRoute -> R.string.title_about
    SubtitleStyleRoute -> R.string.title_subtitle_style
    AccountRoute -> R.string.title_account
    LoginRoute -> R.string.title_sign_in
    else -> null
}

/** Pełnoekranowy pager Shorts: paski się nie chowają, a mini-player schodzi z obrazu. */
internal fun NavKey.isShorts(): Boolean = this == ShortsRoute || this is ShortsPlayerRoute

/** Ekrany narzędziowe zajmują cały ekran bez dolnej wyspy. */
internal fun NavKey.showsBottomBar(): Boolean =
    this != SettingsRoute && this != SubtitleStyleRoute && this != AboutRoute && this != AccountRoute && this != LoginRoute
