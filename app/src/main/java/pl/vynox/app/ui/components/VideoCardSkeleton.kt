package pl.vynox.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.ui.glass.GlassCard
import pl.vynox.app.ui.glass.GlassSkeleton
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/** Szkielet karty filmu na czas ładowania: miniatura 16:9, avatar i dwie linie tekstu. */
@Composable
fun VideoCardSkeleton(modifier: Modifier = Modifier) {
    GlassCard(modifier.fillMaxWidth()) {
        GlassSkeleton(Modifier.fillMaxWidth().aspectRatio(16f / 9f), RectangleShape)
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassSkeleton(Modifier.size(36.dp), VynoxShapes.Pill)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassSkeleton(Modifier.fillMaxWidth().height(14.dp))
                GlassSkeleton(Modifier.fillMaxWidth(0.6f).height(12.dp))
            }
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun VideoCardSkeletonPreview() {
    VynoxTheme { VideoCardSkeleton(Modifier.padding(16.dp)) }
}
