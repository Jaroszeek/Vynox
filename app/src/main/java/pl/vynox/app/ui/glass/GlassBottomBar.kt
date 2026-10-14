package pl.vynox.app.ui.glass

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

@Immutable
data class GlassBarItem(
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val selectedIcon: Int,
)

/**
 * Pływająca szklana „wyspa” nawigacji z wskaźnikiem-kroplą, który przy zmianie zakładki
 * rozciąga się w stronę ruchu i sprężyście wraca do kształtu. Element [highlightedIndex] jest wyróżniony na stałe.
 */
@Composable
fun GlassBottomBar(
    items: List<GlassBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    highlightedIndex: Int = items.size / 2,
) {
    val accent = VynoxTheme.colors.accent
    val haptics = LocalHapticFeedback.current
    val droplet = remember { LiquidSpan(selectedIndex.toFloat(), selectedIndex + 1f) }
    LaunchedEffect(selectedIndex) { droplet.animateTo(selectedIndex.toFloat(), selectedIndex + 1f) }
    GlassSurface(
        modifier = modifier
            .windowInsetsPadding(BarInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(horizontal = 32.dp, vertical = 12.dp)
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .height(64.dp),
        shape = VynoxShapes.Pill,
        refraction = true,
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .drawBehind { drawDroplet(droplet, items.size, accent) }
                .selectableGroup(),
        ) {
            items.forEachIndexed { index, item ->
                BarItem(
                    item = item,
                    selected = index == selectedIndex,
                    highlighted = index == highlightedIndex,
                    onClick = {
                        if (index != selectedIndex) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onSelect(index)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun DrawScope.drawDroplet(droplet: LiquidSpan, count: Int, accent: Color) {
    val slot = size.width / count
    val inset = 6.dp.toPx()
    val left = droplet.start * slot + inset
    val right = droplet.end * slot - inset
    // Rozciągnięta kropla lekko się spłaszcza, jak ciecz
    val height = (size.height - inset * 2) * (1f - 0.18f * droplet.stretch(1f).coerceAtMost(1f))
    val topLeft = Offset(left, (size.height - height) / 2)
    val dropletSize = Size(right - left, height)
    val radius = CornerRadius(height / 2)
    drawRoundRect(accent.copy(alpha = 0.16f), topLeft, dropletSize, radius)
    drawRoundRect(accent.copy(alpha = 0.35f), topLeft, dropletSize, radius, style = Stroke(1.dp.toPx()))
}

@Composable
private fun BarItem(
    item: GlassBarItem,
    selected: Boolean,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VynoxTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.88f)
    val tint by animateColorAsState(if (selected) colors.textPrimary else colors.textSecondary, label = "barItemTint")
    Column(
        modifier
            .fillMaxHeight()
            .selectable(selected, interaction, indication = null, role = Role.Tab, onClick = onClick)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Stały rozmiar pola ikony, żeby podpisy wszystkich zakładek stały w jednej linii
        Box(
            Modifier
                .size(28.dp)
                .drawBehind {
                    if (highlighted) {
                        val radius = 22.dp.toPx()
                        drawCircle(Brush.radialGradient(listOf(colors.accent.copy(alpha = 0.3f), Color.Transparent), center, radius), radius)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(if (selected) item.selectedIcon else item.icon),
                contentDescription = null,
                modifier = Modifier.size(if (highlighted) 28.dp else 24.dp),
                tint = tint,
            )
        }
        Text(stringResource(item.label), color = tint, style = MaterialTheme.typography.labelSmall)
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun GlassBottomBarPreview() {
    VynoxTheme {
        GlassBottomBar(
            items = listOf(
                GlassBarItem(R.string.nav_subscriptions, R.drawable.ic_subscriptions, R.drawable.ic_subscriptions_filled),
                GlassBarItem(R.string.nav_home, R.drawable.ic_home, R.drawable.ic_home_filled),
                GlassBarItem(R.string.nav_shorts, R.drawable.ic_shorts, R.drawable.ic_shorts_filled),
            ),
            selectedIndex = 1,
            onSelect = {},
        )
    }
}
