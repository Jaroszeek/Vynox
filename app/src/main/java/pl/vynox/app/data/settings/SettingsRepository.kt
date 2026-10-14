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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import pl.vynox.app.domain.model.AppSettings
import pl.vynox.app.domain.model.SponsorCategory
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val settings: Flow<AppSettings> = dataStore.data
        // Błąd odczytu nie może zablokować aplikacji, więc wracamy do wartości domyślnych
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it.toSettings() }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs ->
            val old = prefs.toSettings()
            prefs.write(old, transform(old))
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
    val resumePlayback = booleanPreferencesKey("resume_playback")
    val autoplayNext = booleanPreferencesKey("autoplay_next")
    val sponsorBlockEnabled = booleanPreferencesKey("sponsorblock_enabled")
    val downloadWifiOnly = booleanPreferencesKey("download_wifi_only")
    val downloadQuality = stringPreferencesKey("download_quality")
    val accountPlaybackFallback = booleanPreferencesKey("account_playback_fallback")
    val watchHistoryPaused = booleanPreferencesKey("watch_history_paused")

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
        resumePlayback = this[Keys.resumePlayback] ?: d.resumePlayback,
        autoplayNext = this[Keys.autoplayNext] ?: d.autoplayNext,
        sponsorBlockEnabled = this[Keys.sponsorBlockEnabled] ?: d.sponsorBlockEnabled,
        sponsorBlockActions = SponsorCategory.entries.associateWith {
            enumOr(this[Keys.sponsorBlock(it)], it.defaultAction)
        },
        downloadWifiOnly = this[Keys.downloadWifiOnly] ?: d.downloadWifiOnly,
        downloadQuality = enumOr(this[Keys.downloadQuality], d.downloadQuality),
        accountPlaybackFallback = this[Keys.accountPlaybackFallback] ?: d.accountPlaybackFallback,
        watchHistoryPaused = this[Keys.watchHistoryPaused] ?: d.watchHistoryPaused,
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
    put(Keys.accountPlaybackFallback, old.accountPlaybackFallback, new.accountPlaybackFallback)
    put(Keys.watchHistoryPaused, old.watchHistoryPaused, new.watchHistoryPaused)
}

// Zapisujemy tylko zmienione wartości, żeby późniejsza zmiana domyślnych objęła nieruszone ustawienia
private fun <T> MutablePreferences.put(key: Preferences.Key<T>, old: T, new: T) {
    if (old != new) this[key] = new
}

private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
    enumValues<E>().firstOrNull { it.name == name } ?: default
