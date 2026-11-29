package pl.vynox.app.data.innertube

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.localization.TimeAgoPatternsManager
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.utils.Utils
import pl.vynox.app.core.array
import pl.vynox.app.core.at
import pl.vynox.app.core.findAll
import pl.vynox.app.core.string
import pl.vynox.app.data.youtube.shortThumbnail
import pl.vynox.app.domain.model.AccountProfile
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.Video
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

/** Strona feedu z konta: filmy w kolejności z YouTube i token kolejnej strony. */
internal data class FeedPage(val videos: List<Video>, val continuation: String?)

/**
 * Filmy z odpowiedzi `browse` (pierwsza strona i kontynuacje). Zamiast sztywnej ścieżki szukamy
 * znanych elementów w całym drzewie, bo YouTube miesza stary format (`videoRenderer`) z nowym
 * (`lockupViewModel`) i przestawia kontenery. Reklamy mają własne elementy, więc tu nie trafiają.
 */
internal fun parseFeed(json: JsonObject): FeedPage {
    val videos = mutableListOf<Video>()
    var continuation: String? = null
    walk(json) { key, value ->
        when (key) {
            "videoRenderer", "gridVideoRenderer" -> value.videoRenderer()?.let(videos::add)
            "lockupViewModel" -> value.lockup()?.let(videos::add)
            "shortsLockupViewModel" -> value.shortsLockup()?.let(videos::add)
            "reelItemRenderer" -> value.reelItem()?.let(videos::add)
            "continuationItemRenderer" -> value.at("continuationEndpoint", "continuationCommand", "token").string()?.let { continuation = it }
            else -> return@walk false
        }
        true
    }
    return FeedPage(videos.distinctBy { it.id }, continuation)
}

/** Film z historii konta: dokąd go obejrzano i którego dnia (godziny YouTube nie podaje). */
internal data class AccountWatch(val video: Video, val positionMs: Long, val day: LocalDate)

/**
 * Ostatnio oglądane na koncie (`FEhistory`), od najnowszych, bez Shorts. Film oglądany w kilka dni
 * jest na liście kilka razy; liczy się najnowszy wpis.
 */
internal fun parseHistory(json: JsonObject, today: LocalDate): List<AccountWatch> {
    val watches = mutableListOf<AccountWatch>()
    var day = today
    json.findAll("itemSectionRenderer").forEach { section ->
        // Nieznany nagłówek dziedziczy dzień po poprzedniej sekcji: lista idzie od najnowszych
        day = historyDay(section.at("header", "itemSectionHeaderRenderer", "title").text(), today) ?: day
        walk(section.at("contents") ?: return@forEach) { key, value ->
            val video = when (key) {
                "videoRenderer" -> value.takeIf { it.at("navigationEndpoint", "reelWatchEndpoint") == null }?.videoRenderer()
                "lockupViewModel" -> value.lockup()
                else -> return@walk false
            }
            video?.let { watches += AccountWatch(it, value.watchedSeconds(it.durationSeconds) * 1000, day) }
            true
        }
    }
    return watches.distinctBy { it.video.id }
}

// Nazwy miesięcy przychodzą skrócone różnie („Sep”, „Sept”), więc porównujemy pierwsze trzy litery
private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

/**
 * Nagłówek dnia w historii konta („Today”, „Yesterday”, „Friday”, „21 Nov”, „Nov 21, 2025”) jako data;
 * null, gdy to coś innego. Tekst jest w języku zapytań (en), a kolejność dnia i miesiąca zależy od regionu.
 */
internal fun historyDay(label: String?, today: LocalDate): LocalDate? {
    if (label == null) return null
    if (label == "Today") return today
    if (label == "Yesterday") return today.minusDays(1)
    DayOfWeek.entries.firstOrNull { it.name.equals(label, ignoreCase = true) }?.let { weekday ->
        // Dzień tygodnia to zawsze ostatni taki dzień przed dzisiejszym
        val daysAgo = (today.dayOfWeek.value - weekday.value + 7) % 7
        return today.minusDays(if (daysAgo == 0) 7L else daysAgo.toLong())
    }
    val words = label.split(' ', ',', '.').filter(String::isNotEmpty)
    val month = words.firstNotNullOfOrNull { word -> MONTHS.indexOf(word.take(3).lowercase()).takeIf { it >= 0 } } ?: return null
    val day = words.firstOrNull { it.length <= 2 && it.all(Char::isDigit) }?.toInt() ?: return null
    val year = words.firstOrNull { it.length == 4 && it.all(Char::isDigit) }?.toInt()
    val date = runCatching { LocalDate.of(year ?: today.year, month + 1, day) }.getOrNull() ?: return null
    // Data bez roku, która wypada w przyszłości, jest z zeszłego roku
    return if (year == null && date > today) date.minusYears(1) else date
}

// Dokąd film obejrzano na koncie (s). Sekundy YouTube podaje przy filmach przerwanych w trakcie; pełny pasek
// bez sekund to film obejrzany do końca, a krótszy (najmniej 10%) nie mówi nic
private fun JsonElement.watchedSeconds(durationSeconds: Long?): Long {
    val start = at("rendererContext", "commandContext", "onTap", "innertubeCommand", "watchEndpoint", "startTimeSeconds")
        ?: at("navigationEndpoint", "watchEndpoint", "startTimeSeconds")
    val percent = findAll("thumbnailOverlayProgressBarViewModel").firstOrNull().at("startPercent")
        ?: findAll("thumbnailOverlayResumePlaybackRenderer").firstOrNull().at("percentDurationWatched")
    return start.long() ?: durationSeconds?.takeIf { (percent.long() ?: 0) >= 100 } ?: 0
}

private fun JsonElement?.long(): Long? = (this as? JsonPrimitive)?.longOrNull

/** Kanały z `FEchannels` (lista subskrypcji konta). */
internal fun parseChannels(json: JsonObject): Pair<List<ChannelSummary>, String?> {
    val channels = mutableListOf<ChannelSummary>()
    var continuation: String? = null
    walk(json) { key, value ->
        when (key) {
            "channelRenderer", "gridChannelRenderer" -> value.channelRenderer()?.let(channels::add)
            "continuationItemRenderer" -> value.at("continuationEndpoint", "continuationCommand", "token").string()?.let { continuation = it }
            else -> return@walk false
        }
        true
    }
    return channels.distinctBy { it.id } to continuation
}

/** Nazwa, uchwyt i avatar zalogowanego kanału z `account/account_menu`. */
internal fun parseAccountMenu(json: JsonObject): AccountProfile? {
    var profile: AccountProfile? = null
    walk(json) { key, value ->
        if (key != "activeAccountHeaderRenderer") return@walk false
        val name = value.at("accountName").text() ?: return@walk true
        profile = AccountProfile(name, value.at("channelHandle").text(), value.at("accountPhoto", "thumbnails").lastUrl())
        true
    }
    return profile
}

/** Przechodzi drzewo w kolejności dokumentu; [visit] zwraca true, gdy element obsłużył (bez schodzenia głębiej). */
private fun walk(element: JsonElement, visit: (String, JsonElement) -> Boolean) {
    when (element) {
        is JsonObject -> element.forEach { (key, value) -> if (!visit(key, value)) walk(value, visit) }
        is JsonArray -> element.forEach { walk(it, visit) }
        else -> Unit
    }
}

private fun JsonElement.videoRenderer(): Video? {
    val id = at("videoId").string() ?: return null
    val owner = at("ownerText") ?: at("longBylineText") ?: at("shortBylineText")
    val live = at("badges").array().any { it.at("metadataBadgeRenderer", "style").string() == "BADGE_STYLE_TYPE_LIVE_NOW" } ||
        at("thumbnailOverlays").array().any { it.at("thumbnailOverlayTimeStatusRenderer", "style").string() == "LIVE" }
    val duration = at("lengthText").text()
        ?: at("thumbnailOverlays").array().firstNotNullOfOrNull { it.at("thumbnailOverlayTimeStatusRenderer", "text").text() }
    val published = at("publishedTimeText").text()
    return Video(
        id = id,
        title = at("title").text().orEmpty(),
        channelName = owner.text(),
        channelId = owner.at("runs").array().firstOrNull().at("navigationEndpoint", "browseEndpoint", "browseId").string(),
        channelAvatarUrl = (at("channelThumbnailSupportedRenderers", "channelThumbnailWithLinkRenderer", "thumbnail") ?: at("channelThumbnail"))
            .at("thumbnails").lastUrl(),
        thumbnailUrl = at("thumbnail", "thumbnails").lastUrl(),
        durationSeconds = if (live) null else duration?.let(::durationSeconds),
        viewCount = (at("viewCountText") ?: at("shortViewCountText")).text()?.let(::countOf),
        uploadedAt = published?.let(::timeAgo),
        uploadedText = published,
        isLive = live,
        isShort = false,
    )
}

// Nowy format: tytuł i wiersze metadanych („kanał”, „1,2 mln wyświetleń • 3 dni temu”) jako zwykły tekst
private fun JsonElement.lockup(): Video? {
    if (at("contentType").string() != "LOCKUP_CONTENT_TYPE_VIDEO") return null
    val id = at("contentId").string() ?: return null
    val metadata = at("metadata", "lockupMetadataViewModel")
    val rows = metadata.at("metadata", "contentMetadataViewModel", "metadataRows").array()
        .map { row -> row.at("metadataParts").array().mapNotNull { it.at("text", "content").string() } }
    val avatar = metadata.at("image", "decoratedAvatarViewModel")
    val image = at("contentImage", "thumbnailViewModel")
    val badges = image.at("overlays").array().flatMap { overlay ->
        (overlay.at("thumbnailOverlayBadgeViewModel", "thumbnailBadges") ?: overlay.at("thumbnailBottomOverlayViewModel", "badges")).array()
    }.mapNotNull { it.at("thumbnailBadgeViewModel") }
    val live = badges.any { it.at("badgeStyle").string() == "THUMBNAIL_OVERLAY_BADGE_STYLE_LIVE" }
    val details = rows.drop(1).flatten()
    val published = details.firstOrNull { timeAgo(it) != null }
    return Video(
        id = id,
        title = metadata.at("title", "content").string().orEmpty(),
        channelName = rows.firstOrNull()?.firstOrNull(),
        channelId = avatar.at("rendererContext", "commandContext", "onTap", "innertubeCommand", "browseEndpoint", "browseId").string(),
        channelAvatarUrl = avatar.at("avatar", "avatarViewModel", "image", "sources").lastUrl(),
        thumbnailUrl = image.at("image", "sources").lastUrl(),
        durationSeconds = if (live) null else badges.firstNotNullOfOrNull { it.at("text").string()?.let(::durationSeconds) },
        viewCount = details.firstOrNull { it != published }?.let(::countOf),
        uploadedAt = published?.let(::timeAgo),
        uploadedText = published,
        isLive = live,
        isShort = false,
    )
}

private fun JsonElement.shortsLockup(): Video? {
    val id = at("onTap", "innertubeCommand", "reelWatchEndpoint", "videoId").string()
        ?: at("entityId").string()?.removePrefix("shorts-shelf-item-") ?: return null
    return short(id, at("overlayMetadata", "primaryText", "content").string(), at("overlayMetadata", "secondaryText", "content").string())
}

private fun JsonElement.reelItem(): Video? {
    val id = at("videoId").string() ?: return null
    return short(id, at("headline").text(), at("viewCountText").text())
}

private fun short(id: String, title: String?, views: String?) = Video(
    id = id,
    title = title.orEmpty(),
    channelName = null,
    channelId = null,
    channelAvatarUrl = null,
    thumbnailUrl = shortThumbnail(id),
    durationSeconds = null,
    viewCount = views?.let(::countOf),
    uploadedAt = null,
    uploadedText = null,
    isLive = false,
    isShort = true,
)

private fun JsonElement.channelRenderer(): ChannelSummary? {
    val id = at("channelId").string() ?: return null
    return ChannelSummary(
        id = id,
        name = at("title").text().orEmpty(),
        avatarUrl = at("thumbnail", "thumbnails").lastUrl()?.let { if (it.startsWith("//")) "https:$it" else it },
        subscriberCount = null,
        isVerified = false,
    )
}

/** Tekst InnerTube: `simpleText`, `content` albo połączone `runs`. */
internal fun JsonElement?.text(): String? =
    at("simpleText").string() ?: at("content").string() ?: at("runs").array().mapNotNull { it.at("text").string() }.joinToString("").ifEmpty { null }

private fun JsonElement?.lastUrl(): String? = this.array().lastOrNull().at("url").string()

private fun durationSeconds(text: String): Long? =
    runCatching { YoutubeParsingHelper.parseDurationString(text).toLong() }.getOrNull()?.takeIf { it > 0 }

// „1,234,567 views”, „1.2M views”, „No views”: tekst w języku zapytań (en), jak w NewPipe
internal fun countOf(text: String): Long? {
    if (text.none(Char::isDigit)) return null
    val number = text.substringBefore(' ')
    // Skrót („1.2M”) liczy NewPipe, a pełną liczbę („1,234,567”) wystarczy oczyścić z separatorów
    if (number.last().isDigit()) return Utils.removeNonDigitCharacters(number).toLongOrNull()
    return runCatching { Utils.mixedNumberWordToLong(number) }.getOrNull()
}

internal fun timeAgo(text: String): Instant? =
    runCatching { TimeAgoPatternsManager.getTimeAgoParserFor(Localization.DEFAULT)?.parse(text)?.instant }.getOrNull()
