package pl.vynox.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** Treść, którą ekran wstawia do górnego paska zamiast tytułu (wyszukiwarka: pole wyszukiwania). */
@Stable
class TopBarSlot {
    var content: (@Composable () -> Unit)? by mutableStateOf(null)
        internal set
}

val LocalTopBarSlot = staticCompositionLocalOf { TopBarSlot() }

/** Wstawia [content] do górnego paska, dopóki ekran jest w kompozycji; [content] powinno być zapamiętane. */
@Composable
fun TopBarContent(content: @Composable () -> Unit) {
    val slot = LocalTopBarSlot.current
    DisposableEffect(slot, content) {
        slot.content = content
        // Przy przejściu między ekranami nowy mógł już wstawić swoją treść
        onDispose { if (slot.content === content) slot.content = null }
    }
}
