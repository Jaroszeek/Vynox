package pl.vynox.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation3.runtime.NavKey
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import pl.vynox.app.data.download.ACTION_OPEN_DOWNLOADS
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.player.PlayerConnection
import pl.vynox.app.ui.navigation.DownloadsRoute
import pl.vynox.app.ui.navigation.VynoxRoot
import pl.vynox.app.ui.theme.VynoxTheme
import pl.vynox.app.ui.theme.enableDarkEdgeToEdge
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var playerConnection: PlayerConnection

    private var backgroundPlayback = true

    // Ekrany do otwarcia z intencji (powiadomienie pobierania), także gdy aktywność już działa
    private val launchRoutes = Channel<NavKey>(Channel.BUFFERED)
    private val launchRouteFlow = launchRoutes.receiveAsFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableDarkEdgeToEdge()
        lifecycleScope.launch { settingsRepository.settings.collect { backgroundPlayback = it.backgroundPlayback } }
        if (savedInstanceState == null) handle(intent)
        setContent {
            // Do pierwszego odczytu ustawień widać tło okna, więc nie mignie zły motyw
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
            settings?.let { VynoxTheme(it) { VynoxRoot(it, launchRouteFlow) } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        if (intent.action == ACTION_OPEN_DOWNLOADS) launchRoutes.trySend(DownloadsRoute)
    }

    // Połączenie z odtwarzaczem tylko przy widocznej aktywności; odtwarzanie w usłudze trwa dalej
    override fun onStart() {
        super.onStart()
        playerConnection.connect()
    }

    override fun onStop() {
        // Zamknięcie okna PiP zatrzymuje aktywność, gdy wciąż jest w trybie PiP: wtedy film też staje.
        // Bez odtwarzania w tle film staje po wyjściu z aplikacji (wejście w PiP aktywności nie zatrzymuje).
        if (!isChangingConfigurations && (isInPictureInPictureMode || !backgroundPlayback)) playerConnection.player.value?.pause()
        playerConnection.disconnect()
        super.onStop()
    }
}
