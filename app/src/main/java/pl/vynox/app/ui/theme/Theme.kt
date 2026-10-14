package pl.vynox.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DarkColors = darkColorScheme(
    primary = OffWhite,
    onPrimary = Background,
    background = Background,
    onBackground = OffWhite,
    surface = Surface,
    onSurface = OffWhite,
    onSurfaceVariant = Gray,
)

@Composable
fun VynoxTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, content = content)
}
