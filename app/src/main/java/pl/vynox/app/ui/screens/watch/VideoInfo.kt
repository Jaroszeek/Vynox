package pl.vynox.app.ui.screens.watch

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import pl.vynox.app.R
import pl.vynox.app.core.AppError
import pl.vynox.app.data.db.DownloadState
import pl.vynox.app.domain.model.StreamSet
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.player.QueueState
import pl.vynox.app.ui.components.LoadMoreEffect
import pl.vynox.app.ui.components.LocalContentActions
import pl.vynox.app.ui.components.LocalDownloads
import pl.vynox.app.ui.components.LocalLibraryState
import pl.vynox.app.ui.components.NotificationBell
import pl.vynox.app.ui.components.SubscribeButton
import pl.vynox.app.ui.components.VideoRow
import pl.vynox.app.ui.components.countLabel
import pl.vynox.app.ui.components.messageRes
import pl.vynox.app.ui.components.rememberCopyLink
import pl.vynox.app.ui.glass.BarInsets
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassCard
import pl.vynox.app.ui.glass.GlassSkeleton
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

// Zwinięty opis pokazuje tyle linii
private const val DESCRIPTION_COLLAPSED_LINES = 3

/** Informacje pod odtwarzaczem: tytuł, przyciski akcji, kanał, rozwijany opis, [comments] i podobne filmy. */
@Composable
fun VideoInfo(
    content: WatchContent,
    audioOnly: Boolean,
    onToggleAudioOnly: () -> Unit,
    onOpenQueue: () -> Unit,
    /** null, gdy film nie ma napisów: przycisku „Transkrypcja” wtedy nie ma. */
    onOpenTranscript: (() -> Unit)?,
    onSeek: (Long) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    comments: @Composable () -> Unit = {},
) {
    when (content) {
        WatchContent.Loading -> InfoSkeleton(modifier)
        is WatchContent.Failed -> InfoError(content.error, onRetry, modifier)
        is WatchContent.Ready -> InfoDetails(content.details, audioOnly, onToggleAudioOnly, onOpenQueue, onOpenTranscript, onSeek, modifier, comments)
    }
}

@Composable
private fun InfoDetails(
    details: VideoDetails,
    audioOnly: Boolean,
    onToggleAudioOnly: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenTranscript: (() -> Unit)?,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    comments: @Composable () -> Unit = {},
) {
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = bottom + 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item(key = "header") { InfoHeader(details, audioOnly, onToggleAudioOnly, onOpenQueue, onOpenTranscript, onSeek, comments) }
        items(details.related, key = { "r" + it.id }) { VideoRow(it) }
    }
}

/** Tytuł, przyciski akcji, kanał i opis; [onOpenQueue] null chowa przycisk „Kolejka” (gdy kolejka jest na ekranie). */
@Composable
private fun InfoHeader(
    details: VideoDetails,
    audioOnly: Boolean,
    onToggleAudioOnly: () -> Unit,
    onOpenQueue: (() -> Unit)?,
    onOpenTranscript: (() -> Unit)?,
    onSeek: (Long) -> Unit,
    comments: @Composable () -> Unit = {},
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(details.video.title, style = MaterialTheme.typography.titleLarge)
            // Pobrany film bez sieci nie ma wyświetleń ani daty
            metaLine(details.video).takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = VynoxTheme.colors.textSecondary)
            }
        }
        ActionButtons(details.video, audioOnly, onToggleAudioOnly, onOpenQueue, onOpenTranscript)
        ChannelRow(details.video, details.channelSubscriberCount)
        if (details.description.isNotBlank()) Description(details, onSeek)
        comments()
    }
}

/**
 * Ekran filmu w dwóch kolumnach (tablet, wzór: Vynox na komputer). Lewa kolumna zaczyna się pod
 * obrazem ([videoSpace]) i ma opis z komentarzami, prawa kolejkę (gdy czeka w niej coś jeszcze)
 * i podobne filmy.
 */
@Composable
internal fun VideoInfoPanes(
    content: WatchContent,
    videoSpace: Dp,
    infoWidth: Dp,
    infoStart: Dp,
    sideTop: Dp,
    queue: QueueState,
    comments: CommentsUiState,
    commentCallbacks: CommentsCallbacks,
    audioOnly: Boolean,
    onToggleAudioOnly: () -> Unit,
    onOpenTranscript: (() -> Unit)?,
    actions: WatchActions,
    modifier: Modifier = Modifier,
) {
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp
    val details = (content as? WatchContent.Ready)?.details
    Row(modifier.fillMaxWidth().windowInsetsPadding(BarInsets.only(WindowInsetsSides.Horizontal))) {
        Column(Modifier.padding(start = infoStart).width(infoWidth)) {
            Spacer(Modifier.height(videoSpace))
            when (content) {
                WatchContent.Loading -> InfoSkeleton()
                is WatchContent.Failed -> InfoError(content.error, actions.onRetry)
                is WatchContent.Ready -> {
                    val listState = rememberLazyListState()
                    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = bottom)) {
                        item(key = "header") {
                            InfoHeader(content.details, audioOnly, onToggleAudioOnly, onOpenQueue = null, onOpenTranscript, commentCallbacks.onSeek)
                        }
                        item(key = "comments") { CommentsHeader(comments, commentCallbacks.onSort) }
                        commentItems(comments, content.details.video.id, commentCallbacks)
                    }
                    LoadMoreEffect(listState, commentCallbacks.onLoadMore)
                }
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = sideTop, end = 8.dp, bottom = bottom), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (queue.entries.size > 1) {
                item(key = "queue") {
                    QueueCard(queue, actions.onSkipTo, actions.onMove, actions.onRemove, Modifier.padding(start = 16.dp, end = 8.dp, bottom = 12.dp))
                }
            }
            details?.let { ready -> items(ready.related, key = { "r" + it.id }) { VideoRow(it) } }
        }
    }
}

@Composable
private fun ActionButtons(
    video: Video,
    audioOnly: Boolean,
    onToggleAudioOnly: () -> Unit,
    onOpenQueue: (() -> Unit)?,
    onOpenTranscript: (() -> Unit)?,
) {
    val copyLink = rememberCopyLink()
    val actions = LocalContentActions.current
    val favorite = video.id in LocalLibraryState.current.favorites
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassButton(
            onClick = { actions.toggleFavorite(video) },
            modifier = Modifier.semantics { toggleableState = ToggleableState(favorite) },
            prominent = favorite,
        ) {
            Icon(painterResource(if (favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite), contentDescription = null)
            Text(stringResource(R.string.title_favorites))
        }
        GlassButton(onClick = { actions.saveToPlaylist(video) }) {
            Icon(painterResource(R.drawable.ic_playlist_add), contentDescription = null)
            Text(stringResource(R.string.action_save))
        }
        DownloadButton(video)
        GlassButton(onClick = onToggleAudioOnly, prominent = audioOnly) {
            Icon(painterResource(if (audioOnly) R.drawable.ic_audio_only_filled else R.drawable.ic_audio_only), contentDescription = null)
            Text(stringResource(R.string.player_audio_only))
        }
        if (onOpenQueue != null) {
            GlassButton(onClick = onOpenQueue) {
                Icon(painterResource(R.drawable.ic_queue), contentDescription = null)
                Text(stringResource(R.string.queue_open))
            }
        }
        if (onOpenTranscript != null) {
            GlassButton(onClick = onOpenTranscript) {
                Icon(painterResource(R.drawable.ic_subtitles), contentDescription = null)
                Text(stringResource(R.string.transcript_title))
            }
        }
        GlassButton(onClick = { copyLink(video) }) {
            Icon(painterResource(R.drawable.ic_link), contentDescription = null)
            Text(stringResource(R.string.action_copy_link))
        }
    }
}

/** „Pobierz”, w trakcie z postępem, a po pobraniu wyróżnione „Pobrano”; zawsze otwiera arkusz pobierania. */
@Composable
private fun DownloadButton(video: Video) {
    val actions = LocalContentActions.current
    val download = LocalDownloads.current[video.id]
    val label = when (download?.state) {
        DownloadState.COMPLETED -> stringResource(R.string.download_state_completed)
        DownloadState.QUEUED, DownloadState.RUNNING -> stringResource(R.string.percent_value, (download.progress * 100).toInt())
        DownloadState.PAUSED -> stringResource(R.string.download_state_paused)
        DownloadState.FAILED, null -> stringResource(R.string.action_download)
    }
    GlassButton(onClick = { actions.download(video) }, prominent = download?.state == DownloadState.COMPLETED) {
        Icon(painterResource(if (download?.state == DownloadState.COMPLETED) R.drawable.ic_check else R.drawable.ic_download), contentDescription = null)
        Text(label)
    }
}

@Composable
private fun ChannelRow(video: Video, subscribers: Long?) {
    val actions = LocalContentActions.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(VynoxShapes.Small)
            .clickable(enabled = video.channelId != null) { video.channelId?.let(actions.openChannel) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            video.channelAvatarUrl,
            contentDescription = null,
            Modifier.size(40.dp).clip(VynoxShapes.Pill).background(VynoxTheme.colors.surface),
        )
        Column(Modifier.weight(1f)) {
            Text(video.channelName.orEmpty(), style = MaterialTheme.typography.titleSmall)
            subscribers?.let {
                Text(countLabel(R.plurals.subscriber_count, it), style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary)
            }
        }
        SubscribeButton(video.channelId, video.channelName, video.channelAvatarUrl)
        NotificationBell(video.channelId)
    }
}

/** Rozwijany opis z linkami i znacznikami czasu ([rememberLinkedText]). */
@Composable
private fun Description(details: VideoDetails, onSeek: (Long) -> Unit) {
    var expanded by rememberSaveable(details.video.id) { mutableStateOf(false) }
    val text = rememberLinkedText(details.description, details.descriptionIsHtml, details.video.id, onSeek)
    GlassCard(Modifier.fillMaxWidth().animateContentSize(), onClick = { expanded = !expanded }) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else DESCRIPTION_COLLAPSED_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(if (expanded) R.string.description_less else R.string.description_more),
                style = MaterialTheme.typography.labelLarge,
                color = VynoxTheme.colors.textSecondary,
            )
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

@Composable
internal fun InfoSkeleton(modifier: Modifier = Modifier) {
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassSkeleton(Modifier.fillMaxWidth().height(20.dp))
        GlassSkeleton(Modifier.fillMaxWidth(0.6f).height(14.dp))
        GlassSkeleton(Modifier.fillMaxWidth(0.4f).height(14.dp))
    }
}

@Composable
internal fun InfoError(error: AppError, onRetry: () -> Unit, modifier: Modifier = Modifier) {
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

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 600)
@Composable
private fun InfoDetailsPreview() {
    VynoxTheme {
        val streams = StreamSet(emptyList(), emptyList(), emptyList(), null, null, emptyList(), null, null)
        val description = "The official video for “Never Gonna Give You Up” by Rick Astley. <a href=\"https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=43s\">0:43</a>"
        InfoDetails(
            VideoDetails(PreviewVideo, description, true, null, 4_200_000, 0, streams, listOf(PreviewVideo.copy(id = "x"))),
            audioOnly = false,
            onToggleAudioOnly = {},
            onOpenQueue = {},
            onOpenTranscript = {},
            onSeek = {},
        )
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun InfoErrorPreview() {
    VynoxTheme { InfoError(AppError.NoInternet(), onRetry = {}) }
}
