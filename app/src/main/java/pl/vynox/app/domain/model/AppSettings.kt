package pl.vynox.app.domain.model

import kotlinx.serialization.Serializable

/** Wszystkie ustawienia z ekranu Ustawień (specyfikacja 5.9); wartości domyślne obowiązują po instalacji. */
@Serializable
data class AppSettings(
    val theme: AppTheme = AppTheme.DARK,
    val customAccent: Int = DEFAULT_ACCENT,
    /** 0 = najmocniejsze zabarwienie szkła, 1 = największa przezroczystość, przy której tekst zostaje czytelny. */
    val glassTransparency: Float = 0.5f,
    val backgroundPlayback: Boolean = true,
    val autoPip: Boolean = true,
    val fullscreenOnRotate: Boolean = true,
    val qualityWifi: VideoQuality = VideoQuality.AUTO,
    val qualityMobile: VideoQuality = VideoQuality.AUTO,
    val audioOnlyByDefault: Boolean = false,
    val playbackSpeed: Float = 1f,
    val subtitlesByDefault: Boolean = false,
    /** Kod języka napisów, np. "pl"; pusty oznacza język aplikacji. */
    val subtitleLanguage: String = "",
    /** Napisy automatyczne odsłaniane słowo po słowie zamiast całymi kwestiami. */
    val subtitleWordByWord: Boolean = false,
    /** Bez opisów dźwięków w rodzaju „[Muzyka]”. */
    val subtitleHideSounds: Boolean = false,
    /** Tłumaczenie automatyczne YouTube, gdy film nie ma napisów w preferowanym języku; YouTube często go odmawia. */
    val subtitleAutoTranslate: Boolean = false,
    /** Pomija pozycję i style od autora napisów. */
    val subtitleOwnStyle: Boolean = false,
    val subtitleStyle: SubtitleStyle = SubtitleStyle(),
    val resumePlayback: Boolean = true,
    val autoplayNext: Boolean = true,
    val sponsorBlockEnabled: Boolean = true,
    val sponsorBlockActions: Map<SponsorCategory, SegmentAction> =
        SponsorCategory.entries.associateWith { it.defaultAction },
    val downloadWifiOnly: Boolean = true,
    val downloadQuality: VideoQuality = VideoQuality.P720,
    val newVideoCheck: CheckInterval = CheckInterval.HOUR_1,
    /** Odtwarzanie przez sesję konta, gdy anonimowe jest zablokowane; grozi blokadą konta, więc domyślnie wyłączone. */
    val accountPlaybackFallback: Boolean = false,
    /** Historia oglądania i miejsca przerwania filmów w obie strony z kontem YouTube; wysyła dane na konto, więc domyślnie wyłączone. */
    val accountHistorySync: Boolean = false,
    val watchHistoryPaused: Boolean = false,
    /** Shorts tylko z kanałem i tytułem, bez pasków i przycisków; przełącza go przycisk na Shorts. */
    val shortsMinimal: Boolean = false,
    /** Napisy w Shorts; przełącza je przycisk na Shorts, osobno od napisów w filmach. */
    val shortsSubtitles: Boolean = false,
    /** Sprawdzanie nowych wersji na GitHubie przy otwarciu aplikacji; ręczne sprawdzenie w Ustawieniach działa zawsze. */
    val updateAutoCheck: Boolean = true,
    /** Panel boczny na tablecie zwinięty do samych ikon; przełącza go przycisk ☰. */
    val sidebarCollapsed: Boolean = false,
) {
    companion object {
        const val DEFAULT_ACCENT = 0xFFE6E4DF.toInt()
        val SPEED_RANGE = 0.25f..2f
    }
}

enum class AppTheme { DARK, OLED, MIDNIGHT, AMBER, SAGE, AMETHYST, CUSTOM }

/** Docelowa wysokość obrazu; [AUTO] dobiera jakość do rodzaju i szybkości połączenia. */
enum class VideoQuality(val height: Int?) {
    AUTO(null), P144(144), P240(240), P360(360), P480(480), P720(720), P1080(1080), P1440(1440), P2160(2160),
}

/** Co ile zadanie w tle sprawdza nowe filmy kanałów z dzwonkiem. */
enum class CheckInterval(val minutes: Long) { MIN_15(15), HOUR_1(60), HOUR_3(180), HOUR_6(360) }

enum class SegmentAction { SKIP, SHOW_BUTTON, IGNORE }

/** Kategorie SponsorBlock; [apiKey] to nazwa kategorii w API sponsor.ajay.app. */
enum class SponsorCategory(val apiKey: String, val defaultAction: SegmentAction) {
    SPONSOR("sponsor", SegmentAction.SKIP),
    SELF_PROMO("selfpromo", SegmentAction.SHOW_BUTTON),
    INTERACTION("interaction", SegmentAction.SHOW_BUTTON),
    INTRO("intro", SegmentAction.SHOW_BUTTON),
    OUTRO("outro", SegmentAction.SHOW_BUTTON),
    PREVIEW("preview", SegmentAction.IGNORE),
    MUSIC_OFFTOPIC("music_offtopic", SegmentAction.SKIP),
    FILLER("filler", SegmentAction.IGNORE),
}

/** Język aplikacji; trzyma go system (LocaleManager), więc nie ma go w [AppSettings]. */
enum class AppLanguage(val tag: String?) { SYSTEM(null), POLISH("pl"), ENGLISH("en") }
