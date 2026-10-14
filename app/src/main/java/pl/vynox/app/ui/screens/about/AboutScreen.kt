package pl.vynox.app.ui.screens.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.BuildConfig
import pl.vynox.app.R
import pl.vynox.app.ui.glass.GlassCard
import pl.vynox.app.ui.theme.VynoxTheme

private data class OpenSourceLibrary(val name: String, val license: String)

// Nazwy bibliotek i licencji to nazwy własne, nie teksty interfejsu do tłumaczenia
private const val APACHE_2 = "Apache License 2.0"
private val Libraries = listOf(
    OpenSourceLibrary("AndroidX, Jetpack Compose, Navigation 3, Room, DataStore", APACHE_2),
    OpenSourceLibrary("Kotlin, kotlinx.coroutines, kotlinx.serialization", APACHE_2),
    OpenSourceLibrary("Dagger Hilt", APACHE_2),
    OpenSourceLibrary("Backdrop, Shapes (Kyant)", APACHE_2),
    OpenSourceLibrary("Material Symbols", APACHE_2),
    OpenSourceLibrary("Manrope", "SIL Open Font License 1.1"),
)

@Composable
fun AboutScreen(contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    val colors = VynoxTheme.colors
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            GlassCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), color = colors.textSecondary)
                    Text(stringResource(R.string.about_license), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.about_disclaimer), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
            }
        }
        item {
            Text(
                stringResource(R.string.about_open_source),
                Modifier.padding(horizontal = 32.dp),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        items(Libraries) { library ->
            GlassCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                    Text(library.name, style = MaterialTheme.typography.bodyLarge)
                    Text(library.license, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
            }
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun AboutScreenPreview() {
    VynoxTheme { AboutScreen(PaddingValues(vertical = 16.dp)) }
}
