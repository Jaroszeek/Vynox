package pl.vynox.app.ui.screens.watch

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.media3.cast.rememberMediaRouteButtonState
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import pl.vynox.app.R
import pl.vynox.app.domain.model.SponsorSegment
import pl.vynox.app.domain.model.SubtitleCue
import pl.vynox.app.domain.model.SubtitleStyle
import pl.vynox.app.domain.model.SubtitleTrack
import pl.vynox.app.domain.subtitles.sameLanguage
import pl.vynox.app.domain.subtitles.TranslationLanguages
import pl.vynox.app.domain.subtitles.tracksIn
import pl.vynox.app.domain.subtitles.translationOf
import pl.vynox.app.player.QualityOption
import pl.vynox.app.player.SubtitleNotice
import pl.vynox.app.player.SubtitleState
import pl.vynox.app.player.SubtitleStatus
import pl.vynox.app.player.TrackOption
import pl.vynox.app.player.activeCues
import pl.vynox.app.player.audioOptions
import pl.vynox.app.player.inLanguage
import pl.vynox.app.player.isPlayingHdr
import pl.vynox.app.player.qualityOptions
import pl.vynox.app.player.selectAudio
import pl.vynox.app.player.selectQuality
import pl.vynox.app.player.selectSubtitles
import pl.vynox.app.player.setAudioOnly
import pl.vynox.app.player.subtitleOptions
import pl.vynox.app.ui.components.ChoiceSheet
import pl.vynox.app.ui.components.PlaybackSpeeds
import pl.vynox.app.ui.components.labelRes
import pl.vynox.app.ui.components.languageName
import pl.vynox.app.ui.components.messageRes
import pl.vynox.app.ui.components.speedLabel
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassSurface
import pl.vynox.app.ui.glass.SliderMark
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import pl.vynox.app.ui.theme.color
import java.text.Collator

private const val CONTROLS_TIMEOUT_MS = 3_000L
private const val PROGRESS_TICK_MS = 250L
private const val SUBTITLE_NOTICE_MS = 3_000L
private const val SUBTITLE_ERROR_MS = 6_000L

// Górny rząd kontrolek (przyciski 48 dp z odstępem 4 dp); w tym pasie stoi też wskaźnik 2x
private val TopBarHeight = 56.dp
private val NoticeHeight = 48.dp

// Tyle miejsca od krawędzi zajmuje wysunięty pasek jasności albo głośności
private val LevelBarWidth = 96.dp

private val FullscreenControlsInsets: WindowInsets
    @Composable get() = WindowInsets.safeDrawing.union(WindowInsets.mandatorySystemGestures.only(WindowInsetsSides.Bottom))

/** To, co odtwarzacz zleca ekranowi filmu (pełny ekran, mini-player, kolejka, PiP). */
class VideoPlayerCallbacks(
    val onToggleFullscreen: () -> Unit,
    val onCollapse: () -> Unit,
    val onRetry: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onPip: () -> Unit,
    val onPanelDrag: (Float) -> Unit,
    val onPanelDragStopped: (Float) -> Unit,
    val onSkipSegment: (SponsorSegment) -> Unit,
    val onUndoSkip: () -> Unit,
    /** Zwraca false, gdy nie ma czego włączyć: wtedy otwiera się lista ścieżek. */
    val onToggleSubtitles: () -> Boolean,
    val onSelectSubtitles: (SubtitleTrack?) -> Unit,
    val onRetrySubtitles: () -> Unit,
    /** Zapis „Napisy domyślnie” przy napisach, których nie rysuje Vynox (transmisja, telewizor). */
    val onSubtitlesEnabled: (Boolean) -> Unit,
    val onOpenTranscript: () -> Unit,
)

/**
 * Obraz filmu z kontrolkami, gestami, napisami i menu; w trybie „tylko audio” zamiast obrazu
 * miniatura. Bez [interactive] (mini-player, PiP) zostaje sam obraz, a bez [showControls]
 * (w trakcie zwijania) gesty działają dalej, ale kontrolki są schowane.
 *
 * @param subtitleMode tryb, od którego zależy wielkość napisów; null je ukrywa (mini-player)
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayer(
    player: Player,
    state: PlayerState,
    subtitles: SubtitleState,
    thumbnailUrl: String?,
    fullscreen: Boolean,
    subtitleMode: SubtitleMode?,
    subtitleStyle: SubtitleStyle,
    interactive: Boolean,
    showControls: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    sponsor: SponsorUiState,
    callbacks: VideoPlayerCallbacks,
    modifier: Modifier = Modifier,
) {
    val progress = rememberProgressStateWithTickInterval(player, PROGRESS_TICK_MS)
    val gestures = remember { PlayerGestureState() }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactions by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf<PlayerMenu?>(null) }
    // Okno wyboru urządzenia Cast należy do przycisku: schowane kontrolki zamknęłyby je
    val castPicker = rememberMediaRouteButtonState()
    LaunchedEffect(controlsVisible, state.isPlaying, interactions, menu, castPicker.isPickerVisible) {
        if (controlsVisible && state.isPlaying && menu == null && !castPicker.isPickerVisible) {
            delay(CONTROLS_TIMEOUT_MS)
            controlsVisible = false
        }
    }
    // Przy filmie na telewizorze telefon może zgasnąć
    KeepScreenOn(state.isPlaying && !state.isRemote)

    // Transmisja ma napisy w strumieniu (podaje je Media3), a przy Cast pokazuje je telewizor
    val externalSubtitles = subtitles.videoId == null || state.isRemote
    val textTracks = state.tracks.subtitleOptions()
    val audioTracks = state.tracks.audioOptions()
    val durationMs = progress.durationMs
    val marks = remember(sponsor.marked, durationMs) {
        if (durationMs <= 0) {
            emptyList()
        } else {
            sponsor.marked.filter { it.matches(durationMs) }
                .map { SliderMark(it.startMs.toFloat() / durationMs, it.endMs.toFloat() / durationMs, it.category.color) }
        }
    }
    val skippable = sponsor.withButton.firstOrNull { it.contains(progress.currentPositionMs) && it.matches(durationMs) }
    val model = ControlsModel(
        showPlay = state.showPlay,
        ended = state.playbackState == Player.STATE_ENDED,
        buffering = state.isBuffering,
        positionMs = progress.currentPositionMs,
        durationMs = progress.durationMs.coerceAtLeast(0),
        bufferedMs = progress.bufferedPositionMs,
        seekable = state.seekable,
        isLive = state.isLive,
        atLiveEdge = state.atLiveEdge,
        audioOnly = state.audioOnly,
        hasSubtitles = if (externalSubtitles) textTracks.isNotEmpty() else subtitles.tracks.isNotEmpty(),
        subtitlesOn = if (externalSubtitles) textTracks.any { it.selected } else subtitles.selected != null,
        hasAudioTracks = audioTracks.size > 1,
        fullscreen = fullscreen,
        hasPrevious = hasPrevious,
        hasNext = hasNext,
        marks = marks,
        casting = state.isRemote,
    )
    // Każde dotknięcie kontrolek odsuwa ich schowanie
    fun interacted(action: () -> Unit): () -> Unit = {
        interactions++
        action()
    }

    val controlsShown = controlsVisible && showControls && interactive
    // Pasek przewijania nie może leżeć w strefie gestu „do ekranu głównego”
    val controlsPadding = if (fullscreen) FullscreenControlsInsets.asPaddingValues() else PaddingValues()
    val sponsorBottom = if (controlsVisible && showControls) 72.dp else 12.dp
    var bottomBarHeight by remember { mutableIntStateOf(0) }
    var sponsorHeight by remember { mutableIntStateOf(0) }
    val notice = subtitleMessage(subtitles).takeIf { interactive && !externalSubtitles }
    val topBar = if (controlsShown || gestures.boosting) TopBarHeight else 0.dp
    val obstacles = with(LocalDensity.current) {
        val bottomInset = if (interactive) controlsPadding.calculateBottomPadding() else 0.dp
        val top = topBar + if (notice != null) NoticeHeight else 0.dp
        SubtitleObstacles(
            top = if (top > 0.dp) controlsPadding.calculateTopPadding() + top else 0.dp,
            bottom = maxOf(
                if (controlsShown) bottomInset + bottomBarHeight.toDp() else 0.dp,
                if (interactive && sponsorHeight > 0) bottomInset + sponsorBottom + sponsorHeight.toDp() else 0.dp,
            ),
            sides = if (gestures.brightness != null || gestures.volume != null) LevelBarWidth else 0.dp,
        )
    }
    val cues = when {
        subtitleMode == null || state.isRemote || state.error != null -> emptyList()
        externalSubtitles -> remember(state.cues) { state.cues.toSubtitleCues() }
        else -> rememberActiveCues(player, subtitles.cues)
    }

    Box(modifier.background(Color.Black)) {
        ContentFrame(player, Modifier.fillMaxSize(), shutter = { Artwork(thumbnailUrl) })
        if (state.audioOnly || state.isRemote) Artwork(thumbnailUrl)
        if (interactive) {
            Box(
                Modifier.fillMaxSize().playerGestures(
                    player = player,
                    state = gestures,
                    fullscreen = fullscreen,
                    onTap = { controlsVisible = !controlsVisible },
                    onPanelDrag = callbacks.onPanelDrag,
                    onPanelDragStopped = callbacks.onPanelDragStopped,
                ),
            )
            GestureIndicators(gestures)
            if (state.isRemote) {
                CastingBadge(Modifier.align(Alignment.BottomCenter).padding(bottom = if (controlsVisible && showControls) 72.dp else 12.dp))
            }
            AnimatedVisibility(controlsVisible && showControls, enter = fadeIn(), exit = fadeOut()) {
                PlayerControls(
                    model = model,
                    castPicker = castPicker,
                    onPlayPause = interacted { Util.handlePlayPauseButtonAction(player) },
                    onSeek = { position ->
                        interactions++
                        player.seekTo(position)
                    },
                    onMenu = { selected ->
                        interactions++
                        menu = selected
                    },
                    onToggleSubtitles = interacted {
                        val toggled = if (externalSubtitles) {
                            toggleTextTrack(player, textTracks, subtitles.language, callbacks.onSubtitlesEnabled)
                        } else {
                            callbacks.onToggleSubtitles()
                        }
                        if (!toggled) menu = PlayerMenu.SUBTITLES
                    },
                    onToggleAudioOnly = interacted { player.setAudioOnly(!state.audioOnly) },
                    onToggleFullscreen = interacted(callbacks.onToggleFullscreen),
                    onCollapse = callbacks.onCollapse,
                    onGoLive = interacted { player.seekToDefaultPosition() },
                    onInteraction = { interactions++ },
                    onPrevious = interacted(callbacks.onPrevious),
                    onNext = interacted(callbacks.onNext),
                    onPip = callbacks.onPip,
                    contentPadding = controlsPadding,
                    onBottomBarHeight = { bottomBarHeight = it },
                )
            }
        }
        // Nad przyciemnieniem kontrolek, żeby tekst nie szarzał; dotyku nie przechwytują
        if (subtitleMode != null) {
            SubtitleOverlay(
                cues = cues,
                mode = subtitleMode,
                videoAspect = state.videoSize.takeIf { it.width > 0 && it.height > 0 }?.let { it.width.toFloat() / it.height },
                obstacles = obstacles,
                hdr = state.tracks.isPlayingHdr(),
                style = subtitleStyle,
            )
        }
        if (interactive) {
            SubtitleNoticePill(
                text = notice?.text,
                onRetry = callbacks.onRetrySubtitles.takeIf { notice?.failed == true },
                modifier = Modifier.align(Alignment.TopCenter).padding(controlsPadding).padding(top = topBar + 8.dp),
            )
            // Nad kontrolkami, a gdy schowane, przy dolnej krawędzi; w pełnym ekranie poza strefą gestów systemu
            val sponsorPadding = Modifier
                .then(if (fullscreen) Modifier.windowInsetsPadding(FullscreenControlsInsets) else Modifier)
                .padding(start = 12.dp, end = 12.dp, bottom = sponsorBottom)
            // Komunikat nad przyciskiem: po pominięciu sponsora często zaczyna się kolejny segment
            Column(
                sponsorPadding.align(Alignment.BottomEnd).onSizeChanged { sponsorHeight = it.height },
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SkipNotice(sponsor.lastSkip, callbacks.onUndoSkip)
                SponsorSkipButton(skippable, { skippable?.let(callbacks.onSkipSegment) })
            }
            if (state.isBuffering && state.error == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = VynoxTheme.colors.accent)
            }
            state.error?.let { PlaybackError(it, callbacks.onRetry) }
        }
    }
    val subtitleMenu = if (externalSubtitles) {
        textTrackMenu(player, textTracks, state.isLive, callbacks.onSubtitlesEnabled)
    } else {
        subtitleMenu(subtitles, callbacks)
    }
    PlayerMenus(menu, player, state, subtitleMenu, audioTracks, onDismiss = { menu = null })
}

/** Kwestie do pokazania w bieżącej chwili filmu; nowa wartość (i przerysowanie) tylko przy zmianie kwestii. */
@Composable
internal fun rememberActiveCues(player: Player, cues: List<SubtitleCue>): List<SubtitleCue> {
    if (cues.isEmpty()) return emptyList()
    return produceState(emptyList(), player, cues) { activeCues(player, cues).collect { value = it } }.value
}

private class SubtitleMessage(val text: String, val failed: Boolean)

/** Komunikat o napisach nad obrazem: błąd wczytania albo krótka etykieta po zmianie; oba znikają same. */
@Composable
private fun subtitleMessage(subtitles: SubtitleState): SubtitleMessage? {
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(subtitles.status, subtitles.selected) {
        failed = subtitles.status == SubtitleStatus.FAILED
        delay(SUBTITLE_ERROR_MS)
        failed = false
    }
    var shown by remember { mutableStateOf<SubtitleNotice?>(null) }
    val notice = subtitles.notice
    LaunchedEffect(notice?.id) {
        // Komunikat sprzed otwarcia ekranu (np. z odtwarzania w tle) już się nie pokazuje
        val remaining = notice?.let { SUBTITLE_NOTICE_MS - (SystemClock.elapsedRealtime() - it.atMs) } ?: 0
        if (remaining > 0) {
            shown = notice
            delay(remaining)
        }
        shown = null
    }
    if (failed) {
        val translated = subtitles.selected?.translated == true
        return SubtitleMessage(stringResource(if (translated) R.string.subtitles_translation_error else R.string.subtitles_error), failed = true)
    }
    val text = when (shown?.kind) {
        SubtitleNotice.Kind.ON -> {
            val language = languageName(shown?.track?.languageTag ?: subtitles.language, inSentence = true)
            val label = if (shown?.track?.translated == true) stringResource(R.string.subtitles_translated, language) else language
            stringResource(R.string.subtitles_notice_on, label)
        }
        SubtitleNotice.Kind.OFF -> stringResource(R.string.subtitles_notice_off)
        SubtitleNotice.Kind.MISSING -> stringResource(R.string.subtitles_notice_missing, languageName(subtitles.language, inSentence = true))
        null -> return null
    }
    return SubtitleMessage(text, failed = false)
}

/**
 * Lista ścieżek filmu, którego napisy rysuje Vynox: ręczne i automatyczne osobno, preferowany język na górze,
 * a pod nimi tłumaczenie automatyczne.
 */
@Composable
private fun subtitleMenu(subtitles: SubtitleState, callbacks: VideoPlayerCallbacks): SubtitleMenuModel {
    val tracks = subtitles.tracks.sortedByDescending { sameLanguage(it.languageTag, subtitles.language) }
    val locale = LocalConfiguration.current.locales[0]
    val translated = subtitles.selected?.takeIf { it.translated }
    val translatedLabel = stringResource(R.string.subtitles_translated, languageName(translated?.languageTag.orEmpty()))
    // Ponad sto języków: listę liczymy przy zmianie ścieżek, a nie przy każdym odświeżeniu paska postępu
    val translation = remember(subtitles.tracks, translated, subtitles.language, locale) {
        // Tłumaczy YouTube, więc przy pobranym filmie (ścieżki z plików) nie ma czego proponować
        if (subtitles.tracks.none { !it.isLocal }) return@remember null
        val languages = TranslationLanguages.map { tag -> tag to languageName(tag, locale) }
            // Bez nazwy w systemie zostałby sam kod, którego nikt nie rozpozna
            .filter { (tag, name) -> !name.equals(tag, ignoreCase = true) }
            .sortedWith(compareByDescending<Pair<String, String>> { sameLanguage(it.first, subtitles.language) }.thenBy(Collator.getInstance(locale)) { it.second })
            .map { (tag, name) ->
                SubtitleMenuItem(name, translated?.languageTag == tag) { callbacks.onSelectSubtitles(translationOf(subtitles.tracks, tag)) }
            }
        SubtitleTranslation(translated?.let { SubtitleMenuItem(translatedLabel, selected = true) { callbacks.onSelectSubtitles(it) } }, languages)
    }
    val groups = listOf(false to R.string.player_subtitles, true to R.string.subtitles_group_auto).mapNotNull { (auto, title) ->
        val items = tracks.filter { it.isAutoGenerated == auto }
            .map { track -> SubtitleMenuItem(languageName(track.languageTag), track == subtitles.selected) { callbacks.onSelectSubtitles(track) } }
        if (items.isEmpty()) null else SubtitleMenuGroup(stringResource(title), items)
    }
    return SubtitleMenuModel(
        off = SubtitleMenuItem(stringResource(R.string.player_subtitles_off), subtitles.selected == null) { callbacks.onSelectSubtitles(null) },
        groups = groups,
        message = when {
            tracks.isEmpty() -> stringResource(R.string.subtitles_none_video)
            translated == null && tracksIn(tracks, subtitles.language).isEmpty() ->
                stringResource(R.string.subtitles_notice_missing, languageName(subtitles.language, inSentence = true))
            else -> null
        },
        onRetry = callbacks.onRetrySubtitles.takeIf { subtitles.status == SubtitleStatus.FAILED },
        error = stringResource(R.string.subtitles_translation_error).takeIf { translated != null },
        translation = translation,
        onTranscript = callbacks.onOpenTranscript.takeIf { tracks.isNotEmpty() },
    )
}

/** Lista napisów ze strumienia (transmisja) albo z telewizora; pusta ma informację zamiast pozycji. */
@Composable
private fun textTrackMenu(player: Player, options: List<TrackOption>, live: Boolean, persist: (Boolean) -> Unit): SubtitleMenuModel {
    val items = options.map { option ->
        SubtitleMenuItem(trackLabel(option), option.selected) {
            persist(true)
            player.selectSubtitles(option)
        }
    }
    return SubtitleMenuModel(
        off = SubtitleMenuItem(stringResource(R.string.player_subtitles_off), options.none { it.selected }) {
            persist(false)
            player.selectSubtitles(null)
        },
        groups = if (items.isEmpty()) emptyList() else listOf(SubtitleMenuGroup(stringResource(R.string.player_subtitles), items)),
        message = stringResource(if (live) R.string.subtitles_none_live else R.string.subtitles_none_video).takeIf { items.isEmpty() },
    )
}

/**
 * Dotknięcie przycisku napisów przy napisach ze strumienia: włącza ścieżkę w preferowanym języku
 * (a gdy jej nie ma, pierwszą) albo wyłącza.
 * @return false, gdy nie ma żadnej ścieżki
 */
private fun toggleTextTrack(player: Player, options: List<TrackOption>, language: String, persist: (Boolean) -> Unit): Boolean {
    val on = options.any { it.selected }
    val option = if (on) null else options.inLanguage(listOf(language)) { it.language } ?: options.firstOrNull()
    if (!on && option == null) return false
    persist(!on)
    player.selectSubtitles(option)
    return true
}

@Composable
private fun PlayerMenus(
    menu: PlayerMenu?,
    player: Player,
    state: PlayerState,
    subtitles: SubtitleMenuModel,
    audioTracks: List<TrackOption>,
    onDismiss: () -> Unit,
) {
    val autoLabel = stringResource(R.string.quality_auto)
    // W trybie Auto pokazujemy jakość, którą odtwarzacz właśnie gra
    val playing = state.videoSize.takeIf { it.width > 0 && it.height > 0 }?.let { QualityOption(minOf(it.width, it.height), 0, false) }
    ChoiceSheet(
        visible = menu == PlayerMenu.QUALITY,
        title = stringResource(R.string.player_quality),
        options = listOf<QualityOption?>(null) + state.tracks.qualityOptions(),
        selected = state.manualQuality,
        optionLabel = { option ->
            option?.let { qualityLabel(it) } ?: playing?.let { stringResource(R.string.player_quality_auto_current, qualityLabel(it)) } ?: autoLabel
        },
        onSelect = player::selectQuality,
        onDismiss = onDismiss,
    )
    ChoiceSheet(
        visible = menu == PlayerMenu.SPEED,
        title = stringResource(R.string.player_speed),
        options = PlaybackSpeeds,
        selected = state.speed,
        optionLabel = { speedLabel(it) },
        onSelect = player::setPlaybackSpeed,
        onDismiss = onDismiss,
    )
    SubtitleMenu(menu == PlayerMenu.SUBTITLES, subtitles, onDismiss)
    ChoiceSheet(
        visible = menu == PlayerMenu.AUDIO,
        title = stringResource(R.string.player_audio_track),
        options = audioTracks,
        selected = audioTracks.firstOrNull { it.selected },
        optionLabel = { trackLabel(it) },
        onSelect = player::selectAudio,
        onDismiss = onDismiss,
    )
}

@Composable
private fun qualityLabel(option: QualityOption): String = buildString {
    append(stringResource(R.string.quality_value, option.height))
    if (option.fps > 0) append(option.fps)
    if (option.hdr) append(" HDR")
}

@Composable
private fun trackLabel(option: TrackOption): String =
    option.label ?: option.language?.let { languageName(it) } ?: stringResource(R.string.player_track_default)

@Composable
private fun CastingBadge(modifier: Modifier = Modifier) {
    Row(
        modifier.background(Color.Black.copy(alpha = 0.6f), VynoxShapes.Pill).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.media_route_button_connected), contentDescription = null, Modifier.size(18.dp), tint = Color.White)
        Text(stringResource(R.string.player_casting), style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

@Composable
private fun Artwork(url: String?) {
    AsyncImage(url, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
}

@Composable
private fun PlaybackError(error: PlaybackException, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(error.messageRes()), color = Color.White, textAlign = TextAlign.Center)
        GlassButton(onClick = onRetry, prominent = true) { Text(stringResource(R.string.action_retry)) }
    }
}

/** „Pomiń: kategoria” w segmencie, którego ustawienia nie pomijają automatycznie. */
@Composable
private fun SponsorSkipButton(segment: SponsorSegment?, onSkip: () -> Unit, modifier: Modifier = Modifier) {
    val shown = rememberLastNonNull(segment)
    AnimatedVisibility(segment != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        GlassButton(onClick = onSkip) {
            Icon(painterResource(R.drawable.ic_skip_next), contentDescription = null)
            Text(stringResource(R.string.sb_skip, stringResource(shown?.category?.labelRes() ?: R.string.sb_sponsor)))
        }
    }
}

/** Krótki komunikat po automatycznym pominięciu segmentu, z „Cofnij”. */
@Composable
private fun SkipNotice(segment: SponsorSegment?, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val shown = rememberLastNonNull(segment)
    AnimatedVisibility(segment != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        GlassSurface(shape = VynoxShapes.Pill) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.sb_skipped, stringResource(shown?.category?.labelRes() ?: R.string.sb_sponsor)),
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = onUndo) {
                    Text(stringResource(R.string.action_undo), color = VynoxTheme.colors.accent, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** [value] albo ostatnia niepusta wartość: treść, która znika z animacją, nie traci etykiety w trakcie znikania. */
@Composable
internal fun <T : Any> rememberLastNonNull(value: T?): T? {
    val last = remember { mutableStateOf(value) }
    SideEffect { if (value != null) last.value = value }
    return value ?: last.value
}

/** Ekran nie gaśnie, dopóki film gra. */
@Composable
private fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

@OptIn(UnstableApi::class)
@Preview(backgroundColor = 0xFF000000, showBackground = true, widthDp = 400, heightDp = 225)
@Composable
private fun PlaybackErrorPreview() {
    VynoxTheme {
        Box { PlaybackError(PlaybackException(null, null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED), onRetry = {}) }
    }
}
