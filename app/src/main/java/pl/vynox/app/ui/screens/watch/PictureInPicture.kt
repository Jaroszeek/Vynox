package pl.vynox.app.ui.screens.watch

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect as AndroidRect
import android.graphics.drawable.Icon
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.content.ContextCompat
import androidx.core.util.Consumer
import androidx.media3.common.Player
import pl.vynox.app.R

private const val ACTION_PIP = "pl.vynox.app.PIP_ACTION"
private const val EXTRA_PIP = "action"
private const val PIP_BACK = 1
private const val PIP_PLAY_PAUSE = 2
private const val PIP_FORWARD = 3

// System odrzuca proporcje okna PiP spoza zakresu 1:2,39–2,39:1 (i aplikacja by się wysypała)
private const val MAX_PIP_RATIO = 2.39f

/** Czy aktywność jest teraz w oknie PiP. */
@Composable
fun rememberIsInPipMode(): Boolean {
    val activity = LocalActivity.current as? ComponentActivity ?: return false
    var inPip by remember { mutableStateOf(activity.isInPictureInPictureMode) }
    DisposableEffect(activity) {
        val listener = Consumer<PictureInPictureModeChangedInfo> { inPip = it.isInPictureInPictureMode }
        activity.addOnPictureInPictureModeChangedListener(listener)
        onDispose { activity.removeOnPictureInPictureModeChangedListener(listener) }
    }
    return inPip
}

/**
 * Parametry PiP aktualizowane na bieżąco: proporcje filmu, miejsce obrazu (płynne wejście),
 * automatyczne wejście po wyjściu z aplikacji i akcje −15 s, odtwórz/pauza, +15 s.
 */
@Composable
fun PictureInPictureEffect(player: Player, state: PlayerState, autoEnter: Boolean, videoBounds: Rect?) {
    val activity = LocalActivity.current ?: return
    val currentPlayer by rememberUpdatedState(player)
    DisposableEffect(activity) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.getIntExtra(EXTRA_PIP, 0)) {
                    PIP_BACK -> currentPlayer.seekBack()
                    PIP_PLAY_PAUSE -> if (currentPlayer.isPlaying) currentPlayer.pause() else currentPlayer.play()
                    PIP_FORWARD -> currentPlayer.seekForward()
                }
            }
        }
        ContextCompat.registerReceiver(activity, receiver, IntentFilter(ACTION_PIP), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            activity.unregisterReceiver(receiver)
            activity.setPictureInPictureParams(PictureInPictureParams.Builder().setAutoEnterEnabled(false).build())
        }
    }
    val enabled = !state.audioOnly && state.playbackState != Player.STATE_IDLE
    val params = pipParams(activity, state, autoEnter && enabled && state.isPlaying, videoBounds)
    SideEffect { activity.setPictureInPictureParams(params) }
}

/** Ręczne wejście w PiP (przycisk w odtwarzaczu). */
fun enterPictureInPicture(context: Context, state: PlayerState, videoBounds: Rect?) {
    (context as? ComponentActivity)?.enterPictureInPictureMode(pipParams(context, state, false, videoBounds))
}

private fun pipParams(context: Context, state: PlayerState, autoEnter: Boolean, videoBounds: Rect?): PictureInPictureParams {
    val size = state.videoSize
    val ratio = if (size.width > 0 && size.height > 0) {
        Rational(size.width, size.height).takeIf { it.toFloat() in (1 / MAX_PIP_RATIO)..MAX_PIP_RATIO } ?: Rational(16, 9)
    } else {
        Rational(16, 9)
    }
    return PictureInPictureParams.Builder()
        .setAspectRatio(ratio)
        .setAutoEnterEnabled(autoEnter)
        // Film nie powinien rozciągać się płynnie jak zwykła treść przy zmianie rozmiaru okna
        .setSeamlessResizeEnabled(false)
        .apply { videoBounds?.let { setSourceRectHint(AndroidRect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt())) } }
        .setActions(
            listOf(
                pipAction(context, PIP_BACK, R.drawable.ic_rewind, R.string.player_seek_back_action),
                if (state.isPlaying) {
                    pipAction(context, PIP_PLAY_PAUSE, R.drawable.ic_pause, R.string.player_pause)
                } else {
                    pipAction(context, PIP_PLAY_PAUSE, R.drawable.ic_play, R.string.player_play)
                },
                pipAction(context, PIP_FORWARD, R.drawable.ic_forward, R.string.player_seek_forward_action),
            ),
        )
        .build()
}

private fun pipAction(context: Context, action: Int, @DrawableRes icon: Int, @StringRes label: Int): RemoteAction {
    val intent = Intent(ACTION_PIP).setPackage(context.packageName).putExtra(EXTRA_PIP, action)
    val pending = PendingIntent.getBroadcast(context, action, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val title = context.getString(label)
    return RemoteAction(Icon.createWithResource(context, icon), title, title, pending)
}
