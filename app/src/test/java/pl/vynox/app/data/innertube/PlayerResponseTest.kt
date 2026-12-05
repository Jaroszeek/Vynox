package pl.vynox.app.data.innertube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import pl.vynox.app.core.AppError
import pl.vynox.app.core.at
import pl.vynox.app.core.string
import pl.vynox.app.domain.model.AudioTrackKind
import pl.vynox.app.domain.model.SubtitleTrack

class PlayerResponseTest {

    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

    // W teście „rozszyfrowanie” to po prostu adres albo pole cipher z przedrostkiem
    private val url = { format: JsonElement ->
        format.at("url").string() ?: format.at("signatureCipher").string()?.let { "deciphered:$it" }
    }

    @Test
    fun `maps adaptive formats and skips tracks without an address`() {
        val details = parsePlayerResponse(
            json(
                """
                {"playabilityStatus":{"status":"OK"},
                 "videoDetails":{"videoId":"v1","title":"T","author":"A","channelId":"UC1","lengthSeconds":"212","viewCount":"42","shortDescription":"D"},
                 "streamingData":{"expiresInSeconds":"21540","adaptiveFormats":[
                   {"itag":137,"url":"https://v/videoplayback?itag=137","mimeType":"video/mp4; codecs=\"avc1.640028\"","width":1920,"height":1080,"fps":30,"bitrate":4000000,"qualityLabel":"1080p",
                    "initRange":{"start":"0","end":"740"},"indexRange":{"start":"741","end":"1234"},"approxDurationMs":"212345"},
                   {"itag":251,"signatureCipher":"s=x&url=y","mimeType":"audio/webm; codecs=\"opus\"","bitrate":150000,"averageBitrate":130000,"audioSampleRate":"48000","audioChannels":2},
                   {"itag":250,"url":"https://v/videoplayback?itag=250","mimeType":"audio/webm; codecs=\"opus\"","bitrate":70000,"isDrc":true},
                   {"itag":248,"mimeType":"video/webm; codecs=\"vp9\"","width":1920,"height":1080}
                 ]}}
                """,
            ),
            url,
        )
        assertEquals("T", details.video.title)
        assertEquals("UC1", details.video.channelId)
        assertEquals(212L, details.video.durationSeconds)
        assertEquals("D", details.description)
        val streams = details.streams
        assertEquals(listOf(137), streams.videoOnly.map { it.itag })
        assertEquals("avc1.640028", streams.videoOnly[0].codec)
        assertEquals(0L..740L, streams.videoOnly[0].segmentIndex?.init)
        assertEquals(listOf(251), streams.audio.map { it.itag })
        assertEquals("deciphered:s=x&url=y", streams.audio[0].url)
        assertEquals(130_000, streams.audio[0].bitrate)
        assertEquals(212_345L, streams.durationMs)
    }

    @Test
    fun `reads the audio track kind from xtags`() {
        val details = parsePlayerResponse(
            json(
                """
                {"playabilityStatus":{"status":"OK"},"videoDetails":{"videoId":"v1"},"streamingData":{"adaptiveFormats":[
                  {"itag":251,"url":"https://v/videoplayback?xtags=acont%3Ddubbed%3Alang%3Dpl","mimeType":"audio/webm; codecs=\"opus\"","audioTrack":{"id":"pl.3","displayName":"polski"}}
                ]}}
                """,
            ),
            url,
        )
        val track = details.streams.audio.single()
        assertEquals(AudioTrackKind.DUBBED, track.kind)
        assertEquals("pl", track.languageTag)
    }

    @Test
    fun `maps playability errors`() {
        assertThrows(AppError.BotCheck::class.java) {
            parsePlayerResponse(json("""{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in to confirm you're not a bot"}}"""), url)
        }
        assertThrows(AppError.AgeRestricted::class.java) {
            parsePlayerResponse(json("""{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in to confirm your age"}}"""), url)
        }
        assertThrows(AppError.Unavailable::class.java) {
            parsePlayerResponse(json("""{"playabilityStatus":{"status":"ERROR","reason":"Video unavailable"}}"""), url)
        }
    }

    @Test
    fun `maps caption tracks for account playback`() {
        val details = parsePlayerResponse(
            json(
                """
                {"playabilityStatus":{"status":"OK"},
                 "videoDetails":{"videoId":"v1","title":"T"},
                 "streamingData":{"formats":[{"itag":18,"url":"https://v/videoplayback?itag=18","mimeType":"video/mp4","width":640,"height":360}]},
                 "captions":{"playerCaptionsTracklistRenderer":{"captionTracks":[
                   {"baseUrl":"https://www.youtube.com/api/timedtext?v=v1&lang=pl","name":{"runs":[{"text":"Polish"}]},"languageCode":"pl"},
                   {"baseUrl":"https://www.youtube.com/api/timedtext?v=v1&lang=en&kind=asr","name":{"simpleText":"English (auto-generated)"},"languageCode":"en","kind":"asr"},
                   {"languageCode":"de"}
                 ]}}}
                """,
            ),
            url,
        )
        assertEquals(
            listOf(
                SubtitleTrack("https://www.youtube.com/api/timedtext?v=v1&lang=pl", "pl", "Polish", isAutoGenerated = false),
                SubtitleTrack("https://www.youtube.com/api/timedtext?v=v1&lang=en&kind=asr", "en", "English (auto-generated)", isAutoGenerated = true),
            ),
            details.streams.subtitles,
        )
    }
}
