package pl.vynox.app.player

import android.app.ActivityManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.OptIn
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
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
import pl.vynox.app.MainActivity
import pl.vynox.app.R
import pl.vynox.app.data.db.WatchHistoryDao
import pl.vynox.app.data.download.DownloadQueue
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.data.sponsorblock.SponsorBlock
import pl.vynox.app.data.youtube.VideoRepository
import pl.vynox.app.domain.model.AppSettings
import javax.inject.Inject

const val SEEK_STEP_MS = 15_000L

// Zapas filmu na zaniki internetu; przy wysokiej jakości wcześniej kończy się limit pamięci bufora
private const val FORWARD_BUFFER_MS = 5 * 60_000
private const val MAX_BUFFER_BYTES = DefaultLoadControl.DEFAULT_VIDEO_BUFFER_SIZE + DefaultLoadControl.DEFAULT_AUDIO_BUFFER_SIZE

/**
 * Jedyny odtwarzacz w aplikacji. UI łączy się z nim przez [PlayerConnection], więc ekran filmu,
 * mini-player, PiP i tło korzystają z tej samej instancji, a MediaSession daje powiadomienie
 * i sterowanie z ekranu blokady. Co gra, decyduje [PlaybackQueue]. [CastPlayer] przenosi
 * odtwarzanie między telefonem a urządzeniem Cast, gdy użytkownik połączy się z telewizorem.
 */
// Część API Media3 do budowy odtwarzacza i powiadomień jest oznaczona jako niestabilna
@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject lateinit var videos: VideoRepository

    @Inject lateinit var mediaItems: StreamMediaItems

    @Inject lateinit var downloads: DownloadQueue

    @Inject lateinit var dataSources: StreamDataSources

    @Inject lateinit var settingsRepository: SettingsRepository

    @Inject lateinit var queue: PlaybackQueue

    @Inject lateinit var history: WatchHistoryDao

    @Inject lateinit var sponsorBlock: SponsorBlock

    @Inject lateinit var sponsorSkips: SponsorSkips

    @Inject lateinit var castProxy: CastProxy

    private val scope = MainScope()
    private var session: MediaSession? = null
    private var settings = AppSettings()

    override fun onCreate() {
        super.onCreate()
        val local = buildPlayer()
        local.addListener(DefaultQuality(local))
        val remote = RemoteCastPlayer.Builder(this)
            .setMediaItemConverter(CastMediaItems(castProxy))
            .setSeekBackIncrementMs(SEEK_STEP_MS)
            .setSeekForwardIncrementMs(SEEK_STEP_MS)
            .build()
        val player = CastPlayer.Builder(this)
            .setLocalPlayer(local)
            .setRemotePlayer(remote)
            .setTransferCallback(CastTransfer(local, queue, castProxy))
            .build()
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
        // W powiadomieniu i na ekranie blokady logo Vynox zamiast ogólnej ikony Media3
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_notification) })
        observeSettings(player, local)
        QueueSync(player, queue, videos, downloads, mediaItems, history, { settings }, scope).start(settingsRepository.settings)
        SponsorSkipper(player, sponsorBlock, sponsorSkips, { settings }, scope).start()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    // Bez odtwarzania w tle nie ma powiadomienia: film gra tylko przy widocznej aplikacji (albo w PiP).
    // Wyjątek to Cast: bez usługi na pierwszym planie system zamknąłby pośrednika, z którego gra telewizor
    override fun onUpdateNotificationAsync(session: MediaSession, startInForegroundRequired: Boolean): ListenableFuture<Void?> {
        if (settings.backgroundPlayback || isCasting()) return super.onUpdateNotificationAsync(session, startInForegroundRequired)
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).cancel(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID)
        return Futures.immediateVoidFuture()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (settings.backgroundPlayback || isCasting()) super.onTaskRemoved(rootIntent) else pauseAllPlayersAndStopSelf()
    }

    private fun isCasting() = session?.player?.deviceInfo?.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        castProxy.stop()
        scope.cancel()
        super.onDestroy()
    }

    private fun buildPlayer(): ExoPlayer {
        // Bufor leży na stercie Javy, więc zajmuje najwyżej połowę jej limitu (np. 96 MB przy 192 MB)
        val heapBytes = getSystemService(ActivityManager::class.java).memoryClass * 1024 * 1024
        val loadControl = DefaultLoadControl.Builder()
            // Manifest DASH w adresie data: Media3 bierze za plik lokalny i dopełnia bufor dopiero po spadku do 1 s,
            // więc czasy obowiązują oba rodzaje odtwarzania; minimum równe maksimum dopełnia bufor bez przerw
            .setBufferDurationsMs(
                FORWARD_BUFFER_MS,
                FORWARD_BUFFER_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
            )
            .setTargetBufferBytes(minOf(heapBytes / 2, MAX_BUFFER_BYTES))
            // Limit pamięci ma pierwszeństwo przed czasem, także przy plikach lokalnych
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        return ExoPlayer.Builder(this)
            .setMediaSourceFactory(OfflineMediaSourceFactory(DefaultMediaSourceFactory(dataSources.factory)))
            .setLoadControl(loadControl)
            .setAudioAttributes(MovieAudioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(SEEK_STEP_MS)
            .setSeekForwardIncrementMs(SEEK_STEP_MS)
            .build()
    }

    // Ustawienia domyślne obowiązują całą sesję; zmiana w Ustawieniach działa od razu,
    // a zmiana w odtwarzaczu zostaje, dopóki to samo ustawienie nie zmieni się ponownie.
    // Wybór ścieżek dotyczy tylko telefonu: telewizor sam dobiera jakość z manifestu
    private fun observeSettings(player: Player, local: Player) {
        val flow = settingsRepository.settings
        scope.launch { flow.collect { settings = it } }
        scope.launch { flow.map { it.playbackSpeed }.distinctUntilChanged().collect(player::setPlaybackSpeed) }
        scope.launch { flow.map { it.audioOnlyByDefault }.distinctUntilChanged().collect(local::setAudioOnly) }
        scope.launch {
            flow.map { it.subtitlesByDefault to it.subtitleLanguage }.distinctUntilChanged().collect { (enabled, language) ->
                local.setSubtitlePreference(enabled, language.ifEmpty { resources.configuration.locales[0].language })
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
