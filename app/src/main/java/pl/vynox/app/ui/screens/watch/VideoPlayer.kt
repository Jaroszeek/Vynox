package pl.vynox.app.ui.screens.watch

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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.media3.cast.rememberMediaRouteButtonState
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import pl.vynox.app.R
import pl.vynox.app.domain.model.SponsorSegment
import pl.vynox.app.player.QualityOption
import pl.vynox.app.player.TrackOption
import pl.vynox.app.player.audioOptions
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

private const val CONTROLS_TIMEOUT_MS = 3_000L
private const val PROGRESS_TICK_MS = 250L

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
)

/**
 * Obraz filmu z kontrolkami, gestami, napisami i menu; w trybie „tylko audio” zamiast obrazu
 * miniatura. Bez [interactive] (mini-player, PiP) zostaje sam obraz, a bez [showControls]
 * (w trakcie zwijania) gesty działają dalej, ale kontrolki są schowane.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayer(
    player: Player,
    state: PlayerState,
    thumbnailUrl: String?,
    fullscreen: Boolean,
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

    val subtitles = state.tracks.subtitleOptions()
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
        hasSubtitles = subtitles.isNotEmpty(),
        subtitlesOn = subtitles.any { it.selected },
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

    Box(modifier.background(Color.Black)) {
        ContentFrame(player, Modifier.fillMaxSize(), shutter = { Artwork(thumbnailUrl) })
        if (state.audioOnly || state.isRemote) Artwork(thumbnailUrl)
        Subtitles(
            cues = state.cues,
            large = fullscreen,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = if (controlsVisible && interactive) 72.dp else 12.dp),
        )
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
                    onToggleAudioOnly = interacted { player.setAudioOnly(!state.audioOnly) },
                    onToggleFullscreen = interacted(callbacks.onToggleFullscreen),
                    onCollapse = callbacks.onCollapse,
                    onGoLive = interacted { player.seekToDefaultPosition() },
                    onInteraction = { interactions++ },
                    onPrevious = interacted(callbacks.onPrevious),
                    onNext = interacted(callbacks.onNext),
                    onPip = callbacks.onPip,
                    // Pasek przewijania nie może leżeć w strefie gestu „do ekranu głównego”
                    contentPadding = if (fullscreen) FullscreenControlsInsets.asPaddingValues() else PaddingValues(),
                )
            }
            // Nad kontrolkami, a gdy schowane, przy dolnej krawędzi; w pełnym ekranie poza strefą gestów systemu
            val sponsorPadding = Modifier
                .then(if (fullscreen) Modifier.windowInsetsPadding(FullscreenControlsInsets) else Modifier)
                .padding(start = 12.dp, end = 12.dp, bottom = if (controlsVisible && showControls) 72.dp else 12.dp)
            // Komunikat nad przyciskiem: po pominięciu sponsora często zaczyna się kolejny segment
            Column(sponsorPadding.align(Alignment.BottomEnd), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkipNotice(sponsor.lastSkip, callbacks.onUndoSkip)
                SponsorSkipButton(skippable, { skippable?.let(callbacks.onSkipSegment) })
            }
            if (state.isBuffering && state.error == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = VynoxTheme.colors.accent)
            }
            state.error?.let { PlaybackError(it, callbacks.onRetry) }
        }
    }
    PlayerMenus(menu, player, state, subtitles, audioTracks, onDismiss = { menu = null })
}

@Composable
private fun PlayerMenus(
    menu: PlayerMenu?,
    player: Player,
    state: PlayerState,
    subtitles: List<TrackOption>,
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
    ChoiceSheet(
        visible = menu == PlayerMenu.SUBTITLES,
        title = stringResource(R.string.player_subtitles),
        options = listOf<TrackOption?>(null) + subtitles,
        selected = subtitles.firstOrNull { it.selected },
        optionLabel = { option -> option?.let { trackLabel(it) } ?: stringResource(R.string.player_subtitles_off) },
        onSelect = player::selectSubtitles,
        onDismiss = onDismiss,
    )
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
private fun Subtitles(cues: List<Cue>, large: Boolean, modifier: Modifier = Modifier) {
    val lines = cues.mapNotNull { it.text?.toString()?.takeIf(String::isNotBlank) }
    if (lines.isEmpty()) return
    Column(modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        lines.forEach { line ->
            Text(
                line,
                Modifier.background(Color.Black.copy(alpha = 0.65f), VynoxShapes.Small).padding(horizontal = 8.dp, vertical = 2.dp),
                color = Color.White,
                textAlign = TextAlign.Center,
                style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium,
            )
        }
    }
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
private fun <T : Any> rememberLastNonNull(value: T?): T? {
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
