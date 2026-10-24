package pl.vynox.app.ui.screens.channel

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import pl.vynox.app.R
import pl.vynox.app.domain.model.Channel
import pl.vynox.app.domain.model.ChannelTab
import pl.vynox.app.domain.model.Video
import pl.vynox.app.domain.model.key
import pl.vynox.app.ui.components.ErrorMessage
import pl.vynox.app.ui.components.LoadMoreEffect
import pl.vynox.app.ui.components.LoadMoreFooter
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.NotificationBell
import pl.vynox.app.ui.components.SubscribeButton
import pl.vynox.app.ui.components.VideoCardSkeleton
import pl.vynox.app.ui.components.YouTubeItemCard
import pl.vynox.app.ui.components.countLabel
import pl.vynox.app.ui.glass.GlassChip
import pl.vynox.app.ui.glass.GlassSkeleton
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

@Composable
fun ChannelScreenRoute(channelId: String, contentPadding: PaddingValues) {
    val viewModel = hiltViewModel<ChannelViewModel, ChannelViewModel.Factory>(creationCallback = { it.create(channelId) })
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ChannelScreen(state, contentPadding, viewModel::selectTab, viewModel::retry, viewModel::loadMore)
}

/** Kanał: baner, avatar, nazwa, subskrybenci i zakładki Filmy, Shorts, Na żywo, Playlisty. */
@Composable
fun ChannelScreen(
    state: ChannelUiState,
    contentPadding: PaddingValues,
    onSelectTab: (ChannelTab) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val channel = state.channel
    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            state.error != null -> item { ErrorMessage(state.error, onRetry) }
            channel == null -> item { HeaderSkeleton() }
            else -> {
                item(key = "header") { ChannelHeader(channel) }
                item(key = "tabs") { TabChips(channel.tabs, state.tab, onSelectTab) }
            }
        }
        val items = state.items
        when {
            state.error != null -> Unit
            items.loading -> items(2) { VideoCardSkeleton(Modifier.padding(horizontal = 16.dp)) }
            items.error != null -> item { ErrorMessage(items.error, onRetry) }
            items.items.isEmpty() -> item { ScreenMessage(stringResource(R.string.channel_empty_tab)) }
            else -> {
                items(items.items, key = { it.key }) { item ->
                    YouTubeItemCard(item, if (item is Video) Modifier.padding(horizontal = 16.dp) else Modifier)
                }
                if (!items.endReached) item { LoadMoreFooter(items.loadingMore, items.moreFailed, onLoadMore) }
            }
        }
    }
    LoadMoreEffect(listState, onLoadMore)
}

@Composable
private fun ChannelHeader(channel: Channel) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        channel.bannerUrl?.let {
            AsyncImage(
                it,
                contentDescription = null,
                Modifier.fillMaxWidth().aspectRatio(16f / 5f).clip(VynoxShapes.Card).background(VynoxTheme.colors.surface),
                contentScale = ContentScale.Crop,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            AsyncImage(
                channel.avatarUrl,
                contentDescription = null,
                Modifier.size(72.dp).clip(VynoxShapes.Pill).background(VynoxTheme.colors.surface),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(channel.name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                channel.subscriberCount?.let {
                    Text(countLabel(R.plurals.subscriber_count, it), style = MaterialTheme.typography.bodyMedium, color = VynoxTheme.colors.textSecondary)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubscribeButton(channel.id, channel.name, channel.avatarUrl)
            NotificationBell(channel.id)
        }
    }
}

@Composable
private fun HeaderSkeleton() {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        GlassSkeleton(Modifier.fillMaxWidth().aspectRatio(16f / 5f), VynoxShapes.Card)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            GlassSkeleton(Modifier.size(72.dp), VynoxShapes.Pill)
            GlassSkeleton(Modifier.fillMaxWidth(0.6f).height(24.dp))
        }
    }
}

@Composable
private fun TabChips(tabs: List<ChannelTab>, selected: ChannelTab, onSelect: (ChannelTab) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(tabs) { tab -> GlassChip(stringResource(tab.labelRes()), selected = tab == selected, onClick = { onSelect(tab) }) }
    }
}

@StringRes
private fun ChannelTab.labelRes(): Int = when (this) {
    ChannelTab.VIDEOS -> R.string.channel_tab_videos
    ChannelTab.SHORTS -> R.string.nav_shorts
    ChannelTab.LIVE -> R.string.home_live
    ChannelTab.PLAYLISTS -> R.string.title_playlists
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 560)
@Composable
private fun ChannelScreenPreview() {
    VynoxTheme {
        val channel = Channel("UC1", "Rick Astley", null, null, 4_200_000, "", isVerified = true, tabs = ChannelTab.entries)
        ChannelScreen(ChannelUiState(channel = channel), PaddingValues(vertical = 16.dp), {}, {}, {})
    }
}
