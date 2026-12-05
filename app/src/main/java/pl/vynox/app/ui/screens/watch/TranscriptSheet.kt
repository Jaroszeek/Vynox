package pl.vynox.app.ui.screens.watch

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.domain.model.SubtitleCue
import pl.vynox.app.domain.model.SubtitleTrack
import pl.vynox.app.ui.components.formatDuration
import pl.vynox.app.ui.components.languageName
import pl.vynox.app.ui.glass.GlassBottomSheet
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

private const val POSITION_TICK_MS = 500L

// Bieżąca kwestia stoi kilka wierszy od góry, żeby było widać, co padło przed chwilą
private const val ROWS_ABOVE_CURRENT = 2

/** Transkrypcja filmu: [loading] w trakcie wczytywania, a potem [cues] albo null, gdy się nie udało. */
@Immutable
data class TranscriptState(val loading: Boolean = false, val track: SubtitleTrack? = null, val cues: List<SubtitleCue>? = null)

/**
 * Szklany arkusz z całą treścią napisów: bieżąca kwestia jest podświetlona i lista sama za nią podąża,
 * dopóki nie przewinie się jej ręką; dotknięcie kwestii przenosi film do tej chwili.
 */
@Composable
fun TranscriptSheet(state: TranscriptState?, player: Player?, onRetry: () -> Unit, onDismiss: () -> Unit) {
    // Na czas animacji zamykania zostaje ostatnia zawartość
    var shown by remember { mutableStateOf(state) }
    LaunchedEffect(state) { if (state != null) shown = state }
    GlassBottomSheet(visible = state != null, onDismiss = onDismiss) {
        val current = shown
        val cues = current?.cues
        TranscriptHeader(current?.track, cues)
        when {
            current == null || current.loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), color = VynoxTheme.colors.accent)
            }
            cues == null -> Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.subtitles_error), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = VynoxTheme.colors.error)
                TextButton(onClick = onRetry) {
                    Text(stringResource(R.string.action_retry), color = VynoxTheme.colors.accent, style = MaterialTheme.typography.labelLarge)
                }
            }
            else -> TranscriptList(cues, player)
        }
    }
}

@Composable
private fun TranscriptHeader(track: SubtitleTrack?, cues: List<SubtitleCue>?) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.transcript_title)
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            track?.let { languageName(it.languageTag) }.orEmpty(),
            Modifier.weight(1f).padding(horizontal = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = VynoxTheme.colors.textSecondary,
        )
        if (!cues.isNullOrEmpty()) {
            // System od Androida 13 sam potwierdza skopiowanie
            TextButton(onClick = { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(title, transcriptText(cues)))) } }) {
                Text(stringResource(R.string.transcript_copy), color = VynoxTheme.colors.accent, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Transkrypcja jako tekst do schowka: jedna kwestia w linii, z czasem na początku. */
internal fun transcriptText(cues: List<SubtitleCue>): String = cues.joinToString("\n") { "${formatDuration(it.startMs)} ${it.text.singleLine()}" }

// Podział na linie i twarde spacje służą rysowaniu na obrazie; w liście i w schowku kwestia jest zwykłym zdaniem
private fun String.singleLine(): String = replace('\n', ' ').replace(Char(0xA0), ' ')

@Composable
private fun TranscriptList(cues: List<SubtitleCue>, player: Player?) {
    var query by rememberSaveable { mutableStateOf("") }
    val rows = remember(cues, query) { if (query.isBlank()) cues else cues.filter { it.text.singleLine().contains(query.trim(), ignoreCase = true) } }
    val positionMs by produceState(0L, player) {
        while (player != null) {
            value = player.currentPosition
            delay(POSITION_TICK_MS)
        }
    }
    val current = remember(cues, positionMs) { cues.lastOrNull { it.startMs <= positionMs } }
    val list = rememberLazyListState()
    var following by remember { mutableStateOf(true) }
    // Ręczne przewinięcie zatrzymuje podążanie za filmem; wraca po dotknięciu kwestii
    LaunchedEffect(list) { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) following = false } }
    LaunchedEffect(current, following, rows) {
        val index = rows.indexOf(current)
        if (following && query.isBlank() && index >= 0) list.animateScrollToItem((index - ROWS_ABOVE_CURRENT).coerceAtLeast(0))
    }
    SheetSearchField(query, { query = it }, stringResource(R.string.transcript_search))
    // Stała wysokość, żeby arkusz nie skakał przy wpisywaniu
    LazyColumn(Modifier.height(360.dp), state = list) {
        if (rows.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.transcript_no_matches),
                    Modifier.padding(24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = VynoxTheme.colors.textSecondary,
                )
            }
        }
        itemsIndexed(rows) { _, cue ->
            TranscriptRow(cue, active = cue === current) {
                player?.seekTo(cue.startMs)
                following = true
            }
        }
    }
}

@Composable
private fun TranscriptRow(cue: SubtitleCue, active: Boolean, onClick: () -> Unit) {
    val colors = VynoxTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(VynoxShapes.Small)
            .background(if (active) colors.accent.copy(alpha = 0.14f) else colors.accent.copy(alpha = 0f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            formatDuration(cue.startMs),
            Modifier.width(52.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (active) colors.accent else colors.textSecondary,
        )
        Text(cue.text.singleLine(), style = MaterialTheme.typography.bodyMedium, color = if (active) colors.textPrimary else colors.textSecondary)
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 560)
@Composable
private fun TranscriptSheetPreview() {
    VynoxTheme {
        GlassScaffold {
            val cues = listOf(SubtitleCue(0, 2_000, stringResource(R.string.subtitle_preview_text)), SubtitleCue(65_000, 68_000, stringResource(R.string.settings_resume_summary)))
            TranscriptSheet(TranscriptState(track = SubtitleTrack("", "pl", "", false), cues = cues), player = null, onRetry = {}, onDismiss = {})
        }
    }
}
