package pl.vynox.app.ui.screens.watch

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.player.QueueState
import pl.vynox.app.player.placeholderVideo
import pl.vynox.app.ui.components.EditableRowHeight
import pl.vynox.app.ui.components.EditableVideoRow
import pl.vynox.app.ui.components.rememberReorderState
import pl.vynox.app.ui.components.reorderHandle
import pl.vynox.app.ui.components.reorderItem
import pl.vynox.app.ui.glass.GlassBottomSheet
import pl.vynox.app.ui.glass.GlassCard
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.theme.VynoxTheme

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

/** Kolejka jako szklana karta obok filmu (ekran filmu w dwóch kolumnach na tablecie). */
@Composable
internal fun QueueCard(queue: QueueState, onSkipTo: (Int) -> Unit, onMove: (Int, Int) -> Unit, onRemove: (Int) -> Unit, modifier: Modifier = Modifier) {
    GlassCard(modifier) {
        Text(
            stringResource(R.string.queue_title, queue.entries.size),
            Modifier.padding(start = 20.dp, top = 14.dp, end = 20.dp, bottom = 6.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        QueueList(queue, onSkipTo, onMove, onRemove)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun QueueList(queue: QueueState, onSkipTo: (Int) -> Unit, onMove: (Int, Int) -> Unit, onRemove: (Int) -> Unit) {
    val reorder = rememberReorderState(EditableRowHeight, queue.entries.lastIndex, onMove)
    LazyColumn(Modifier.heightIn(max = 480.dp)) {
        itemsIndexed(queue.entries) { index, video ->
            EditableVideoRow(
                video = video,
                highlighted = index == queue.index,
                onClick = { onSkipTo(index) },
                onRemove = { onRemove(index) }.takeIf { index != queue.index },
                onMoveUp = { onMove(index, index - 1) }.takeIf { index > 0 },
                onMoveDown = { onMove(index, index + 1) }.takeIf { index < queue.entries.lastIndex },
                handleModifier = Modifier.reorderHandle(reorder, index),
                modifier = Modifier.reorderItem(reorder, index),
            )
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
