package pl.vynox.app.youtubedebug

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.PlaylistSummary
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.domain.model.YouTubeItem
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassCard
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.glass.GlassSkeleton
import pl.vynox.app.ui.glass.GlassSurface
import pl.vynox.app.ui.glass.GlassTopBar
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

@Composable
fun YouTubeDebugRoute(viewModel: YouTubeDebugViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    YouTubeDebugScreen(state, viewModel::load, viewModel::runDurabilityTest, viewModel::startCastProxy)
}

@Composable
private fun YouTubeDebugScreen(state: YouTubeDebugUiState, onLoad: (String) -> Unit, onDurability: () -> Unit, onCastProxy: () -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val open: (String) -> Unit = { url ->
        input = url
        onLoad(url)
    }
    GlassScaffold(
        chrome = {
            GlassTopBar(Modifier.align(Alignment.TopCenter), title = { Text(stringResource(R.string.yt_debug_title)) })
        },
    ) {
        val bars = WindowInsets.systemBars.asPaddingValues()
        LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(16.dp, bars.calculateTopPadding() + 80.dp, 16.dp, bars.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { InputCard(input, { input = it }, onLoad = { onLoad(input) }) }
            if (state.parsedLink != null || state.loading || state.result != null) {
                item {
                    Section(R.string.yt_debug_link) { Mono(state.parsedLink ?: stringResource(R.string.yt_debug_search_mode)) }
                }
            }
            if (state.loading) item { GlassSkeleton(Modifier.fillMaxWidth().height(120.dp), VynoxShapes.Card) }
            state.error?.let { error ->
                item { Section(R.string.yt_debug_error) { Mono(error, color = VynoxTheme.colors.error) } }
            }
            when (val result = state.result) {
                is DebugResult.VideoResult -> {
                    item { CastProxyCard(state.castUrl, onCastProxy) }
                    videoSections(result.details, state.durability, onDurability, open)
                }
                is DebugResult.PlaylistResult -> item {
                    val details = result.details
                    Section(R.string.yt_debug_playlist) {
                        Text(details.summary.title, style = MaterialTheme.typography.titleMedium)
                        Mono("${details.summary.uploaderName} · ${details.summary.videoCount} · next=${details.videos.next != null}")
                        details.videos.items.forEach { ItemRow(it, open) }
                    }
                }
                is DebugResult.ChannelResult -> item {
                    val channel = result.channel
                    Section(R.string.yt_debug_channel) {
                        Text(channel.name, style = MaterialTheme.typography.titleMedium)
                        Mono("${channel.id} · subs=${channel.subscriberCount} · tabs=${channel.tabs}")
                        result.tabs.forEach { (tab, items) ->
                            Text(tab.name, style = MaterialTheme.typography.labelLarge, color = VynoxTheme.colors.accent)
                            items.forEach { ItemRow(it, open) }
                        }
                    }
                }
                is DebugResult.SearchResult -> {
                    item { Section(R.string.yt_debug_suggestions) { Mono(result.suggestions.joinToString(" · ")) } }
                    item { Section(R.string.yt_debug_results) { result.items.forEach { ItemRow(it, open) } } }
                }
                null -> Unit
            }
        }
    }
}

private fun LazyListScope.videoSections(
    details: VideoDetails,
    durability: DurabilityTest?,
    onDurability: () -> Unit,
    open: (String) -> Unit,
) {
    val video = details.video
    val streams = details.streams
    item {
        Section(R.string.yt_debug_video) {
            Text(video.title, style = MaterialTheme.typography.titleMedium)
            Mono("${video.channelName} (${video.channelId})")
            Mono("views=${video.viewCount} likes=${details.likeCount} duration=${video.durationSeconds}s age=${details.ageLimit}")
            Mono("live=${video.isLive} short=${video.isShort} uploaded=${video.uploadedAt ?: video.uploadedText}")
            Mono(stringResource(R.string.yt_debug_expires, streams.expiresAt.toString()))
            Text(details.description.take(300), style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary)
        }
    }
    item { DurabilityCard(durability, enabled = streams.videoOnly.isNotEmpty() || streams.audio.isNotEmpty(), onDurability) }
    item {
        Section(R.string.yt_debug_video_only) {
            streams.videoOnly.sortedByDescending { it.height }.forEach { Mono("${it.itag} · ${it.quality} · ${it.fps}fps · ${it.codec} · ${it.bitrate / 1000} kb/s") }
        }
    }
    item {
        Section(R.string.yt_debug_audio) {
            streams.audio.forEach { Mono("${it.itag} · ${it.codec} · ${it.bitrate / 1000} kb/s · ${it.languageTag ?: "-"} ${it.kind ?: ""}") }
        }
    }
    item {
        Section(R.string.yt_debug_muxed) {
            streams.muxed.forEach { Mono("${it.itag} · ${it.quality} · ${it.codec}") }
            Mono("HLS: ${streams.hlsUrl != null} · DASH: ${streams.dashManifestUrl != null}")
        }
    }
    item {
        Section(R.string.yt_debug_subtitles) {
            Mono(streams.subtitles.joinToString(" · ") { if (it.isAutoGenerated) "${it.languageTag}*" else it.languageTag })
        }
    }
    item { Section(R.string.yt_debug_related) { details.related.take(10).forEach { ItemRow(it, open) } } }
}

@Composable
private fun CastProxyCard(url: String?, onStart: () -> Unit) {
    Section(R.string.yt_debug_cast_proxy) {
        Text(stringResource(R.string.yt_debug_cast_proxy_info), style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary)
        url?.let { SelectionContainer { Mono(it) } }
        GlassButton(onClick = onStart, enabled = url == null) { Text(stringResource(R.string.yt_debug_cast_proxy_start)) }
    }
}

@Composable
private fun DurabilityCard(test: DurabilityTest?, enabled: Boolean, onStart: () -> Unit) {
    Section(R.string.yt_debug_durability) {
        Text(stringResource(R.string.yt_debug_durability_info), style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary)
        if (test != null) {
            Mono(test.track)
            test.first?.let { Mono(stringResource(R.string.yt_debug_durability_first, it)) }
            if (test.second == null && test.first != null) Mono(stringResource(R.string.yt_debug_durability_wait, test.secondsLeft))
            test.second?.let { Mono(stringResource(R.string.yt_debug_durability_second, it)) }
        }
        GlassButton(onClick = onStart, enabled = enabled && (test == null || test.second != null)) {
            Text(stringResource(R.string.yt_debug_durability_start))
        }
    }
}

@Composable
private fun InputCard(input: String, onInput: (String) -> Unit, onLoad: () -> Unit) {
    val colors = VynoxTheme.colors
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassSurface(Modifier.fillMaxWidth().height(52.dp), shape = VynoxShapes.Pill, contentAlignment = Alignment.CenterStart) {
                Box(Modifier.padding(horizontal = 20.dp)) {
                    if (input.isEmpty()) Text(stringResource(R.string.yt_debug_hint), color = colors.textSecondary)
                    BasicTextField(
                        value = input,
                        onValueChange = onInput,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                        cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { onLoad() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(onClick = {
                    scope.launch {
                        val clip = clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }
                        clip?.getItemAt(0)?.coerceToText(context)?.toString()?.let(onInput)
                    }
                }) { Text(stringResource(R.string.yt_debug_paste)) }
                GlassButton(onClick = onLoad, prominent = true) { Text(stringResource(R.string.yt_debug_load)) }
            }
        }
    }
}

@Composable
private fun ItemRow(item: YouTubeItem, open: (String) -> Unit) {
    val (label, url) = when (item) {
        is Video -> "▶ ${item.title} · ${item.channelName}" to
            if (item.isShort) "https://www.youtube.com/shorts/${item.id}" else "https://www.youtube.com/watch?v=${item.id}"
        is ChannelSummary -> "@ ${item.name} · ${item.subscriberCount}" to
            if (item.id.startsWith("@")) "https://www.youtube.com/${item.id}" else "https://www.youtube.com/channel/${item.id}"
        is PlaylistSummary -> "≡ ${item.title} · ${item.videoCount}" to "https://www.youtube.com/playlist?list=${item.id}"
    }
    Text(
        text = label,
        modifier = Modifier.fillMaxWidth().clickable { open(url) }.padding(vertical = 6.dp),
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Section(@StringRes title: Int, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = VynoxTheme.colors.accent)
            content()
        }
    }
}

@Composable
private fun Mono(text: String, color: Color = VynoxTheme.colors.textPrimary) {
    Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = color)
}
