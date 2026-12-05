package pl.vynox.app.player

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.data.youtube.SubtitleLoader
import pl.vynox.app.domain.model.PlayingAudio
import pl.vynox.app.domain.model.SubtitleCue
import pl.vynox.app.domain.model.SubtitleTrack
import pl.vynox.app.domain.subtitles.CueOptions
import pl.vynox.app.domain.subtitles.SubtitleChoice
import pl.vynox.app.domain.subtitles.SubtitleGap
import pl.vynox.app.domain.subtitles.chooseSubtitles
import pl.vynox.app.domain.subtitles.cuesAt
import pl.vynox.app.domain.subtitles.sameLanguage
import pl.vynox.app.domain.subtitles.translationOf
import pl.vynox.app.domain.subtitles.translationSource
import javax.inject.Inject
import javax.inject.Singleton

// Krótszego czekania nie warto planować: pozycja odtwarzacza i tak jest szacowana z dokładnością do kilku ms
private const val MIN_CUE_WAIT_MS = 10L

enum class SubtitleStatus { IDLE, LOADING, READY, FAILED }

/**
 * Krótki komunikat po zmianie napisów; [id] rośnie, żeby ten sam komunikat dało się pokazać ponownie,
 * a [atMs] (zegar od startu systemu) pozwala ekranowi pominąć komunikat sprzed jego otwarcia.
 */
data class SubtitleNotice(val id: Int, val kind: Kind, val track: SubtitleTrack?, val atMs: Long) {
    enum class Kind { ON, OFF, MISSING }
}

/** Napisy bieżącego filmu dla ekranu odtwarzacza. */
data class SubtitleState(
    /** Film, którego napisy wczytuje i rysuje Vynox (także pobrany, z plików); null przy transmisji i bez filmu. */
    val videoId: String? = null,
    val tracks: List<SubtitleTrack> = emptyList(),
    val selected: SubtitleTrack? = null,
    val status: SubtitleStatus = SubtitleStatus.IDLE,
    val cues: List<SubtitleCue> = emptyList(),
    /** Język, w którym napisy włączają się same. */
    val language: String = "",
    val notice: SubtitleNotice? = null,
)

/**
 * Napisy filmów z sieci poza odtwarzaczem Media3: wybiera ścieżkę (ustawienia, język, dubbing, ręczny
 * wybór), pobiera kwestie i podaje je ekranowi. Odtwarzacz nic o nich nie wie, więc błąd napisów nie
 * zatrzyma ani nie przeładuje filmu. Włączenie i wyłączenie zapisuje się w ustawieniach, a ręcznie
 * wybrany inny język obowiązuje do zamknięcia aplikacji.
 */
@Singleton
class SubtitleController @Inject constructor(
    private val mediaItems: StreamMediaItems,
    private val loader: SubtitleLoader,
    private val settingsRepository: SettingsRepository,
) {
    private val _state = MutableStateFlow(SubtitleState())
    val state: StateFlow<SubtitleState> = _state.asStateFlow()

    private var player: Player? = null
    private var scope: CoroutineScope? = null
    private var appLanguage: () -> String = { "" }
    private var enabled = false
    private var settingsLanguage = ""
    private var autoTranslate = false
    private var options = CueOptions()
    private var sessionLanguage: String? = null

    // Ścieżka wybrana ręcznie dla filmu: wraca po wyłączeniu i ponownym włączeniu napisów
    private var pinned: Pair<String, SubtitleTrack>? = null

    // Film, w którym napisy włączono ręką mimo dubbingu
    private var forcedVideoId: String? = null
    private var loading: Job? = null
    private var notices = 0

    private val language: String get() = sessionLanguage ?: settingsLanguage.ifEmpty(appLanguage)

    /** Wołane przez usługę odtwarzania; wszystko dalej dzieje się w wątku głównym. */
    fun attach(player: Player, scope: CoroutineScope, appLanguage: () -> String) {
        this.player = player
        this.scope = scope
        this.appLanguage = appLanguage
        player.addListener(
            object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = onVideo(mediaItem?.mediaId)

                // Zmiana ścieżki dźwięku (dubbing ↔ oryginał) zmienia to, czy napisy mają włączyć się same
                override fun onTracksChanged(tracks: Tracks) = evaluate()
            },
        )
        scope.launch {
            settingsRepository.settings.map { settings ->
                val text = CueOptions(settings.subtitleWordByWord, settings.subtitleHideSounds, settings.subtitleOwnStyle)
                Preferences(settings.subtitlesByDefault, settings.subtitleLanguage, settings.subtitleAutoTranslate, text)
            }.distinctUntilChanged().collect { preferences ->
                // Język zmieniony w Ustawieniach wygrywa z wybranym wcześniej w odtwarzaczu
                if (preferences.language != settingsLanguage) sessionLanguage = null
                val reload = preferences.options != options
                enabled = preferences.enabled
                settingsLanguage = preferences.language
                autoTranslate = preferences.translate
                options = preferences.options
                evaluate(reload = reload)
            }
        }
        onVideo(player.currentMediaItem?.mediaId)
    }

    /**
     * Dotknięcie przycisku napisów: wyłącza je albo włącza najlepszą ścieżkę (także przy dubbingu).
     * @return false, gdy nie ma czego włączyć; ekran pokazuje wtedy listę ścieżek
     */
    fun toggle(): Boolean {
        val current = _state.value
        val id = current.videoId ?: return false
        if (current.selected != null) {
            setEnabled(false)
            evaluate(announce = true)
            return true
        }
        forcedVideoId = id
        if (pinnedTrack(current) == null && chooseSubtitles(current.tracks, language, null, autoTranslate).track == null) return false
        setEnabled(true)
        evaluate(announce = true)
        return true
    }

    /** Wybór z listy ścieżek; null wyłącza napisy. */
    fun select(track: SubtitleTrack?) {
        val id = _state.value.videoId ?: return
        if (track != null) {
            pinned = id to track
            sessionLanguage = track.languageTag.takeUnless { sameLanguage(it, settingsLanguage.ifEmpty(appLanguage)) }
        }
        setEnabled(track != null)
        evaluate(byUser = true)
    }

    fun retry() {
        val current = _state.value
        if (current.status == SubtitleStatus.FAILED) current.selected?.let { load(current, it, byUser = true) }
    }

    /**
     * Całe kwestie do transkrypcji: wybranej ścieżki, a przy wyłączonych napisach tej, która włączyłaby się
     * sama (bez niej pierwszej z listy). Zawsze całymi kwestiami i bez pozycji autora.
     * @return ścieżka z kwestiami; null, gdy film nie ma napisów albo nie udało się ich wczytać
     */
    suspend fun transcript(): Pair<SubtitleTrack, List<SubtitleCue>>? {
        val current = _state.value
        val id = current.videoId ?: return null
        // Zamiast tłumaczenia, którego YouTube odmówił, bierzemy to, co widać na ekranie: ścieżkę źródłową
        val shown = current.selected?.takeUnless { it.translated && current.status == SubtitleStatus.FAILED }
        val track = shown
            ?: pinnedTrack(current)?.takeUnless { it.translated }
            ?: chooseSubtitles(current.tracks, language, null).track
            ?: translationSource(current.tracks)
            ?: current.tracks.firstOrNull()
            ?: return null
        return loader.load(id, track, CueOptions(hideSounds = options.hideSounds, ownStyle = true))?.let { track to it }
    }

    private fun setEnabled(value: Boolean) {
        if (enabled == value) return
        enabled = value
        settingsRepository.update { it.copy(subtitlesByDefault = value) }
    }

    private fun onVideo(id: String?) {
        val tracks = id?.let(mediaItems::subtitles)
        val current = _state.value
        val videoId = id.takeIf { tracks != null }
        if (videoId == current.videoId && tracks.orEmpty() == current.tracks) return
        loading?.cancel()
        _state.value = SubtitleState(videoId, tracks.orEmpty(), language = language, notice = current.notice)
        evaluate(newVideo = true)
    }

    // Po odświeżeniu adresów ta sama ścieżka ma nowy adres, więc poznajemy ją po języku i rodzaju
    private fun pinnedTrack(state: SubtitleState): SubtitleTrack? = pinned?.takeIf { it.first == state.videoId }?.second?.let { wanted ->
        if (wanted.translated) {
            translationOf(state.tracks, wanted.languageTag)
        } else {
            state.tracks.firstOrNull { it.languageTag == wanted.languageTag && it.isAutoGenerated == wanted.isAutoGenerated }
        }
    }

    /**
     * @param reload ustawienia tekstu się zmieniły, więc także ta sama ścieżka musi złożyć kwestie od nowa
     * @param byUser ścieżkę wskazał użytkownik (patrz [SubtitleLoader.load])
     */
    private fun evaluate(announce: Boolean = false, newVideo: Boolean = false, reload: Boolean = false, byUser: Boolean = false) {
        val current = _state.value
        val id = current.videoId ?: run {
            _state.value = current.copy(language = language)
            return
        }
        val pinnedTrack = pinnedTrack(current)
        val choice = when {
            !enabled -> SubtitleChoice(null, null)
            pinnedTrack != null -> SubtitleChoice(pinnedTrack, null)
            else -> chooseSubtitles(current.tracks, language, player?.currentTracks?.playingAudio().takeUnless { forcedVideoId == id }, autoTranslate)
        }
        val kind = when {
            announce && choice.track != null -> SubtitleNotice.Kind.ON
            announce && !enabled -> SubtitleNotice.Kind.OFF
            (announce || newVideo) && choice.gap == SubtitleGap.NO_LANGUAGE -> SubtitleNotice.Kind.MISSING
            else -> null
        }
        val notice = kind?.let { SubtitleNotice(++notices, it, choice.track, SystemClock.elapsedRealtime()) } ?: current.notice
        val next = current.copy(language = language, notice = notice)
        when (choice.track) {
            null -> {
                loading?.cancel()
                _state.value = next.copy(selected = null, status = SubtitleStatus.IDLE, cues = emptyList())
            }
            current.selected -> if (reload) load(next, choice.track) else _state.value = next
            else -> load(next, choice.track, byUser)
        }
    }

    private fun load(state: SubtitleState, track: SubtitleTrack, byUser: Boolean = false) {
        val id = state.videoId ?: return
        loading?.cancel()
        _state.value = state.copy(selected = track, status = SubtitleStatus.LOADING, cues = emptyList())
        val options = options
        loading = scope?.launch {
            val loaded = loader.load(id, track, options, byUser)
            // Odmowa tłumaczenia nie zostawia filmu bez napisów: zostają te, z których miało powstać
            val cues = loaded ?: translationSource(state.tracks)?.takeIf { track.translated }?.let { loader.load(id, it, options) }
            _state.update {
                if (it.videoId != id || it.selected != track) return@update it
                it.copy(status = if (loaded == null) SubtitleStatus.FAILED else SubtitleStatus.READY, cues = cues.orEmpty())
            }
        }
    }

    private data class Preferences(val enabled: Boolean, val language: String, val translate: Boolean, val options: CueOptions)
}

/** Ścieżka dźwięku, którą odtwarzacz właśnie gra; dubbing poznajemy po roli z manifestu ([DashManifest]). */
internal fun Tracks.playingAudio(): PlayingAudio? {
    val group = groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected } ?: return null
    val format = (0 until group.length).firstOrNull(group::isTrackSelected)?.let(group::getTrackFormat) ?: return null
    return PlayingAudio(format.language, format.roleFlags and C.ROLE_FLAG_DUB != 0)
}

/**
 * Kwestie widoczne w bieżącej chwili filmu. Zamiast odpytywać pozycję co klatkę, czeka do najbliższej
 * zmiany kwestii (z poprawką na prędkość) albo do zdarzenia odtwarzacza, więc ekran przerysowuje napisy
 * tylko wtedy, gdy kwestia się zmienia. Zbierać w wątku głównym.
 */
fun activeCues(player: Player, cues: List<SubtitleCue>): Flow<List<SubtitleCue>> = flow {
    val wake = Channel<Unit>(Channel.CONFLATED)
    val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            wake.trySend(Unit)
        }
    }
    player.addListener(listener)
    try {
        while (true) {
            val position = player.currentPosition
            val (active, change) = cuesAt(cues, position)
            emit(active)
            if (player.isPlaying && change != null) {
                val wait = ((change - position) / player.playbackParameters.speed).toLong().coerceAtLeast(MIN_CUE_WAIT_MS)
                withTimeoutOrNull(wait) { wake.receive() }
            } else {
                wake.receive()
            }
        }
    } finally {
        player.removeListener(listener)
    }
}.distinctUntilChanged()
