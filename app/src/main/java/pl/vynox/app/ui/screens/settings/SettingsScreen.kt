package pl.vynox.app.ui.screens.settings

import android.text.format.Formatter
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
import androidx.compose.ui.platform.LocalConfiguration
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
import pl.vynox.app.domain.model.SegmentAction
import pl.vynox.app.domain.model.SponsorCategory
import pl.vynox.app.domain.model.VideoQuality
import pl.vynox.app.ui.glass.ColorPicker
import pl.vynox.app.ui.glass.GlassChip
import pl.vynox.app.ui.glass.GlassSlider
import pl.vynox.app.ui.glass.LocalSnackbarHostState
import pl.vynox.app.ui.glass.VynoxSwitchRow
import pl.vynox.app.ui.theme.VynoxTheme
import pl.vynox.app.ui.theme.labelRes
import java.text.NumberFormat
import java.util.Locale

private val Speeds = (1..8).map { it * 0.25f }
private val SubtitleLanguages = listOf("", "pl", "en", "de", "es", "fr", "it", "uk", "pt", "ja")

@Composable
fun SettingsRoute(
    contentPadding: PaddingValues,
    onOpenAccount: () -> Unit,
    onOpenAbout: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = LocalSnackbarHostState.current
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(resources.getString(it)) }
    }
    state?.let {
        SettingsScreen(
            state = it,
            contentPadding = contentPadding,
            actions = SettingsActions(
                update = viewModel::update,
                setLanguage = viewModel::setLanguage,
                clearSearchHistory = viewModel::clearSearchHistory,
                clearCache = viewModel::clearCache,
                openAccount = onOpenAccount,
                openAbout = onOpenAbout,
            ),
        )
    }
}

class SettingsActions(
    val update: ((AppSettings) -> AppSettings) -> Unit,
    val setLanguage: (AppLanguage) -> Unit,
    val clearSearchHistory: () -> Unit,
    val clearCache: () -> Unit,
    val openAccount: () -> Unit,
    val openAbout: () -> Unit,
)

@Composable
fun SettingsScreen(state: SettingsUiState, contentPadding: PaddingValues, actions: SettingsActions, modifier: Modifier = Modifier) {
    val sectionModifier = Modifier.padding(horizontal = 16.dp)
    LazyColumn(modifier.fillMaxSize(), contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { AppearanceSection(state, actions, sectionModifier) }
        item { PlaybackSection(state.settings, actions.update, sectionModifier) }
        item { SponsorBlockSection(state.settings, actions.update, sectionModifier) }
        item { DownloadsSection(state.settings, actions.update, sectionModifier) }
        item { AccountSection(state.settings, actions, sectionModifier) }
        item { PrivacySection(state, actions, sectionModifier) }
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
            options = Speeds,
            selected = settings.playbackSpeed,
            optionLabel = { speedLabel(it) },
            onSelect = { value -> update { it.copy(playbackSpeed = value) } },
        )
        VynoxSwitchRow(stringResource(R.string.settings_subtitles), settings.subtitlesByDefault, { value -> update { it.copy(subtitlesByDefault = value) } })
        ChoiceRow(
            title = stringResource(R.string.settings_subtitle_language),
            options = SubtitleLanguages,
            selected = settings.subtitleLanguage,
            optionLabel = { languageName(it) },
            onSelect = { value -> update { it.copy(subtitleLanguage = value) } },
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

@Composable
private fun AccountSection(settings: AppSettings, actions: SettingsActions, modifier: Modifier) {
    SettingsSection(R.string.settings_account, modifier) {
        SettingsRow(stringResource(R.string.settings_sign_in), onClick = actions.openAccount, subtitle = stringResource(R.string.account_signed_out))
        VynoxSwitchRow(
            title = stringResource(R.string.settings_account_playback),
            checked = settings.accountPlaybackFallback,
            onCheckedChange = { value -> actions.update { it.copy(accountPlaybackFallback = value) } },
            subtitle = stringResource(R.string.settings_account_playback_summary),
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
private fun qualityLabel(quality: VideoQuality): String =
    quality.height?.let { stringResource(R.string.quality_value, it) } ?: stringResource(R.string.quality_auto)

@Composable
private fun speedLabel(speed: Float): String {
    val locale = LocalConfiguration.current.locales[0]
    return stringResource(R.string.speed_value, NumberFormat.getInstance(locale).format(speed))
}

// Nazwy języków podaje system w języku interfejsu, więc nie trzeba ich tłumaczyć
@Composable
private fun languageName(tag: String): String {
    if (tag.isEmpty()) return stringResource(R.string.subtitle_language_app)
    val locale = LocalConfiguration.current.locales[0]
    return Locale.forLanguageTag(tag).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
}

@StringRes
private fun AppLanguage.labelRes(): Int = when (this) {
    AppLanguage.SYSTEM -> R.string.language_system
    AppLanguage.POLISH -> R.string.language_polish
    AppLanguage.ENGLISH -> R.string.language_english
}

@StringRes
private fun SponsorCategory.labelRes(): Int = when (this) {
    SponsorCategory.SPONSOR -> R.string.sb_sponsor
    SponsorCategory.SELF_PROMO -> R.string.sb_selfpromo
    SponsorCategory.INTERACTION -> R.string.sb_interaction
    SponsorCategory.INTRO -> R.string.sb_intro
    SponsorCategory.OUTRO -> R.string.sb_outro
    SponsorCategory.PREVIEW -> R.string.sb_preview
    SponsorCategory.MUSIC_OFFTOPIC -> R.string.sb_music_offtopic
    SponsorCategory.FILLER -> R.string.sb_filler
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
            contentPadding = PaddingValues(vertical = 16.dp),
            actions = SettingsActions({}, {}, {}, {}, {}, {}),
        )
    }
}
