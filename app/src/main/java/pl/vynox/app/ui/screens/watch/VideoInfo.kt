package pl.vynox.app.ui.screens.watch

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.core.AppError
import pl.vynox.app.domain.model.StreamSet
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.ui.components.countLabel
import pl.vynox.app.ui.components.messageRes
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassSkeleton
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Informacje pod odtwarzaczem: tytuł, wyświetlenia, przyciski akcji i kanał. */
@Composable
fun VideoInfo(
    content: WatchContent,
    audioOnly: Boolean,
    onToggleAudioOnly: () -> Unit,
    onOpenQueue: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (content) {
        WatchContent.Loading -> InfoSkeleton(modifier)
        is WatchContent.Failed -> InfoError(content.error, onRetry, modifier)
        is WatchContent.Ready -> InfoDetails(content.details, audioOnly, onToggleAudioOnly, onOpenQueue, modifier)
    }
}

@Composable
private fun InfoDetails(
    details: VideoDetails,
    audioOnly: Boolean,
    onToggleAudioOnly: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
            GlassButton(onClick = onOpenQueue) {
                Icon(painterResource(R.drawable.ic_queue), contentDescription = null)
                Text(stringResource(R.string.queue_open))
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
        InfoDetails(VideoDetails(PreviewVideo, "", false, null, 4_200_000, 0, streams, emptyList()), audioOnly = false, onToggleAudioOnly = {}, onOpenQueue = {})
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun InfoErrorPreview() {
    VynoxTheme { InfoError(AppError.NoInternet(), onRetry = {}) }
}
