package pl.vynox.app.ui.glass

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.hypot

private val OpenSpec = spring<Float>(dampingRatio = 0.82f, stiffness = 420f)
private val DrawerOpenSpec = spring<Float>(dampingRatio = 0.68f, stiffness = 380f)
private val CloseSpec = spring<Float>(dampingRatio = 1f, stiffness = 650f)

/**
 * Dialog na szkle, który „rozlewa się” z miejsca dotknięcia. Leży w tym samym oknie co reszta UI
 * (a nie w osobnym, jak systemowy dialog), dzięki czemu może rozmywać ekran pod spodem.
 * [content] (np. pole tekstowe) leży między tekstem a przyciskami; dialog unosi się nad klawiaturą.
 */
@Composable
fun GlassDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
    buttons: @Composable RowScope.() -> Unit,
) {
    val progress = rememberOverlayProgress(visible)
    AnimatedOverlay(visible, progress) {
        val origin = rememberSpreadOrigin()
        val back = rememberPredictiveBack(visible, onDismiss)
        Box(Modifier.fillMaxSize().spreadFrom(origin) { progress.value }, contentAlignment = Alignment.Center) {
            Scrim({ progress.value }, onDismiss)
            GlassSurface(
                modifier = modifier
                    .imePadding()
                    .padding(24.dp)
                    .widthIn(max = 360.dp)
                    .graphicsLayer {
                        val scale = lerp(0.9f, 1f, progress.value.coerceIn(0f, 1f)) * (1f - 0.08f * back.floatValue)
                        scaleX = scale
                        scaleY = scale
                    }
                    .blockTouches()
                    .semantics { paneTitle = title },
                shape = VynoxShapes.Panel,
            ) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium)
                    content?.invoke(this)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        content = buttons,
                    )
                }
            }
        }
    }
}

/** Pływający arkusz od dołu; rozlewa się z miejsca dotknięcia, zamykasz go przeciągnięciem w dół. */
@Composable
fun GlassBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val progress = rememberOverlayProgress(visible)
    AnimatedOverlay(visible, progress) {
        val origin = rememberSpreadOrigin()
        val dismissDistance = with(LocalDensity.current) { 96.dp.toPx() }
        var dragOffset by remember { mutableFloatStateOf(0f) }
        val back = rememberPredictiveBack(visible, onDismiss)
        Box(Modifier.fillMaxSize().spreadFrom(origin) { progress.value }, contentAlignment = Alignment.BottomCenter) {
            Scrim({ progress.value }, onDismiss)
            GlassSurface(
                modifier = modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(8.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationY = dragOffset + ((1f - progress.value.coerceIn(0f, 1f)) * 48 + back.floatValue * 64).dp.toPx()
                    }
                    .draggable(
                        state = rememberDraggableState { delta -> dragOffset = (dragOffset + delta).coerceAtLeast(0f) },
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocity ->
                            if (dragOffset > dismissDistance || velocity > 1500f) {
                                onDismiss()
                            } else {
                                animate(dragOffset, 0f, animationSpec = spring()) { value, _ -> dragOffset = value }
                            }
                        },
                    )
                    .blockTouches(),
                shape = VynoxShapes.Panel,
            ) {
                Column(Modifier.padding(bottom = 16.dp)) {
                    DragHandle()
                    content()
                }
            }
        }
    }
}

/** Menu boczne wysuwane z lewej; przy otwarciu sprężyna lekko je rozciąga. Zamykasz przesunięciem w lewo. */
@Composable
fun GlassDrawer(
    open: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val progress = rememberOverlayProgress(open, DrawerOpenSpec)
    AnimatedOverlay(open, progress) {
        val scope = rememberCoroutineScope()
        var panelWidth by remember { mutableFloatStateOf(1f) }
        val back = rememberPredictiveBack(open, onDismiss)
        Box(Modifier.fillMaxSize()) {
            Scrim({ progress.value }, onDismiss)
            GlassSurface(
                modifier = modifier
                    .fillMaxHeight()
                    .windowInsetsPadding(BarInsets.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
                    .padding(8.dp)
                    .width(304.dp)
                    .onSizeChanged { panelWidth = it.width.toFloat() }
                    .graphicsLayer {
                        val p = progress.value
                        translationX = -(size.width + 16.dp.toPx()) * (1f - p).coerceAtLeast(0f) - size.width * 0.25f * back.floatValue
                        // Przestrzelenie sprężyny rozciąga panel w poziomie, jakby był z cieczy
                        scaleX = 1f + (p - 1f).coerceAtLeast(0f) * 0.5f
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    .draggable(
                        state = rememberDraggableState { delta ->
                            scope.launch { progress.snapTo((progress.value + delta / panelWidth).coerceIn(0f, 1f)) }
                        },
                        orientation = Orientation.Horizontal,
                        onDragStopped = { velocity ->
                            if (progress.value < 0.7f || velocity < -1000f) onDismiss() else progress.animateTo(1f, DrawerOpenSpec)
                        },
                    )
                    .blockTouches(),
                shape = VynoxShapes.Panel,
            ) {
                Column(Modifier.fillMaxHeight().padding(vertical = 16.dp), content = content)
            }
        }
    }
}

/**
 * Gest „wstecz” z podglądem: nakładka podąża za palcem (postęp 0..1), zamyka się dopiero po
 * zatwierdzeniu gestu, a po anulowaniu sprężyście wraca na miejsce.
 */
@Composable
private fun rememberPredictiveBack(enabled: Boolean, onBack: () -> Unit): MutableFloatState {
    val progress = remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val currentOnBack by rememberUpdatedState(onBack)
    PredictiveBackHandler(enabled) { events ->
        try {
            events.collect { progress.floatValue = it.progress }
            currentOnBack()
        } catch (cancelled: CancellationException) {
            scope.launch { animate(progress.floatValue, 0f) { value, _ -> progress.floatValue = value } }
            throw cancelled
        }
    }
    return progress
}

/** Postęp pokazania nakładki: 0 ukryta, 1 widoczna; sprężyna otwarcia może chwilowo przekroczyć 1. */
@Composable
private fun rememberOverlayProgress(
    visible: Boolean,
    openSpec: AnimationSpec<Float> = OpenSpec,
): Animatable<Float, AnimationVector1D> {
    val inPreview = LocalInspectionMode.current
    val progress = remember { Animatable(if (visible && inPreview) 1f else 0f) }
    LaunchedEffect(visible) { progress.animateTo(if (visible) 1f else 0f, if (visible) openSpec else CloseSpec) }
    return progress
}

/** Trzyma nakładkę w hoście, dopóki jest widoczna albo trwa animacja zamykania. */
@Composable
private fun AnimatedOverlay(
    visible: Boolean,
    progress: Animatable<Float, AnimationVector1D>,
    content: @Composable () -> Unit,
) {
    val isVisible by rememberUpdatedState(visible)
    val shown by remember(progress) { derivedStateOf { isVisible || progress.value > 0.001f } }
    if (shown) Overlay(content)
}

@Composable
private fun rememberSpreadOrigin(): Offset {
    val host = LocalOverlayHost.current
    return remember { host?.lastPress ?: Offset.Unspecified }
}

@Composable
private fun Scrim(progress: () -> Float, onDismiss: () -> Unit) {
    val closeLabel = stringResource(R.string.action_close)
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = progress().coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = 0.5f))
            .semantics { contentDescription = closeLabel }
            .clickable(interactionSource = null, indication = null, onClick = onDismiss),
    )
}

@Composable
private fun DragHandle() {
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(36.dp, 4.dp)
                .clip(VynoxShapes.Pill)
                .background(VynoxTheme.colors.textSecondary.copy(alpha = 0.6f)),
        )
    }
}

// Dotknięcie panelu nie może przejść do zasłony pod spodem, bo zamknęłoby nakładkę
private fun Modifier.blockTouches() = pointerInput(Unit) { detectTapGestures { } }

/** Przycina warstwę do koła rosnącego z miejsca dotknięcia: nakładka „rozlewa się” spod palca. */
private fun Modifier.spreadFrom(origin: Offset, progress: () -> Float) = graphicsLayer {
    val center = if (origin.isSpecified) origin else Offset(size.width / 2, size.height / 2)
    val maxRadius = maxOf(
        hypot(center.x, center.y),
        hypot(size.width - center.x, center.y),
        hypot(center.x, size.height - center.y),
        hypot(size.width - center.x, size.height - center.y),
    )
    clip = true
    shape = CircleAt(center, maxRadius * progress().coerceIn(0f, 1f))
}

private class CircleAt(private val center: Offset, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(Rect(center, radius), CornerRadius(radius)))
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 480)
@Composable
private fun GlassDialogPreview() {
    VynoxTheme {
        GlassScaffold {
            GlassDialog(
                visible = true,
                onDismiss = {},
                title = stringResource(R.string.app_name),
                text = stringResource(R.string.action_paste_link),
            ) {
                GlassButton(onClick = {}, prominent = true) { Text(stringResource(R.string.action_close)) }
            }
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 480)
@Composable
private fun GlassDrawerPreview() {
    VynoxTheme {
        GlassScaffold {
            var open by remember { mutableStateOf(true) }
            GlassDrawer(open = open, onDismiss = { open = false }) {
                Text(stringResource(R.string.app_name), Modifier.padding(24.dp), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}
