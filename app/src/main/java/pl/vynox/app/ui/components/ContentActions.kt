package pl.vynox.app.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import pl.vynox.app.data.db.DownloadEntity
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.LiveFollow
import pl.vynox.app.domain.model.Video

/**
 * Akcje kart treści, wspólne dla wszystkich list (Główna, wyszukiwarka, kanał, playlista, podobne).
 * Dostarcza je korzeń interfejsu, więc ekrany nie przekazują ich przez kolejne poziomy.
 */
@Stable
class ContentActions(
    val openVideo: (Video) -> Unit,
    /** Cała lista do kolejki, start od [Int]-tego filmu (playlista, „Losowo”). */
    val playList: (List<Video>, Int) -> Unit,
    val playNext: (Video) -> Unit,
    val addToQueue: (Video) -> Unit,
    val openChannel: (String) -> Unit,
    val openPlaylist: (String) -> Unit,
    val toggleFavorite: (Video) -> Unit,
    val toggleSubscription: (ChannelSummary) -> Unit,
    /** Arkusz „Zapisz do playlisty” dla filmu. */
    val saveToPlaylist: (Video) -> Unit,
    /** Arkusz „Pobierz” z wyborem jakości. */
    val download: (Video) -> Unit,
    /** Dzwonek kanału (powiadomienia o nowych filmach). */
    val toggleNotifications: (String) -> Unit,
    /** Obserwowanie kanału w LiveTV. */
    val toggleLiveFollow: (LiveFollow) -> Unit,
)

val LocalContentActions = staticCompositionLocalOf { ContentActions({}, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}) }

/** Pobrania według filmu (stan przycisku „Pobierz” na ekranie filmu). */
val LocalDownloads = compositionLocalOf { emptyMap<String, DownloadEntity>() }

/** Ułamek obejrzanej części filmów (identyfikator → 0..1) dla paska postępu na kartach. */
val LocalWatchProgress = compositionLocalOf { emptyMap<String, Float>() }
