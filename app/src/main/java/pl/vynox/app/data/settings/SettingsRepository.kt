package pl.vynox.app.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.vynox.app.core.ApplicationScope
import pl.vynox.app.domain.model.AppSettings
import pl.vynox.app.domain.model.SponsorCategory
import pl.vynox.app.domain.model.SubtitleStyle
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Opóźnienie zapisu: suwaki i próbnik koloru zmieniają wartość wiele razy na sekundę. */
internal const val SETTINGS_SAVE_DELAY_MS = 300L

@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val saved: StateFlow<AppSettings?> = dataStore.data
        // Błąd odczytu nie może zablokować aplikacji, więc wracamy do wartości domyślnych
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it.toSettings() }
        .stateIn(scope, SharingStarted.Eagerly, null)

    // Zmiana jeszcze niezapisana na dysku; ma pierwszeństwo, więc cała aplikacja widzi ją od razu
    private val pending = MutableStateFlow<AppSettings?>(null)
    private var saveJob: Job? = null

    val settings: Flow<AppSettings> = combine(saved.filterNotNull(), pending) { stored, edited -> edited ?: stored }

    /**
     * Zmiana działa natychmiast w całym UI, a na dysk trafia po chwili bezczynności. Zapis biegnie
     * w zasięgu aplikacji, więc nie przepada przy zamknięciu ekranu.
     */
    fun update(transform: (AppSettings) -> AppSettings) {
        val current = pending.value ?: saved.value ?: return
        val next = transform(current)
        pending.value = next
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(SETTINGS_SAVE_DELAY_MS)
            dataStore.edit { prefs -> prefs.write(prefs.toSettings(), next) }
        }
    }
}

private object Keys {
    val theme = stringPreferencesKey("theme")
    val customAccent = intPreferencesKey("custom_accent")
    val glassTransparency = floatPreferencesKey("glass_transparency")
    val backgroundPlayback = booleanPreferencesKey("background_playback")
    val autoPip = booleanPreferencesKey("auto_pip")
    val fullscreenOnRotate = booleanPreferencesKey("fullscreen_on_rotate")
    val qualityWifi = stringPreferencesKey("quality_wifi")
    val qualityMobile = stringPreferencesKey("quality_mobile")
    val audioOnlyByDefault = booleanPreferencesKey("audio_only_by_default")
    val playbackSpeed = floatPreferencesKey("playback_speed")
    val subtitlesByDefault = booleanPreferencesKey("subtitles_by_default")
    val subtitleLanguage = stringPreferencesKey("subtitle_language")
    val subtitleWordByWord = booleanPreferencesKey("subtitle_word_by_word")
    val subtitleHideSounds = booleanPreferencesKey("subtitle_hide_sounds")
    val subtitleAutoTranslate = booleanPreferencesKey("subtitle_auto_translate")
    val subtitleOwnStyle = booleanPreferencesKey("subtitle_own_style")
    val subtitleSize = floatPreferencesKey("subtitle_size")
    val subtitleFont = stringPreferencesKey("subtitle_font")
    val subtitleColor = intPreferencesKey("subtitle_color")
    val subtitleOpacity = floatPreferencesKey("subtitle_opacity")
    val subtitleEdge = stringPreferencesKey("subtitle_edge")
    val subtitleBackground = floatPreferencesKey("subtitle_background")
    val subtitlePosition = floatPreferencesKey("subtitle_position")
    val resumePlayback = booleanPreferencesKey("resume_playback")
    val autoplayNext = booleanPreferencesKey("autoplay_next")
    val sponsorBlockEnabled = booleanPreferencesKey("sponsorblock_enabled")
    val downloadWifiOnly = booleanPreferencesKey("download_wifi_only")
    val downloadQuality = stringPreferencesKey("download_quality")
    val newVideoCheck = stringPreferencesKey("new_video_check")
    val accountPlaybackFallback = booleanPreferencesKey("account_playback_fallback")
    val accountHistorySync = booleanPreferencesKey("account_history_sync")
    val watchHistoryPaused = booleanPreferencesKey("watch_history_paused")
    val shortsMinimal = booleanPreferencesKey("shorts_minimal")
    val shortsSubtitles = booleanPreferencesKey("shorts_subtitles")
    val updateAutoCheck = booleanPreferencesKey("update_auto_check")
    val sidebarCollapsed = booleanPreferencesKey("sidebar_collapsed")

    fun sponsorBlock(category: SponsorCategory) = stringPreferencesKey("sponsorblock_${category.apiKey}")
}

private fun Preferences.toSettings(): AppSettings {
    val d = AppSettings()
    return AppSettings(
        theme = enumOr(this[Keys.theme], d.theme),
        customAccent = this[Keys.customAccent] ?: d.customAccent,
        glassTransparency = (this[Keys.glassTransparency] ?: d.glassTransparency).coerceIn(0f, 1f),
        backgroundPlayback = this[Keys.backgroundPlayback] ?: d.backgroundPlayback,
        autoPip = this[Keys.autoPip] ?: d.autoPip,
        fullscreenOnRotate = this[Keys.fullscreenOnRotate] ?: d.fullscreenOnRotate,
        qualityWifi = enumOr(this[Keys.qualityWifi], d.qualityWifi),
        qualityMobile = enumOr(this[Keys.qualityMobile], d.qualityMobile),
        audioOnlyByDefault = this[Keys.audioOnlyByDefault] ?: d.audioOnlyByDefault,
        playbackSpeed = (this[Keys.playbackSpeed] ?: d.playbackSpeed).coerceIn(AppSettings.SPEED_RANGE),
        subtitlesByDefault = this[Keys.subtitlesByDefault] ?: d.subtitlesByDefault,
        subtitleLanguage = this[Keys.subtitleLanguage] ?: d.subtitleLanguage,
        subtitleWordByWord = this[Keys.subtitleWordByWord] ?: d.subtitleWordByWord,
        subtitleHideSounds = this[Keys.subtitleHideSounds] ?: d.subtitleHideSounds,
        subtitleAutoTranslate = this[Keys.subtitleAutoTranslate] ?: d.subtitleAutoTranslate,
        subtitleOwnStyle = this[Keys.subtitleOwnStyle] ?: d.subtitleOwnStyle,
        subtitleStyle = SubtitleStyle(
            size = (this[Keys.subtitleSize] ?: d.subtitleStyle.size).coerceIn(SubtitleStyle.SIZE_RANGE),
            font = enumOr(this[Keys.subtitleFont], d.subtitleStyle.font),
            color = (this[Keys.subtitleColor] ?: d.subtitleStyle.color) and SubtitleStyle.WHITE,
            opacity = (this[Keys.subtitleOpacity] ?: d.subtitleStyle.opacity).coerceIn(SubtitleStyle.OPACITY_RANGE),
            edge = enumOr(this[Keys.subtitleEdge], d.subtitleStyle.edge),
            background = (this[Keys.subtitleBackground] ?: d.subtitleStyle.background).coerceIn(0f, 1f),
            position = (this[Keys.subtitlePosition] ?: d.subtitleStyle.position).coerceIn(0f, 1f),
        ),
        resumePlayback = this[Keys.resumePlayback] ?: d.resumePlayback,
        autoplayNext = this[Keys.autoplayNext] ?: d.autoplayNext,
        sponsorBlockEnabled = this[Keys.sponsorBlockEnabled] ?: d.sponsorBlockEnabled,
        sponsorBlockActions = SponsorCategory.entries.associateWith {
            enumOr(this[Keys.sponsorBlock(it)], it.defaultAction)
        },
        downloadWifiOnly = this[Keys.downloadWifiOnly] ?: d.downloadWifiOnly,
        downloadQuality = enumOr(this[Keys.downloadQuality], d.downloadQuality),
        newVideoCheck = enumOr(this[Keys.newVideoCheck], d.newVideoCheck),
        accountPlaybackFallback = this[Keys.accountPlaybackFallback] ?: d.accountPlaybackFallback,
        accountHistorySync = this[Keys.accountHistorySync] ?: d.accountHistorySync,
        watchHistoryPaused = this[Keys.watchHistoryPaused] ?: d.watchHistoryPaused,
        shortsMinimal = this[Keys.shortsMinimal] ?: d.shortsMinimal,
        shortsSubtitles = this[Keys.shortsSubtitles] ?: d.shortsSubtitles,
        updateAutoCheck = this[Keys.updateAutoCheck] ?: d.updateAutoCheck,
        sidebarCollapsed = this[Keys.sidebarCollapsed] ?: d.sidebarCollapsed,
    )
}

private fun MutablePreferences.write(old: AppSettings, new: AppSettings) {
    put(Keys.theme, old.theme.name, new.theme.name)
    put(Keys.customAccent, old.customAccent, new.customAccent)
    put(Keys.glassTransparency, old.glassTransparency, new.glassTransparency)
    put(Keys.backgroundPlayback, old.backgroundPlayback, new.backgroundPlayback)
    put(Keys.autoPip, old.autoPip, new.autoPip)
    put(Keys.fullscreenOnRotate, old.fullscreenOnRotate, new.fullscreenOnRotate)
    put(Keys.qualityWifi, old.qualityWifi.name, new.qualityWifi.name)
    put(Keys.qualityMobile, old.qualityMobile.name, new.qualityMobile.name)
    put(Keys.audioOnlyByDefault, old.audioOnlyByDefault, new.audioOnlyByDefault)
    put(Keys.playbackSpeed, old.playbackSpeed, new.playbackSpeed)
    put(Keys.subtitlesByDefault, old.subtitlesByDefault, new.subtitlesByDefault)
    put(Keys.subtitleLanguage, old.subtitleLanguage, new.subtitleLanguage)
    put(Keys.subtitleWordByWord, old.subtitleWordByWord, new.subtitleWordByWord)
    put(Keys.subtitleHideSounds, old.subtitleHideSounds, new.subtitleHideSounds)
    put(Keys.subtitleAutoTranslate, old.subtitleAutoTranslate, new.subtitleAutoTranslate)
    put(Keys.subtitleOwnStyle, old.subtitleOwnStyle, new.subtitleOwnStyle)
    put(Keys.subtitleSize, old.subtitleStyle.size, new.subtitleStyle.size)
    put(Keys.subtitleFont, old.subtitleStyle.font.name, new.subtitleStyle.font.name)
    put(Keys.subtitleColor, old.subtitleStyle.color, new.subtitleStyle.color)
    put(Keys.subtitleOpacity, old.subtitleStyle.opacity, new.subtitleStyle.opacity)
    put(Keys.subtitleEdge, old.subtitleStyle.edge.name, new.subtitleStyle.edge.name)
    put(Keys.subtitleBackground, old.subtitleStyle.background, new.subtitleStyle.background)
    put(Keys.subtitlePosition, old.subtitleStyle.position, new.subtitleStyle.position)
    put(Keys.resumePlayback, old.resumePlayback, new.resumePlayback)
    put(Keys.autoplayNext, old.autoplayNext, new.autoplayNext)
    put(Keys.sponsorBlockEnabled, old.sponsorBlockEnabled, new.sponsorBlockEnabled)
    SponsorCategory.entries.forEach {
        val oldAction = old.sponsorBlockActions[it] ?: it.defaultAction
        val newAction = new.sponsorBlockActions[it] ?: it.defaultAction
        put(Keys.sponsorBlock(it), oldAction.name, newAction.name)
    }
    put(Keys.downloadWifiOnly, old.downloadWifiOnly, new.downloadWifiOnly)
    put(Keys.downloadQuality, old.downloadQuality.name, new.downloadQuality.name)
    put(Keys.newVideoCheck, old.newVideoCheck.name, new.newVideoCheck.name)
    put(Keys.accountPlaybackFallback, old.accountPlaybackFallback, new.accountPlaybackFallback)
    put(Keys.accountHistorySync, old.accountHistorySync, new.accountHistorySync)
    put(Keys.watchHistoryPaused, old.watchHistoryPaused, new.watchHistoryPaused)
    put(Keys.shortsMinimal, old.shortsMinimal, new.shortsMinimal)
    put(Keys.shortsSubtitles, old.shortsSubtitles, new.shortsSubtitles)
    put(Keys.updateAutoCheck, old.updateAutoCheck, new.updateAutoCheck)
    put(Keys.sidebarCollapsed, old.sidebarCollapsed, new.sidebarCollapsed)
}

// Zapisujemy tylko zmienione wartości, żeby późniejsza zmiana domyślnych objęła nieruszone ustawienia
private fun <T> MutablePreferences.put(key: Preferences.Key<T>, old: T, new: T) {
    if (old != new) this[key] = new
}

private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
    enumValues<E>().firstOrNull { it.name == name } ?: default
