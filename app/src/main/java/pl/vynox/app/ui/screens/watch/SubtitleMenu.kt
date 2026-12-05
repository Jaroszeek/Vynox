package pl.vynox.app.ui.screens.watch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import pl.vynox.app.R
import pl.vynox.app.ui.components.SheetOption
import pl.vynox.app.ui.glass.GlassBottomSheet
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.glass.GlassSurface
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

private const val SHEET_EXIT_MS = 300L

@Immutable
class SubtitleMenuItem(val label: String, val selected: Boolean, val onClick: () -> Unit)

/** Grupa ścieżek w menu napisów, np. „Napisy” i „Automatyczne”. */
@Immutable
class SubtitleMenuGroup(val title: String, val items: List<SubtitleMenuItem>)

/** Tłumaczenie automatyczne YouTube: wybrane teraz (jeśli jest) i języki, na które można tłumaczyć. */
@Immutable
class SubtitleTranslation(val current: SubtitleMenuItem?, val languages: List<SubtitleMenuItem>)

/** Zawartość menu napisów, niezależna od tego, skąd są ścieżki (Vynox, transmisja czy telewizor). */
@Immutable
class SubtitleMenuModel(
    val off: SubtitleMenuItem,
    val groups: List<SubtitleMenuGroup>,
    /** Informacja zamiast pustej listy albo o braku napisów w preferowanym języku. */
    val message: String? = null,
    /** Ponowne wczytanie, gdy wybrana ścieżka się nie wczytała; [error] mówi, co się nie udało. */
    val onRetry: (() -> Unit)? = null,
    val error: String? = null,
    val translation: SubtitleTranslation? = null,
    /** Otwiera transkrypcję; null, gdy film nie ma napisów. */
    val onTranscript: (() -> Unit)? = null,
)

/** Szklany arkusz z listą ścieżek napisów; zamyka się po wyborze. */
@Composable
fun SubtitleMenu(visible: Boolean, model: SubtitleMenuModel, onDismiss: () -> Unit) {
    val colors = VynoxTheme.colors
    var translating by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (!visible) {
            // Arkusz jeszcze zjeżdża z ekranu; lista ścieżek wraca dopiero, gdy go nie widać
            delay(SHEET_EXIT_MS)
            translating = false
        }
    }
    fun choose(item: SubtitleMenuItem): () -> Unit = {
        item.onClick()
        onDismiss()
    }
    GlassBottomSheet(visible = visible, onDismiss = onDismiss) {
        val translation = model.translation
        if (translating && translation != null) {
            TranslationLanguages(translation.languages, ::choose)
        } else {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.player_subtitles), Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
                model.onTranscript?.let { open ->
                    TextButton(
                        onClick = {
                            onDismiss()
                            open()
                        },
                    ) {
                        Text(stringResource(R.string.transcript_title), color = colors.accent, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            model.onRetry?.let { retry ->
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        model.error ?: stringResource(R.string.subtitles_error),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.error,
                    )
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
                    GroupTitle(group.title)
                    group.items.forEach { SheetOption(it.label, it.selected, choose(it)) }
                }
                if (translation != null) {
                    GroupTitle(stringResource(R.string.subtitles_group_translation))
                    translation.current?.let { SheetOption(it.label, it.selected, choose(it)) }
                    SheetOption(stringResource(R.string.subtitles_translate_to), selected = false) { translating = true }
                }
            }
        }
    }
}

@Composable
private fun GroupTitle(title: String) {
    Text(
        title,
        Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = VynoxTheme.colors.textSecondary,
    )
}

/** Lista języków tłumaczenia z wyszukiwarką; stała wysokość, żeby arkusz nie skakał przy wpisywaniu. */
@Composable
private fun TranslationLanguages(languages: List<SubtitleMenuItem>, choose: (SubtitleMenuItem) -> () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val matching = remember(languages, query) { languages.filter { it.label.contains(query.trim(), ignoreCase = true) } }
    Text(stringResource(R.string.subtitles_translate_to), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
    SheetSearchField(query, { query = it }, stringResource(R.string.subtitles_translate_search))
    LazyColumn(Modifier.height(320.dp).selectableGroup()) {
        items(matching) { SheetOption(it.label, it.selected, choose(it)) }
    }
}

/** Pole wyszukiwania w arkuszach odtwarzacza (języki tłumaczenia, transkrypcja). */
@Composable
internal fun SheetSearchField(query: String, onQueryChange: (String) -> Unit, placeholder: String) {
    val colors = VynoxTheme.colors
    Box(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .background(colors.surface, VynoxShapes.Pill)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (query.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary)
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
    }
}

/** Krótki komunikat o napisach nad obrazem albo błąd wczytania z „Spróbuj ponownie”. */
@Composable
fun SubtitleNoticePill(text: String?, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    val shown = rememberLastNonNull(text)
    // Odstęp od krawędzi obrazu: długi komunikat zawija się w pigułce, zamiast wychodzić poza ekran
    AnimatedVisibility(text != null, modifier.padding(horizontal = 12.dp), enter = fadeIn(), exit = fadeOut()) {
        GlassSurface(shape = VynoxShapes.Pill) {
            Row(Modifier.padding(start = 16.dp, end = if (onRetry == null) 16.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(shown.orEmpty(), Modifier.weight(1f, fill = false).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                if (onRetry != null) {
                    TextButton(onClick = onRetry) {
                        Text(
                            stringResource(R.string.action_retry),
                            color = VynoxTheme.colors.accent,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                        )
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
                    translation = SubtitleTranslation(current = null, languages = emptyList()),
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
