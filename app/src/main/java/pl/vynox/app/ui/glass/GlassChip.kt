package pl.vynox.app.ui.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/** Chips wyboru (np. kategorie na ekranie głównym); zaznaczony wypełnia się akcentem. */
@Composable
fun GlassChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VynoxTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.92f)
    val fill by animateColorAsState(if (selected) colors.accent else VynoxTheme.glass.tint, label = "chipFill")
    val textColor by animateColorAsState(if (selected) colors.onAccent else colors.textPrimary, label = "chipText")
    GlassSurface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .selectable(selected, interaction, indication = null, role = Role.Tab, onClick = onClick)
            .height(36.dp),
        shape = VynoxShapes.Pill,
        fill = fill,
        contentAlignment = Alignment.Center,
    ) {
        Text(label, Modifier.padding(horizontal = 16.dp), color = textColor, style = MaterialTheme.typography.labelLarge)
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun GlassChipPreview() {
    VynoxTheme {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChip(stringResource(R.string.theme_dark), selected = true, onClick = {})
            GlassChip(stringResource(R.string.theme_midnight), selected = false, onClick = {})
        }
    }
}
