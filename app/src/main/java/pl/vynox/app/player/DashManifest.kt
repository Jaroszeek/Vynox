package pl.vynox.app.player

import pl.vynox.app.domain.model.AudioTrack
import pl.vynox.app.domain.model.AudioTrackKind
import pl.vynox.app.domain.model.SegmentIndex
import pl.vynox.app.domain.model.StreamSet
import pl.vynox.app.domain.model.VideoTrack
import java.util.Locale

/**
 * Manifest DASH złożony z osobnych strumieni YouTube. Wszystkie jakości w jednym manifeście
 * pozwalają ExoPlayerowi samemu dobierać jakość do łącza (Auto), zmieniać ją i ścieżkę audio
 * bez przeładowania filmu, a w trybie „tylko audio” w ogóle nie pobierać obrazu.
 */
internal object DashManifest {

    /** Null, gdy nie ma z czego złożyć manifestu (brak dźwięku z indeksem albo czasu trwania). */
    fun build(streams: StreamSet): String? {
        val durationMs = streams.durationMs ?: return null
        val audio = streams.audio.filter { it.segmentIndex != null && it.codec != null && it.mimeType != null }
        if (audio.isEmpty()) return null
        val video = streams.videoOnly.filter { it.segmentIndex != null && it.codec != null && it.mimeType != null }

        var setId = 0
        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?>""")
            append("""<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" profiles="urn:mpeg:dash:profile:isoff-on-demand:2011" type="static"""")
            append(""" minBufferTime="PT1.5S" mediaPresentationDuration="${isoDuration(durationMs)}"><Period>""")
            video.groupBy { it.mimeType }.forEach { (mimeType, tracks) ->
                append("""<AdaptationSet id="${setId++}" contentType="video" mimeType="$mimeType" subsegmentAlignment="true">""")
                tracks.forEach { appendVideo(it) }
                append("</AdaptationSet>")
            }
            audio.groupBy { AudioGroup(it.mimeType!!, it.languageTag, it.trackName, it.kind) }.forEach { (group, tracks) ->
                append("""<AdaptationSet id="${setId++}" contentType="audio" mimeType="${group.mimeType}" subsegmentAlignment="true"""")
                group.languageTag?.let { append(""" lang="${escape(it)}"""") }
                append(">")
                group.role()?.let { append("""<Role schemeIdUri="urn:mpeg:dash:role:2011" value="$it"/>""") }
                group.trackName?.let { append("<Label>${escape(it)}</Label>") }
                tracks.forEach { appendAudio(it) }
                append("</AdaptationSet>")
            }
            append("</Period></MPD>")
        }
    }

    private data class AudioGroup(val mimeType: String, val languageTag: String?, val trackName: String?, val kind: AudioTrackKind?) {
        // „main” wskazuje oryginał, który odtwarzacz wybiera domyślnie zamiast dubbingu
        fun role(): String? = when (kind) {
            AudioTrackKind.ORIGINAL, null -> "main"
            AudioTrackKind.DUBBED -> "dub"
            AudioTrackKind.DESCRIPTIVE -> "description"
            AudioTrackKind.SECONDARY -> "alternate"
        }
    }

    private fun StringBuilder.appendVideo(track: VideoTrack) {
        append("""<Representation id="${track.itag}" codecs="${escape(track.codec!!)}" bandwidth="${track.bitrate}"""")
        append(""" width="${track.width}" height="${track.height}"""")
        if (track.fps > 0) append(""" frameRate="${track.fps}"""")
        append(">")
        appendSegments(track.url, track.segmentIndex!!)
        append("</Representation>")
    }

    private fun StringBuilder.appendAudio(track: AudioTrack) {
        append("""<Representation id="${track.itag}" codecs="${escape(track.codec!!)}" bandwidth="${track.bitrate}"""")
        track.sampleRate?.let { append(""" audioSamplingRate="$it"""") }
        append(">")
        track.channels?.let {
            append("""<AudioChannelConfiguration schemeIdUri="urn:mpeg:dash:23003:3:audio_channel_configuration:2011" value="$it"/>""")
        }
        appendSegments(track.url, track.segmentIndex!!)
        append("</Representation>")
    }

    private fun StringBuilder.appendSegments(url: String, index: SegmentIndex) {
        append("<BaseURL>${escape(url)}</BaseURL>")
        append("""<SegmentBase indexRange="${index.index.first}-${index.index.last}">""")
        append("""<Initialization range="${index.init.first}-${index.init.last}"/></SegmentBase>""")
    }

    private fun isoDuration(ms: Long) = String.format(Locale.ROOT, "PT%d.%03dS", ms / 1000, ms % 1000)

    private fun escape(text: String) = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
