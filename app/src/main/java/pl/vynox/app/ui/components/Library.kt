package pl.vynox.app.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.LiveFollow
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassDialog
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.glass.LocalSnackbarHostState
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

private const val PLAYLIST_NAME_MAX = 100

/** Co jest w bibliotece: stan przycisków Ulubione i Subskrybuj. Dostarcza go korzeń interfejsu. */
@Immutable
data class LibraryState(
    val favorites: Set<String> = emptySet(),
    val subscriptions: Set<String> = emptySet(),
    /** Kanały z włączonym dzwonkiem. */
    val notified: Set<String> = emptySet(),
    /** Kanały obserwowane w LiveTV. */
    val liveFollows: Set<String> = emptySet(),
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

/** Obserwuj albo Obserwujesz: kanał z LiveTV, zapamiętany tylko w aplikacji. */
@Composable
fun LiveFollowButton(channel: LiveFollow, modifier: Modifier = Modifier) {
    val actions = LocalContentActions.current
    val followed = channel.login in LocalLibraryState.current.liveFollows
    GlassButton(onClick = { actions.toggleLiveFollow(channel) }, modifier = modifier, prominent = !followed) {
        Text(stringResource(if (followed) R.string.live_following else R.string.live_follow))
    }
}

/**
 * Dzwonek: powiadomienia o nowych filmach kanału. Widać go przy subskrypcji, a włączony także bez niej
 * (np. po wylogowaniu), żeby dało się go wyłączyć. Włączenie najpierw prosi o zgodę na powiadomienia.
 */
@Composable
fun NotificationBell(channelId: String?, modifier: Modifier = Modifier) {
    val library = LocalLibraryState.current
    if (channelId == null || (channelId !in library.subscriptions && channelId !in library.notified)) return
    val actions = LocalContentActions.current
    val context = LocalContext.current
    val host = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val blocked = stringResource(R.string.notifications_blocked)
    val settings = stringResource(R.string.title_settings)
    // Po dwóch odmowach system już nie pyta, więc komunikat prowadzi do ustawień powiadomień aplikacji
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            actions.toggleNotifications(channelId)
        } else {
            scope.launch {
                if (host.showSnackbar(blocked, actionLabel = settings) == SnackbarResult.ActionPerformed) {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }
            }
        }
    }
    val on = channelId in library.notified
    GlassIconButton(
        onClick = {
            val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (on || allowed) actions.toggleNotifications(channelId) else permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        },
        painter = painterResource(if (on) R.drawable.ic_notifications_active else R.drawable.ic_notifications),
        contentDescription = stringResource(if (on) R.string.notifications_off else R.string.notifications_on),
        modifier = modifier,
    )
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
