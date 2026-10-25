package pl.vynox.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import pl.vynox.app.R
import pl.vynox.app.domain.model.Video
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/** Pozioma półka Shorts między kartami ekranu głównego. */
@Composable
fun ShortsShelf(shorts: List<Video>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(R.drawable.ic_shorts_filled), contentDescription = null, tint = VynoxTheme.colors.accent)
            Text(stringResource(R.string.nav_shorts), style = MaterialTheme.typography.titleMedium)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shorts, key = { it.id }) { ShortCard(it, Modifier.width(140.dp)) }
        }
    }
}

/** Pionowa karta Shorts: pierwsza klatka z tytułem na dole; szerokość wyznacza [modifier]. */
@Composable
fun ShortCard(video: Video, modifier: Modifier = Modifier) {
    val actions = LocalContentActions.current
    Box(
        modifier
            .aspectRatio(9f / 16f)
            .clip(VynoxShapes.Card)
            .background(VynoxTheme.colors.surface)
            .clickable { actions.openVideo(video) },
    ) {
        AsyncImage(video.thumbnailUrl, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.45f)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))),
        )
        Text(
            video.title,
            Modifier.align(Alignment.BottomStart).padding(10.dp),
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, widthDp = 380)
@Composable
private fun ShortsShelfPreview() {
    val short = Video("s1", "3 YEAR OLD VS NINJA WARRIOR", "Bob Reese", null, null, null, null, null, null, null, isLive = false, isShort = true)
    VynoxTheme { ShortsShelf(listOf(short, short.copy(id = "s2"), short.copy(id = "s3"))) }
}
