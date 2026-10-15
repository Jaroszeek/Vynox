package pl.vynox.app.ui.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.data.db.PlaylistOverview
import pl.vynox.app.player.placeholderVideo
import pl.vynox.app.ui.components.MenuRow
import pl.vynox.app.ui.components.PlaylistNameDialog
import pl.vynox.app.ui.glass.GlassBottomSheet
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.theme.VynoxTheme

/** „Zapisz do playlisty”: dotknięcie playlisty dodaje do niej film albo go z niej usuwa; można też utworzyć nową. */
@Composable
fun SaveToPlaylistSheet(target: SaveTarget?, onToggle: (Long) -> Unit, onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    // Na czas animacji zamykania zostaje ostatnia zawartość
    var shown by remember { mutableStateOf(target) }
    LaunchedEffect(target) { if (target != null) shown = target }
    GlassBottomSheet(visible = target != null, onDismiss = onDismiss) {
        Text(
            stringResource(R.string.action_save_to_playlist),
            Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        shown?.let { current ->
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(current.playlists, key = { it.id }) { playlist ->
                    PlaylistChoice(playlist, playlist.id in current.containing) { onToggle(playlist.id) }
                }
            }
        }
        MenuRow(R.drawable.ic_playlist_add, stringResource(R.string.playlist_new), { creating = true })
    }
    PlaylistNameDialog(
        visible = creating,
        title = stringResource(R.string.playlist_new),
        confirmLabel = stringResource(R.string.action_create),
        onConfirm = { name ->
            onCreate(name)
            creating = false
        },
        onDismiss = { creating = false },
    )
}

@Composable
private fun PlaylistChoice(playlist: PlaylistOverview, selected: Boolean, onToggle: () -> Unit) {
    val colors = VynoxTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_playlists), contentDescription = null, tint = colors.textSecondary)
        Column(Modifier.weight(1f)) {
            Text(playlist.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                pluralStringResource(R.plurals.video_count, playlist.videoCount, playlist.videoCount),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        if (selected) Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = colors.accent)
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 420)
@Composable
private fun SaveToPlaylistSheetPreview() {
    VynoxTheme {
        GlassScaffold {
            val playlists = listOf(PlaylistOverview(1, "Muzyka", 12, null), PlaylistOverview(2, "Na później", 3, null))
            SaveToPlaylistSheet(SaveTarget(placeholderVideo("v1"), playlists, setOf(1L)), {}, {}, {})
        }
    }
}
