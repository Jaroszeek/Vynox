package pl.vynox.app.data.download

import android.media.MediaCodecList
import android.media.MediaFormat
import pl.vynox.app.domain.model.AudioTrack
import pl.vynox.app.domain.model.AudioTrackKind
import pl.vynox.app.domain.model.StreamSet
import pl.vynox.app.domain.model.VideoTrack
import pl.vynox.app.player.isHdrCodec

private val ContentLength = Regex("""[?&]clen=(\d+)""")

/** Wariant pobierania: jakość obrazu (etykieta z YouTube; [height] null: tylko audio), wybrane ścieżki i szacowany rozmiar. */
data class DownloadOption(
    val height: Int?,
    val video: VideoTrack?,
    val audio: AudioTrack,
    val videoBytes: Long,
    val audioBytes: Long,
) {
    val bytes: Long get() = videoBytes + audioBytes
}

/**
 * Warianty do wyboru: po jednym na jakość i do tego „tylko audio”. Bez HDR, a z kilku kodeków
 * wybieramy ten, który urządzenie najłatwiej zdekoduje ([decodable] sprawdza, czy w ogóle potrafi).
 */
fun downloadOptions(streams: StreamSet, decodable: (VideoTrack) -> Boolean): List<DownloadOption> {
    val audio = bestAudio(streams.audio) ?: return emptyList()
    val audioBytes = estimatedBytes(audio.url, audio.bitrate, streams.durationMs)
    val video = streams.videoOnly
        .filter { codecRank(it.codec) != null && !isHdrCodec(it.codec) && decodable(it) }
        .groupBy { qualityHeight(it) }
        .map { (height, tracks) ->
            height to tracks.minWith(compareBy<VideoTrack> { codecRank(it.codec) }.thenByDescending { it.fps }.thenByDescending { it.bitrate })
        }
        .sortedByDescending { it.first }
        .map { (height, track) -> DownloadOption(height, track, audio, estimatedBytes(track.url, track.bitrate, streams.durationMs), audioBytes) }
    return video + DownloadOption(height = null, video = null, audio = audio, videoBytes = 0, audioBytes = audioBytes)
}

/** Oryginalna ścieżka dźwięku (nie dubbing) o najwyższej jakości. */
internal fun bestAudio(tracks: List<AudioTrack>): AudioTrack? =
    tracks.filter { it.kind == null || it.kind == AudioTrackKind.ORIGINAL }.ifEmpty { tracks }.maxByOrNull { it.bitrate }

/** Rozmiar z parametru `clen` adresu; bez niego z bitrate i czasu trwania. */
internal fun estimatedBytes(url: String, bitrate: Int, durationMs: Long?): Long =
    contentLength(url) ?: ((durationMs ?: 0) * bitrate / 8_000)

/** Dokładny rozmiar pliku strumienia, jeśli adres go podaje. */
internal fun contentLength(url: String): Long? = ContentLength.find(url)?.groupValues?.get(1)?.toLongOrNull()

// H.264 zdekoduje każde urządzenie, VP9 prawie każde, AV1 tylko nowsze (inne kodeki pomijamy)
private val CodecPreference = listOf(MediaFormat.MIMETYPE_VIDEO_AVC, MediaFormat.MIMETYPE_VIDEO_VP9, MediaFormat.MIMETYPE_VIDEO_AV1)

private val Decoders by lazy { MediaCodecList(MediaCodecList.REGULAR_CODECS) }

private fun codecMime(codec: String?): String? = when {
    codec == null -> null
    codec.startsWith("avc1") -> MediaFormat.MIMETYPE_VIDEO_AVC
    codec.startsWith("vp9") || codec.startsWith("vp09") -> MediaFormat.MIMETYPE_VIDEO_VP9
    codec.startsWith("av01") -> MediaFormat.MIMETYPE_VIDEO_AV1
    else -> null
}

private fun codecRank(codec: String?): Int? = codecMime(codec)?.let(CodecPreference::indexOf)

/** Czy urządzenie ma dekoder dla ścieżki w jej rozmiarze i liczbie klatek (np. AV1 w 4K bywa za ciężkie). */
fun deviceDecodes(track: VideoTrack): Boolean {
    val mime = codecMime(track.codec) ?: return false
    val format = MediaFormat.createVideoFormat(mime, track.width, track.height)
    if (track.fps > 0) format.setInteger(MediaFormat.KEY_FRAME_RATE, track.fps)
    return Decoders.findDecoderForFormat(format) != null
}

// Etykieta z YouTube („1080p60” → 1080), bo przy nietypowych proporcjach krótszy bok daje obce wartości (np. 1280p)
private fun qualityHeight(track: VideoTrack): Int =
    track.quality.takeWhile(Char::isDigit).toIntOrNull() ?: if (track.width > 0 && track.height > 0) minOf(track.width, track.height) else track.height
