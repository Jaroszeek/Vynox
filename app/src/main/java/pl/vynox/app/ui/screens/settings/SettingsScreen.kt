package pl.vynox.app.ui.screens.settings

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.vynox.app.BuildConfig
import pl.vynox.app.R
import pl.vynox.app.domain.model.AppLanguage
import pl.vynox.app.domain.model.AppSettings
import pl.vynox.app.domain.model.AppTheme
import pl.vynox.app.domain.model.CheckInterval
import pl.vynox.app.domain.model.SegmentAction
import pl.vynox.app.domain.model.SponsorCategory
import pl.vynox.app.domain.model.SubtitlePreset
import pl.vynox.app.domain.model.VideoQuality
import pl.vynox.app.ui.components.PlaybackSpeeds
import pl.vynox.app.ui.components.labelRes
import pl.vynox.app.ui.components.languageName
import pl.vynox.app.ui.components.speedLabel
import pl.vynox.app.ui.glass.ColorPicker
import pl.vynox.app.ui.glass.GlassChip
import pl.vynox.app.ui.glass.GlassSlider
import pl.vynox.app.ui.glass.LocalSnackbarHostState
import pl.vynox.app.ui.glass.VynoxSwitchRow
import pl.vynox.app.ui.screens.update.UpdateUiState
import pl.vynox.app.ui.screens.update.UpdateViewModel
import pl.vynox.app.ui.screens.update.UpdatesSection
import pl.vynox.app.ui.theme.VynoxTheme
import pl.vynox.app.ui.theme.labelRes
import java.time.LocalDate

private val SubtitleLanguages = listOf("", "pl", "en", "de", "es", "fr", "it", "uk", "pt", "ja")

@Composable
fun SettingsRoute(
    contentPadding: PaddingValues,
    onOpenAccount: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenSubtitleStyle: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
    updateViewModel: UpdateViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updates by updateViewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = LocalSnackbarHostState.current
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val text = message.count?.let { resources.getQuantityString(message.res, it, it) } ?: resources.getString(message.res)
            snackbarHostState.showSnackbar(text)
        }
    }
    // Systemowy wybór pliku: bez uprawnień do pamięci, a plik może trafić też do chmury
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(viewModel::exportBackup)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importFile)
    }
    state?.let {
        SettingsScreen(
            state = it,
            updates = updates,
            contentPadding = contentPadding,
            actions = SettingsActions(
                update = viewModel::update,
                setLanguage = viewModel::setLanguage,
                clearSearchHistory = viewModel::clearSearchHistory,
                clearWatchHistory = viewModel::clearWatchHistory,
                clearCache = viewModel::clearCache,
                openAccount = onOpenAccount,
                openAbout = onOpenAbout,
                openSubtitleStyle = onOpenSubtitleStyle,
                exportBackup = { exportLauncher.launch("vynox-${LocalDate.now()}.json") },
                // Takeout zapisuje CSV, a nie każdy menedżer plików zna jego typ, więc bez filtra
                importFile = { importLauncher.launch(arrayOf("*/*")) },
                checkUpdates = updateViewModel::check,
                installUpdate = updateViewModel::install,
            ),
        )
    }
}

class SettingsActions(
    val update: ((AppSettings) -> AppSettings) -> Unit,
    val setLanguage: (AppLanguage) -> Unit,
    val clearSearchHistory: () -> Unit,
    val clearWatchHistory: () -> Unit,
    val clearCache: () -> Unit,
    val openAccount: () -> Unit,
    val openAbout: () -> Unit,
    val openSubtitleStyle: () -> Unit,
    val exportBackup: () -> Unit,
    val importFile: () -> Unit,
    val checkUpdates: () -> Unit,
    val installUpdate: () -> Unit,
)

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    updates: UpdateUiState,
    contentPadding: PaddingValues,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
) {
    val sectionModifier = Modifier.padding(horizontal = 16.dp)
    LazyColumn(modifier.fillMaxSize(), contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { AppearanceSection(state, actions, sectionModifier) }
        item { PlaybackSection(state.settings, actions.update, sectionModifier) }
        item { SubtitlesSection(state.settings, actions, sectionModifier) }
        item { SponsorBlockSection(state.settings, actions.update, sectionModifier) }
        item { DownloadsSection(state.settings, actions.update, sectionModifier) }
        item { NotificationsSection(state.settings, actions.update, sectionModifier) }
        item { AccountSection(state.settings, state.accountName, actions, sectionModifier) }
        item { PrivacySection(state, actions, sectionModifier) }
        item { BackupSection(actions, sectionModifier) }
        item {
            UpdatesSection(
                ui = updates,
                autoCheck = state.settings.updateAutoCheck,
                onAutoCheck = { value -> actions.update { it.copy(updateAutoCheck = value) } },
                onCheck = actions.checkUpdates,
                onInstall = actions.installUpdate,
                modifier = sectionModifier,
            )
        }
        item {
            SettingsSection(R.string.settings_about, sectionModifier) {
                SettingsRow(
                    title = stringResource(R.string.title_about),
                    onClick = actions.openAbout,
                    subtitle = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                )
            }
        }
    }
}

@Composable
private fun AppearanceSection(state: SettingsUiState, actions: SettingsActions, modifier: Modifier) {
    val settings = state.settings
    SettingsSection(R.string.settings_appearance, modifier) {
        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppTheme.entries.forEach { theme ->
                GlassChip(stringResource(theme.labelRes()), theme == settings.theme, { actions.update { it.copy(theme = theme) } })
            }
        }
        if (settings.theme == AppTheme.CUSTOM) {
            Text(stringResource(R.string.settings_accent), style = MaterialTheme.typography.bodyLarge)
            ColorPicker(Color(settings.customAccent), { color -> actions.update { it.copy(customAccent = color.toArgb()) } })
        }
        Text(stringResource(R.string.settings_glass), style = MaterialTheme.typography.bodyLarge)
        GlassSlider(settings.glassTransparency, { value -> actions.update { it.copy(glassTransparency = value) } })
        ChoiceRow(
            title = stringResource(R.string.settings_language),
            options = AppLanguage.entries,
            selected = state.language,
            optionLabel = { stringResource(it.labelRes()) },
            onSelect = actions.setLanguage,
        )
    }
}

@Composable
private fun PlaybackSection(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit, modifier: Modifier) {
    SettingsSection(R.string.settings_playback, modifier) {
        VynoxSwitchRow(
            title = stringResource(R.string.settings_background_playback),
            checked = settings.backgroundPlayback,
            onCheckedChange = { value -> update { it.copy(backgroundPlayback = value) } },
            subtitle = stringResource(R.string.settings_background_playback_summary),
        )
        VynoxSwitchRow(
            title = stringResource(R.string.settings_auto_pip),
            checked = settings.autoPip,
            onCheckedChange = { value -> update { it.copy(autoPip = value) } },
            subtitle = stringResource(R.string.settings_auto_pip_summary),
        )
        VynoxSwitchRow(stringResource(R.string.settings_rotate_fullscreen), settings.fullscreenOnRotate, { value -> update { it.copy(fullscreenOnRotate = value) } })
        ChoiceRow(
            title = stringResource(R.string.settings_quality_wifi),
            options = VideoQuality.entries,
            selected = settings.qualityWifi,
            optionLabel = { qualityLabel(it) },
            onSelect = { value -> update { it.copy(qualityWifi = value) } },
        )
        ChoiceRow(
            title = stringResource(R.string.settings_quality_mobile),
            options = VideoQuality.entries,
            selected = settings.qualityMobile,
            optionLabel = { qualityLabel(it) },
            onSelect = { value -> update { it.copy(qualityMobile = value) } },
        )
        VynoxSwitchRow(stringResource(R.string.settings_audio_only), settings.audioOnlyByDefault, { value -> update { it.copy(audioOnlyByDefault = value) } })
        ChoiceRow(
            title = stringResource(R.string.settings_speed),
            options = PlaybackSpeeds,
            selected = settings.playbackSpeed,
            optionLabel = { speedLabel(it) },
            onSelect = { value -> update { it.copy(playbackSpeed = value) } },
        )
        VynoxSwitchRow(
            title = stringResource(R.string.settings_resume),
            checked = settings.resumePlayback,
            onCheckedChange = { value -> update { it.copy(resumePlayback = value) } },
            subtitle = stringResource(R.string.settings_resume_summary),
        )
        VynoxSwitchRow(stringResource(R.string.settings_autoplay), settings.autoplayNext, { value -> update { it.copy(autoplayNext = value) } })
    }
}

@Composable
private fun SubtitlesSection(settings: AppSettings, actions: SettingsActions, modifier: Modifier) {
    val update = actions.update
    SettingsSection(R.string.settings_captions, modifier) {
        VynoxSwitchRow(stringResource(R.string.settings_subtitles), settings.subtitlesByDefault, { value -> update { it.copy(subtitlesByDefault = value) } })
        ChoiceRow(
            title = stringResource(R.string.settings_subtitle_language),
            options = SubtitleLanguages,
            selected = settings.subtitleLanguage,
            optionLabel = { subtitleLanguageLabel(it) },
            onSelect = { value -> update { it.copy(subtitleLanguage = value) } },
        )
        ChoiceRow(
            title = stringResource(R.string.settings_subtitle_auto_mode),
            options = listOf(false, true),
            selected = settings.subtitleWordByWord,
            optionLabel = { stringResource(if (it) R.string.subtitle_mode_words else R.string.subtitle_mode_phrases) },
            onSelect = { value -> update { it.copy(subtitleWordByWord = value) } },
        )
        VynoxSwitchRow(
            title = stringResource(R.string.settings_subtitle_hide_sounds),
            checked = settings.subtitleHideSounds,
            onCheckedChange = { value -> update { it.copy(subtitleHideSounds = value) } },
            subtitle = stringResource(R.string.settings_subtitle_hide_sounds_summary),
        )
        VynoxSwitchRow(
            title = stringResource(R.string.settings_subtitle_translate),
            checked = settings.subtitleAutoTranslate,
            onCheckedChange = { value -> update { it.copy(subtitleAutoTranslate = value) } },
            subtitle = stringResource(R.string.settings_subtitle_translate_summary),
        )
        SettingsRow(
            title = stringResource(R.string.title_subtitle_style),
            onClick = actions.openSubtitleStyle,
            subtitle = stringResource(SubtitlePreset.of(settings.subtitleStyle)?.labelRes() ?: R.string.subtitle_style_custom),
        )
        VynoxSwitchRow(
            title = stringResource(R.string.settings_subtitle_own_style),
            checked = settings.subtitleOwnStyle,
            onCheckedChange = { value -> update { it.copy(subtitleOwnStyle = value) } },
            subtitle = stringResource(R.string.settings_subtitle_own_style_summary),
        )
    }
}

@Composable
private fun SponsorBlockSection(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit, modifier: Modifier) {
    SettingsSection(R.string.settings_sponsorblock, modifier) {
        VynoxSwitchRow(
            title = stringResource(R.string.settings_sponsorblock_enabled),
            checked = settings.sponsorBlockEnabled,
            onCheckedChange = { value -> update { it.copy(sponsorBlockEnabled = value) } },
            subtitle = stringResource(R.string.settings_sponsorblock_summary),
        )
        SponsorCategory.entries.forEach { category ->
            ChoiceRow(
                title = stringResource(category.labelRes()),
                options = SegmentAction.entries,
                selected = settings.sponsorBlockActions[category] ?: category.defaultAction,
                optionLabel = { stringResource(it.labelRes()) },
                onSelect = { action -> update { it.copy(sponsorBlockActions = it.sponsorBlockActions + (category to action)) } },
                enabled = settings.sponsorBlockEnabled,
            )
        }
    }
}

@Composable
private fun DownloadsSection(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit, modifier: Modifier) {
    SettingsSection(R.string.settings_downloads, modifier) {
        VynoxSwitchRow(stringResource(R.string.settings_download_wifi), settings.downloadWifiOnly, { value -> update { it.copy(downloadWifiOnly = value) } })
        ChoiceRow(
            title = stringResource(R.string.settings_download_quality),
            options = VideoQuality.entries - VideoQuality.AUTO,
            selected = settings.downloadQuality,
            optionLabel = { qualityLabel(it) },
            onSelect = { value -> update { it.copy(downloadQuality = value) } },
        )
    }
}

/** Częstotliwość sprawdzania; same powiadomienia włącza dzwonek przy kanale. */
@Composable
private fun NotificationsSection(settings: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit, modifier: Modifier) {
    SettingsSection(R.string.settings_notifications, modifier) {
        ChoiceRow(
            title = stringResource(R.string.settings_check_interval),
            options = CheckInterval.entries,
            selected = settings.newVideoCheck,
            optionLabel = { stringResource(it.labelRes()) },
            onSelect = { value -> update { it.copy(newVideoCheck = value) } },
        )
    }
}

private fun CheckInterval.labelRes() = when (this) {
    CheckInterval.MIN_15 -> R.string.check_interval_15_min
    CheckInterval.HOUR_1 -> R.string.check_interval_1_hour
    CheckInterval.HOUR_3 -> R.string.check_interval_3_hours
    CheckInterval.HOUR_6 -> R.string.check_interval_6_hours
}

@Composable
private fun AccountSection(settings: AppSettings, accountName: String?, actions: SettingsActions, modifier: Modifier) {
    SettingsSection(R.string.settings_account, modifier) {
        SettingsRow(
            stringResource(if (accountName == null) R.string.settings_sign_in else R.string.title_account),
            onClick = actions.openAccount,
            subtitle = accountName ?: stringResource(R.string.account_signed_out),
        )
        VynoxSwitchRow(
            title = stringResource(R.string.settings_account_playback),
            checked = settings.accountPlaybackFallback,
            onCheckedChange = { value -> actions.update { it.copy(accountPlaybackFallback = value) } },
            subtitle = stringResource(R.string.settings_account_playback_summary),
        )
        VynoxSwitchRow(
            title = stringResource(R.string.settings_account_history),
            checked = settings.accountHistorySync,
            onCheckedChange = { value -> actions.update { it.copy(accountHistorySync = value) } },
            subtitle = stringResource(R.string.settings_account_history_summary),
        )
    }
}

@Composable
private fun PrivacySection(state: SettingsUiState, actions: SettingsActions, modifier: Modifier) {
    val context = LocalContext.current
    SettingsSection(R.string.settings_privacy, modifier) {
        VynoxSwitchRow(
            stringResource(R.string.settings_pause_history),
            state.settings.watchHistoryPaused,
            { value -> actions.update { it.copy(watchHistoryPaused = value) } },
        )
        ConfirmActionRow(
            title = stringResource(R.string.settings_clear_watch),
            confirmTitle = stringResource(R.string.settings_clear_watch_confirm),
            onConfirm = actions.clearWatchHistory,
        )
        ConfirmActionRow(
            title = stringResource(R.string.settings_clear_search),
            confirmTitle = stringResource(R.string.settings_clear_search_confirm),
            onConfirm = actions.clearSearchHistory,
        )
        ConfirmActionRow(
            title = stringResource(R.string.settings_clear_cache),
            confirmTitle = stringResource(R.string.settings_clear_cache_confirm),
            onConfirm = actions.clearCache,
            subtitle = stringResource(R.string.settings_cache_size, Formatter.formatShortFileSize(context, state.cacheBytes)),
        )
    }
}

@Composable
private fun BackupSection(actions: SettingsActions, modifier: Modifier) {
    SettingsSection(R.string.settings_backup, modifier) {
        SettingsRow(stringResource(R.string.backup_export), onClick = actions.exportBackup, subtitle = stringResource(R.string.backup_export_summary))
        SettingsRow(stringResource(R.string.backup_import), onClick = actions.importFile, subtitle = stringResource(R.string.backup_import_summary))
    }
}

@Composable
private fun qualityLabel(quality: VideoQuality): String =
    quality.height?.let { stringResource(R.string.quality_value, it) } ?: stringResource(R.string.quality_auto)

@Composable
private fun subtitleLanguageLabel(tag: String): String =
    if (tag.isEmpty()) stringResource(R.string.subtitle_language_app) else languageName(tag)

@StringRes
private fun AppLanguage.labelRes(): Int = when (this) {
    AppLanguage.SYSTEM -> R.string.language_system
    AppLanguage.POLISH -> R.string.language_polish
    AppLanguage.ENGLISH -> R.string.language_english
}

@StringRes
private fun SegmentAction.labelRes(): Int = when (this) {
    SegmentAction.SKIP -> R.string.sb_action_skip
    SegmentAction.SHOW_BUTTON -> R.string.sb_action_button
    SegmentAction.IGNORE -> R.string.sb_action_ignore
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 1600)
@Composable
private fun SettingsScreenPreview() {
    VynoxTheme {
        SettingsScreen(
            state = SettingsUiState(AppSettings(), AppLanguage.SYSTEM, cacheBytes = 12_345_678),
            updates = UpdateUiState(enabled = true),
            contentPadding = PaddingValues(vertical = 16.dp),
            actions = SettingsActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
        )
    }
}
