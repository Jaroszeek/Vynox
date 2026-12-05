package pl.vynox.app.data.innertube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import pl.vynox.app.core.AppError
import pl.vynox.app.core.array
import pl.vynox.app.core.at
import pl.vynox.app.core.string
import pl.vynox.app.data.account.AccountRepository
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.data.youtube.NewPipeStreamResolver
import pl.vynox.app.data.youtube.expiry
import pl.vynox.app.data.youtube.toAppError
import pl.vynox.app.domain.model.AudioTrack
import pl.vynox.app.domain.model.AudioTrackKind
import pl.vynox.app.domain.model.SegmentIndex
import pl.vynox.app.domain.model.StreamSet
import pl.vynox.app.domain.model.SubtitleTrack
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.domain.model.VideoTrack
import pl.vynox.app.domain.repository.StreamResolver
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.Instant
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Odtwarzanie przez konto (przełącznik w ustawieniach, domyślnie wyłączony): gdy anonimowo YouTube
 * blokuje film („nie jestem botem”, ograniczenie wiekowe), pytamy o niego jako zalogowany klient TV,
 * jak yt-dlp. Ten klient przyjmuje ciasteczka konta i nie wymaga PO Tokena, ale jego adresy są
 * zaszyfrowane (podpis i parametr `n`), więc rozszyfrowuje je NewPipe tym samym kodem co swoje.
 */
class AccountPlaybackResolver @Inject constructor(
    private val anonymous: NewPipeStreamResolver,
    private val accounts: AccountRepository,
    private val settings: SettingsRepository,
) : StreamResolver {

    override suspend fun resolve(videoId: String): Result<VideoDetails> {
        val result = anonymous.resolve(videoId)
        val error = result.exceptionOrNull() ?: return result
        if (error !is AppError.BotCheck && error !is AppError.AgeRestricted) return result
        if (!settings.settings.first().accountPlaybackFallback || accounts.session() == null) return result
        // Gdy i konto nie pomoże, komunikat o pierwotnej blokadzie mówi więcej niż błąd klienta TV
        return withAccount(videoId).takeIf { it.isSuccess } ?: result
    }

    private suspend fun withAccount(videoId: String): Result<VideoDetails> = withContext(Dispatchers.IO) {
        try {
            val timestamp = YoutubeJavaScriptPlayerManager.getSignatureTimestamp(videoId)
            val json = accounts.post("player", InnerTubeClient.TV) {
                put("videoId", videoId)
                putJsonObject("playbackContext") {
                    putJsonObject("contentPlaybackContext") {
                        put("signatureTimestamp", timestamp)
                        put("html5Preference", "HTML5_PREF_WANTS")
                    }
                }
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }.getOrThrow()
            Result.success(parsePlayerResponse(json) { format -> playableUrl(videoId, format) })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error.toAppError())
        }
    }

    // Adres wprost albo zaszyfrowany podpis („s”, „sp”, „url”); parametr `n` w obu przypadkach
    private fun playableUrl(videoId: String, format: JsonElement): String? {
        val url = format.at("url").string() ?: format.at("signatureCipher").string()?.let { cipher ->
            val params = cipher.split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), Charsets.UTF_8) }
            val base = params["url"] ?: return null
            val signature = YoutubeJavaScriptPlayerManager.deobfuscateSignature(videoId, params["s"] ?: return null)
            "$base&${params["sp"] ?: "signature"}=${URLEncoder.encode(signature, Charsets.UTF_8)}"
        } ?: return null
        return YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated(videoId, url)
    }
}

/**
 * Film i strumienie z odpowiedzi `player`. Ścieżki bez adresu (tylko SABR) pomijamy; bez żadnej
 * odtwarzalnej ścieżki film jest dla nas niedostępny.
 */
internal fun parsePlayerResponse(json: JsonObject, url: (JsonElement) -> String?): VideoDetails {
    val status = json.at("playabilityStatus", "status").string()
    if (status != "OK") {
        val reason = json.at("playabilityStatus", "reason").string().orEmpty()
        throw when {
            "bot" in reason -> AppError.BotCheck()
            status == "LOGIN_REQUIRED" || "age" in reason -> AppError.AgeRestricted()
            else -> AppError.Unavailable()
        }
    }
    val details = json.at("videoDetails")
    val streaming = json.at("streamingData")
    val adaptive = streaming.at("adaptiveFormats").array().mapNotNull { format -> url(format)?.let { format to it } }
    val videoOnly = adaptive.filter { (format, _) -> format.mime().startsWith("video/") }.map { (format, address) -> format.videoTrack(address) }
    // Wersje DRC („stała głośność”) dublują zwykłe ścieżki
    val audio = adaptive.filter { (format, _) -> format.mime().startsWith("audio/") && format.at("isDrc").bool() != true }
        .map { (format, address) -> format.audioTrack(address) }
    val muxed = streaming.at("formats").array().mapNotNull { format -> url(format)?.let { format.videoTrack(it) } }
    val hls = streaming.at("hlsManifestUrl").string()
    if (videoOnly.isEmpty() && audio.isEmpty() && muxed.isEmpty() && hls == null) throw AppError.Unavailable()
    val live = details.at("isLive").bool() == true
    val video = Video(
        id = details.at("videoId").string().orEmpty(),
        title = details.at("title").string().orEmpty(),
        channelName = details.at("author").string(),
        channelId = details.at("channelId").string(),
        channelAvatarUrl = null,
        thumbnailUrl = details.at("thumbnail", "thumbnails").array().lastOrNull().at("url").string(),
        durationSeconds = details.at("lengthSeconds").string()?.toLongOrNull()?.takeIf { it > 0 && !live },
        viewCount = details.at("viewCount").string()?.toLongOrNull(),
        uploadedAt = null,
        uploadedText = null,
        isLive = live,
        isShort = false,
    )
    val streams = StreamSet(
        videoOnly = videoOnly,
        audio = audio,
        muxed = muxed,
        hlsUrl = hls,
        dashManifestUrl = null,
        subtitles = json.at("captions", "playerCaptionsTracklistRenderer", "captionTracks").array().mapNotNull { it.subtitleTrack() },
        expiresAt = streaming.at("expiresInSeconds").string()?.toLongOrNull()?.let { Instant.now().plusSeconds(it) }
            ?: (videoOnly + muxed).map { it.url }.plus(audio.map { it.url }).firstNotNullOfOrNull(::expiry),
        durationMs = adaptive.mapNotNull { (format, _) -> format.at("approxDurationMs").string()?.toLongOrNull() }.maxOrNull(),
    )
    return VideoDetails(video, details.at("shortDescription").string().orEmpty(), false, null, null, 0, streams, emptyList())
}

private fun JsonElement.subtitleTrack(): SubtitleTrack? {
    val language = at("languageCode").string() ?: return null
    return SubtitleTrack(
        url = at("baseUrl").string() ?: return null,
        languageTag = language,
        name = at("name", "simpleText").string() ?: at("name", "runs").array().firstOrNull().at("text").string() ?: language,
        isAutoGenerated = at("kind").string() == "asr",
    )
}

private fun JsonElement.mime(): String = at("mimeType").string().orEmpty().substringBefore(';')

private fun JsonElement.codec(): String? = at("mimeType").string()?.substringAfter("codecs=\"", "")?.substringBefore('"')?.ifEmpty { null }

private fun JsonElement.videoTrack(url: String) = VideoTrack(
    url = url,
    itag = at("itag").int(),
    mimeType = mime(),
    codec = codec(),
    width = at("width").int(),
    height = at("height").int(),
    fps = at("fps").int(),
    bitrate = at("bitrate").int(),
    quality = at("qualityLabel").string().orEmpty(),
    segmentIndex = segmentIndex(),
)

private fun JsonElement.audioTrack(url: String) = AudioTrack(
    url = url,
    itag = at("itag").int(),
    mimeType = mime(),
    codec = codec(),
    bitrate = at("averageBitrate").int().takeIf { it > 0 } ?: at("bitrate").int(),
    languageTag = at("audioTrack", "id").string()?.substringBefore('.'),
    trackName = at("audioTrack", "displayName").string(),
    // Rodzaj ścieżki YouTube podaje w parametrze `xtags` adresu, np. „acont=dubbed”
    kind = when (Regex("""acont(?:=|%3D)(\w+)""").find(url)?.groupValues?.get(1)) {
        "original" -> AudioTrackKind.ORIGINAL
        "dubbed", "dubbed-auto" -> AudioTrackKind.DUBBED
        "descriptive" -> AudioTrackKind.DESCRIPTIVE
        "secondary" -> AudioTrackKind.SECONDARY
        else -> null
    },
    sampleRate = at("audioSampleRate").string()?.toIntOrNull(),
    channels = at("audioChannels").int().takeIf { it > 0 },
    segmentIndex = segmentIndex(),
)

private fun JsonElement.segmentIndex(): SegmentIndex? {
    val init = at("initRange").range() ?: return null
    val index = at("indexRange").range() ?: return null
    return SegmentIndex(init, index)
}

// Liczby w odpowiedziach bywają tekstem („123”) albo liczbą
private fun JsonElement?.range(): LongRange? {
    val start = at("start").long() ?: return null
    val end = at("end").long() ?: return null
    return start..end
}

private fun JsonElement?.long(): Long? = (this as? JsonPrimitive)?.let { it.longOrNull ?: it.content.toLongOrNull() }

private fun JsonElement?.int(): Int = long()?.toInt() ?: 0

private fun JsonElement?.bool(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull
