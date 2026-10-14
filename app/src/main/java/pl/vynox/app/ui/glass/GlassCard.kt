package pl.vynox.app.ui.glass

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/** Szklana karta; w liście jest półprzezroczysta bez rozmycia (patrz [GlassSurface]). */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.98f)
    val clickModifier = if (onClick != null) {
        Modifier.clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    GlassSurface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .then(clickModifier),
        shape = VynoxShapes.Card,
    ) {
        Column(content = content)
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun GlassCardPreview() {
    VynoxTheme {
        GlassCard(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.app_name), Modifier.padding(20.dp), style = MaterialTheme.typography.titleMedium)
        }
    }
}
