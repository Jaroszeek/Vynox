package pl.vynox.app.ui.navigation

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

/**
 * Chowa paski przy przewijaniu w dół i pokazuje przy przewijaniu w górę. Przewinięcie sumuje się
 * w jednym kierunku i dopiero po [threshold] pikselach zmienia stan, żeby drobne ruchy nie migały paskami.
 */
@Stable
class HideOnScrollState(private val threshold: Float) {
    var visible by mutableStateOf(true)
        private set

    private var accumulated = 0f

    /** [deltaY] ujemne = treść jedzie w górę, czyli użytkownik przewija w dół. */
    fun onScroll(deltaY: Float) {
        if (accumulated * deltaY < 0f) accumulated = 0f
        accumulated += deltaY
        when {
            accumulated <= -threshold -> changeVisibility(false)
            accumulated >= threshold -> changeVisibility(true)
        }
    }

    fun show() = changeVisibility(true)

    private fun changeVisibility(value: Boolean) {
        visible = value
        accumulated = 0f
    }

    // Tylko obserwuje przewijanie, nic nie konsumuje
    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            onScroll(available.y)
            return Offset.Zero
        }
    }
}
