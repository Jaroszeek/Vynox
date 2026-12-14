package pl.vynox.app.data.innertube

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import pl.vynox.app.core.array
import pl.vynox.app.core.at
import pl.vynox.app.core.findAll
import pl.vynox.app.core.string
import pl.vynox.app.data.youtube.shortThumbnail
import pl.vynox.app.domain.model.AccountProfile
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.PlaylistSummary
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.YouTubeItem
import pl.vynox.app.domain.model.key
import java.time.DayOfWeek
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

/**
 * Wyniki wyszukiwarki w kolejności YouTube: filmy, kanały i playlisty leżące wprost na liście wyników,
 * bez półek wtrącanych między nie („Inni oglądali też”, Shorts), i token kolejnej strony.
 */
internal fun parseSearch(json: JsonObject): Pair<List<YouTubeItem>, String?> {
    val items = json.findAll("itemSectionRenderer").flatMap { it.at("contents").array() }.mapNotNull { item ->
        val video = item.at("videoRenderer")
        video?.videoRenderer()?.copy(isShort = video.at("navigationEndpoint", "reelWatchEndpoint") != null)
            ?: item.at("channelRenderer")?.channelRenderer()
            ?: item.at("officialCardViewModel")?.channelCard()
            ?: item.at("lockupViewModel")?.let { it.lockup() ?: it.playlistLockup() }
    }
    val continuation = json.findAll("continuationItemRenderer")
        .firstNotNullOfOrNull { it.at("continuationEndpoint", "continuationCommand", "token").string() }
    return items.distinctBy { it.key }.toList() to continuation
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

// Nazwy miesięcy przychodzą skrócone różnie („Sep”, „Sept”, „gru”, „grudnia”), więc porównujemy pierwsze trzy litery
private val MONTHS = listOf(
    listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"),
    listOf("sty", "lut", "mar", "kwi", "maj", "cze", "lip", "sie", "wrz", "paź", "lis", "gru"),
)
private val POLISH_WEEKDAYS = listOf("poniedziałek", "wtorek", "środa", "czwartek", "piątek", "sobota", "niedziela")

/**
 * Nagłówek dnia w historii konta jako data; null, gdy to coś innego. Tekst jest w języku zapytań, po angielsku
 * („Today”, „Yesterday”, „Friday”, „21 Nov”, „Nov 21, 2025”) albo po polsku („Dzisiaj”, „Wczoraj”, „piątek”,
 * „21 lis”, „21 lis 2025”), a kolejność dnia i miesiąca zależy od regionu.
 */
internal fun historyDay(label: String?, today: LocalDate): LocalDate? {
    val name = label?.trim()?.lowercase() ?: return null
    if (name == "today" || name == "dzisiaj" || name == "dziś") return today
    if (name == "yesterday" || name == "wczoraj") return today.minusDays(1)
    val weekday = DayOfWeek.entries.firstOrNull { it.name.lowercase() == name } ?: POLISH_WEEKDAYS.indexOf(name).takeIf { it >= 0 }?.let { DayOfWeek.of(it + 1) }
    if (weekday != null) {
        // Dzień tygodnia to zawsze ostatni taki dzień przed dzisiejszym
        val daysAgo = (today.dayOfWeek.value - weekday.value + 7) % 7
        return today.minusDays(if (daysAgo == 0) 7L else daysAgo.toLong())
    }
    val words = name.split(' ', ',', '.').filter(String::isNotEmpty)
    val month = words.firstNotNullOfOrNull { word -> MONTHS.firstNotNullOfOrNull { names -> names.indexOf(word.take(3)).takeIf { it >= 0 } } } ?: return null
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
    // Przy kanale z uchwytem pole subskrybentów niesie „@nazwa”, a ich liczba siedzi w polu liczby filmów
    val subscribers = at("subscriberCountText").text().let { if (it?.startsWith("@") == true) at("videoCountText").text() else it }
    return ChannelSummary(
        id = id,
        name = at("title").text().orEmpty(),
        avatarUrl = at("thumbnail", "thumbnails").lastUrl()?.withScheme(),
        subscriberCount = subscribers?.let(::countOf),
        isVerified = at("ownerBadges").array().any { it.at("metadataBadgeRenderer", "style").string()?.startsWith("BADGE_STYLE_TYPE_VERIFIED") == true },
    )
}

// Karta kanału na górze wyników („officialCardViewModel”): nazwa, „@nazwa” i „1,3 mln subskrybentów • 468 filmów”
private fun JsonElement.channelCard(): ChannelSummary? {
    val id = findAll("subscribeEndpoint").firstNotNullOfOrNull { it.at("channelIds").array().firstOrNull().string() } ?: return null
    val header = at("header", "pageHeaderViewModel")
    val details = header.at("metadata", "contentMetadataViewModel", "metadataRows").array()
        .flatMap { row -> row.at("metadataParts").array().mapNotNull { it.at("text", "content").string() } }
    return ChannelSummary(
        id = id,
        name = header.at("title", "dynamicTextViewModel", "text", "content").string().orEmpty(),
        avatarUrl = header.at("image", "contentPreviewImageViewModel", "image", "sources").lastUrl()?.withScheme(),
        subscriberCount = details.firstOrNull { !it.startsWith("@") }?.let(::countOf),
        isVerified = false,
    )
}

private fun JsonElement.playlistLockup(): PlaylistSummary? {
    if (at("contentType").string() != "LOCKUP_CONTENT_TYPE_PLAYLIST") return null
    val id = at("contentId").string() ?: return null
    val metadata = at("metadata", "lockupMetadataViewModel")
    val image = at("contentImage", "collectionThumbnailViewModel", "primaryThumbnail", "thumbnailViewModel")
    return PlaylistSummary(
        id = id,
        title = metadata.at("title", "content").string().orEmpty(),
        uploaderName = metadata.at("metadata", "contentMetadataViewModel", "metadataRows").array().firstOrNull()
            .at("metadataParts").array().firstOrNull().at("text", "content").string(),
        thumbnailUrl = image.at("image", "sources").lastUrl(),
        // Plakietka na miniaturze: „11 filmów”; składanki („Mix”) liczby nie mają
        videoCount = image.findAll("thumbnailBadgeViewModel").firstNotNullOfOrNull { it.at("text").string()?.let(::countOf) },
    )
}

// Avatary bywają podane bez protokołu („//yt3.ggpht.com/…”)
private fun String.withScheme() = if (startsWith("//")) "https:$this" else this

/** Tekst InnerTube: `simpleText`, `content` albo połączone `runs`. */
internal fun JsonElement?.text(): String? =
    at("simpleText").string() ?: at("content").string() ?: at("runs").array().mapNotNull { it.at("text").string() }.joinToString("").ifEmpty { null }

internal fun JsonElement?.lastUrl(): String? = this.array().lastOrNull().at("url").string()

internal fun durationSeconds(text: String): Long? =
    runCatching { YoutubeParsingHelper.parseDurationString(text).toLong() }.getOrNull()?.takeIf { it > 0 }
