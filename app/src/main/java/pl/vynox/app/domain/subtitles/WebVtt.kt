package pl.vynox.app.domain.subtitles

import pl.vynox.app.domain.model.CueAlign
import pl.vynox.app.domain.model.CuePlacement
import pl.vynox.app.domain.model.SubtitleCue
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Kwestie jako WebVTT dla telewizora: te same oczyszczone teksty i linie co w telefonie, a pozycja autora
 * w ustawieniach kwestii. Kolory i krój od autora zostają w telefonie; wygląd na telewizorze daje styl z ustawień.
 */
fun webVtt(cues: List<SubtitleCue>): String = buildString {
    append("WEBVTT\n")
    cues.filter { it.endMs > it.startMs }.forEach { cue ->
        append('\n').append(timestamp(cue.startMs)).append(" --> ").append(timestamp(cue.endMs))
        cue.placement?.let { append(' ').append(cueSettings(it)) }
        append('\n').append(escape(cue.text)).append('\n')
    }
}

private fun timestamp(ms: Long): String =
    String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1_000 % 60, ms % 1_000)

// Punkt zaczepienia kwestii to w WebVTT wyrównanie linii (pion) i pozycji (poziom)
private fun cueSettings(placement: CuePlacement): String {
    val lineAlign = anchor(placement.anchorY, "start", "center", "end")
    val positionAlign = anchor(placement.anchorX, "line-left", "center", "line-right")
    val align = when (placement.align) {
        CueAlign.START -> "start"
        CueAlign.CENTER -> "center"
        CueAlign.END -> "end"
    }
    return "line:${percent(placement.y)}%,$lineAlign position:${percent(placement.x)}%,$positionAlign align:$align"
}

private fun anchor(value: Float, low: String, middle: String, high: String): String = when {
    value < 0.25f -> low
    value > 0.75f -> high
    else -> middle
}

private fun percent(fraction: Float): Int = (fraction * 100).roundToInt().coerceIn(0, 100)

// Znaki składni WebVTT; po zamianie „>” w tekście nie zostanie też zakazane „-->”
private fun escape(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
