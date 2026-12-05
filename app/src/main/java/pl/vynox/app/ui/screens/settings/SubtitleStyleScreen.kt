package pl.vynox.app.ui.screens.settings

import android.content.Context
import android.graphics.Typeface
import android.view.accessibility.CaptioningManager
import android.view.accessibility.CaptioningManager.CaptionStyle
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.vynox.app.R
import pl.vynox.app.domain.model.SubtitleCue
import pl.vynox.app.domain.model.SubtitleEdge
import pl.vynox.app.domain.model.SubtitleFont
import pl.vynox.app.domain.model.SubtitlePreset
import pl.vynox.app.domain.model.SubtitleStyle
import pl.vynox.app.domain.subtitles.breakLines
import pl.vynox.app.ui.glass.GlassCard
import pl.vynox.app.ui.glass.GlassChip
import pl.vynox.app.ui.glass.GlassSlider
import pl.vynox.app.ui.screens.watch.SubtitleMode
import pl.vynox.app.ui.screens.watch.SubtitleObstacles
import pl.vynox.app.ui.screens.watch.SubtitleOverlay
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import kotlin.math.roundToInt

// Niżej niż tyle ekran (telefon w poziomie) nie zmieści przypiętego podglądu i ustawień naraz
private const val PINNED_PREVIEW_MIN_HEIGHT_DP = 480

// Suwaki skaczą co 5%, żeby dało się wrócić dokładnie do wartości presetu
private const val SLIDER_STEPS = 20

// Kolory przykładowej klatki: jasne niebo i nocna scena, czyli dwa najtrudniejsze tła dla napisów
private val BrightFrame = listOf(Color(0xFFBFD9F2), Color(0xFFF4E9D0))
private val DarkFrame = listOf(Color(0xFF0B1026), Color(0xFF1D1410))

// Kolory tekstu jak w systemowych ustawieniach napisów
private val TextColors = listOf(
    0xFFFFFF to R.string.subtitle_color_white,
    0xFFFF00 to R.string.subtitle_color_yellow,
    0x00FF00 to R.string.subtitle_color_green,
    0x00FFFF to R.string.subtitle_color_cyan,
    0x0000FF to R.string.subtitle_color_blue,
    0xFF00FF to R.string.subtitle_color_magenta,
    0xFF0000 to R.string.subtitle_color_red,
    0x000000 to R.string.subtitle_color_black,
)

@Composable
fun SubtitleStyleScreenRoute(contentPadding: PaddingValues, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    state?.let { ui ->
        SubtitleStyleScreen(
            style = ui.settings.subtitleStyle,
            contentPadding = contentPadding,
            onChange = { change -> viewModel.update { it.copy(subtitleStyle = change(it.subtitleStyle)) } },
            onUseSystem = { viewModel.update { it.copy(subtitleStyle = systemSubtitleStyle(context, it.subtitleStyle)) } },
        )
    }
}

/** Wygląd napisów: podgląd na żywo stoi u góry, a pod nim przewijają się presety i pojedyncze ustawienia. */
@Composable
fun SubtitleStyleScreen(
    style: SubtitleStyle,
    contentPadding: PaddingValues,
    onChange: ((SubtitleStyle) -> SubtitleStyle) -> Unit,
    onUseSystem: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pinned = LocalConfiguration.current.screenHeightDp >= PINNED_PREVIEW_MIN_HEIGHT_DP
    Column(modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding()).padding(horizontal = 16.dp)) {
        if (pinned) SubtitlePreview(style, Modifier.padding(vertical = 8.dp).align(Alignment.CenterHorizontally))
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = contentPadding.calculateBottomPadding() + 16.dp),
        ) {
            if (!pinned) SubtitlePreview(style, Modifier.padding(bottom = 16.dp).align(Alignment.CenterHorizontally))
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StyleControls(style, onChange, onUseSystem)
                }
            }
        }
    }
}

@Composable
private fun StyleControls(style: SubtitleStyle, onChange: ((SubtitleStyle) -> SubtitleStyle) -> Unit, onUseSystem: () -> Unit) {
    ChipRow(SubtitlePreset.entries, SubtitlePreset.of(style), { it.labelRes() }) { preset -> onChange(preset::applyTo) }
    SettingsRow(stringResource(R.string.subtitle_style_system), onClick = onUseSystem, subtitle = stringResource(R.string.subtitle_style_system_summary))

    Label(stringResource(R.string.subtitle_style_size, percent(style.size)))
    GlassSlider(style.size, { value -> onChange { it.copy(size = stepped(value)) } }, valueRange = SubtitleStyle.SIZE_RANGE)
    Label(stringResource(R.string.subtitle_style_font))
    ChipRow(SubtitleFont.entries, style.font, { it.labelRes() }) { font -> onChange { it.copy(font = font) } }

    Label(stringResource(R.string.subtitle_style_color))
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextColors.forEach { (color, name) ->
            ColorSwatch(Color(0xFF000000 or color.toLong()), stringResource(name), color == style.color) { onChange { it.copy(color = color) } }
        }
    }
    Label(stringResource(R.string.subtitle_style_opacity, percent(style.opacity)))
    GlassSlider(style.opacity, { value -> onChange { it.copy(opacity = stepped(value)) } }, valueRange = SubtitleStyle.OPACITY_RANGE)
    Label(stringResource(R.string.subtitle_style_edge))
    ChipRow(SubtitleEdge.entries, style.edge, { it.labelRes() }) { edge -> onChange { it.copy(edge = edge) } }
    Label(
        if (style.background > 0f) {
            stringResource(R.string.subtitle_style_background, percent(style.background))
        } else {
            stringResource(R.string.subtitle_style_background_none)
        },
    )
    GlassSlider(style.background, { value -> onChange { it.copy(background = stepped(value)) } })

    Label(stringResource(R.string.subtitle_style_position))
    GlassSlider(style.position, { value -> onChange { it.copy(position = stepped(value)) } })
}

private fun percent(value: Float): Int = (value * 100).roundToInt()

private fun stepped(value: Float): Float = (value * SLIDER_STEPS).roundToInt() / SLIDER_STEPS.toFloat()

@Composable
private fun Label(text: String) {
    Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun <T> ChipRow(options: List<T>, selected: T?, @StringRes label: (T) -> Int, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option -> GlassChip(stringResource(label(option)), option == selected, { onSelect(option) }) }
    }
}

@Composable
private fun ColorSwatch(color: Color, name: String, selected: Boolean, onClick: () -> Unit) {
    val colors = VynoxTheme.colors
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name }
            .border(if (selected) 3.dp else 1.dp, if (selected) colors.accent else colors.textSecondary.copy(alpha = 0.4f), CircleShape)
            .padding(6.dp)
            .background(color, CircleShape),
    )
}

/**
 * Przykładowa klatka filmu: lewa połowa jasna, prawa ciemna, a napisy leżą na obu, więc od razu widać,
 * czy styl da się przeczytać w każdej scenie. Rysuje je ten sam kod co w odtwarzaczu.
 */
@Composable
private fun SubtitlePreview(style: SubtitleStyle, modifier: Modifier = Modifier) {
    val sample = stringResource(R.string.subtitle_preview_text)
    val cues = remember(sample) { listOf(SubtitleCue(0, 0, breakLines(sample))) }
    Box(modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(VynoxShapes.Small)) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().background(Brush.verticalGradient(BrightFrame)))
            Box(Modifier.weight(1f).fillMaxHeight().background(Brush.verticalGradient(DarkFrame)))
        }
        SubtitleOverlay(cues, SubtitleMode.EMBEDDED, videoAspect = 16f / 9f, obstacles = SubtitleObstacles(), style = style)
    }
}

/** Styl napisów z ustawień Androida jako punkt wyjścia; czego system nie określa, zostaje z [current]. */
private fun systemSubtitleStyle(context: Context, current: SubtitleStyle): SubtitleStyle {
    val manager = context.getSystemService(CaptioningManager::class.java) ?: return current
    val system = manager.userStyle
    val text = system.foregroundColor.takeIf { system.hasForegroundColor() }
    return current.copy(
        size = manager.fontScale.coerceIn(SubtitleStyle.SIZE_RANGE),
        font = when (system.typeface) {
            null -> current.font
            Typeface.SERIF -> SubtitleFont.SERIF
            Typeface.MONOSPACE -> SubtitleFont.MONOSPACE
            else -> SubtitleFont.SYSTEM
        },
        color = text?.and(SubtitleStyle.WHITE) ?: current.color,
        opacity = text?.let { android.graphics.Color.alpha(it) / 255f }?.coerceIn(SubtitleStyle.OPACITY_RANGE) ?: current.opacity,
        edge = when (system.edgeType.takeIf { system.hasEdgeType() }) {
            CaptionStyle.EDGE_TYPE_NONE -> SubtitleEdge.NONE
            CaptionStyle.EDGE_TYPE_OUTLINE -> SubtitleEdge.OUTLINE
            CaptionStyle.EDGE_TYPE_DROP_SHADOW -> SubtitleEdge.SHADOW
            CaptionStyle.EDGE_TYPE_RAISED -> SubtitleEdge.RAISED
            CaptionStyle.EDGE_TYPE_DEPRESSED -> SubtitleEdge.DEPRESSED
            else -> current.edge
        },
        // Kolor tła Vynox dobiera sam (przeciwny do tekstu), z systemu bierze tylko krycie
        background = if (system.hasBackgroundColor()) android.graphics.Color.alpha(system.backgroundColor) / 255f else current.background,
    )
}

@StringRes
internal fun SubtitlePreset.labelRes(): Int = when (this) {
    SubtitlePreset.CLASSIC -> R.string.subtitle_preset_classic
    SubtitlePreset.LARGE -> R.string.subtitle_preset_large
    SubtitlePreset.BOXED -> R.string.subtitle_preset_boxed
    SubtitlePreset.HIGH_CONTRAST -> R.string.subtitle_preset_contrast
}

@StringRes
private fun SubtitleFont.labelRes(): Int = when (this) {
    SubtitleFont.MANROPE -> R.string.subtitle_font_manrope
    SubtitleFont.SYSTEM -> R.string.subtitle_font_system
    SubtitleFont.SERIF -> R.string.subtitle_font_serif
    SubtitleFont.MONOSPACE -> R.string.subtitle_font_mono
}

@StringRes
private fun SubtitleEdge.labelRes(): Int = when (this) {
    SubtitleEdge.NONE -> R.string.subtitle_edge_none
    SubtitleEdge.OUTLINE -> R.string.subtitle_edge_outline
    SubtitleEdge.SHADOW -> R.string.subtitle_edge_shadow
    SubtitleEdge.RAISED -> R.string.subtitle_edge_raised
    SubtitleEdge.DEPRESSED -> R.string.subtitle_edge_depressed
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 1100)
@Composable
private fun SubtitleStyleScreenPreview() {
    VynoxTheme {
        SubtitleStyleScreen(SubtitlePreset.HIGH_CONTRAST.applyTo(SubtitleStyle()), PaddingValues(vertical = 16.dp), onChange = {}, onUseSystem = {})
    }
}
