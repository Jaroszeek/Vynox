package pl.vynox.app.ui.screens.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import pl.vynox.app.R
import pl.vynox.app.data.twitch.ChatMessage
import pl.vynox.app.data.twitch.ChatPart
import pl.vynox.app.domain.model.LiveFollow
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.ui.components.LiveFollowButton
import pl.vynox.app.ui.components.compactNumber
import pl.vynox.app.ui.components.countLabel
import pl.vynox.app.ui.components.relativeTimeLabel
import pl.vynox.app.ui.components.rememberCopyLink
import pl.vynox.app.ui.glass.BarInsets
import pl.vynox.app.ui.glass.GlassButton
import pl.vynox.app.ui.glass.GlassIconButton
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme
import pl.vynox.app.ui.theme.ensureContrast

/** Miejsca kolumn na tablecie, takie same jak przy zwykłym filmie. */
internal class LivePanes(val videoSpace: Dp, val infoWidth: Dp, val infoStart: Dp, val sideTop: Dp)

/**
 * Ekran transmisji z LiveTV pod obrazem: dane kanału, a zamiast komentarzy i podobnych filmów czat.
 * Z [panes] (tablet) czat stoi w kolumnie obok.
 */
@Composable
internal fun LiveInfo(
    content: WatchContent,
    login: String,
    panes: LivePanes?,
    audioOnly: Boolean,
    onToggleAudioOnly: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val info: @Composable () -> Unit = {
        when (content) {
            WatchContent.Loading -> InfoSkeleton()
            is WatchContent.Failed -> InfoError(content.error, onRetry)
            is WatchContent.Ready -> LiveHeader(content.details, login, audioOnly, onToggleAudioOnly)
        }
    }
    val chat: @Composable (Modifier) -> Unit = { if (content is WatchContent.Ready) Chat(login, it) }
    if (panes == null) {
        Column(modifier.fillMaxWidth()) {
            info()
            chat(Modifier.weight(1f))
        }
    } else {
        Row(modifier.fillMaxWidth().windowInsetsPadding(BarInsets.only(WindowInsetsSides.Horizontal))) {
            Column(Modifier.padding(start = panes.infoStart).width(panes.infoWidth)) {
                Spacer(Modifier.height(panes.videoSpace))
                Column(Modifier.verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.navigationBars)) {
                    info()
                    (content as? WatchContent.Ready)?.details?.description?.takeIf { it.isNotBlank() }?.let {
                        Text(it, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = VynoxTheme.colors.textSecondary)
                    }
                }
            }
            chat(Modifier.weight(1f).padding(top = panes.sideTop, end = 8.dp))
        }
    }
}

/** Zwarty nagłówek: na telefonie resztę ekranu zajmuje czat. */
@Composable
private fun LiveHeader(details: VideoDetails, login: String, audioOnly: Boolean, onToggleAudioOnly: () -> Unit) {
    val video = details.video
    val copyLink = rememberCopyLink()
    val secondary = VynoxTheme.colors.textSecondary
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(video.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(
                    video.viewCount?.let { countLabel(R.plurals.watching_count, it) },
                    video.uploadedAt?.let { relativeTimeLabel(it) },
                    details.category,
                )
                Text(meta.joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            GlassIconButton(
                onToggleAudioOnly,
                painterResource(if (audioOnly) R.drawable.ic_audio_only_filled else R.drawable.ic_audio_only),
                stringResource(R.string.player_audio_only),
                glass = false,
            )
            GlassIconButton({ copyLink(video) }, painterResource(R.drawable.ic_link), stringResource(R.string.action_copy_link), glass = false)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AsyncImage(video.channelAvatarUrl, contentDescription = null, Modifier.size(40.dp).clip(VynoxShapes.Pill).background(VynoxTheme.colors.surface))
            Column(Modifier.weight(1f)) {
                Text(video.channelName.orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                details.channelSubscriberCount?.let {
                    Text(stringResource(R.string.live_followers, compactNumber(it)), style = MaterialTheme.typography.bodySmall, color = secondary)
                }
            }
            LiveFollowButton(LiveFollow(login, video.channelName ?: login, video.channelAvatarUrl))
        }
    }
}

@Composable
private fun Chat(login: String, modifier: Modifier = Modifier) {
    val viewModel: ChatViewModel = hiltViewModel()
    LaunchedEffect(login) { viewModel.open(login) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ChatList(state, modifier)
}

/** Czat od dołu: nowe wiadomości przewijają listę, dopóki nie czyta się starszych. */
@Composable
private fun ChatList(state: ChatUiState, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var following by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling -> following = !scrolling && listState.firstVisibleItemIndex == 0 }
    }
    val newest = state.messages.firstOrNull()?.index
    // Lista trzyma się wiadomości, którą pokazuje, więc nowszą trzeba jej wskazać
    SideEffect { if (following && newest != null) listState.requestScrollToItem(0) }
    Column(modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
        val status = if (state.connected) R.string.chat_title else R.string.chat_connecting
        Text(stringResource(status), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleSmall, color = VynoxTheme.colors.textSecondary)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                reverseLayout = true,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom),
            ) {
                items(state.messages, key = { it.index }) { ChatRow(it.value) }
            }
            if (!following && !listState.isScrollInProgress) {
                GlassButton(
                    onClick = { scope.launch { listState.scrollToItem(0) }.invokeOnCompletion { following = true } },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                    prominent = true,
                ) { Text(stringResource(R.string.chat_newest)) }
            }
        }
    }
}

@Composable
private fun ChatRow(message: ChatMessage) {
    val colors = VynoxTheme.colors
    val nameColor = message.color?.let { ensureContrast(Color(it).copy(alpha = 1f), colors.background) } ?: colors.accent
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = nameColor, fontWeight = FontWeight.SemiBold)) { append(message.name) }
        append(": ")
        message.parts.forEach { part -> if (part.emoteUrl != null) appendInlineContent(part.emoteUrl, part.text) else append(part.text) }
    }
    val emotes = message.parts.mapNotNull { it.emoteUrl }.distinct().associateWith { url ->
        InlineTextContent(Placeholder(1.8.em, 1.8.em, PlaceholderVerticalAlign.Center)) { name -> AsyncImage(url, contentDescription = name, Modifier.fillMaxSize()) }
    }
    Text(text, inlineContent = emotes, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 300)
@Composable
private fun ChatListPreview() {
    val name = stringResource(R.string.app_name)
    val messages = (3 downTo 1).map { IndexedValue(it, ChatMessage("$it", null, name, 0x3030FF * it, listOf(ChatPart(name)))) }
    VynoxTheme { ChatList(ChatUiState(connected = true, messages = messages)) }
}
