package pl.vynox.app.youtubedebug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import pl.vynox.app.data.youtube.GoogleVideo
import pl.vynox.app.domain.link.YouTubeLink
import pl.vynox.app.domain.link.YouTubeLinkParser
import pl.vynox.app.domain.model.Channel
import pl.vynox.app.domain.model.ChannelTab
import pl.vynox.app.domain.model.PlaylistDetails
import pl.vynox.app.domain.model.SearchFilter
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.domain.model.YouTubeItem
import pl.vynox.app.domain.repository.ChannelSource
import pl.vynox.app.domain.repository.PlaylistSource
import pl.vynox.app.domain.repository.SearchSource
import pl.vynox.app.domain.repository.StreamResolver
import pl.vynox.app.domain.model.SubtitleStyle
import pl.vynox.app.player.CastMediaItems
import pl.vynox.app.player.CastProxy
import pl.vynox.app.player.StreamMediaItems
import javax.inject.Inject

sealed interface DebugResult {
    data class VideoResult(val details: VideoDetails) : DebugResult
    data class PlaylistResult(val details: PlaylistDetails) : DebugResult
    data class ChannelResult(val channel: Channel, val tabs: Map<ChannelTab, List<YouTubeItem>>) : DebugResult
    data class SearchResult(val suggestions: List<String>, val items: List<YouTubeItem>) : DebugResult
}

/** Ten sam adres strumienia pobrany teraz i po [DURABILITY_WAIT_SECONDS] s (problem 403 po ok. minucie). */
data class DurabilityTest(
    val track: String,
    val first: String? = null,
    val secondsLeft: Int = DURABILITY_WAIT_SECONDS,
    val second: String? = null,
)

data class YouTubeDebugUiState(
    val parsedLink: String? = null,
    val loading: Boolean = false,
    val result: DebugResult? = null,
    val error: String? = null,
    val durability: DurabilityTest? = null,
    /** Adres filmu w pośredniku Cast i ścieżki napisów (do sprawdzenia w przeglądarce w tej samej sieci). */
    val castUrl: String? = null,
)

const val DURABILITY_WAIT_SECONDS = 70

@HiltViewModel
class YouTubeDebugViewModel @Inject constructor(
    private val streams: StreamResolver,
    private val search: SearchSource,
    private val channels: ChannelSource,
    private val playlists: PlaylistSource,
    private val client: OkHttpClient,
    private val castProxy: CastProxy,
    private val mediaItems: StreamMediaItems,
) : ViewModel() {

    private val state = MutableStateFlow(YouTubeDebugUiState())
    val uiState: StateFlow<YouTubeDebugUiState> = state.asStateFlow()
    private var durabilityJob: Job? = null

    fun load(input: String) {
        val text = input.trim().ifEmpty { return }
        val link = YouTubeLinkParser.find(text)?.link
        durabilityJob?.cancel()
        state.value = YouTubeDebugUiState(parsedLink = link?.toString(), loading = true)
        viewModelScope.launch {
            val result = when (link) {
                is YouTubeLink.Video -> streams.resolve(link.id).map(DebugResult::VideoResult)
                is YouTubeLink.Short -> streams.resolve(link.id).map(DebugResult::VideoResult)
                is YouTubeLink.Playlist -> playlists.playlist(link.id).map(DebugResult::PlaylistResult)
                is YouTubeLink.Channel -> channels.channel(link.id).map { channel ->
                    val tabs = channel.tabs.associateWith { tab -> channels.tab(channel.id, tab).getOrNull()?.items.orEmpty().take(8) }
                    DebugResult.ChannelResult(channel, tabs)
                }
                is YouTubeLink.Live, null -> search.search(text, SearchFilter.ALL).map { page ->
                    DebugResult.SearchResult(search.suggestions(text).getOrDefault(emptyList()), page.items)
                }
            }
            state.update { current ->
                result.fold(
                    onSuccess = { current.copy(loading = false, result = it) },
                    onFailure = { current.copy(loading = false, error = "${it::class.simpleName}: ${it.cause?.message ?: it.message}") },
                )
            }
        }
    }

    // Ta sama zamiana co w sesji Cast, więc widać dokładnie to, co dostałby odbiornik
    fun startCastProxy() {
        val details = (state.value.result as? DebugResult.VideoResult)?.details ?: return
        val media = mediaItems.build(details)?.let { CastMediaItems(castProxy, mediaItems, ::SubtitleStyle).toMediaQueueItem(it).media } ?: return
        val subtitles = media.mediaTracks.orEmpty().map { "${it.language} (${it.name}): ${it.contentId}" }
        state.update { it.copy(castUrl = (listOf(media.contentUrl ?: media.contentId) + subtitles).joinToString("\n")) }
    }

    override fun onCleared() = castProxy.stop()

    /** Bierze najmniejszą ścieżkę obrazu (mało danych) i sprawdza, czy po minucie adres wciąż działa. */
    fun runDurabilityTest() {
        val details = (state.value.result as? DebugResult.VideoResult)?.details ?: return
        val video = details.streams.videoOnly.minByOrNull { it.bitrate }
        val url = video?.url ?: details.streams.audio.minByOrNull { it.bitrate }?.url ?: return
        durabilityJob?.cancel()
        durabilityJob = viewModelScope.launch {
            val track = video?.let { "itag ${it.itag} · ${it.quality}" } ?: "audio"
            state.update { it.copy(durability = DurabilityTest(track)) }
            val first = probe(url, 0L..65_535L, requestNumber = 0)
            state.update { it.copy(durability = it.durability?.copy(first = first)) }
            for (left in DURABILITY_WAIT_SECONDS downTo 1) {
                state.update { it.copy(durability = it.durability?.copy(secondsLeft = left)) }
                delay(1_000)
            }
            val second = probe(url, 131_072L..196_607L, requestNumber = 1)
            state.update { it.copy(durability = it.durability?.copy(secondsLeft = 0, second = second)) }
        }
    }

    private suspend fun probe(url: String, range: LongRange, requestNumber: Int): String = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(GoogleVideo.request(url, range, requestNumber)).execute().use { response ->
                "HTTP ${response.code} · ${response.body.bytes().size} B"
            }
        }.getOrElse { "${it::class.simpleName}: ${it.message}" }
    }
}
