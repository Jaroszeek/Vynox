package pl.vynox.app.ui.glass

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/** Szkielet ładowania z przesuwającym się ukośnie połyskiem. */
@Composable
fun GlassSkeleton(modifier: Modifier = Modifier, shape: Shape = VynoxShapes.Small) {
    val shine = VynoxTheme.colors.textPrimary
    val shift by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1400, easing = LinearEasing)),
        label = "skeletonShift",
    )
    Box(
        modifier
            .clip(shape)
            .background(shine.copy(alpha = 0.06f))
            .drawWithContent {
                val x = size.width * shift
                drawRect(
                    Brush.linearGradient(
                        colors = listOf(Color.Transparent, shine.copy(alpha = 0.12f), Color.Transparent),
                        start = Offset(x - size.width * 0.6f, 0f),
                        end = Offset(x, size.height),
                    ),
                )
            },
    )
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun GlassSkeletonPreview() {
    VynoxTheme {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassSkeleton(Modifier.fillMaxWidth().aspectRatio(16f / 9f), VynoxShapes.Card)
            GlassSkeleton(Modifier.fillMaxWidth(0.8f).height(16.dp))
            GlassSkeleton(Modifier.fillMaxWidth(0.5f).height(12.dp))
        }
    }
}
