package pl.vynox.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.ui.glass.LocalSnackbarHostState
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/**
 * Wiersz usuwany przesunięciem w bok (spod spodu wyjeżdża kosz); TalkBack ma akcję „Usuń”.
 * [inset]: margines tła z koszem, równy marginesowi karty w wierszu.
 */
@Composable
fun SwipeToRemove(onRemove: () -> Unit, modifier: Modifier = Modifier, inset: Dp = 16.dp, content: @Composable () -> Unit) {
    // Zwykłe remember zamiast rememberSaveable: wiersz przywrócony przez „Cofnij” ma ten sam klucz
    // i nie może wrócić w stanie „odsunięty” (efekt usunąłby go od razu drugi raz)
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val state = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
    val label = stringResource(R.string.action_delete)
    val remove by rememberUpdatedState(onRemove)
    // Stała lambda: SwipeToDismissBox restartuje efekt przy jej zmianie i usunąłby wiersz drugi raz
    val dismiss = remember { { _: SwipeToDismissBoxValue -> remove() } }
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            // Tylko w trakcie gestu: karty są półprzezroczyste, więc czerwień prześwitywałaby w spoczynku
            val direction = state.dismissDirection
            if (direction != SwipeToDismissBoxValue.Settled) {
                Box(
                    Modifier.fillMaxSize().padding(horizontal = inset).background(VynoxTheme.colors.error.copy(alpha = 0.85f), VynoxShapes.Card),
                    contentAlignment = if (direction == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
                ) {
                    Icon(painterResource(R.drawable.ic_delete), contentDescription = null, Modifier.padding(horizontal = 24.dp), tint = VynoxTheme.colors.background)
                }
            }
        },
        modifier = modifier.semantics { customActions = listOf(CustomAccessibilityAction(label) { remove(); true }) },
        onDismiss = dismiss,
    ) { content() }
}

/** Komunikat po usunięciu z „Cofnij”: [onUndo] przywraca to, co usunięto. */
@Composable
fun rememberUndoMessage(): (message: String, onUndo: () -> Unit) -> Unit {
    val host = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val undo = stringResource(R.string.action_undo)
    return remember(host, scope, undo) {
        { message, onUndo ->
            scope.launch {
                host.currentSnackbarData?.dismiss()
                if (host.showSnackbar(message, actionLabel = undo, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) onUndo()
            }
        }
    }
}

/**
 * Zmiana kolejności przeciąganiem wierszy o podobnej wysokości: po minięciu połowy sąsiedniego
 * wiersza zamienia je miejscami ([onMove]), a po puszczeniu woła [onEnd] (np. zapis kolejności).
 */
@Stable
class ReorderState internal constructor(
    private val rowHeight: Float,
    private val lastIndex: State<Int>,
    private val onMove: State<(Int, Int) -> Unit>,
    private val onEnd: State<() -> Unit>,
) {
    var dragged by mutableStateOf<Int?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set

    internal fun start(index: Int) {
        dragged = index
        offset = 0f
    }

    internal fun drag(delta: Float) {
        val from = dragged ?: return
        offset += delta
        if (offset > rowHeight / 2 && from < lastIndex.value) {
            onMove.value(from, from + 1)
            dragged = from + 1
            offset -= rowHeight
        } else if (offset < -rowHeight / 2 && from > 0) {
            onMove.value(from, from - 1)
            dragged = from - 1
            offset += rowHeight
        }
    }

    internal fun end() {
        if (dragged == null) return
        dragged = null
        onEnd.value()
    }
}

@Composable
fun rememberReorderState(rowHeight: Dp, lastIndex: Int, onMove: (Int, Int) -> Unit, onEnd: () -> Unit = {}): ReorderState {
    val height = with(LocalDensity.current) { rowHeight.toPx() }
    val last = rememberUpdatedState(lastIndex)
    val move = rememberUpdatedState(onMove)
    val end = rememberUpdatedState(onEnd)
    return remember(height) { ReorderState(height, last, move, end) }
}

/** Uchwyt do przeciągania wiersza; [index] może się zmieniać w trakcie gestu (wiersze z kluczami). */
@Composable
fun Modifier.reorderHandle(state: ReorderState, index: Int): Modifier {
    val current by rememberUpdatedState(index)
    return pointerInput(state) {
        detectDragGestures(
            onDragStart = { state.start(current) },
            onDragEnd = state::end,
            onDragCancel = state::end,
        ) { change, amount ->
            change.consume()
            state.drag(amount.y)
        }
    }
}

/** Przeciągany wiersz jedzie za palcem nad pozostałymi. */
fun Modifier.reorderItem(state: ReorderState, index: Int): Modifier {
    val dragged = state.dragged == index
    return zIndex(if (dragged) 1f else 0f).graphicsLayer {
        translationY = if (dragged) state.offset else 0f
        shadowElevation = if (dragged) 8.dp.toPx() else 0f
    }
}
