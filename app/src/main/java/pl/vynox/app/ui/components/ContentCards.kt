package pl.vynox.app.ui.components

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.PlaylistSummary
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.YouTubeItem
import pl.vynox.app.domain.model.twitchLogin
import pl.vynox.app.ui.glass.GlassBottomSheet
import pl.vynox.app.ui.glass.GlassCard
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/** Dowolny element listy z YouTube jako karta. */
@Composable
fun YouTubeItemCard(item: YouTubeItem, modifier: Modifier = Modifier) {
    when (item) {
        is Video -> VideoCard(item, modifier)
        is ChannelSummary -> ChannelCard(item, modifier)
        is PlaylistSummary -> PlaylistCard(item, modifier)
    }
}

/** Karta filmu jak w YouTube: miniatura 16:9, avatar kanału, tytuł, „kanał • wyświetlenia • kiedy” i menu. */
@Composable
fun VideoCard(video: Video, modifier: Modifier = Modifier) {
    val actions = LocalContentActions.current
    GlassCard(modifier.fillMaxWidth(), onClick = { actions.openVideo(video) }) {
        VideoThumbnail(video, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Avatar otwiera kanał: dla TalkBack to osobny przycisk z nazwą kanału (pole dotyku Compose rozszerza do 48 dp)
            AsyncImage(
                video.channelAvatarUrl,
                contentDescription = video.channelName,
                Modifier
                    .size(36.dp)
                    .clip(VynoxShapes.Pill)
                    .background(VynoxTheme.colors.surface)
                    .clickable(enabled = video.channelId != null, role = Role.Button) { video.channelId?.let(actions.openChannel) },
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(video.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(videoMeta(video), style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary, maxLines = 2)
            }
            VideoMenuButton(video)
        }
    }
}

/** Film w jednym wierszu: miniatura po lewej (podobne, playlista, kolejka). */
@Composable
fun VideoRow(video: Video, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val actions = LocalContentActions.current
    Row(
        modifier
            .fillMaxWidth()
            .clickable { (onClick ?: { actions.openVideo(video) })() }
            .padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VideoThumbnail(video, Modifier.width(160.dp).aspectRatio(16f / 9f).clip(VynoxShapes.Small))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(video.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(videoMeta(video), style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary, maxLines = 2)
        }
        VideoMenuButton(video)
    }
}

/** Miniatura z czasem trwania albo znacznikiem NA ŻYWO i paskiem obejrzanej części. */
@Composable
fun VideoThumbnail(video: Video, modifier: Modifier = Modifier) {
    val progress = LocalWatchProgress.current[video.id]
    Box(modifier.background(VynoxTheme.colors.surface)) {
        AsyncImage(video.thumbnailUrl, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        when {
            video.isLive -> Badge(stringResource(R.string.player_live), live = true)
            video.durationSeconds != null -> Badge(formatDuration(video.durationSeconds * 1000), live = false)
        }
        if (progress != null && progress > 0f) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.3f))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(3.dp).background(VynoxTheme.colors.accent))
            }
        }
    }
}

@Composable
private fun BoxScope.Badge(text: String, live: Boolean) {
    Text(
        text,
        Modifier
            .align(Alignment.BottomEnd)
            .padding(8.dp)
            .background(if (live) VynoxTheme.colors.error.copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.75f), VynoxShapes.Small)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        color = if (live) Color.Black else Color.White,
        style = MaterialTheme.typography.labelSmall,
    )
}

/** Menu ⋮ filmu: arkusz rozlewa się z miejsca dotknięcia. [glass]: przycisk leży wprost na obrazie (Shorts). */
@Composable
fun VideoMenuButton(video: Video, glass: Boolean = false) {
    val actions = LocalContentActions.current
    val copyLink = rememberCopyLink()
    var open by remember { mutableStateOf(false) }
    GlassIconButton({ open = true }, painterResource(R.drawable.ic_more_vert), stringResource(R.string.action_more), glass = glass)
    GlassBottomSheet(visible = open, onDismiss = { open = false }) {
        Text(
            video.title,
            Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        MenuRow(R.drawable.ic_queue_next, stringResource(R.string.menu_play_next), {
            open = false
            actions.playNext(video)
        })
        MenuRow(R.drawable.ic_queue, stringResource(R.string.menu_add_to_queue), {
            open = false
            actions.addToQueue(video)
        })
        MenuRow(R.drawable.ic_playlist_add, stringResource(R.string.action_save_to_playlist), {
            open = false
            actions.saveToPlaylist(video)
        })
        val favorite = video.id in LocalLibraryState.current.favorites
        MenuRow(
            if (favorite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
            stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add),
            {
                open = false
                actions.toggleFavorite(video)
            },
        )
        MenuRow(R.drawable.ic_download, stringResource(R.string.action_download), {
            open = false
            actions.download(video)
        })
        MenuRow(R.drawable.ic_link, stringResource(R.string.action_copy_link), {
            open = false
            copyLink(video)
        })
    }
}

@Composable
fun ChannelCard(channel: ChannelSummary, modifier: Modifier = Modifier) {
    val actions = LocalContentActions.current
    Row(
        modifier.fillMaxWidth().clickable { actions.openChannel(channel.id) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AsyncImage(channel.avatarUrl, contentDescription = null, Modifier.size(64.dp).clip(VynoxShapes.Pill).background(VynoxTheme.colors.surface))
        Column(Modifier.weight(1f)) {
            Text(channel.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            channel.subscriberCount?.let {
                Text(countLabel(R.plurals.subscriber_count, it), style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary)
            }
        }
    }
}

@Composable
fun PlaylistCard(playlist: PlaylistSummary, modifier: Modifier = Modifier) {
    val actions = LocalContentActions.current
    Row(
        modifier.fillMaxWidth().clickable { actions.openPlaylist(playlist.id) }.padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(160.dp).aspectRatio(16f / 9f).clip(VynoxShapes.Small).background(VynoxTheme.colors.surface)) {
            AsyncImage(playlist.thumbnailUrl, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            playlist.videoCount?.let { Badge(pluralStringResource(R.plurals.video_count, it.toInt(), it.toInt()), live = false) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(playlist.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            playlist.uploaderName?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary, maxLines = 1) }
        }
    }
}

/** „kanał • wyświetlenia • kiedy”; przy transmisji liczba oglądających. */
@Composable
fun videoMeta(video: Video, withChannel: Boolean = true): String {
    val views = video.viewCount?.let { countLabel(if (video.isLive) R.plurals.watching_count else R.plurals.view_count, it) }
    val date = if (video.isLive) null else video.uploadedAt?.let { relativeTimeLabel(it) } ?: video.uploadedText
    return listOfNotNull(video.channelName.takeIf { withChannel }, views, date).joinToString(" • ")
}

/** Link do filmu jak w YouTube (Shorts mają własny adres) albo do kanału na Twitchu. */
fun videoUrl(video: Video) = twitchLogin(video.id)?.let { "https://www.twitch.tv/$it" }
    ?: if (video.isShort) "https://www.youtube.com/shorts/${video.id}" else "https://www.youtube.com/watch?v=${video.id}"

/** Kopiuje link do filmu; system od Androida 13 sam potwierdza skopiowanie, więc bez własnego komunikatu. */
@Composable
fun rememberCopyLink(): (Video) -> Unit {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    return remember(clipboard, scope) {
        { video -> scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(video.title, videoUrl(video)))) } }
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
    uploadedText = "16 lat temu",
    isLive = false,
    isShort = false,
)

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, widthDp = 380)
@Composable
private fun VideoCardPreview() {
    VynoxTheme { VideoCard(PreviewVideo, Modifier.padding(16.dp)) }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, widthDp = 380)
@Composable
private fun VideoRowPreview() {
    VynoxTheme {
        Column {
            VideoRow(PreviewVideo)
            ChannelCard(ChannelSummary("UC1", "Rick Astley", null, 4_200_000, isVerified = true))
            PlaylistCard(PlaylistSummary("PL1", "Greatest Hits", "Rick Astley", null, 24))
        }
    }
}
