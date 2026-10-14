package pl.vynox.app.ui.theme

import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle

/** Kształty z ciągłą krzywizną narożników (gładsze niż zwykłe zaokrąglenie), wspierane przez efekt soczewki. */
object VynoxShapes {
    val Pill = Capsule()
    val Small = RoundedRectangle(12.dp)
    val Card = RoundedRectangle(24.dp)
    val Panel = RoundedRectangle(28.dp)
}
