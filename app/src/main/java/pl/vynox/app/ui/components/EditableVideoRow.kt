package pl.vynox.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import pl.vynox.app.R
import pl.vynox.app.domain.model.Video
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/** Wysokość wiersza listy z kolejnością do zmiany (kolejka, własna playlista). */
val EditableRowHeight = 72.dp

/**
 * Film w liście z kolejnością do zmiany: uchwyt ([handleModifier]) do przeciągania, akcje „wyżej” i „niżej”
 * dla TalkBack, a z [onRemove] krzyżyk do usunięcia. [highlighted] wyróżnia bieżący film.
 */
@Composable
fun EditableVideoRow(
    video: Video,
    onClick: () -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    modifier: Modifier = Modifier,
    handleModifier: Modifier = Modifier,
    highlighted: Boolean = false,
    onRemove: (() -> Unit)? = null,
) {
    val colors = VynoxTheme.colors
    val moveUp = stringResource(R.string.queue_move_up)
    val moveDown = stringResource(R.string.queue_move_down)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = EditableRowHeight)
            .background(if (highlighted) colors.accent.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .semantics {
                customActions = listOfNotNull(
                    onMoveUp?.let { CustomAccessibilityAction(moveUp) { it(); true } },
                    onMoveDown?.let { CustomAccessibilityAction(moveDown) { it(); true } },
                )
            }
            .padding(start = 4.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(handleModifier.size(40.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_drag), contentDescription = null, tint = colors.textSecondary)
        }
        AsyncImage(
            video.thumbnailUrl,
            contentDescription = null,
            Modifier.size(96.dp, 54.dp).clip(VynoxShapes.Small).background(colors.surface),
            contentScale = ContentScale.Crop,
        )
        Column(Modifier.weight(1f)) {
            Text(
                video.title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (highlighted) colors.accent else colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            video.channelName?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1) }
        }
        if (onRemove != null) {
            GlassIconButton(onRemove, painterResource(R.drawable.ic_close), stringResource(R.string.queue_remove), glass = false)
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, widthDp = 380)
@Composable
private fun EditableVideoRowPreview() {
    VynoxTheme {
        val video = Video("v1", "Never Gonna Give You Up", "Rick Astley", null, null, null, 213, null, null, null, isLive = false, isShort = false)
        Column {
            EditableVideoRow(video, onClick = {}, onMoveUp = null, onMoveDown = {}, highlighted = true)
            EditableVideoRow(video, onClick = {}, onMoveUp = {}, onMoveDown = null, onRemove = {})
        }
    }
}
