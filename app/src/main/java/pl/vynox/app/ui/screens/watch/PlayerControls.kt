package pl.vynox.app.ui.screens.watch

import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.media3.cast.MediaRouteButton
import androidx.media3.cast.MediaRouteButtonState
import androidx.media3.cast.rememberMediaRouteButtonState
import androidx.media3.common.util.UnstableApi
import pl.vynox.app.R
import pl.vynox.app.domain.model.SponsorCategory
import pl.vynox.app.ui.components.formatDuration
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.glass.GlassSlider
import pl.vynox.app.ui.glass.GlassSurface
import pl.vynox.app.ui.glass.SliderMark
import pl.vynox.app.ui.glass.rememberPressScale
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import pl.vynox.app.ui.theme.color

/** Wartości, z których rysujemy kontrolki; osobno od odtwarzacza, żeby dały się podejrzeć w @Preview. */
@Immutable
data class ControlsModel(
    val showPlay: Boolean,
    val ended: Boolean,
    val buffering: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val bufferedMs: Long,
    val seekable: Boolean,
    val isLive: Boolean,
    val atLiveEdge: Boolean,
    val audioOnly: Boolean,
    /** Film ma jakiekolwiek napisy; bez nich przycisk jest przygaszony i otwiera listę z informacją. */
    val hasSubtitles: Boolean,
    val subtitlesOn: Boolean,
    val hasAudioTracks: Boolean,
    val fullscreen: Boolean,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    /** Segmenty SponsorBlock na pasku postępu. */
    val marks: List<SliderMark> = emptyList(),
    /** Film gra na urządzeniu Cast: jakość, napisy i ścieżki wybiera telewizor. */
    val casting: Boolean = false,
)

enum class PlayerMenu { QUALITY, SPEED, SUBTITLES, AUDIO }

/**
 * Kontrolki nad obrazem. Wideo leży na SurfaceView, którego żadne szkło nie rozmyje, więc to
 * „szkło bez próbkowania”: półprzezroczyste wypełnienie, świecąca krawędź i refleks.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerControls(
    model: ControlsModel,
    castPicker: MediaRouteButtonState,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onMenu: (PlayerMenu) -> Unit,
    onToggleSubtitles: () -> Unit,
    onToggleAudioOnly: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onCollapse: () -> Unit,
    onGoLive: () -> Unit,
    onInteraction: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPip: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onBottomBarHeight: (Int) -> Unit = {},
) {
    var seekPreviewMs by remember { mutableStateOf<Long?>(null) }
    Box(modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).padding(contentPadding)) {
        TopRow(model, castPicker, onMenu, onToggleSubtitles, onToggleAudioOnly, onCollapse, onPip, Modifier.align(Alignment.TopCenter))
        val preview = seekPreviewMs
        if (preview != null) {
            SeekPreview(preview, model.durationMs, Modifier.align(Alignment.Center))
        } else {
            Row(
                Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                QueueButton(model.hasPrevious, R.drawable.ic_skip_previous, stringResource(R.string.player_previous), onPrevious)
                // Podczas ładowania w środku kręci się wskaźnik, więc przycisk byłby pod nim
                if (model.buffering) Spacer(Modifier.size(72.dp)) else PlayPauseButton(model, onPlayPause)
                QueueButton(model.hasNext, R.drawable.ic_skip_next, stringResource(R.string.player_next), onNext)
            }
        }
        // Wysokość dolnego rzędu zna ekran filmu: napisy przesuwają się nad pasek postępu
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { onBottomBarHeight(it.height) }.padding(horizontal = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (model.isLive) {
                    LiveBadge(model.atLiveEdge, onGoLive)
                } else {
                    Text(
                        "${formatDuration(model.positionMs)} / ${formatDuration(model.durationMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                }
                Spacer(Modifier.weight(1f))
                ControlButton(
                    icon = if (model.fullscreen) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen,
                    description = stringResource(if (model.fullscreen) R.string.player_exit_fullscreen else R.string.player_fullscreen),
                    onClick = onToggleFullscreen,
                )
            }
            if (model.seekable && !model.isLive && model.durationMs > 0) {
                val duration = model.durationMs.toFloat()
                val seekLabel = stringResource(R.string.player_seek)
                GlassSlider(
                    value = (seekPreviewMs ?: model.positionMs) / duration,
                    onValueChange = {
                        seekPreviewMs = (it * duration).toLong()
                        onInteraction()
                    },
                    onValueChangeFinished = {
                        seekPreviewMs?.let(onSeek)
                        seekPreviewMs = null
                    },
                    secondaryFraction = model.bufferedMs / duration,
                    marks = model.marks,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = seekLabel },
                )
            }
        }
    }
}

/** Poprzedni/następny film; bez kolejki zostaje puste miejsce, żeby odtwórz/pauza nie skakał. */
@Composable
private fun QueueButton(available: Boolean, @DrawableRes icon: Int, description: String, onClick: () -> Unit) {
    if (available) ControlButton(icon, description, onClick) else Spacer(Modifier.size(48.dp))
}

@OptIn(UnstableApi::class)
@Composable
private fun TopRow(
    model: ControlsModel,
    castPicker: MediaRouteButtonState,
    onMenu: (PlayerMenu) -> Unit,
    onToggleSubtitles: () -> Unit,
    onToggleAudioOnly: () -> Unit,
    onCollapse: () -> Unit,
    onPip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        ControlButton(R.drawable.ic_collapse, stringResource(R.string.player_collapse), onCollapse)
        Spacer(Modifier.weight(1f))
        CastButton(castPicker)
        // Na telewizorze jakość i dźwięk dobiera odbiornik, a obraz zawsze jest widoczny
        if (!model.casting && !model.audioOnly) ControlButton(R.drawable.ic_quality, stringResource(R.string.player_quality)) { onMenu(PlayerMenu.QUALITY) }
        ControlButton(R.drawable.ic_speed, stringResource(R.string.player_speed)) { onMenu(PlayerMenu.SPEED) }
        // Ścieżka dźwięku jest tylko w części filmów, więc stoi przed napisami: przycisk napisów nie zmienia miejsca
        if (model.hasAudioTracks && !model.casting) ControlButton(R.drawable.ic_audio_track, stringResource(R.string.player_audio_track)) { onMenu(PlayerMenu.AUDIO) }
        SubtitlesButton(model.hasSubtitles, model.subtitlesOn, onToggleSubtitles) { onMenu(PlayerMenu.SUBTITLES) }
        if (model.casting) return@Row
        ControlButton(
            if (model.audioOnly) R.drawable.ic_audio_only_filled else R.drawable.ic_audio_only,
            stringResource(R.string.player_audio_only),
            onToggleAudioOnly,
        )
        if (!model.audioOnly) ControlButton(R.drawable.ic_pip, stringResource(R.string.player_pip), onPip)
    }
}

/** Przycisk Media3 otwiera systemowy wybór urządzenia; bez Usług Google sam się nie pokazuje. */
@OptIn(UnstableApi::class)
@Composable
private fun CastButton(state: MediaRouteButtonState) {
    // W podglądzie Compose nie ma Cast
    if (LocalInspectionMode.current) return
    CompositionLocalProvider(LocalContentColor provides VynoxTheme.colors.textPrimary) { MediaRouteButton(Modifier.size(48.dp), state) }
}

@Composable
private fun ControlButton(@DrawableRes icon: Int, description: String, onClick: () -> Unit) {
    GlassIconButton(onClick, painterResource(icon), description, glass = false)
}

/**
 * Napisy: dotknięcie włącza je albo wyłącza, a przytrzymanie otwiera listę ścieżek. Przycisk jest zawsze
 * w tym samym miejscu; gdy film nie ma napisów, jest przygaszony.
 */
@Composable
private fun SubtitlesButton(available: Boolean, on: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val description = stringResource(R.string.player_subtitles)
    val unavailable = stringResource(R.string.subtitles_unavailable)
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.88f)
    Box(
        Modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Switch,
                onLongClickLabel = stringResource(R.string.subtitles_choose),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
                onClick = onClick,
            )
            .semantics {
                contentDescription = description
                toggleableState = ToggleableState(on)
                if (!available) stateDescription = unavailable
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(if (on) R.drawable.ic_subtitles_filled else R.drawable.ic_subtitles),
            contentDescription = null,
            Modifier.size(24.dp).alpha(if (available) 1f else 0.38f),
            tint = VynoxTheme.colors.textPrimary,
        )
    }
}

@Composable
private fun PlayPauseButton(model: ControlsModel, onClick: () -> Unit) {
    val (icon, label) = when {
        model.ended -> R.drawable.ic_replay to R.string.player_replay
        model.showPlay -> R.drawable.ic_play to R.string.player_play
        else -> R.drawable.ic_pause to R.string.player_pause
    }
    val description = stringResource(label)
    GlassSurface(
        Modifier
            .size(72.dp)
            .clip(VynoxShapes.Pill)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description },
        shape = VynoxShapes.Pill,
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(40.dp), tint = VynoxTheme.colors.textPrimary)
    }
}

@Composable
private fun SeekPreview(positionMs: Long, durationMs: Long, modifier: Modifier = Modifier) {
    GlassSurface(modifier, shape = VynoxShapes.Pill) {
        Text(
            "${formatDuration(positionMs)} / ${formatDuration(durationMs)}",
            Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

/** NA ŻYWO; poza bieżącym momentem transmisji dotknięcie wraca do niego. */
@Composable
private fun LiveBadge(atLiveEdge: Boolean, onGoLive: () -> Unit) {
    val colors = VynoxTheme.colors
    val goLive = stringResource(R.string.player_go_live)
    Row(
        Modifier
            .clip(VynoxShapes.Pill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = !atLiveEdge,
                onClickLabel = goLive,
                role = Role.Button,
                onClick = onGoLive,
            )
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(VynoxShapes.Pill)
                .background(if (atLiveEdge) colors.error else colors.textSecondary),
        )
        Text(stringResource(R.string.player_live), style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

private val PreviewModel = ControlsModel(
    showPlay = false,
    ended = false,
    buffering = false,
    positionMs = 83_000,
    durationMs = 212_000,
    bufferedMs = 120_000,
    seekable = true,
    isLive = false,
    atLiveEdge = true,
    audioOnly = false,
    hasSubtitles = true,
    subtitlesOn = false,
    hasAudioTracks = true,
    fullscreen = false,
    hasPrevious = false,
    hasNext = true,
    marks = listOf(SliderMark(0.05f, 0.12f, SponsorCategory.SPONSOR.color), SliderMark(0.6f, 0.64f, SponsorCategory.INTERACTION.color)),
)

@Preview(backgroundColor = 0xFF303036, showBackground = true, widthDp = 400)
@OptIn(UnstableApi::class)
@Composable
private fun PlayerControlsPreview() {
    VynoxTheme {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            PlayerControls(PreviewModel, rememberMediaRouteButtonState(), {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        }
    }
}

@Preview(backgroundColor = 0xFF303036, showBackground = true, widthDp = 400)
@OptIn(UnstableApi::class)
@Composable
private fun PlayerControlsLivePreview() {
    VynoxTheme {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            PlayerControls(PreviewModel.copy(isLive = true, atLiveEdge = false, showPlay = true, hasSubtitles = false), rememberMediaRouteButtonState(), {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        }
    }
}
