package pl.vynox.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.player.PlayerConnection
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableDarkEdgeToEdge()
        lifecycleScope.launch { settingsRepository.settings.collect { backgroundPlayback = it.backgroundPlayback } }
        setContent {
            // Do pierwszego odczytu ustawień widać tło okna, więc nie mignie zły motyw
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
            settings?.let { VynoxTheme(it) { VynoxRoot(it) } }
        }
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
