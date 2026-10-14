package pl.vynox.app.ui.glass

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

private val TrackWidth = 52.dp
private val TrackHeight = 32.dp
private val ThumbSize = 24.dp
private val ThumbPadding = 4.dp

/**
 * Przełącznik Vynox: szklany tor wypełniający się akcentem i kciuk z poświatą, który przy zmianie
 * stanu rozciąga się jak kropla. Przekaż `onCheckedChange = null`, gdy cały wiersz jest klikalny
 * (wtedy to wiersz niesie semantykę przełącznika).
 */
@Composable
fun VynoxToggleSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = VynoxTheme.colors
    val haptics = LocalHapticFeedback.current
    // Pozycja kciuka na torze: 0 = wyłączony, 1 = włączony; obie krawędzie jadą na osobnych sprężynach
    val thumb = remember { if (checked) LiquidSpan(1f, 1f) else LiquidSpan(0f, 0f) }
    LaunchedEffect(checked) {
        val target = if (checked) 1f else 0f
        thumb.animateTo(target, target)
    }
    val toggleModifier = if (onCheckedChange != null) {
        Modifier.toggleable(
            value = checked,
            interactionSource = null,
            indication = null,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = {
                haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onCheckedChange(it)
            },
        )
    } else {
        Modifier
    }
    Canvas(
        modifier
            .minimumInteractiveComponentSize()
            .then(toggleModifier)
            .size(TrackWidth, TrackHeight)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f },
    ) {
        val padding = ThumbPadding.toPx()
        val thumbSize = ThumbSize.toPx()
        val travel = size.width - padding * 2 - thumbSize
        val left = padding + thumb.start * travel
        val right = padding + thumbSize + thumb.end * travel
        val fill = ((thumb.start + thumb.end) / 2).coerceIn(0f, 1f)
        val stretch = ((right - left) / thumbSize - 1f).coerceIn(0f, 1f)
        val trackRadius = CornerRadius(size.height / 2)

        // Tor: szkło, które za kciukiem wypełnia się akcentem
        drawRoundRect(colors.textPrimary.copy(alpha = 0.12f), cornerRadius = trackRadius)
        drawRoundRect(colors.accent.copy(alpha = fill), size = Size(right + padding, size.height), cornerRadius = trackRadius)
        drawRoundRect(colors.textPrimary.copy(alpha = 0.18f), cornerRadius = trackRadius, style = Stroke(1.dp.toPx()))

        // Kciuk z poświatą; w ruchu wydłużony i lekko spłaszczony
        val center = Offset((left + right) / 2, size.height / 2)
        drawCircle(
            Brush.radialGradient(listOf(colors.accent.copy(alpha = 0.3f + 0.3f * fill), Color.Transparent), center, thumbSize),
            radius = thumbSize,
            center = center,
        )
        val height = thumbSize * (1f - 0.15f * stretch)
        drawRoundRect(
            color = lerp(colors.textPrimary, colors.onAccent, fill),
            topLeft = Offset(left, (size.height - height) / 2),
            size = Size(right - left, height),
            cornerRadius = CornerRadius(height / 2),
        )
    }
}

/** Wiersz ustawienia włącz/wyłącz: cały wiersz jest klikalny i niesie semantykę przełącznika. */
@Composable
fun VynoxSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(VynoxShapes.Small)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch) {
                haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onCheckedChange(it)
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary)
            }
        }
        VynoxToggleSwitch(checked, onCheckedChange = null, enabled = enabled)
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun VynoxSwitchRowPreview() {
    VynoxTheme {
        var on by remember { mutableStateOf(true) }
        VynoxSwitchRow(stringResource(R.string.nav_home), on, { on = it }, Modifier.padding(16.dp))
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun VynoxToggleSwitchPreview() {
    VynoxTheme {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            var on by remember { mutableStateOf(true) }
            VynoxToggleSwitch(on, { on = it })
            VynoxToggleSwitch(checked = false, onCheckedChange = {})
            VynoxToggleSwitch(checked = true, onCheckedChange = {}, enabled = false)
        }
    }
}
