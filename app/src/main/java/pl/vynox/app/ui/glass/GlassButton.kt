package pl.vynox.app.ui.glass

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/**
 * Przycisk w kształcie pigułki. [prominent] wypełnia go akcentem (główna akcja na ekranie),
 * a [refraction] dodaje załamanie krawędzi dla przycisków głównych leżących nad treścią.
 */
@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    prominent: Boolean = false,
    refraction: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = VynoxTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction)
    GlassSurface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                alpha = if (enabled) 1f else 0.4f
            }
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp),
        shape = VynoxShapes.Pill,
        refraction = refraction,
        fill = if (prominent) colors.accent else Color.Unspecified,
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (prominent) colors.onAccent else colors.textPrimary) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                Row(
                    Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = content,
                )
            }
        }
    }
}

/**
 * Okrągły przycisk z ikoną. Wewnątrz szklanych pasków użyj `glass = false`,
 * żeby nie nakładać szkła na szkło.
 */
@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    glass: Boolean = true,
    refraction: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.88f)
    val buttonModifier = modifier
        .size(48.dp)
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
        .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
    val icon = @Composable {
        Icon(painter, contentDescription, Modifier.size(24.dp), tint = VynoxTheme.colors.textPrimary)
    }
    if (glass) {
        GlassSurface(buttonModifier, VynoxShapes.Pill, refraction, contentAlignment = Alignment.Center) { icon() }
    } else {
        Box(buttonModifier, contentAlignment = Alignment.Center) { icon() }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun GlassButtonPreview() {
    VynoxTheme {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassButton(onClick = {}) { Text(stringResource(R.string.action_search)) }
            GlassButton(onClick = {}, prominent = true) { Text(stringResource(R.string.action_undo)) }
            GlassIconButton({}, painterResource(R.drawable.ic_favorite), stringResource(R.string.action_menu))
        }
    }
}
