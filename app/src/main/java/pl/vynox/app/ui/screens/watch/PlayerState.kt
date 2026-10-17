package pl.vynox.app.ui.screens.watch

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.DeviceInfo
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import pl.vynox.app.player.QualityOption
import pl.vynox.app.player.isAudioOnly
import pl.vynox.app.player.manualQuality

// Zapas na bufor i opóźnienie sieci, w którym transmisja nadal jest „na żywo”
private const val LIVE_EDGE_TOLERANCE_MS = 15_000L

/** Stan odtwarzacza potrzebny ekranowi filmu, odświeżany przy każdym zdarzeniu odtwarzacza. */
@OptIn(UnstableApi::class)
@Stable
class PlayerState internal constructor(private val player: Player) {
    var isPlaying by mutableStateOf(false)
        private set
    var showPlay by mutableStateOf(true)
        private set
    var playbackState by mutableIntStateOf(Player.STATE_IDLE)
        private set
    var error by mutableStateOf<PlaybackException?>(null)
        private set
    var tracks by mutableStateOf(Tracks.EMPTY)
        private set
    var manualQuality by mutableStateOf<QualityOption?>(null)
        private set
    var audioOnly by mutableStateOf(false)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    var cues by mutableStateOf(emptyList<Cue>())
        private set
    var isLive by mutableStateOf(false)
        private set
    var atLiveEdge by mutableStateOf(true)
        private set
    var seekable by mutableStateOf(false)
        private set
    var videoSize by mutableStateOf(VideoSize.UNKNOWN)
        private set
    var mediaId by mutableStateOf<String?>(null)
        private set

    /** Film gra na urządzeniu Cast, a telefon jest tylko pilotem. */
    var isRemote by mutableStateOf(false)
        private set

    val isBuffering: Boolean get() = playbackState == Player.STATE_BUFFERING

    internal fun update() {
        isPlaying = player.isPlaying
        showPlay = Util.shouldShowPlayButton(player)
        playbackState = player.playbackState
        error = player.playerError
        tracks = player.currentTracks
        manualQuality = player.manualQuality()
        audioOnly = player.isAudioOnly
        speed = player.playbackParameters.speed
        cues = player.currentCues.cues
        isLive = player.isCurrentMediaItemLive
        atLiveEdge = !isLive || player.isNearLiveEdge()
        seekable = player.isCurrentMediaItemSeekable
        videoSize = player.videoSize
        mediaId = player.currentMediaItem?.mediaId
        isRemote = player.deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE
    }
}

// Domyślna pozycja transmisji to jej bieżący moment (z opóźnieniem docelowym ustalonym przez odtwarzacz)
private fun Player.isNearLiveEdge(): Boolean {
    if (currentTimeline.isEmpty) return true
    val window = currentTimeline.getWindow(currentMediaItemIndex, Timeline.Window())
    return currentPosition >= window.defaultPositionMs - LIVE_EDGE_TOLERANCE_MS
}

@Composable
fun rememberPlayerState(player: Player): PlayerState {
    val state = remember(player) { PlayerState(player) }
    DisposableEffect(player) {
        state.update()
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = state.update()
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    return state
}
