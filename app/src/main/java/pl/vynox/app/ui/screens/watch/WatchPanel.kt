package pl.vynox.app.ui.screens.watch

import android.content.ClipData
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.core.AppError
import pl.vynox.app.domain.model.StreamSet
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.player.setAudioOnly
import pl.vynox.app.ui.components.countLabel
import pl.vynox.app.ui.components.messageRes
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassSkeleton
import pl.vynox.app.ui.glass.OpaquePanel
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.coroutines.cancellation.CancellationException

/**
 * Ekran filmu jako globalna nakładka nad nawigacją (a nie wpis w stosie ekranów), więc przejścia
 * nigdy nie przeładowują odtwarzacza. Wysuwa się od dołu; gest „wstecz” zamyka go z podglądem.
 */
@Composable
fun WatchPanel(
    state: WatchUiState,
    player: Player?,
    autoRotate: Boolean,
    onClose: () -> Unit,
    onRetry: () -> Unit,
) {
    val visible = state.videoId != null
    // Na czas animacji zamykania zostaje treść ostatniego filmu
    var last by remember { mutableStateOf(state) }
    LaunchedEffect(state) { if (visible) last = state }
    val shown = if (visible) state else last

    val playerState = player?.let { rememberPlayerState(it) }
    val videoSize = playerState?.videoSize
    val landscapeVideo = videoSize == null || videoSize.width == 0 || videoSize.width >= videoSize.height
    val fullscreen = rememberFullscreenState(visible, autoRotate, landscapeVideo)
    val backProgress = rememberPanelBack(visible, fullscreen, onClose)

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { it },
        exit = slideOutVertically(spring(stiffness = Spring.StiffnessMedium)) { it },
    ) {
        OpaquePanel {
            val isFullscreen = fullscreen.isFullscreen
            Column(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val progress = backProgress()
                        translationY = progress * 64.dp.toPx()
                        scaleX = 1f - 0.06f * progress
                        scaleY = scaleX
                        shape = RoundedCornerShape((28 * progress).dp)
                        clip = progress > 0f
                    }
                    .background(if (isFullscreen) Color.Black else VynoxTheme.colors.background)
                    // Panel jest nieprzezroczysty, więc dotknięcia nie mogą trafiać do ekranu pod nim
                    .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                    .then(if (isFullscreen) Modifier else Modifier.windowInsetsPadding(WindowInsets.statusBars)),
            ) {
                val details = (shown.content as? WatchContent.Ready)?.details
                val playerModifier = if (isFullscreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                if (player != null && playerState != null) {
                    VideoPlayer(
                        player = player,
                        state = playerState,
                        thumbnailUrl = details?.video?.thumbnailUrl,
                        fullscreen = isFullscreen,
                        onToggleFullscreen = fullscreen::toggle,
                        onCollapse = onClose,
                        onRetry = onRetry,
                        modifier = playerModifier,
                    )
                } else {
                    Box(playerModifier.background(Color.Black))
                }
                if (!isFullscreen) {
                    VideoInfo(
                        content = shown.content,
                        audioOnly = playerState?.audioOnly == true,
                        onToggleAudioOnly = { player?.setAudioOnly(playerState?.audioOnly != true) },
                        onRetry = onRetry,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Postęp gestu „wstecz” (0..1). W pełnym ekranie gest wychodzi z niego zamiast zamykać film. */
@Composable
private fun rememberPanelBack(visible: Boolean, fullscreen: FullscreenState, onClose: () -> Unit): () -> Float {
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(visible) { progress = 0f }
    PredictiveBackHandler(enabled = visible) { events ->
        if (fullscreen.isFullscreen) {
            events.collect { }
            fullscreen.exit()
        } else {
            try {
                events.collect { progress = it.progress }
                onClose()
            } catch (cancelled: CancellationException) {
                progress = 0f
                throw cancelled
            }
        }
    }
    return { progress }
}

@Composable
private fun VideoInfo(
    content: WatchContent,
    audioOnly: Boolean,
    onToggleAudioOnly: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (content) {
        WatchContent.Loading -> InfoSkeleton(modifier)
        is WatchContent.Failed -> InfoError(content.error, onRetry, modifier)
        is WatchContent.Ready -> InfoDetails(content.details, audioOnly, onToggleAudioOnly, modifier)
    }
}

@Composable
private fun InfoDetails(details: VideoDetails, audioOnly: Boolean, onToggleAudioOnly: () -> Unit, modifier: Modifier = Modifier) {
    val colors = VynoxTheme.colors
    val video = details.video
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(video.title, style = MaterialTheme.typography.titleLarge)
            Text(metaLine(video), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton(onClick = onToggleAudioOnly, prominent = audioOnly) {
                Icon(painterResource(if (audioOnly) R.drawable.ic_audio_only_filled else R.drawable.ic_audio_only), contentDescription = null)
                Text(stringResource(R.string.player_audio_only))
            }
            GlassButton(
                onClick = {
                    // System od Androida 13 sam potwierdza skopiowanie, więc bez własnego komunikatu
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(video.title, watchUrl(video.id)))) }
                },
            ) {
                Icon(painterResource(R.drawable.ic_link), contentDescription = null)
                Text(stringResource(R.string.action_copy_link))
            }
        }
        ChannelRow(video, details.channelSubscriberCount)
    }
}

@Composable
private fun ChannelRow(video: Video, subscribers: Long?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AsyncImage(
            video.channelAvatarUrl,
            contentDescription = null,
            Modifier.size(40.dp).clip(VynoxShapes.Pill).background(VynoxTheme.colors.surface),
        )
        Column {
            Text(video.channelName.orEmpty(), style = MaterialTheme.typography.titleSmall)
            subscribers?.let {
                Text(
                    countLabel(R.plurals.subscriber_count, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = VynoxTheme.colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun metaLine(video: Video): String {
    val locale = LocalConfiguration.current.locales[0]
    val date = if (video.isLive) {
        stringResource(R.string.player_live)
    } else {
        video.uploadedAt?.let {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(it.atZone(ZoneId.systemDefault()))
        } ?: video.uploadedText
    }
    // Przy transmisji YouTube podaje liczbę oglądających teraz, a nie wyświetleń
    val views = video.viewCount?.let { countLabel(if (video.isLive) R.plurals.watching_count else R.plurals.view_count, it) }
    return listOfNotNull(views, date).joinToString(" • ")
}

private fun watchUrl(videoId: String) = "https://www.youtube.com/watch?v=$videoId"

@Composable
private fun InfoSkeleton(modifier: Modifier = Modifier) {
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassSkeleton(Modifier.fillMaxWidth().height(20.dp))
        GlassSkeleton(Modifier.fillMaxWidth(0.6f).height(14.dp))
        GlassSkeleton(Modifier.fillMaxWidth(0.4f).height(14.dp))
    }
}

@Composable
private fun InfoError(error: AppError, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(error.messageRes()), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        GlassButton(onClick = onRetry, prominent = true) { Text(stringResource(R.string.action_retry)) }
    }
}

private val PreviewVideo = Video(
    id = "dQw4w9WgXcQ",
    title = "Rick Astley - Never Gonna Give You Up (Official Video)",
    channelName = "Rick Astley",
    channelId = "UCuAXFkgsw1L7xaCfnd5JJOw",
    channelAvatarUrl = null,
    thumbnailUrl = null,
    durationSeconds = 213,
    viewCount = 1_700_000_000,
    uploadedAt = null,
    uploadedText = "2009-10-25",
    isLive = false,
    isShort = false,
)

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun InfoDetailsPreview() {
    VynoxTheme {
        val streams = StreamSet(emptyList(), emptyList(), emptyList(), null, null, emptyList(), null, null)
        InfoDetails(VideoDetails(PreviewVideo, "", false, null, 4_200_000, 0, streams, emptyList()), audioOnly = false, onToggleAudioOnly = {})
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun InfoErrorPreview() {
    VynoxTheme { InfoError(AppError.NoInternet(), onRetry = {}) }
}
