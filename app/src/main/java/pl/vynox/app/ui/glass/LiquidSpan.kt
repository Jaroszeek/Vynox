package pl.vynox.app.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Odcinek (wskaźnik zaznaczenia, kciuk przełącznika), którego krawędzie jadą na osobnych sprężynach:
 * prowadząca szybko, ciągnięta wolniej. W ruchu odcinek wydłuża się jak kropla, a na końcu wraca do kształtu.
 */
@Stable
internal class LiquidSpan(start: Float, end: Float) {
    private val startEdge = Animatable(start)
    private val endEdge = Animatable(end)

    val start: Float get() = startEdge.value
    val end: Float get() = endEdge.value

    /** Względne wydłużenie: 0 w spoczynku, rośnie w trakcie ruchu. */
    fun stretch(restLength: Float): Float = ((end - start) / restLength - 1f).coerceAtLeast(0f)

    suspend fun animateTo(start: Float, end: Float) = coroutineScope {
        val forward = start > startEdge.value
        launch { startEdge.animateTo(start, if (forward) Trailing else Leading) }
        launch { endEdge.animateTo(end, if (forward) Leading else Trailing) }
    }

    private companion object {
        val Leading = spring<Float>(dampingRatio = 0.62f, stiffness = 900f)
        val Trailing = spring<Float>(dampingRatio = 0.8f, stiffness = 260f)
    }
}

/** Sprężyste „wciśnięcie” elementu; wartość czytaj w `graphicsLayer`, żeby nie wywoływać rekompozycji. */
@Composable
internal fun rememberPressScale(interaction: InteractionSource, pressedScale: Float = 0.95f): State<Float> {
    val pressed by interaction.collectIsPressedAsState()
    return animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 600f),
        label = "pressScale",
    )
}
