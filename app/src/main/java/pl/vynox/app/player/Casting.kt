package pl.vynox.app.player

import android.content.ContentResolver
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.CastTrackSelector
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.MediaQueueItem
import com.google.android.gms.cast.MediaTrack
import com.google.common.collect.ImmutableSet

// Odbiornik może dopisać własne ścieżki obrazu i dźwięku z manifestu, więc napisy mają numery z dala od nich
private const val SUBTITLE_TRACK_ID_BASE = 1000L

/**
 * Film dla odbiornika Cast: zamiast manifestu w adresie `data:` (którego telewizor nie odczyta)
 * adres pośrednika w telefonie ([CastProxy]), który podaje też pobrane pliki i napisy (WebVTT).
 */
@OptIn(UnstableApi::class)
internal class CastMediaItems(private val proxy: CastProxy) : MediaItemConverter {
    private val converter = DefaultMediaItemConverter()

    // Przez Cast przechodzą tylko tytuł, autor i miniatura; czas filmu i kanał (do historii) zostają tutaj
    private val metadata = HashMap<String, MediaMetadata>()

    override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
        val live = mediaItem.localConfiguration?.mimeType == MimeTypes.APPLICATION_M3U8
        metadata[mediaItem.mediaId] = mediaItem.mediaMetadata
        val url = proxy.mediaUrl(mediaItem.mediaId, live)
        // Pobrany film ma miniaturę w pliku, więc telewizor nie pyta o nią serwera obrazów YouTube
        val offline = mediaItem.localConfiguration?.uri?.scheme == ContentResolver.SCHEME_FILE
        val remote = MediaItem.Builder()
            .setMediaId(mediaItem.mediaId)
            .setMediaMetadata(
                if (offline) mediaItem.mediaMetadata.buildUpon().setArtworkUri(proxy.thumbnailUrl(mediaItem.mediaId).toUri()).build() else mediaItem.mediaMetadata,
            )
            .setUri(url)
            .setMimeType(if (live) MimeTypes.APPLICATION_M3U8 else MimeTypes.APPLICATION_MPD)
            .build()
        val item = converter.toMediaQueueItem(remote)
        val subtitles = mediaItem.localConfiguration?.subtitleConfigurations.orEmpty()
            .filter { it.language != null }
            // Do telefonu wraca z Cast sam język ścieżki, więc dwie ścieżki w jednym języku byłyby nie do odróżnienia
            .sortedBy { it.id == AUTO_SUBTITLES_ID }
            .distinctBy { it.language }
        if (subtitles.isNotEmpty()) {
            item.media?.writer?.setMediaTracks(
                subtitles.mapIndexed { index, subtitle ->
                    MediaTrack.Builder(SUBTITLE_TRACK_ID_BASE + index, MediaTrack.TYPE_TEXT)
                        .setSubtype(MediaTrack.SUBTYPE_SUBTITLES)
                        .setContentId(proxy.subtitlesUrl(asWebVtt(subtitle.uri.toString())))
                        .setContentType(MimeTypes.TEXT_VTT)
                        .setLanguage(subtitle.language)
                        .setName(subtitle.label)
                        .build()
                },
            )
        }
        return item
    }

    override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem {
        val item = converter.toMediaItem(mediaQueueItem)
        return metadata[item.mediaId]?.let { item.buildUpon().setMediaMetadata(it).build() } ?: item
    }
}

private val FormatParam = Regex("([?&]fmt=)[^&]*")

/** NewPipe podaje napisy w TTML; telewizor dostaje WebVTT, podstawowy format napisów w Cast, który YouTube też podaje. */
internal fun asWebVtt(url: String): String = FormatParam.replace(url, "$1vtt")

/**
 * Telefon → telewizor jak domyślnie w Media3. Telewizor → telefon: adresy pośrednika poza sesją
 * Cast nie działają, więc bieżący film z kolejki ładuje się od nowa w tym samym miejscu.
 */
@OptIn(UnstableApi::class)
internal class CastTransfer(
    private val local: Player,
    private val queue: PlaybackQueue,
    private val proxy: CastProxy,
) : CastPlayer.TransferCallback {

    override fun transferState(sourcePlayer: Player, targetPlayer: Player) {
        if (targetPlayer !== local) return CastPlayer.TransferCallback.DEFAULT.transferState(sourcePlayer, targetPlayer)
        val sameVideo = sourcePlayer.currentMediaItem?.mediaId == queue.queue.value.current?.id
        val position = if (sameVideo) sourcePlayer.currentPosition else C.TIME_UNSET
        val play = sourcePlayer.playWhenReady
        // Bez tego lokalny odtwarzacz na chwilę wznowiłby film sprzed sesji Cast
        local.clearMediaItems()
        queue.reload(position, play)
        proxy.stop()
    }
}

/**
 * Bez tego odbiornik ignoruje wybór ścieżek. Napisy według tych samych ustawień co w telefonie,
 * a obraz i dźwięk zostają takie, jakie dobrał odbiornik.
 */
@OptIn(UnstableApi::class)
internal class CastSubtitleSelector : CastTrackSelector() {
    override fun evaluate(request: CastTrackSelectorRequest): CastTrackSelectorResult {
        val others = request.currentlySelectedTrackGroups.filter { it.type != C.TRACK_TYPE_TEXT }
        val subtitles = subtitles(request.trackGroupList, request.trackSelectionParameters)
        return request.buildResultUpon().setSelections(ImmutableSet.copyOf(others + listOfNotNull(subtitles))).build()
    }

    /** Wybrana ścieżka napisów, a gdy jej nie ma (np. przy kolejnym filmie), pierwsza w preferowanym języku. */
    private fun subtitles(groups: List<TrackGroup>, parameters: TrackSelectionParameters): TrackGroup? {
        if (C.TRACK_TYPE_TEXT in parameters.disabledTrackTypes) return null
        val subtitles = groups.filter { it.type == C.TRACK_TYPE_TEXT }
        return subtitles.firstOrNull { it in parameters.overrides }
            ?: subtitles.inLanguage(parameters.preferredTextLanguages) { it.getFormat(0).language }
    }
}

/** Pierwszy element w najbardziej preferowanym języku; „pl” pasuje też do „pl-PL”, a „pt-BR” do „pt”. */
internal fun <T> List<T>.inLanguage(preferred: List<String>, language: (T) -> String?): T? =
    preferred.firstNotNullOfOrNull { wanted ->
        firstOrNull { item -> language(item)?.substringBefore('-').equals(wanted.substringBefore('-'), ignoreCase = true) }
    }
