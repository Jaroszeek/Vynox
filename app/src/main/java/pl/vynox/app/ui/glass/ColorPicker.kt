package pl.vynox.app.ui.glass

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.domain.model.AppTheme
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import pl.vynox.app.ui.theme.parseHexColor
import pl.vynox.app.ui.theme.toHex
import pl.vynox.app.ui.theme.toHsl
import kotlin.math.roundToInt

// Pełne koło barw: czerwony → żółty → zielony → turkus → niebieski → purpura → czerwony
private val SpectrumHues = List(7) { Color.hsl((it * 60f) % 360f, 1f, 0.5f) }

/** Próbnik akcentu: spektrum barw, suwaki R, G, B, pole HEX i podgląd na żywo w palecie motywu Własny. */
@Composable
fun ColorPicker(
    color: Color,
    onColorChange: (Color) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Spectrum(color, onColorChange)
        ChannelSlider(R.string.color_picker_red_short, R.string.color_picker_red, color.red) {
            onColorChange(color.copy(red = it))
        }
        ChannelSlider(R.string.color_picker_green_short, R.string.color_picker_green, color.green) {
            onColorChange(color.copy(green = it))
        }
        ChannelSlider(R.string.color_picker_blue_short, R.string.color_picker_blue, color.blue) {
            onColorChange(color.copy(blue = it))
        }
        HexField(color, onColorChange)
        AccentPreview(color)
    }
}

@Composable
private fun Spectrum(color: Color, onColorChange: (Color) -> Unit) {
    val description = stringResource(R.string.color_picker_spectrum)
    val onPick by rememberUpdatedState(onColorChange)
    val hsl = remember(color) { color.toHsl() }
    Box(
        Modifier
            .fillMaxWidth()
            .height(160.dp)
            .clip(VynoxShapes.Card)
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                // Poziomo barwa, pionowo jasność: od bieli u góry, przez czysty kolor, do czerni u dołu
                fun pick(position: Offset) {
                    val x = (position.x / size.width).coerceIn(0f, 1f)
                    val y = (position.y / size.height).coerceIn(0f, 1f)
                    onPick(Color.hsl(x * 359.9f, 1f, 1f - y))
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    pick(down.position)
                    drag(down.id) { change ->
                        pick(change.position)
                        change.consume()
                    }
                }
            }
            .drawBehind {
                drawRect(Brush.horizontalGradient(SpectrumHues))
                drawRect(Brush.verticalGradient(0f to Color.White, 0.5f to Color.Transparent, 1f to Color.Black))
                val marker = Offset(hsl[0] / 360f * size.width, (1f - hsl[2]) * size.height)
                drawCircle(Color.Black.copy(alpha = 0.35f), radius = 13.dp.toPx(), center = marker, style = Stroke(1.dp.toPx()))
                drawCircle(Color.White, radius = 11.dp.toPx(), center = marker, style = Stroke(3.dp.toPx()))
            },
    )
}

@Composable
private fun ChannelSlider(
    @StringRes shortLabel: Int,
    @StringRes label: Int,
    value: Float,
    onValueChange: (Float) -> Unit,
) {
    val description = stringResource(label)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(shortLabel), Modifier.width(20.dp), style = MaterialTheme.typography.labelLarge)
        GlassSlider(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f).semantics { contentDescription = description },
        )
        Text(
            text = (value * 255).roundToInt().toString(),
            modifier = Modifier.width(40.dp),
            textAlign = TextAlign.End,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun HexField(color: Color, onColorChange: (Color) -> Unit) {
    val colors = VynoxTheme.colors
    val errorText = stringResource(R.string.color_picker_hex_error)
    // Tekst resetuje się, gdy kolor zmieni się z zewnątrz (spektrum, suwaki)
    var text by remember(color) { mutableStateOf(color.toHex()) }
    val valid = parseHexColor(text) != null
    GlassSurface(Modifier.fillMaxWidth().height(52.dp), shape = VynoxShapes.Pill, contentAlignment = Alignment.CenterStart) {
        Row(
            Modifier.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.color_picker_hex), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
            BasicTextField(
                value = text,
                onValueChange = { input ->
                    text = input.take(7)
                    parseHexColor(text)?.let(onColorChange)
                },
                modifier = Modifier
                    .weight(1f)
                    .semantics { if (!valid) error(errorText) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = if (valid) colors.textPrimary else colors.error),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done,
                ),
            )
        }
    }
}

/** Przycisk, przełącznik, pasek postępu i świecąca krawędź w palecie wyliczonej z wybranego koloru. */
@Composable
private fun AccentPreview(color: Color) {
    VynoxTheme(theme = AppTheme.CUSTOM, customAccent = color) {
        val colors = VynoxTheme.colors
        GlassSurface(Modifier.fillMaxWidth(), shape = VynoxShapes.Card) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.color_picker_preview), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    GlassButton(onClick = {}, prominent = true) { Text(stringResource(R.string.color_picker_preview_button)) }
                    var on by remember { mutableStateOf(true) }
                    VynoxToggleSwitch(on, { on = it })
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(VynoxShapes.Pill)
                        .background(colors.textPrimary.copy(alpha = 0.14f)),
                ) {
                    Box(Modifier.fillMaxWidth(0.6f).fillMaxHeight().background(colors.accent))
                }
            }
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 640)
@Composable
private fun ColorPickerPreview() {
    VynoxTheme {
        var color by remember { mutableStateOf(Color(0xFFA9C7FF)) }
        ColorPicker(color, { color = it }, Modifier.padding(16.dp))
    }
}
