package pl.vynox.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassDialog
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

private const val PLAYLIST_NAME_MAX = 100

/** Co jest w bibliotece: stan przycisków Ulubione i Subskrybuj. Dostarcza go korzeń interfejsu. */
@Immutable
data class LibraryState(
    val favorites: Set<String> = emptySet(),
    val subscriptions: Set<String> = emptySet(),
)

val LocalLibraryState = compositionLocalOf { LibraryState() }

/** Subskrybuj albo Subskrybujesz; tylko dla kanałów „UC…”, bo z tego identyfikatora powstaje adres RSS. */
@Composable
fun SubscribeButton(channelId: String?, name: String?, avatarUrl: String?, modifier: Modifier = Modifier) {
    if (channelId == null || !channelId.startsWith("UC") || name == null) return
    val actions = LocalContentActions.current
    val subscribed = channelId in LocalLibraryState.current.subscriptions
    GlassButton(
        onClick = { actions.toggleSubscription(ChannelSummary(channelId, name, avatarUrl, subscriberCount = null, isVerified = false)) },
        modifier = modifier,
        prominent = !subscribed,
    ) {
        Text(stringResource(if (subscribed) R.string.channel_subscribed else R.string.channel_subscribe))
    }
}

/** Dialog z nazwą playlisty: tworzenie i zmiana nazwy. */
@Composable
fun PlaylistNameDialog(
    visible: Boolean,
    title: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initialName: String = "",
) {
    var name by rememberSaveable(visible, initialName) { mutableStateOf(initialName) }
    val focus = remember { FocusRequester() }
    val colors = VynoxTheme.colors
    val confirm = {
        if (name.isNotBlank()) onConfirm(name.trim())
    }
    GlassDialog(
        visible = visible,
        onDismiss = onDismiss,
        title = title,
        content = {
            LaunchedEffect(Unit) { focus.requestFocus() }
            Box(Modifier.fillMaxWidth().background(colors.surface, VynoxShapes.Pill).padding(horizontal = 20.dp, vertical = 14.dp)) {
                if (name.isEmpty()) Text(stringResource(R.string.playlist_name), style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary)
                BasicTextField(
                    value = name,
                    onValueChange = { name = it.take(PLAYLIST_NAME_MAX) },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { confirm() }),
                )
            }
        },
    ) {
        GlassButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        GlassButton(onClick = confirm, enabled = name.isNotBlank(), prominent = true) { Text(confirmLabel) }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 360)
@Composable
private fun PlaylistNameDialogPreview() {
    VynoxTheme {
        GlassScaffold {
            PlaylistNameDialog(true, stringResource(R.string.playlist_new), stringResource(R.string.action_create), {}, {}, initialName = "Muzyka")
        }
    }
}
