package pl.vynox.app.player

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import pl.vynox.app.MainActivity
import pl.vynox.app.data.db.WatchHistoryDao
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.data.youtube.DESKTOP_USER_AGENT
import pl.vynox.app.data.youtube.VideoRepository
import pl.vynox.app.domain.model.AppSettings
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

const val SEEK_STEP_MS = 15_000L

/**
 * Jedyny odtwarzacz w aplikacji. UI łączy się z nim przez [PlayerConnection], więc ekran filmu,
 * mini-player, PiP i tło korzystają z tej samej instancji, a MediaSession daje powiadomienie
 * i sterowanie z ekranu blokady. Co gra, decyduje [PlaybackQueue].
 */
// Część API Media3 do budowy odtwarzacza i powiadomień jest oznaczona jako niestabilna
@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject lateinit var videos: VideoRepository

    @Inject lateinit var mediaItems: StreamMediaItems

    @Inject lateinit var streamUrls: StreamUrls

    @Inject lateinit var client: OkHttpClient

    @Inject lateinit var settingsRepository: SettingsRepository

    @Inject lateinit var queue: PlaybackQueue

    @Inject lateinit var history: WatchHistoryDao

    private val scope = MainScope()
    private var session: MediaSession? = null
    private var settings = AppSettings()

    override fun onCreate() {
        super.onCreate()
        val player = buildPlayer()
        player.addListener(DefaultQuality(player))
        session = MediaSession.Builder(this, player)
            .setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
        observeSettings(player)
        QueueSync(player, queue, videos, mediaItems, history, { settings }, scope).start(settingsRepository.settings)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    // Bez odtwarzania w tle nie ma powiadomienia: film gra tylko przy widocznej aplikacji (albo w PiP)
    override fun onUpdateNotificationAsync(session: MediaSession, startInForegroundRequired: Boolean): ListenableFuture<Void?> {
        if (settings.backgroundPlayback) return super.onUpdateNotificationAsync(session, startInForegroundRequired)
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).cancel(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID)
        return Futures.immediateVoidFuture()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (settings.backgroundPlayback) super.onTaskRemoved(rootIntent) else pauseAllPlayersAndStopSelf()
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        scope.cancel()
        super.onDestroy()
    }

    private fun buildPlayer(): ExoPlayer {
        val http = OkHttpDataSource.Factory(client).setDefaultRequestProperties(mapOf("User-Agent" to DESKTOP_USER_AGENT))
        val requestNumber = AtomicInteger()
        val youtube = DataSource.Factory { YouTubeDataSource(http.createDataSource(), streamUrls, requestNumber) }
        val audio = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
        return ExoPlayer.Builder(this)
            // DefaultDataSource dokłada obsługę adresów data: z manifestem DASH
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, youtube)))
            .setAudioAttributes(audio, true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(SEEK_STEP_MS)
            .setSeekForwardIncrementMs(SEEK_STEP_MS)
            .build()
    }

    // Ustawienia domyślne obowiązują całą sesję; zmiana w Ustawieniach działa od razu,
    // a zmiana w odtwarzaczu zostaje, dopóki to samo ustawienie nie zmieni się ponownie
    private fun observeSettings(player: Player) {
        val flow = settingsRepository.settings
        scope.launch { flow.collect { settings = it } }
        scope.launch { flow.map { it.playbackSpeed }.distinctUntilChanged().collect(player::setPlaybackSpeed) }
        scope.launch { flow.map { it.audioOnlyByDefault }.distinctUntilChanged().collect(player::setAudioOnly) }
        scope.launch {
            flow.map { it.subtitlesByDefault to it.subtitleLanguage }.distinctUntilChanged().collect { (enabled, language) ->
                player.setSubtitlePreference(enabled, language.ifEmpty { resources.configuration.locales[0].language })
            }
        }
        scope.launch { flow.map { it.backgroundPlayback }.distinctUntilChanged().drop(1).collect { triggerNotificationUpdate() } }
    }

    private fun isOnMobileData(): Boolean {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        return connectivity.getNetworkCapabilities(connectivity.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    }

    /** Domyślna jakość z ustawień (osobno Wi-Fi i dane komórkowe), nakładana raz na każdy nowy film. */
    private inner class DefaultQuality(private val player: Player) : Player.Listener {
        private var appliedFor: MediaItem? = null

        override fun onTracksChanged(tracks: Tracks) {
            val item = player.currentMediaItem ?: return
            if (item === appliedFor || !tracks.containsType(C.TRACK_TYPE_VIDEO)) return
            appliedFor = item
            val quality = if (isOnMobileData()) settings.qualityMobile else settings.qualityWifi
            quality.height?.let(player::selectQualityAtMost)
        }
    }
}
