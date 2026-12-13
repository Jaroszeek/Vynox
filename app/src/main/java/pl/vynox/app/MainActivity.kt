package pl.vynox.app

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Bundle
import android.view.animation.PathInterpolator
import android.window.SplashScreenView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.animation.doOnEnd
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.DeviceInfo
import androidx.navigation3.runtime.NavKey
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import pl.vynox.app.data.account.AccountHistory
import pl.vynox.app.data.download.ACTION_OPEN_DOWNLOADS
import pl.vynox.app.data.notifications.ACTION_OPEN_VIDEO
import pl.vynox.app.data.notifications.EXTRA_VIDEO_ID
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.data.update.UpdateManager
import pl.vynox.app.player.PlayerConnection
import pl.vynox.app.ui.navigation.DownloadsRoute
import pl.vynox.app.ui.navigation.VynoxRoot
import pl.vynox.app.ui.screens.watch.WatchViewModel
import pl.vynox.app.ui.theme.VynoxTheme
import pl.vynox.app.ui.theme.enableDarkEdgeToEdge
import javax.inject.Inject

private const val SPLASH_EXIT_MS = 520L
private const val SPLASH_GROWTH = 0.9f
private const val SPLASH_MAX_BLUR_DP = 24f

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var playerConnection: PlayerConnection

    @Inject
    lateinit var accountHistory: AccountHistory

    @Inject
    lateinit var updates: UpdateManager

    // Ten sam egzemplarz co w VynoxRoot (właścicielem obu jest aktywność)
    private val watch: WatchViewModel by viewModels()

    private var backgroundPlayback = true

    // Ekrany do otwarcia z intencji (powiadomienie pobierania), także gdy aktywność już działa
    private val launchRoutes = Channel<NavKey>(Channel.BUFFERED)
    private val launchRouteFlow = launchRoutes.receiveAsFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        splashScreen.setOnExitAnimationListener(::spillSplash)
        enableDarkEdgeToEdge()
        lifecycleScope.launch { settingsRepository.settings.collect { backgroundPlayback = it.backgroundPlayback } }
        // Systemowe potwierdzenie aktualizacji da się uruchomić tylko z widocznej aktywności
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { updates.userActions.collect(::startActivity) } }
        if (savedInstanceState == null) handle(intent)
        setContent {
            // Do pierwszego odczytu ustawień widać tło okna, więc nie mignie zły motyw
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
            settings?.let {
                VynoxTheme(it) {
                    VynoxRoot(it, launchRouteFlow, onToggleSidebar = { settingsRepository.update { saved -> saved.copy(sidebarCollapsed = !saved.sidebarCollapsed) } })
                }
            }
        }
    }

    /**
     * Przejście z ekranu startowego: logo „rozlewa się” jak ciecz (rośnie, rozmywa się i znika),
     * a tło blednie, odsłaniając aplikację. Przy wyłączonych animacjach znika od razu.
     */
    private fun spillSplash(splash: SplashScreenView) {
        val icon = splash.iconView
        if (icon == null || !ValueAnimator.areAnimatorsEnabled()) {
            splash.remove()
            return
        }
        val maxBlur = SPLASH_MAX_BLUR_DP * resources.displayMetrics.density
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SPLASH_EXIT_MS
            interpolator = PathInterpolator(0.3f, 0f, 0.1f, 1f)
            addUpdateListener { animator ->
                val progress = animator.animatedValue as Float
                icon.scaleX = 1f + SPLASH_GROWTH * progress
                icon.scaleY = icon.scaleX
                icon.alpha = 1f - progress
                // Promień rozmycia musi być dodatni
                if (progress > 0f) icon.setRenderEffect(RenderEffect.createBlurEffect(maxBlur * progress, maxBlur * progress, Shader.TileMode.DECAL))
                splash.alpha = 1f - progress * progress
            }
            doOnEnd { splash.remove() }
            start()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        when (intent.action) {
            ACTION_OPEN_DOWNLOADS -> launchRoutes.trySend(DownloadsRoute)
            ACTION_OPEN_VIDEO -> intent.getStringExtra(EXTRA_VIDEO_ID)?.let { watch.open(it) }
        }
    }

    // Połączenie z odtwarzaczem tylko przy widocznej aktywności; odtwarzanie w usłudze trwa dalej
    override fun onStart() {
        super.onStart()
        playerConnection.connect()
        // Po powrocie do aplikacji: to, co w międzyczasie obejrzano na koncie gdzie indziej
        accountHistory.refresh()
        updates.checkIfDue()
    }

    override fun onStop() {
        // Zamknięcie okna PiP zatrzymuje aktywność, gdy wciąż jest w trybie PiP: wtedy film też staje.
        // Bez odtwarzania w tle film staje po wyjściu z aplikacji (wejście w PiP aktywności nie zatrzymuje).
        // Film na urządzeniu Cast gra dalej niezależnie od tych ustawień
        val player = playerConnection.player.value
        val casting = player?.deviceInfo?.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE
        if (!isChangingConfigurations && !casting && (isInPictureInPictureMode || !backgroundPlayback)) player?.pause()
        playerConnection.disconnect()
        super.onStop()
    }
}
