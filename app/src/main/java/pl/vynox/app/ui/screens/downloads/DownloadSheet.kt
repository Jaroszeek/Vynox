package pl.vynox.app.ui.screens.downloads

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.data.download.DownloadOption
import pl.vynox.app.domain.model.AudioTrack
import pl.vynox.app.domain.model.SubtitleTrack
import pl.vynox.app.player.placeholderVideo
import pl.vynox.app.ui.components.MenuRow
import pl.vynox.app.ui.components.languageName
import pl.vynox.app.ui.components.messageRes
import pl.vynox.app.ui.glass.GlassBottomSheet
import pl.vynox.app.ui.glass.GlassChip
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.glass.LocalSnackbarHostState
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

/**
 * „Pobierz”: jakości z szacowanym rozmiarem albo, gdy film już jest w Pobranych, jego stan i usuwanie.
 * Przy pierwszym pobieraniu prosi o powiadomienia (postęp widać w powiadomieniu).
 */
@Composable
fun DownloadSheet(
    target: DownloadTarget?,
    onChoose: (DownloadOption) -> Unit,
    onToggleSubtitle: (String) -> Unit,
    onDownloadSubtitles: () -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val started = stringResource(R.string.download_started)
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    // Na czas animacji zamykania zostaje ostatnia zawartość
    var shown by remember { mutableStateOf(target) }
    LaunchedEffect(target) { if (target != null) shown = target }
    GlassBottomSheet(visible = target != null, onDismiss = onDismiss) {
        Text(
            stringResource(R.string.action_download),
            Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        shown?.let { current ->
            Text(
                current.video.title,
                Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = VynoxTheme.colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            SheetContent(
                current,
                onChoose = { option ->
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    onChoose(option)
                    scope.launch { snackbar.showSnackbar(started) }
                },
                onToggleSubtitle = onToggleSubtitle,
                onDownloadSubtitles = onDownloadSubtitles,
                onRemove = { onRemove(current.video.id) },
            )
        }
    }
}

@Composable
private fun SheetContent(
    target: DownloadTarget,
    onChoose: (DownloadOption) -> Unit,
    onToggleSubtitle: (String) -> Unit,
    onDownloadSubtitles: () -> Unit,
    onRemove: () -> Unit,
) {
    val existing = target.existing
    val options = target.options
    when {
        existing != null -> {
            Text(
                downloadStatus(existing),
                Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
            // Napisy da się dobrać także do filmu pobranego wcześniej
            SubtitleChoice(target, onToggleSubtitle)
            if (target.selectedSubtitles.isNotEmpty() && target.subtitles.isNotEmpty()) {
                MenuRow(R.drawable.ic_subtitles, stringResource(R.string.download_subtitles_get), onDownloadSubtitles)
            }
            MenuRow(R.drawable.ic_delete, stringResource(R.string.download_remove), onRemove)
        }
        target.error != null -> SheetMessage(stringResource(target.error.messageRes()))
        options == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(28.dp), color = VynoxTheme.colors.accent)
        }
        options.isEmpty() -> SheetMessage(stringResource(R.string.download_unavailable))
        else -> {
            SubtitleChoice(target, onToggleSubtitle)
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                itemsIndexed(options) { index, option -> OptionRow(option, isDefault = index == target.defaultIndex) { onChoose(option) } }
            }
        }
    }
}

/** Napisy do pobrania razem z filmem: przewijany rząd ścieżek, zaznaczone z góry stoją na początku. */
@Composable
private fun SubtitleChoice(target: DownloadTarget, onToggle: (String) -> Unit) {
    if (target.subtitles.isEmpty()) return
    Text(
        stringResource(R.string.player_subtitles),
        Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp),
        style = MaterialTheme.typography.labelMedium,
        color = VynoxTheme.colors.textSecondary,
    )
    LazyRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(target.subtitles, key = { it.key }) { track ->
            val language = languageName(track.languageTag)
            GlassChip(
                label = if (track.isAutoGenerated) stringResource(R.string.subtitles_auto_short, language) else language,
                selected = track.key in target.selectedSubtitles,
                onClick = { onToggle(track.key) },
            )
        }
    }
}

@Composable
private fun SheetMessage(text: String) {
    Text(
        text,
        Modifier.fillMaxWidth().padding(24.dp),
        style = MaterialTheme.typography.bodyLarge,
        color = VynoxTheme.colors.textSecondary,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun OptionRow(option: DownloadOption, isDefault: Boolean, onClick: () -> Unit) {
    val colors = VynoxTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(if (option.height == null) R.drawable.ic_audio_only else R.drawable.ic_download), contentDescription = null)
        Text(qualityLabel(option.height), style = MaterialTheme.typography.bodyLarge)
        if (isDefault) {
            Text(
                stringResource(R.string.download_default),
                Modifier.background(colors.accent.copy(alpha = 0.16f), VynoxShapes.Pill).padding(horizontal = 8.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = colors.accent,
            )
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            if (option.bytes > 0) Text(fileSize(option.bytes), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 420)
@Composable
private fun DownloadSheetPreview() {
    VynoxTheme {
        GlassScaffold {
            val video = placeholderVideo("v1").copy(title = "Never Gonna Give You Up")
            val audio = AudioTrack("", 251, null, "opus", 160_000, null, null, null, null, null, null)
            val options = listOf(
                DownloadOption(1080, null, audio, 120_000_000, 4_000_000),
                DownloadOption(720, null, audio, 60_000_000, 4_000_000),
                DownloadOption(null, null, audio, 0, 4_000_000),
            )
            val subtitles = listOf(SubtitleTrack("", "pl", "", false), SubtitleTrack("", "en", "", true))
            DownloadSheet(DownloadTarget(video, options, defaultIndex = 1, subtitles = subtitles, selectedSubtitles = setOf("pl")), {}, {}, {}, {}, {})
        }
    }
}
