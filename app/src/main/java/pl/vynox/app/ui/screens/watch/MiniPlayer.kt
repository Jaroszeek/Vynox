package pl.vynox.app.ui.screens.watch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.glass.GlassSurface
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import kotlin.math.abs

val MiniPlayerHeight = 64.dp
val MiniPlayerMaxWidth = 360.dp
val MiniPlayerMargin = 16.dp

/** Odstęp mini-playera od dolnego paska. */
val MiniPlayerGap = 8.dp

/** Mini-player na tablecie: szklany kafel w prawym dolnym rogu, z obrazem nad paskiem z tytułem. */
val MiniTileWidth = 340.dp
val MiniTileMargin = 20.dp
val MiniTileInset = 8.dp
val MiniTileBarHeight = 60.dp
val MiniTileVideoRadius = 18.dp

/** Wcięcie obrazu w mini-playerze. */
val MiniVideoInset = 6.dp
val MiniVideoWidth: Dp get() = (MiniPlayerHeight - MiniVideoInset * 2) * 16f / 9f

/** Zaokrąglenia obrazu w mini-playerze: od strony końca pigułki współśrodkowe z nim, od środka łagodniejsze. */
val MiniVideoOuterRadius: Dp get() = MiniPlayerHeight / 2 - MiniVideoInset
val MiniVideoInnerRadius = 12.dp

/** Tło mini-playera: szklana pigułka (na tablecie kafel, [tile]) z załamaniem krawędzi, pod obrazem filmu. */
@Composable
fun MiniPlayerBackground(modifier: Modifier = Modifier, tile: Boolean = false) {
    GlassSurface(modifier, shape = if (tile) VynoxShapes.Panel else VynoxShapes.Pill, refraction = true)
}

/** Gesty mini-playera: dotknięcie rozwija, przeciągnięcie w górę rozwija za palcem, w bok zamyka. */
class MiniPlayerGestures(
    val onExpand: () -> Unit,
    val onVerticalDrag: (Float) -> Unit,
    val onVerticalDragEnd: (Float) -> Unit,
    val onHorizontalDrag: (Float) -> Unit,
    val onHorizontalDragEnd: (Float) -> Unit,
)

/**
 * Treść mini-playera nad obrazem: tytuł, kanał, odtwórz/pauza i zamknięcie. W pigułce stoją obok
 * obrazu, a w kaflu na tablecie ([tile]) w pasku pod nim.
 */
@Composable
fun MiniPlayerContent(
    title: String,
    channel: String?,
    showPlay: Boolean,
    onPlayPause: () -> Unit,
    onClose: () -> Unit,
    gestures: MiniPlayerGestures,
    modifier: Modifier = Modifier,
    tile: Boolean = false,
) {
    val expandLabel = stringResource(R.string.mini_player_expand)
    // Gest trwa dłużej niż jedna rekompozycja, więc czyta zawsze najnowsze akcje
    val current by rememberUpdatedState(gestures)
    val gestureModifier = modifier
        .clickable(onClickLabel = expandLabel, role = Role.Button, onClick = { current.onExpand() })
        .pointerInput(Unit) { detectMiniPlayerDrags { current } }
    if (tile) {
        Column(gestureModifier) {
            // Miejsce na obraz
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.height(MiniTileBarHeight).padding(start = MiniTileInset + 6.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) { MiniPlayerBar(title, channel, showPlay, onPlayPause, onClose) }
        }
    } else {
        Row(gestureModifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.width(MiniVideoWidth + MiniVideoInset))
            MiniPlayerBar(title, channel, showPlay, onPlayPause, onClose)
        }
    }
}

@Composable
private fun RowScope.MiniPlayerBar(title: String, channel: String?, showPlay: Boolean, onPlayPause: () -> Unit, onClose: () -> Unit) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        channel?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    GlassIconButton(
        onPlayPause,
        painterResource(if (showPlay) R.drawable.ic_play else R.drawable.ic_pause),
        stringResource(if (showPlay) R.string.player_play else R.string.player_pause),
        glass = false,
    )
    GlassIconButton(onClose, painterResource(R.drawable.ic_close), stringResource(R.string.mini_player_close), glass = false)
}

// Kierunek ustala pierwszy ruch palca: w pionie rozwijanie, w poziomie zamykanie
private suspend fun PointerInputScope.detectMiniPlayerDrags(gestures: () -> MiniPlayerGestures) {
    val tracker = VelocityTracker()
    var horizontal: Boolean? = null
    detectDragGestures(
        onDragStart = {
            horizontal = null
            tracker.resetTracking()
        },
        onDragEnd = {
            val velocity = tracker.calculateVelocity()
            if (horizontal == true) gestures().onHorizontalDragEnd(velocity.x) else gestures().onVerticalDragEnd(velocity.y)
        },
        onDragCancel = {
            if (horizontal == true) gestures().onHorizontalDragEnd(0f) else gestures().onVerticalDragEnd(0f)
        },
    ) { change, amount ->
        change.consume()
        tracker.addPosition(change.uptimeMillis, change.position)
        val isHorizontal = horizontal ?: (abs(amount.x) > abs(amount.y)).also { horizontal = it }
        if (isHorizontal) gestures().onHorizontalDrag(amount.x) else gestures().onVerticalDrag(amount.y)
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, widthDp = 372, heightDp = 290)
@Composable
private fun MiniTilePreview() {
    VynoxTheme {
        Box(Modifier.padding(16.dp).size(MiniTileWidth, 258.dp)) {
            MiniPlayerBackground(Modifier.fillMaxSize(), tile = true)
            MiniPlayerContent(
                title = "Rick Astley - Never Gonna Give You Up",
                channel = "Rick Astley",
                showPlay = false,
                onPlayPause = {},
                onClose = {},
                gestures = MiniPlayerGestures({}, {}, {}, {}, {}),
                modifier = Modifier.fillMaxSize(),
                tile = true,
            )
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, widthDp = 380, heightDp = 96)
@Composable
private fun MiniPlayerPreview() {
    VynoxTheme {
        Box(Modifier.padding(16.dp).size(MiniPlayerMaxWidth, MiniPlayerHeight)) {
            MiniPlayerBackground(Modifier.fillMaxSize())
            MiniPlayerContent(
                title = "Rick Astley - Never Gonna Give You Up",
                channel = "Rick Astley",
                showPlay = false,
                onPlayPause = {},
                onClose = {},
                gestures = MiniPlayerGestures({}, {}, {}, {}, {}),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
