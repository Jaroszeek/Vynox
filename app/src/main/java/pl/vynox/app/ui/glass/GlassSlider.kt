package pl.vynox.app.ui.glass

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.ui.theme.VynoxTheme

/** Zaznaczony odcinek toru (ułamki długości), np. segment SponsorBlock na pasku postępu. */
@Immutable
data class SliderMark(val from: Float, val to: Float, val color: Color)

/**
 * Suwak na bazie Slider z Material 3 (dostępność i obsługa klawiatury w gratisie)
 * z własnym torem i kciukiem: akcent z poświatą, kciuk powiększa się przy przeciąganiu.
 *
 * @param secondaryFraction druga, jaśniejsza część toru (0..1), np. bufor w pasku postępu filmu
 * @param marks odcinki zaznaczone kolorem nad postępem
 */
// Wariant Slider z własnym torem i kciukiem jest w Material 3 nadal oznaczony jako eksperymentalny
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    secondaryFraction: Float? = null,
    marks: List<SliderMark> = emptyList(),
) {
    val colors = VynoxTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val dragged by interaction.collectIsDraggedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val thumbScale by animateFloatAsState(
        targetValue = if (dragged || pressed) 1.25f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 500f),
        label = "thumbScale",
    )
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        interactionSource = interaction,
        valueRange = valueRange,
        thumb = {
            Box(
                Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        scaleX = thumbScale
                        scaleY = thumbScale
                    }
                    .drawBehind {
                        drawCircle(
                            Brush.radialGradient(listOf(colors.accent.copy(alpha = 0.45f), Color.Transparent), radius = size.minDimension),
                            radius = size.minDimension,
                        )
                        drawCircle(colors.textPrimary)
                        drawCircle(colors.accent, style = Stroke(1.5.dp.toPx()))
                    },
            )
        },
        track = {
            val fraction = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)
            Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                val radius = CornerRadius(size.height / 2)
                drawRoundRect(colors.textPrimary.copy(alpha = 0.14f), cornerRadius = radius)
                secondaryFraction?.let {
                    drawRoundRect(colors.textPrimary.copy(alpha = 0.3f), size = Size(size.width * it.coerceIn(0f, 1f), size.height), cornerRadius = radius)
                }
                drawRoundRect(colors.accent, size = Size(size.width * fraction, size.height), cornerRadius = radius)
                marks.forEach { mark ->
                    val start = mark.from.coerceIn(0f, 1f) * size.width
                    val end = mark.to.coerceIn(0f, 1f) * size.width
                    drawRect(mark.color, topLeft = Offset(start, 0f), size = Size((end - start).coerceAtLeast(1.dp.toPx()), size.height))
                }
            }
        },
    )
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun GlassSliderPreview() {
    VynoxTheme {
        var value by remember { mutableFloatStateOf(0.6f) }
        GlassSlider(value, { value = it }, Modifier.padding(16.dp))
    }
}
