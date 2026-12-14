package pl.vynox.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.domain.model.Video
import pl.vynox.app.player.placeholderVideo
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

// Półki przewijane w bok („Odkryj”, Muzyka): wspólne odstępy i kafel filmu
internal val ShelfPadding = PaddingValues(horizontal = 16.dp)
internal val ShelfItemGap = 12.dp
internal val ShelfTextGap = 2.dp

// Kolejny kafel wystaje zza krawędzi, żeby było widać, że półka ciągnie się dalej
internal val VideoTileWidth = 240.dp

/** Kafel z dużą miniaturą, a pod nią tytuł, kanał i „wyświetlenia • kiedy”. */
@Composable
internal fun VideoTile(video: Video, modifier: Modifier = Modifier) {
    val actions = LocalContentActions.current
    Column(modifier.width(VideoTileWidth).clip(VynoxShapes.Small).clickable { actions.openVideo(video) }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VideoThumbnail(video, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(VynoxShapes.Small))
        Row {
            VideoText(video, Modifier.weight(1f).padding(start = 4.dp), reserveTitleLines = true)
            VideoMenuButton(video)
        }
    }
}

/** [reserveTitleLines]: tytuł zawsze zajmuje dwie linie, żeby kafle w rzędzie miały równą wysokość. */
@Composable
internal fun VideoText(video: Video, modifier: Modifier = Modifier, reserveTitleLines: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(ShelfTextGap)) {
        Text(
            video.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            minLines = if (reserveTitleLines) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
        // Kanał osobno: w wąskiej kolumnie jedna linia nie mieści kanału, wyświetleń i daty
        listOfNotNull(video.channelName, videoMeta(video, withChannel = false).ifEmpty { null }).forEach { line ->
            Text(line, style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun VideoTilePreview() {
    VynoxTheme { VideoTile(placeholderVideo("v").copy(title = "Vynox", channelName = "Vynox")) }
}
