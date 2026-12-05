package pl.vynox.app.ui.screens.watch

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.text.Cue
import pl.vynox.app.R
import pl.vynox.app.domain.model.CueAlign
import pl.vynox.app.domain.model.CuePlacement
import pl.vynox.app.domain.model.CueSpan
import pl.vynox.app.domain.model.SubtitleCue
import pl.vynox.app.domain.model.SubtitleEdge
import pl.vynox.app.domain.model.SubtitleFont
import pl.vynox.app.domain.model.SubtitleStyle
import pl.vynox.app.ui.theme.VynoxTheme
import kotlin.math.roundToInt

/** Tryb odtwarzacza: od niego zależy wielkość napisów względem obrazu i ich marginesy. */
enum class SubtitleMode(val fontFraction: Float, val widthFraction: Float, val marginFraction: Float) {
    // Ułamki dobrane tak, żeby linia 42 znaków mieściła się w szerokości: im mniejszy obraz, tym większy tekst względem niego
    EMBEDDED(fontFraction = 0.07f, widthFraction = 0.94f, marginFraction = 0.05f),
    FULLSCREEN(fontFraction = 0.05f, widthFraction = 0.8f, marginFraction = 0.05f),
    PIP(fontFraction = 0.08f, widthFraction = 0.96f, marginFraction = 0.025f),
}

/** Miejsce zajęte przez kontrolki i nakładki, liczone od krawędzi odtwarzacza. */
@Immutable
data class SubtitleObstacles(val top: Dp = 0.dp, val bottom: Dp = 0.dp, val sides: Dp = 0.dp)

// Poza PiP tekst nie schodzi poniżej czytelnego minimum, nawet gdy obraz jest bardzo mały
private val MinFontSize = 11.dp

// Na filmie HDR pełna biel obok jasnego obrazu razi, więc tekst jest o ton ciemniejszy
private const val HDR_DIM = 0.15f

// Poniżej tej jasności tekst jest „ciemny”: obrys, cień i tło robią się wtedy białe
private const val DARK_TEXT_LUMINANCE = 0.18f

/** Kolor tekstu bez krycia: krycie obejmuje całe litery razem z krawędzią, więc nakłada je warstwa. */
internal fun SubtitleStyle.textColor(): Color = Color(0xFF000000 or color.toLong())

/** Kolor obrysu, cienia i tła: przeciwny do tekstu, żeby każdy kolor liter dało się przeczytać. */
internal fun SubtitleStyle.backingColor(): Color = if (textColor().luminance() < DARK_TEXT_LUMINANCE) Color.White else Color.Black
private val MoveSpring = spring<Dp>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)

/** Prostokąt obrazu filmu wpisanego w odtwarzacz (jak `ContentScale.Fit`); bez znanych proporcji cały odtwarzacz. */
internal fun videoRect(box: Size, aspect: Float?): Rect {
    if (aspect == null || aspect <= 0f || box.width <= 0f || box.height <= 0f) return Rect(Offset.Zero, box)
    val width = minOf(box.width, box.height * aspect)
    val height = width / aspect
    return Rect(Offset((box.width - width) / 2, (box.height - height) / 2), Size(width, height))
}

/**
 * Obszar na napisy: obraz filmu przycięty do bezpiecznej części ekranu ([safe]: bez wycięcia aparatu
 * i pasków systemu) i pomniejszony o margines. Zostaje wyśrodkowany na obrazie, więc wycięcie z jednej
 * strony zwęża go z obu. Przy pionowym filmie z czarnymi pasami po bokach tekst może wyjść na pasy, do
 * szerokości kadru 16:9, bo w wąskim obrazie każda kwestia miałaby kilka linii.
 */
internal fun subtitleArea(video: Rect, safe: Rect, mode: SubtitleMode): Rect {
    val widened = maxOf(video.width, minOf(safe.width, video.height * 16f / 9f))
    val center = video.center.x
    val half = minOf(widened / 2, center - safe.left, safe.right - center)
    val margin = video.height * mode.marginFraction
    return Rect(center - half + margin, maxOf(video.top, safe.top) + margin, center + half - margin, minOf(video.bottom, safe.bottom) - margin)
}

/** Miejsce kwestii z pozycją autora: punkt zaczepienia w obszarze, a całość dosunięta tak, żeby nie wyszła poza [limits]. */
internal fun placedOffset(placement: CuePlacement, block: Size, area: Rect, limits: Rect): Offset {
    val x = area.left + area.width * placement.x - block.width * placement.anchorX
    val y = area.top + area.height * placement.y - block.height * placement.anchorY
    return Offset(
        x.coerceIn(limits.left, maxOf(limits.left, limits.right - block.width)),
        y.coerceIn(limits.top, maxOf(limits.top, limits.bottom - block.height)),
    )
}

/** Napisy transmisji z odtwarzacza Media3; linie zostają jak u nadawcy, bo tekst dopisuje się na żywo. */
internal fun List<Cue>.toSubtitleCues(): List<SubtitleCue> =
    mapNotNull { cue -> cue.text?.toString()?.trim()?.takeIf(String::isNotEmpty)?.let { SubtitleCue(0, 0, it) } }

/**
 * Napisy nad obrazem w wyglądzie z ustawień ([style]; domyślnie biały tekst z czarnym obrysem i miękkim
 * cieniem, bez tła). Wielkość liczy się od obrazu filmu, nie od okna. Kwestie stoją u dołu obrazu (albo
 * wyżej, według ustawień) lub tam, gdzie chciał autor, zawsze w bezpiecznym obszarze, i sprężyście
 * ustępują kontrolkom oraz nakładkom ([obstacles]).
 */
@Composable
fun SubtitleOverlay(
    cues: List<SubtitleCue>,
    mode: SubtitleMode,
    videoAspect: Float?,
    obstacles: SubtitleObstacles,
    modifier: Modifier = Modifier,
    hdr: Boolean = false,
    style: SubtitleStyle = SubtitleStyle(),
) {
    // Animacja trwa także bez kwestii na ekranie, żeby następna pojawiła się już we właściwym miejscu
    val top by animateDpAsState(obstacles.top, MoveSpring, label = "subtitlesTop")
    val bottom by animateDpAsState(obstacles.bottom, MoveSpring, label = "subtitlesBottom")
    if (cues.isEmpty()) return
    val insets = when (mode) {
        SubtitleMode.FULLSCREEN -> WindowInsets.safeDrawing
        // Odtwarzacz zaczyna się pod paskiem stanu, więc zostają tylko boki (wycięcie aparatu w poziomie)
        SubtitleMode.EMBEDDED -> WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
        SubtitleMode.PIP -> WindowInsets(0)
    }
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    // TalkBack nie czyta każdej kwestii
    BoxWithConstraints(modifier.fillMaxSize().clearAndSetSemantics {}) {
        val box = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val video = videoRect(box, videoAspect)
        val safe = Rect(
            left = insets.getLeft(density, direction).toFloat(),
            top = insets.getTop(density).toFloat(),
            right = box.width - insets.getRight(density, direction),
            bottom = box.height - insets.getBottom(density),
        )
        val area = subtitleArea(video, safe, mode)
        val minFont = if (mode == SubtitleMode.PIP) 0f else with(density) { MinFontSize.toPx() }
        val fontPx = maxOf(minOf(video.width, video.height) * mode.fontFraction * style.size, minFont)
        Layout(content = { cues.forEach { CueText(it, fontPx, hdr, style) } }) { measurables, constraints ->
            // Szerokość tekstu liczona od obszaru przed odjęciem marginesów, czyli od obrazu (albo kadru 16:9)
            val frame = area.width + 2 * video.height * mode.marginFraction
            val maxWidth = minOf(area.width, frame * mode.widthFraction) - 2 * obstacles.sides.toPx()
            val placeables = measurables.map { it.measure(Constraints(maxWidth = maxWidth.roundToInt().coerceAtLeast(0))) }
            layout(constraints.maxWidth, constraints.maxHeight) {
                // Odczyt animowanych wartości dopiero przy układaniu: ruch nie przelicza tekstu od nowa
                val limits = Rect(area.left, maxOf(area.top, top.toPx()), area.right, minOf(area.bottom, box.height - bottom.toPx()))
                // Położenie z ustawień przesuwa cały stos kwestii w górę, w granicach wolnego miejsca
                val stackHeight = cues.indices.sumOf { if (cues[it].placement == null) placeables[it].height else 0 }
                var stackBottom = limits.bottom - style.position * (limits.height - stackHeight).coerceAtLeast(0f)
                for (index in cues.indices.reversed()) {
                    val placeable = placeables[index]
                    val placement = cues[index].placement
                    val position = if (placement == null) {
                        stackBottom -= placeable.height
                        Offset(area.center.x - placeable.width / 2f, stackBottom)
                    } else {
                        placedOffset(placement, Size(placeable.width.toFloat(), placeable.height.toFloat()), area, limits)
                    }
                    placeable.place(position.x.roundToInt(), position.y.roundToInt())
                }
            }
        }
    }
}

@Composable
private fun CueText(cue: SubtitleCue, fontPx: Float, hdr: Boolean, style: SubtitleStyle) {
    val density = LocalDensity.current
    val fontSize = with(density) { fontPx.toSp() }
    val base = MaterialTheme.typography.titleMedium
    val text = base.copy(
        fontSize = fontSize,
        lineHeight = fontSize * 1.25f,
        fontFamily = when (style.font) {
            SubtitleFont.MANROPE -> base.fontFamily
            SubtitleFont.SYSTEM -> FontFamily.SansSerif
            SubtitleFont.SERIF -> FontFamily.Serif
            SubtitleFont.MONOSPACE -> FontFamily.Monospace
        },
        // Gdy linia nie mieści się w obrazie, ekran zawija ją równo, zamiast wypuszczać poza kadr
        lineBreak = LineBreak.Heading,
        textAlign = when (cue.placement?.align) {
            CueAlign.START -> TextAlign.Start
            CueAlign.END -> TextAlign.End
            else -> TextAlign.Center
        },
    )
    val backing = style.backingColor()
    val fill = style.textColor().let { if (hdr) lerp(it, Color.Black, HDR_DIM) else it }
    val lift = Offset(fontPx * 0.04f, fontPx * 0.04f)
    // Warstwa pod literami (obrys albo druga połowa wytłoczenia) i cień samych liter, według krawędzi z ustawień
    val (under, shadow) = when (style.edge) {
        SubtitleEdge.NONE -> null to null
        SubtitleEdge.OUTLINE -> text.copy(
            drawStyle = Stroke(width = fontPx * 0.16f, join = StrokeJoin.Round),
            shadow = Shadow(backing.copy(alpha = 0.6f), Offset(0f, fontPx * 0.05f), blurRadius = fontPx * 0.18f),
        ) to null
        SubtitleEdge.SHADOW -> null to Shadow(backing.copy(alpha = 0.9f), lift * 2f, blurRadius = fontPx * 0.12f)
        // Wytłoczenie jak w systemowych napisach Androida: jasna krawędź z jednej strony, ciemna z drugiej
        SubtitleEdge.RAISED -> text.copy(shadow = Shadow(Color.White.copy(alpha = 0.9f), -lift, fontPx * 0.04f)) to
            Shadow(backing.copy(alpha = 0.9f), lift, fontPx * 0.04f)
        SubtitleEdge.DEPRESSED -> text.copy(shadow = Shadow(backing.copy(alpha = 0.9f), -lift, fontPx * 0.04f)) to
            Shadow(Color.White.copy(alpha = 0.9f), lift, fontPx * 0.04f)
    }
    // Rozmycia szkła za tekstem nie ma nigdy: najwyżej jednolite tło
    val background = if (style.background > 0f) {
        Modifier
            .background(backing.copy(alpha = style.background), RoundedCornerShape(fontPx * 0.2f))
            .padding(horizontal = with(density) { (fontPx * 0.4f).toDp() }, vertical = with(density) { (fontPx * 0.1f).toDp() })
    } else {
        Modifier
    }
    // Krycie na całej warstwie: półprzezroczyste litery nie odsłaniają wtedy obrysu pod sobą
    Box(background.graphicsLayer { alpha = style.opacity }) {
        // Obrys jest w kolorze tła liter; warstwa wytłoczenia w ich własnym, żeby spod liter nie wystawała ciemna obwódka
        val underColor = if (style.edge == SubtitleEdge.OUTLINE) backing else fill
        if (under != null) Text(remember(cue) { cue.styled(colors = false) }, color = underColor, style = under)
        Text(remember(cue) { cue.styled(colors = true) }, color = fill, style = text.copy(shadow = shadow))
    }
}

/**
 * Tekst ze stylami autora; warstwa pod literami dostaje tylko krój (pogrubienie, kursywa), bo jej kolor
 * ma zostać. Słowa, które jeszcze nie padły ([SubtitleCue.shown]), są przezroczyste, ale trzymają układ.
 */
private fun SubtitleCue.styled(colors: Boolean): AnnotatedString = buildAnnotatedString {
    append(text)
    spans.forEach { span -> addStyle(span.style(colors), span.start.coerceAtMost(text.length), span.end.coerceAtMost(text.length)) }
    if (shown < text.length) addStyle(SpanStyle(color = Color.Transparent, shadow = Shadow(Color.Transparent)), shown.coerceAtLeast(0), text.length)
}

private fun CueSpan.style(colors: Boolean) = SpanStyle(
    color = if (colors && color != null) Color(0xFF000000 or color.toLong()) else Color.Unspecified,
    fontWeight = if (bold) FontWeight.ExtraBold else null,
    fontStyle = if (italic) FontStyle.Italic else null,
)

@Preview(widthDp = 400)
@Composable
private fun SubtitleOverlayPreview() {
    VynoxTheme {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF7A8CA3))) {
            SubtitleOverlay(
                cues = listOf(SubtitleCue(0, 0, stringResource(R.string.settings_resume_summary))),
                mode = SubtitleMode.EMBEDDED,
                videoAspect = 16f / 9f,
                obstacles = SubtitleObstacles(),
            )
        }
    }
}

@Preview(widthDp = 400)
@Composable
private fun SubtitleOverlayAuthorPreview() {
    val top = CuePlacement(anchorX = 0.5f, anchorY = 0f, x = 0.5f, y = 0f, align = CueAlign.CENTER)
    VynoxTheme {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFFE8E2D0))) {
            SubtitleOverlay(
                cues = listOf(
                    SubtitleCue(0, 0, stringResource(R.string.player_live), placement = top),
                    SubtitleCue(0, 0, stringResource(R.string.subtitles_error), listOf(CueSpan(0, 2, bold = false, italic = true, color = 0xFFE066))),
                ),
                mode = SubtitleMode.EMBEDDED,
                videoAspect = 16f / 9f,
                obstacles = SubtitleObstacles(top = 56.dp, bottom = 76.dp),
                hdr = true,
            )
        }
    }
}
