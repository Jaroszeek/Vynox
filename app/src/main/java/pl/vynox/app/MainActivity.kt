package pl.vynox.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.ui.theme.VynoxTheme
import pl.vynox.app.ui.theme.enableDarkEdgeToEdge
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableDarkEdgeToEdge()
        setContent {
            // Do pierwszego odczytu ustawień widać tło okna, więc nie mignie zły motyw
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
            settings?.let { VynoxTheme(it) { VynoxRoot() } }
        }
    }
}

@Composable
private fun VynoxRoot() {
    Box(Modifier.fillMaxSize().background(VynoxTheme.colors.background))
}

@Preview
@Composable
private fun VynoxRootPreview() {
    VynoxTheme { VynoxRoot() }
}
