package pl.vynox.app.ui.screens.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import pl.vynox.app.R
import pl.vynox.app.domain.model.Video
import pl.vynox.app.player.QueueState
import pl.vynox.app.player.placeholderVideo
import pl.vynox.app.ui.glass.GlassBottomSheet
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

private val RowHeight = 72.dp

/** Kolejka odtwarzania: dotknięcie przechodzi do filmu, uchwyt zmienia kolejność, krzyżyk usuwa. */
@Composable
fun QueueSheet(
    visible: Boolean,
    queue: QueueState,
    onDismiss: () -> Unit,
    onSkipTo: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
) {
    GlassBottomSheet(visible = visible, onDismiss = onDismiss) {
        Text(
            stringResource(R.string.queue_title, queue.entries.size),
            Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        QueueList(queue, onSkipTo, onMove, onRemove)
    }
}

@Composable
private fun QueueList(queue: QueueState, onSkipTo: (Int) -> Unit, onMove: (Int, Int) -> Unit, onRemove: (Int) -> Unit) {
    val rowHeight = with(LocalDensity.current) { RowHeight.toPx() }
    var dragged by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val lastIndex by rememberUpdatedState(queue.entries.lastIndex)
    val move by rememberUpdatedState(onMove)
    LazyColumn(Modifier.heightIn(max = 480.dp)) {
        itemsIndexed(queue.entries) { index, video ->
            val isDragged = index == dragged
            QueueRow(
                video = video,
                current = index == queue.index,
                onClick = { onSkipTo(index) },
                onRemove = { onRemove(index) }.takeIf { index != queue.index },
                onMoveUp = { onMove(index, index - 1) }.takeIf { index > 0 },
                onMoveDown = { onMove(index, index + 1) }.takeIf { index < queue.entries.lastIndex },
                handleModifier = Modifier.pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = {
                            dragged = index
                            dragOffset = 0f
                        },
                        onDragEnd = { dragged = null },
                        onDragCancel = { dragged = null },
                    ) { change, amount ->
                        change.consume()
                        val from = dragged ?: return@detectDragGestures
                        dragOffset += amount.y
                        // Po minięciu połowy sąsiedniego wiersza zamieniamy miejscami
                        if (dragOffset > rowHeight / 2 && from < lastIndex) {
                            move(from, from + 1)
                            dragged = from + 1
                            dragOffset -= rowHeight
                        } else if (dragOffset < -rowHeight / 2 && from > 0) {
                            move(from, from - 1)
                            dragged = from - 1
                            dragOffset += rowHeight
                        }
                    }
                },
                modifier = Modifier
                    .zIndex(if (isDragged) 1f else 0f)
                    .graphicsLayer {
                        translationY = if (isDragged) dragOffset else 0f
                        shadowElevation = if (isDragged) 8.dp.toPx() else 0f
                    },
            )
        }
    }
}

@Composable
private fun QueueRow(
    video: Video,
    current: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    modifier: Modifier = Modifier,
    handleModifier: Modifier = Modifier,
) {
    val colors = VynoxTheme.colors
    val moveUp = stringResource(R.string.queue_move_up)
    val moveDown = stringResource(R.string.queue_move_down)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = RowHeight)
            .background(if (current) colors.accent.copy(alpha = 0.12f) else Color.Transparent)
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
                color = if (current) colors.accent else colors.textPrimary,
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

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 420)
@Composable
private fun QueueSheetPreview() {
    VynoxTheme {
        GlassScaffold {
            val videos = listOf("Never Gonna Give You Up", "Together Forever", "Whenever You Need Somebody")
                .mapIndexed { i, title -> placeholderVideo("id$i").copy(title = title, channelName = "Rick Astley") }
            QueueSheet(true, QueueState(videos, 1), {}, {}, { _, _ -> }, {})
        }
    }
}
