package pl.vynox.app.ui.screens.watch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.vynox.app.R
import pl.vynox.app.ui.components.SheetOption
import pl.vynox.app.ui.glass.GlassBottomSheet
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.glass.GlassSurface
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

@Immutable
class SubtitleMenuItem(val label: String, val selected: Boolean, val onClick: () -> Unit)

/** Grupa ścieżek w menu napisów, np. „Napisy” i „Automatyczne”. */
@Immutable
class SubtitleMenuGroup(val title: String, val items: List<SubtitleMenuItem>)

/** Zawartość menu napisów, niezależna od tego, skąd są ścieżki (Vynox, transmisja czy telewizor). */
@Immutable
class SubtitleMenuModel(
    val off: SubtitleMenuItem,
    val groups: List<SubtitleMenuGroup>,
    /** Informacja zamiast pustej listy albo o braku napisów w preferowanym języku. */
    val message: String? = null,
    /** Ponowne wczytanie, gdy wybrana ścieżka się nie wczytała. */
    val onRetry: (() -> Unit)? = null,
)

/** Szklany arkusz z listą ścieżek napisów; zamyka się po wyborze. */
@Composable
fun SubtitleMenu(visible: Boolean, model: SubtitleMenuModel, onDismiss: () -> Unit) {
    val colors = VynoxTheme.colors
    fun choose(item: SubtitleMenuItem): () -> Unit = {
        item.onClick()
        onDismiss()
    }
    GlassBottomSheet(visible = visible, onDismiss = onDismiss) {
        Text(stringResource(R.string.player_subtitles), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
        model.onRetry?.let { retry ->
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.subtitles_error), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.error)
                TextButton(onClick = retry) {
                    Text(stringResource(R.string.action_retry), color = colors.accent, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        model.message?.let {
            Text(it, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        }
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()).selectableGroup()) {
            if (model.groups.isNotEmpty()) SheetOption(model.off.label, model.off.selected, choose(model.off))
            model.groups.forEach { group ->
                Text(
                    group.title,
                    Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary,
                )
                group.items.forEach { SheetOption(it.label, it.selected, choose(it)) }
            }
        }
    }
}

/** Krótki komunikat o napisach nad obrazem albo błąd wczytania z „Spróbuj ponownie”. */
@Composable
fun SubtitleNoticePill(text: String?, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    val shown = rememberLastNonNull(text)
    AnimatedVisibility(text != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        GlassSurface(shape = VynoxShapes.Pill) {
            Row(Modifier.padding(start = 16.dp, end = if (onRetry == null) 16.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(shown.orEmpty(), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                if (onRetry != null) {
                    TextButton(onClick = onRetry) {
                        Text(stringResource(R.string.action_retry), color = VynoxTheme.colors.accent, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 520)
@Composable
private fun SubtitleMenuPreview() {
    VynoxTheme {
        GlassScaffold {
            SubtitleMenu(
                visible = true,
                model = SubtitleMenuModel(
                    off = SubtitleMenuItem(stringResource(R.string.player_subtitles_off), false) {},
                    groups = listOf(
                        SubtitleMenuGroup(stringResource(R.string.player_subtitles), listOf(SubtitleMenuItem(stringResource(R.string.language_polish), true) {})),
                        SubtitleMenuGroup(stringResource(R.string.subtitles_group_auto), listOf(SubtitleMenuItem(stringResource(R.string.language_english), false) {})),
                    ),
                    onRetry = {},
                ),
                onDismiss = {},
            )
        }
    }
}

@Preview(backgroundColor = 0xFF303036, showBackground = true)
@Composable
private fun SubtitleNoticePillPreview() {
    VynoxTheme {
        Column(Modifier.padding(16.dp)) {
            SubtitleNoticePill(stringResource(R.string.subtitles_notice_off), onRetry = null)
            SubtitleNoticePill(stringResource(R.string.subtitles_error), onRetry = {}, Modifier.padding(top = 8.dp))
        }
    }
}
