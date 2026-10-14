package pl.vynox.app.ui.glass

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/** Wspólny host komunikatów aplikacji, żeby każdy ekran mógł pokazać snackbar nad dolną wyspą. */
val LocalSnackbarHostState = staticCompositionLocalOf<SnackbarHostState> { error("Brak SnackbarHostState") }

/** Host komunikatów; umieść go nad treścią (np. w `chrome` [GlassScaffold]), żeby szkło miało co rozmywać. */
@Composable
fun GlassSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState, modifier) { data -> GlassSnackbar(data) }
}

@Composable
fun GlassSnackbar(data: SnackbarData, modifier: Modifier = Modifier) {
    val colors = VynoxTheme.colors
    GlassSurface(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        shape = VynoxShapes.Pill,
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(Modifier.padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = data.visuals.message,
                modifier = Modifier.weight(1f).padding(vertical = 14.dp),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            data.visuals.actionLabel?.let { label ->
                Text(
                    text = label,
                    modifier = Modifier
                        .clip(VynoxShapes.Pill)
                        .clickable(role = Role.Button, onClick = data::performAction)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    color = colors.accent,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun GlassSnackbarPreview() {
    VynoxTheme {
        val message = stringResource(R.string.action_paste_link)
        val action = stringResource(R.string.action_undo)
        GlassSnackbar(
            object : SnackbarData {
                override val visuals = object : SnackbarVisuals {
                    override val message = message
                    override val actionLabel = action
                    override val withDismissAction = false
                    override val duration = SnackbarDuration.Short
                }

                override fun performAction() = Unit
                override fun dismiss() = Unit
            },
        )
    }
}
