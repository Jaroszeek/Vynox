package pl.vynox.app.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import kotlin.math.roundToInt

/** Jakość obrazu tak, jak opisuje ją YouTube: krótszy bok („1080p”), płynność powyżej 30 kl./s („60”) i HDR. */
data class QualityOption(val height: Int, val fps: Int, val hdr: Boolean)

/** Ścieżka obrazu z odtwarzacza sprowadzona do tego, co potrzebne przy wyborze jakości. */
internal data class VideoCandidate(
    val groupIndex: Int,
    val trackIndex: Int,
    val quality: QualityOption,
    val bitrate: Int,
    /** Grupa (kodek), którą odtwarzacz właśnie gra; zostając przy niej unikamy zmiany dekodera. */
    val inSelectedGroup: Boolean,
)

/** Ścieżka dźwięku albo napisów do wyboru w menu. */
data class TrackOption(val groupIndex: Int, val language: String?, val label: String?, val selected: Boolean)

internal fun List<VideoCandidate>.qualityOptions(): List<QualityOption> = map { it.quality }
    .distinct()
    .sortedWith(compareByDescending<QualityOption> { it.height }.thenByDescending { it.fps }.thenByDescending { it.hdr })

internal fun List<VideoCandidate>.candidateFor(option: QualityOption): VideoCandidate? =
    filter { it.quality == option }.maxWithOrNull(compareBy<VideoCandidate> { it.inSelectedGroup }.thenBy { it.bitrate })

/** Jakość domyślna z ustawień: najwyższa nie większa niż [maxHeight] (bez HDR), a gdy takiej brak, najniższa. */
internal fun List<VideoCandidate>.candidateAtMost(maxHeight: Int): VideoCandidate? {
    val sdr = filter { !it.quality.hdr }.ifEmpty { this }
    val height = sdr.filter { it.quality.height <= maxHeight }.maxOfOrNull { it.quality.height }
        ?: sdr.minOfOrNull { it.quality.height }
        ?: return null
    return sdr.filter { it.quality.height == height }
        .maxWithOrNull(compareBy<VideoCandidate> { it.inSelectedGroup }.thenBy { it.quality.fps }.thenBy { it.bitrate })
}

/** HDR w ciągu kodeka VP9/AV1: charakterystyka przejścia 16 (PQ) albo 18 (HLG); ExoPlayer nie czyta jej z manifestu. */
internal fun isHdrCodec(codecs: String?): Boolean {
    val parts = codecs?.split('.') ?: return false
    val transfer = when (parts.first()) {
        "vp09" -> parts.getOrNull(6)
        "av01" -> parts.getOrNull(7)
        else -> null
    }
    return transfer == "16" || transfer == "18"
}

private val StandardHeights = listOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 4320)

/**
 * Jakość tak, jak opisuje ją YouTube: najwyższy standard, który obraz osiąga krótszym bokiem albo
 * (przy szerokich kadrach) dłuższym, z 5% zapasu na kodowanie, np. 3008×1280 to 1440p, a 1920×816 to 1080p.
 */
internal fun qualityHeight(width: Int, height: Int): Int {
    if (width <= 0 || height <= 0) return maxOf(width, height)
    val short = minOf(width, height)
    val long = maxOf(width, height)
    return StandardHeights.lastOrNull { short >= it * 0.95 || long >= it * 16 / 9 * 0.95 } ?: short
}

internal fun Format.toQuality() = QualityOption(
    height = qualityHeight(width, height),
    fps = frameRate.roundToInt().takeIf { it > 30 } ?: 0,
    hdr = isHdrCodec(codecs),
)

// Format.bitrate jest w Media3 oznaczone jako niestabilne, choć istnieje od ExoPlayera 2
@OptIn(UnstableApi::class)
internal fun Tracks.videoCandidates(): List<VideoCandidate> = groups.withIndex()
    .filter { (_, group) -> group.type == C.TRACK_TYPE_VIDEO }
    .flatMap { (groupIndex, group) ->
        (0 until group.length).filter(group::isTrackSupported).map { trackIndex ->
            val format = group.getTrackFormat(trackIndex)
            VideoCandidate(groupIndex, trackIndex, format.toQuality(), format.bitrate, group.isSelected)
        }
    }

/** Czy grana ścieżka obrazu jest w HDR. */
fun Tracks.isPlayingHdr(): Boolean = groups.any { group ->
    group.type == C.TRACK_TYPE_VIDEO && (0 until group.length).any { group.isTrackSelected(it) && isHdrCodec(group.getTrackFormat(it).codecs) }
}

private fun Tracks.options(type: Int): List<TrackOption> = groups.withIndex()
    .filter { (_, group) -> group.type == type && group.isSupported }
    .map { (index, group) -> TrackOption(index, group.getTrackFormat(0).language, group.getTrackFormat(0).label, group.isSelected) }
    // Ten sam język w dwóch kodekach to dla użytkownika jedna pozycja; zostaje ta odtwarzana
    .sortedByDescending { it.selected }
    .distinctBy { it.language to it.label }

fun Tracks.audioOptions(): List<TrackOption> = options(C.TRACK_TYPE_AUDIO)

fun Tracks.subtitleOptions(): List<TrackOption> = options(C.TRACK_TYPE_TEXT)

fun Tracks.qualityOptions(): List<QualityOption> = videoCandidates().qualityOptions()

/** Jakość wybrana ręcznie dla bieżącego filmu; null oznacza Auto. */
fun Player.manualQuality(): QualityOption? {
    val override = trackSelectionParameters.overrides.values.firstOrNull { it.type == C.TRACK_TYPE_VIDEO } ?: return null
    val trackIndex = override.trackIndices.firstOrNull() ?: return null
    return currentTracks.groups.firstOrNull { it.mediaTrackGroup == override.mediaTrackGroup }?.getTrackFormat(trackIndex)?.toQuality()
}

/** [option] null przywraca Auto. */
fun Player.selectQuality(option: QualityOption?) {
    if (option == null) {
        trackSelectionParameters = trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
    } else {
        currentTracks.videoCandidates().candidateFor(option)?.let(::overrideVideo)
    }
}

internal fun Player.selectQualityAtMost(maxHeight: Int) {
    currentTracks.videoCandidates().candidateAtMost(maxHeight)?.let(::overrideVideo)
}

private fun Player.overrideVideo(candidate: VideoCandidate) {
    val group = currentTracks.groups[candidate.groupIndex].mediaTrackGroup
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setOverrideForType(TrackSelectionOverride(group, candidate.trackIndex))
        .build()
}

fun Player.selectAudio(option: TrackOption) {
    val group = currentTracks.groups[option.groupIndex]
    val supported = (0 until group.length).filter(group::isTrackSupported)
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, supported))
        .build()
}

/** [option] null wyłącza napisy. Wybrany język zostaje preferowanym, więc kolejny film też go dostanie. */
fun Player.selectSubtitles(option: TrackOption?) {
    val builder = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, option == null)
    if (option == null) {
        builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
    } else {
        builder.setOverrideForType(TrackSelectionOverride(currentTracks.groups[option.groupIndex].mediaTrackGroup, 0))
        option.language?.let(builder::setPreferredTextLanguage)
    }
    trackSelectionParameters = builder.build()
}

internal fun Player.setSubtitlePreference(enabled: Boolean, language: String) {
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
        .setPreferredTextLanguage(language)
        .build()
}

val Player.isAudioOnly: Boolean get() = C.TRACK_TYPE_VIDEO in trackSelectionParameters.disabledTrackTypes

/** Wyłączona ścieżka obrazu nie jest w ogóle pobierana, więc „tylko audio” oszczędza dane bez przeładowania. */
fun Player.setAudioOnly(enabled: Boolean) {
    trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, enabled).build()
}
