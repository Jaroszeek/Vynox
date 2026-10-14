package pl.vynox.app.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import pl.vynox.app.R
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

private val GlassShadow = Shadow(radius = 24.dp, color = Color.Black.copy(alpha = 0.35f))
private val GlassHighlight = Highlight(width = 0.5.dp, alpha = 0.6f)

/**
 * Wspólna baza wszystkich szklanych elementów.
 *
 * Nad treścią (pod [GlassScaffold]) rozmywa i lekko nasyca tło, a z [refraction] dodaje załamanie
 * obrazu na krawędziach (tylko elementy główne). Wewnątrz treści, np. na kartach w liście, rysuje
 * samo półprzezroczyste wypełnienie, bo kolejna warstwa rozmycia na każdej karcie kosztowałaby płynność.
 *
 * @param fill wypełnienie zamiast zabarwienia z motywu, np. akcent dla wyróżnionego przycisku
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = VynoxShapes.Card,
    refraction: Boolean = false,
    fill: Color = Color.Unspecified,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val backdrop = LocalBackdrop.current
    val colors = VynoxTheme.colors
    val tint = if (fill.isSpecified) fill else VynoxTheme.glass.tint
    val surface = if (backdrop != null) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                vibrancy()
                blur(16.dp.toPx())
                if (refraction) lens(refractionHeight = 20.dp.toPx(), refractionAmount = 28.dp.toPx(), depthEffect = true)
            },
            highlight = { GlassHighlight },
            shadow = { GlassShadow },
            onDrawSurface = {
                drawRect(tint)
                drawSheen()
            },
        )
    } else {
        Modifier
            .clip(shape)
            .background(tint)
            .drawWithContent {
                drawSheen()
                drawContent()
            }
    }
    Box(
        modifier
            .then(surface)
            // Cienka świecąca krawędź: akcent u góry, zanikający ku dołowi
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(listOf(colors.accent.copy(alpha = 0.55f), colors.accent.copy(alpha = 0.06f))),
                shape = shape,
            ),
        contentAlignment = contentAlignment,
        content = content,
    )
}

// Delikatny połysk przy górnej krawędzi
private fun DrawScope.drawSheen() {
    drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.08f), 0.45f to Color.Transparent))
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun GlassSurfacePreview() {
    VynoxTheme {
        GlassSurface(Modifier.padding(16.dp).size(220.dp, 120.dp), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.app_name))
        }
    }
}
