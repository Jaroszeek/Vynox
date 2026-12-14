package pl.vynox.app.data.youtube

import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.Stream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.SubtitlesStream
import org.schabi.newpipe.extractor.stream.VideoStream
import pl.vynox.app.domain.link.YouTubeLink
import pl.vynox.app.domain.link.YouTubeLinkParser
import pl.vynox.app.domain.model.AudioTrack
import pl.vynox.app.domain.model.AudioTrackKind
import pl.vynox.app.domain.model.Channel
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.ChannelTab
import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.model.PlaylistDetails
import pl.vynox.app.domain.model.PlaylistSummary
import pl.vynox.app.domain.model.SegmentIndex
import pl.vynox.app.domain.model.StreamSet
import pl.vynox.app.domain.model.SubtitleTrack
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.domain.model.VideoTrack
import pl.vynox.app.domain.model.YouTubeItem
import java.time.Instant

// Rozdzielczości miniatur: na karty wystarczy ok. 720p, na avatary ok. 176 px (oszczędność danych)
private const val THUMBNAIL_MAX_HEIGHT = 720
private const val AVATAR_MAX_HEIGHT = 176
private val ResolutionHeight = Regex("""^(\d+)p""")
private val ExpireParam = Regex("""[?&]expire=(\d+)""")

internal fun StreamInfoItem.toVideo(): Video? {
    val id = videoId(url) ?: return null
    return Video(
        id = id,
        title = name,
        channelName = uploaderName,
        channelId = channelId(uploaderUrl),
        channelAvatarUrl = uploaderAvatars.pick(AVATAR_MAX_HEIGHT),
        thumbnailUrl = thumbnails.pick(THUMBNAIL_MAX_HEIGHT),
        durationSeconds = duration.takeIf { it > 0 },
        viewCount = viewCount.takeIf { it >= 0 },
        uploadedAt = uploadDate?.instant,
        uploadedText = textualUploadDate,
        isLive = streamType.isLive(),
        isShort = isShortFormContent,
    )
}

internal fun InfoItem.toYouTubeItem(): YouTubeItem? = when (this) {
    is StreamInfoItem -> toVideo()
    is ChannelInfoItem -> channelId(url)?.let { id ->
        ChannelSummary(id, name, thumbnails.pick(AVATAR_MAX_HEIGHT), subscriberCount.takeIf { it >= 0 }, isVerified)
    }
    is PlaylistInfoItem -> playlistId(url)?.let { id ->
        PlaylistSummary(id, name, uploaderName, thumbnails.pick(THUMBNAIL_MAX_HEIGHT), streamCount.takeIf { it >= 0 })
    }
    else -> null
}

internal fun StreamInfo.toDetails(): VideoDetails = VideoDetails(
    video = Video(
        id = id,
        title = name,
        channelName = uploaderName,
        channelId = channelId(uploaderUrl),
        channelAvatarUrl = uploaderAvatars.pick(AVATAR_MAX_HEIGHT),
        thumbnailUrl = thumbnails.pick(THUMBNAIL_MAX_HEIGHT),
        durationSeconds = duration.takeIf { it > 0 },
        viewCount = viewCount.takeIf { it >= 0 },
        uploadedAt = uploadDate?.instant,
        uploadedText = textualUploadDate,
        isLive = streamType.isLive(),
        isShort = isShortFormContent,
    ),
    description = description?.content.orEmpty(),
    descriptionIsHtml = description?.type == Description.HTML,
    likeCount = likeCount.takeIf { it >= 0 },
    channelSubscriberCount = uploaderSubscriberCount.takeIf { it >= 0 },
    ageLimit = ageLimit,
    streams = toStreamSet(),
    related = relatedItems.filterIsInstance<StreamInfoItem>().mapNotNull { it.toVideo() },
)

internal fun StreamInfo.toStreamSet(): StreamSet {
    val videoOnly = videoOnlyStreams.filter { it.isPlayable() }.map { it.toTrack() }
    // Wersje DRC („stała głośność”) dublują zwykłe ścieżki
    val audio = audioStreams.filter { it.isPlayable() && it.itagItem?.isDrc != true }.map { it.toTrack() }
    val muxed = videoStreams.filter { it.isPlayable() }.map { it.toTrack() }
    return StreamSet(
        videoOnly = videoOnly,
        audio = audio,
        muxed = muxed,
        hlsUrl = hlsUrl?.takeIf { it.isNotBlank() },
        dashManifestUrl = dashMpdUrl?.takeIf { it.isNotBlank() },
        subtitles = subtitles.filter { it.isUrl }.map { it.toTrack() },
        expiresAt = (videoOnly + muxed).map { it.url }.plus(audio.map { it.url }).firstNotNullOfOrNull { expiry(it) },
        durationMs = (videoOnlyStreams + audioStreams).mapNotNull { it.itagItem?.approxDurationMs?.takeIf { ms -> ms > 0 } }.maxOrNull()
            ?: (duration * 1000).takeIf { it > 0 },
    )
}

internal fun ChannelInfo.toChannel(): Channel = Channel(
    id = id,
    name = name,
    avatarUrl = avatars.pick(AVATAR_MAX_HEIGHT),
    bannerUrl = banners.maxByOrNull { it.width }?.url,
    subscriberCount = subscriberCount.takeIf { it >= 0 },
    description = description.orEmpty(),
    isVerified = isVerified,
    tabs = tabs.mapNotNull { handler -> handler.contentFilters.firstOrNull()?.toChannelTab() },
)

internal fun PlaylistInfo.toDetails(): PlaylistDetails = PlaylistDetails(
    summary = PlaylistSummary(
        id = id,
        title = name,
        // Album z YouTube Music nie ma autora: pusty tekst zostawiał w nagłówku samą kropkę przed liczbą filmów
        uploaderName = uploaderName?.ifBlank { null },
        // Stałej playliście YouTube Music („RDCLAK…”) NewPipe wylicza okładkę z identyfikatora jak składance, czyli błędnie
        thumbnailUrl = (if (id.startsWith("RDCLAK")) relatedItems.firstOrNull()?.thumbnails else thumbnails).orEmpty().pick(THUMBNAIL_MAX_HEIGHT),
        videoCount = streamCount.takeIf { it >= 0 },
    ),
    description = description?.content.orEmpty(),
    videos = Paged(relatedItems.mapNotNull { it.toVideo() }, nextPage?.toToken()),
)

internal fun <T : InfoItem, R : Any> InfoItemsPage<T>.toPaged(map: (T) -> R?): Paged<R> =
    Paged(items.mapNotNull(map), nextPage?.toToken())

internal fun Page.toToken(): PageToken? = if (Page.isValid(this)) PageToken(this) else null

internal fun ChannelTab.toNewPipe(): String = when (this) {
    ChannelTab.VIDEOS -> ChannelTabs.VIDEOS
    ChannelTab.SHORTS -> ChannelTabs.SHORTS
    ChannelTab.LIVE -> ChannelTabs.LIVESTREAMS
    ChannelTab.PLAYLISTS -> ChannelTabs.PLAYLISTS
}

private fun String.toChannelTab(): ChannelTab? = ChannelTab.entries.firstOrNull { it.toNewPipe() == this }

private fun StreamType.isLive() = this == StreamType.LIVE_STREAM || this == StreamType.AUDIO_LIVE_STREAM

// Odtwarzacz potrzebuje bezpośrednich adresów; manifesty DASH/HLS mają osobne pola
private fun Stream.isPlayable() = isUrl && deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP

private fun VideoStream.toTrack() = VideoTrack(
    url = content,
    itag = itag,
    mimeType = format?.mimeType,
    codec = codec,
    width = width,
    height = height.takeIf { it > 0 } ?: ResolutionHeight.find(getResolution())?.groupValues?.get(1)?.toInt() ?: 0,
    fps = fps,
    bitrate = bitrate,
    // Jawny getter: Kotlin wybrałby przestarzałe publiczne pole o tej samej nazwie
    quality = getResolution(),
    segmentIndex = itagItem?.segmentIndex(),
)

private fun AudioStream.toTrack() = AudioTrack(
    url = content,
    itag = itag,
    mimeType = format?.mimeType,
    codec = codec,
    bitrate = averageBitrate.takeIf { it > 0 } ?: bitrate,
    languageTag = audioLocale?.toLanguageTag(),
    trackName = audioTrackName,
    kind = when (audioTrackType) {
        AudioTrackType.ORIGINAL -> AudioTrackKind.ORIGINAL
        AudioTrackType.DUBBED -> AudioTrackKind.DUBBED
        AudioTrackType.DESCRIPTIVE -> AudioTrackKind.DESCRIPTIVE
        AudioTrackType.SECONDARY -> AudioTrackKind.SECONDARY
        else -> null
    },
    sampleRate = itagItem?.sampleRate?.takeIf { it > 0 },
    channels = itagItem?.audioChannels?.takeIf { it > 0 },
    segmentIndex = itagItem?.segmentIndex(),
)

// NewPipe oznacza brak zakresu wartością -1
private fun ItagItem.segmentIndex(): SegmentIndex? {
    if (initStart < 0 || initEnd < initStart || indexStart <= initEnd || indexEnd < indexStart) return null
    return SegmentIndex(init = initStart.toLong()..initEnd.toLong(), index = indexStart.toLong()..indexEnd.toLong())
}

private fun SubtitlesStream.toTrack() = SubtitleTrack(
    url = content,
    languageTag = languageTag,
    name = displayLanguageName,
    isAutoGenerated = isAutoGenerated,
)

/** Miniatura najbliższa [maxHeight] od dołu; gdy wszystkie są większe, najmniejsza z nich. */
internal fun List<Image>.pick(maxHeight: Int): String? {
    val known = filter { it.height > 0 }
    return (known.filter { it.height <= maxHeight }.maxByOrNull { it.height } ?: known.minByOrNull { it.height } ?: firstOrNull())?.url
}

/** Adresy strumieni YouTube niosą czas wygaśnięcia w parametrze `expire` (sekundy epoki). */
internal fun expiry(url: String): Instant? =
    ExpireParam.find(url)?.groupValues?.get(1)?.toLongOrNull()?.let(Instant::ofEpochSecond)

private fun videoId(url: String?): String? = when (val link = url?.let(YouTubeLinkParser::parse)) {
    is YouTubeLink.Video -> link.id
    is YouTubeLink.Short -> link.id
    else -> null
}

internal fun channelId(url: String?): String? = (url?.let(YouTubeLinkParser::parse) as? YouTubeLink.Channel)?.id

private fun playlistId(url: String?): String? = (url?.let(YouTubeLinkParser::parse) as? YouTubeLink.Playlist)?.id
