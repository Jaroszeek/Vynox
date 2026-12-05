package pl.vynox.app.ui.screens.update

import android.content.Intent
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.vynox.app.R
import pl.vynox.app.data.update.AppRelease
import pl.vynox.app.data.update.UpdateError
import pl.vynox.app.data.update.UpdateState
import pl.vynox.app.ui.components.relativeTimeLabel
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassDialog
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.glass.VynoxSwitchRow
import pl.vynox.app.ui.screens.settings.SettingsSection
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import java.time.Instant
import kotlin.math.roundToInt

/** Okno aktualizacji nad całą aplikacją: nowa wersja, zgoda na instalację, pobieranie, instalacja, błąd. */
@Composable
fun UpdatePrompt(viewModel: UpdateViewModel = hiltViewModel()) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Powrót z systemowego „Instaluj nieznane aplikacje”: install() sprawdza zgodę jeszcze raz
    val unknownSources = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { viewModel.install() }
    UpdateDialog(
        update = ui.update,
        onInstall = viewModel::install,
        onPostpone = viewModel::postpone,
        onAllowInstalls = {
            unknownSources.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
        },
    )
}

@Composable
fun UpdateDialog(update: UpdateState, onInstall: () -> Unit, onPostpone: () -> Unit, onAllowInstalls: () -> Unit) {
    val visible = when (update) {
        is UpdateState.Available -> update.prompt
        is UpdateState.NeedsInstallPermission, is UpdateState.Downloading, is UpdateState.Installing -> true
        // Nieudane ręczne sprawdzenie widać w Ustawieniach, gdzie je uruchomiono
        is UpdateState.Failed -> update.release != null
        else -> false
    }
    // Znikające okno zachowuje ostatnią treść
    var last by remember { mutableStateOf(update) }
    SideEffect { if (visible) last = update }
    val shown = if (visible) update else last
    val release = shown.release
    val version = release?.version.orEmpty()
    val busy = shown is UpdateState.Downloading || shown is UpdateState.Installing
    val colors = VynoxTheme.colors
    GlassDialog(
        visible = visible,
        // Pobieranie i instalacja trwają w tle tak czy inaczej, więc okno zostaje do ich końca
        onDismiss = { if (!busy) onPostpone() },
        title = when (shown) {
            is UpdateState.NeedsInstallPermission -> stringResource(R.string.update_permission_title)
            is UpdateState.Downloading -> stringResource(R.string.update_downloading_title, version)
            is UpdateState.Installing -> stringResource(R.string.update_installing_title, version)
            is UpdateState.Failed -> stringResource(R.string.update_failed_title)
            else -> stringResource(R.string.update_title, version)
        },
        text = when (shown) {
            is UpdateState.NeedsInstallPermission -> stringResource(R.string.update_permission_text)
            is UpdateState.Downloading -> stringResource(R.string.update_downloading_text, (shown.progress * 100).roundToInt(), fileSize(shown.release.apkSize))
            is UpdateState.Installing -> stringResource(R.string.update_installing_text)
            is UpdateState.Failed -> stringResource(shown.error.message())
            else -> null
        },
        content = {
            if (shown is UpdateState.Downloading) {
                Box(Modifier.fillMaxWidth().height(4.dp).clip(VynoxShapes.Pill).background(colors.outline)) {
                    Box(Modifier.fillMaxWidth(shown.progress).fillMaxHeight().background(colors.accent))
                }
            }
            if (shown is UpdateState.Available && release != null) {
                // Opis wydania bywa długi, więc przewija się w oknie
                if (release.notes.isNotBlank()) {
                    Text(release.notes, Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodyMedium)
                }
                Text(stringResource(R.string.update_size, fileSize(release.apkSize)), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
        },
    ) {
        when {
            busy -> Unit
            shown is UpdateState.NeedsInstallPermission -> {
                GlassButton(onPostpone) { Text(stringResource(R.string.update_action_later)) }
                GlassButton(onAllowInstalls, prominent = true) { Text(stringResource(R.string.update_permission_open)) }
            }
            shown is UpdateState.Failed -> {
                GlassButton(onPostpone) { Text(stringResource(R.string.action_close)) }
                if (shown.error.retryable) GlassButton(onInstall, prominent = true) { Text(stringResource(R.string.action_retry)) }
            }
            else -> {
                GlassButton(onPostpone) { Text(stringResource(R.string.update_action_later)) }
                GlassButton(onInstall, prominent = true) { Text(stringResource(R.string.update_action_install)) }
            }
        }
    }
}

/** Sekcja „Aktualizacje” w Ustawieniach: stan, automatyczne sprawdzanie i ręczne sprawdzenie albo instalacja. */
@Composable
fun UpdatesSection(
    ui: UpdateUiState,
    autoCheck: Boolean,
    onAutoCheck: (Boolean) -> Unit,
    onCheck: () -> Unit,
    onInstall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VynoxTheme.colors
    SettingsSection(R.string.settings_updates, modifier) {
        if (!ui.enabled) {
            Text(stringResource(R.string.update_disabled), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        } else {
            val update = ui.update
            val release = update.release
            val checkFailed = update is UpdateState.Failed && release == null
            Text(
                text = when {
                    update is UpdateState.Checking -> stringResource(R.string.update_checking)
                    release != null -> stringResource(R.string.update_available, release.version)
                    checkFailed -> stringResource(R.string.update_check_failed)
                    ui.lastCheck != null -> stringResource(R.string.update_up_to_date, relativeTimeLabel(Instant.ofEpochMilli(ui.lastCheck)))
                    else -> stringResource(R.string.update_never_checked)
                },
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
                color = if (checkFailed) colors.error else colors.textSecondary,
            )
            VynoxSwitchRow(
                title = stringResource(R.string.settings_updates_auto),
                checked = autoCheck,
                onCheckedChange = onAutoCheck,
                subtitle = stringResource(R.string.settings_updates_auto_summary),
            )
            if (release != null) {
                GlassButton(onInstall, Modifier.fillMaxWidth(), enabled = update is UpdateState.Available || update is UpdateState.Failed, prominent = true) {
                    Text(stringResource(R.string.update_install, release.version))
                }
            } else {
                GlassButton(onCheck, Modifier.fillMaxWidth(), enabled = update !is UpdateState.Checking) { Text(stringResource(R.string.settings_updates_check)) }
            }
        }
    }
}

private val UpdateState.release: AppRelease?
    get() = when (this) {
        is UpdateState.Available -> release
        is UpdateState.NeedsInstallPermission -> release
        is UpdateState.Downloading -> release
        is UpdateState.Installing -> release
        is UpdateState.Failed -> release
        else -> null
    }

/** Ponowna próba nie pomoże wydaniu bez pliku APK ani plikowi podpisanemu innym kluczem. */
private val UpdateError.retryable: Boolean
    get() = this != UpdateError.NO_APK && this != UpdateError.SIGNATURE

@StringRes
private fun UpdateError.message(): Int = when (this) {
    UpdateError.NETWORK -> R.string.update_failed_network
    UpdateError.NO_APK -> R.string.update_failed_no_apk
    UpdateError.SIGNATURE -> R.string.update_failed_signature
    UpdateError.INSTALL -> R.string.update_failed_install
    UpdateError.CANCELLED -> R.string.update_failed_cancelled
}

@Composable
private fun fileSize(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

private val PreviewRelease = AppRelease(
    version = "0.24.1",
    versionCode = 2401,
    notes = "• Szybszy start aplikacji\n• Poprawki w historii oglądania",
    apkUrl = "",
    apkSize = 7_600_000,
)

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun UpdateDialogPreview() {
    VynoxTheme {
        GlassScaffold { UpdateDialog(UpdateState.Available(PreviewRelease), onInstall = {}, onPostpone = {}, onAllowInstalls = {}) }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun UpdateDownloadingPreview() {
    VynoxTheme {
        GlassScaffold { UpdateDialog(UpdateState.Downloading(PreviewRelease, 0.42f), onInstall = {}, onPostpone = {}, onAllowInstalls = {}) }
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun UpdatesSectionPreview() {
    VynoxTheme {
        UpdatesSection(
            ui = UpdateUiState(enabled = true, update = UpdateState.Available(PreviewRelease, prompt = false)),
            autoCheck = true,
            onAutoCheck = {},
            onCheck = {},
            onInstall = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
