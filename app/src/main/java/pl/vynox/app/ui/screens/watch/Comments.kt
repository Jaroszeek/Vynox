package pl.vynox.app.ui.screens.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import pl.vynox.app.R
import pl.vynox.app.domain.model.Comment
import pl.vynox.app.domain.model.CommentSort
import pl.vynox.app.ui.components.ErrorMessage
import pl.vynox.app.ui.components.LoadMoreEffect
import pl.vynox.app.ui.components.LoadMoreFooter
import pl.vynox.app.ui.components.PagedState
import pl.vynox.app.ui.components.ScreenMessage
import pl.vynox.app.ui.components.compactNumber
import pl.vynox.app.ui.components.countLabel
import pl.vynox.app.ui.components.relativeTimeLabel
import pl.vynox.app.ui.glass.GlassBottomSheet
import pl.vynox.app.ui.glass.GlassCard
import pl.vynox.app.ui.glass.GlassChip
import pl.vynox.app.ui.glass.GlassScaffold
import pl.vynox.app.ui.glass.GlassSkeleton
import pl.vynox.app.ui.theme.VynoxShapes
import pl.vynox.app.ui.theme.VynoxTheme

// Długi komentarz zwinięty do tylu linii
private const val COMMENT_COLLAPSED_LINES = 6

class CommentsCallbacks(
    val onSort: (CommentSort) -> Unit,
    val onLoadMore: () -> Unit,
    val onRetry: () -> Unit,
    val onToggleReplies: (Comment) -> Unit,
    val onMoreReplies: (Comment) -> Unit,
    val onSeek: (Long) -> Unit,
    val onOpenChannel: (String) -> Unit,
)

/** Karta pod opisem: liczba komentarzy i pierwszy z nich; dotknięcie otwiera pełną listę. */
@Composable
fun CommentsTeaser(state: CommentsUiState, onOpen: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val colors = VynoxTheme.colors
    val page = state.page
    val first = page.items.firstOrNull()
    val onClick = when {
        first != null -> onOpen
        page.error != null -> onRetry
        else -> null
    }
    GlassCard(modifier.fillMaxWidth(), onClick = onClick) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CommentsHeading(state.count)
            when {
                state.disabled -> Text(stringResource(R.string.comments_disabled), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                page.loading -> GlassSkeleton(Modifier.fillMaxWidth(0.8f).height(14.dp))
                page.error != null -> Text(stringResource(R.string.comments_failed), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                first == null -> Text(stringResource(R.string.comments_empty), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(first.authorAvatarUrl, contentDescription = null, Modifier.size(24.dp).clip(VynoxShapes.Pill).background(colors.surface))
                    // W podglądzie sam tekst, bez linków (dotknięcie otwiera całą listę)
                    val preview = remember(first.text) { AnnotatedString.fromHtml(first.text).text }
                    Text(preview, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun CommentsHeading(count: Long?) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.comments_title), style = MaterialTheme.typography.titleSmall)
        count?.let { Text(compactNumber(it), style = MaterialTheme.typography.bodySmall, color = VynoxTheme.colors.textSecondary) }
    }
}

/** Pełna lista komentarzy w arkuszu: sortowanie, przewijanie bez końca i odpowiedzi rozwijane pod komentarzem. */
@Composable
fun CommentsSheet(visible: Boolean, state: CommentsUiState, videoId: String, callbacks: CommentsCallbacks, onDismiss: () -> Unit) {
    GlassBottomSheet(visible = visible, onDismiss = onDismiss, modifier = Modifier.fillMaxHeight(0.85f)) {
        CommentsHeader(state, callbacks.onSort)
        val listState = rememberLazyListState()
        LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(bottom = 8.dp)) { commentItems(state, videoId, callbacks) }
        LoadMoreEffect(listState, callbacks.onLoadMore)
    }
}

/** Nagłówek listy komentarzy: liczba i sortowanie. */
@Composable
internal fun CommentsHeader(state: CommentsUiState, onSort: (CommentSort) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Box(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) { CommentsHeading(state.count) }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChip(stringResource(R.string.comments_sort_top), state.sort == CommentSort.TOP, { onSort(CommentSort.TOP) })
            GlassChip(stringResource(R.string.comments_sort_newest), state.sort == CommentSort.NEWEST, { onSort(CommentSort.NEWEST) })
        }
    }
}

/** Komentarze z odpowiedziami jako pozycje listy: w arkuszu, a na tablecie pod opisem filmu. */
internal fun LazyListScope.commentItems(state: CommentsUiState, videoId: String, callbacks: CommentsCallbacks) {
    val page = state.page
    when {
        state.disabled -> item { ScreenMessage(stringResource(R.string.comments_disabled)) }
        page.loading -> items(4) { CommentSkeleton() }
        page.error != null -> item { ErrorMessage(page.error, callbacks.onRetry) }
        page.items.isEmpty() -> item { ScreenMessage(stringResource(R.string.comments_empty)) }
        else -> {
            page.items.forEach { comment ->
                val thread = state.replies[comment.id]
                item(key = comment.id) { CommentRow(comment, videoId, callbacks, thread = thread) }
                if (thread?.expanded == true) {
                    items(thread.items, key = { "reply:${comment.id}:${it.id}" }) { reply -> CommentRow(reply, videoId, callbacks, isReply = true) }
                    item(key = "replies:${comment.id}") { RepliesFooter(thread) { callbacks.onMoreReplies(comment) } }
                }
            }
            if (!page.endReached) item { LoadMoreFooter(page.loadingMore, page.moreFailed, callbacks.onLoadMore) }
        }
    }
}

@Composable
private fun CommentRow(comment: Comment, videoId: String, callbacks: CommentsCallbacks, thread: RepliesState? = null, isReply: Boolean = false) {
    val colors = VynoxTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(start = if (isReply) 64.dp else 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            comment.authorAvatarUrl,
            contentDescription = comment.authorName,
            Modifier
                .size(if (isReply) 28.dp else 36.dp)
                .clip(VynoxShapes.Pill)
                .background(colors.surface)
                .clickable(enabled = comment.authorChannelId != null, role = Role.Button) { comment.authorChannelId?.let(callbacks.onOpenChannel) },
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (comment.isPinned) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_pin), contentDescription = null, Modifier.size(14.dp), tint = colors.textSecondary)
                    Text(stringResource(R.string.comments_pinned), style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                }
            }
            CommentAuthor(comment)
            CommentText(comment, videoId, callbacks.onSeek)
            CommentReactions(comment)
            if (!isReply && comment.replyCount > 0 && comment.replies != null) {
                Text(
                    if (thread?.expanded == true) {
                        stringResource(R.string.comments_hide_replies)
                    } else {
                        pluralStringResource(R.plurals.comment_replies, comment.replyCount, comment.replyCount)
                    },
                    Modifier.clip(VynoxShapes.Small).clickable(role = Role.Button) { callbacks.onToggleReplies(comment) }.padding(vertical = 4.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accent,
                )
            }
        }
    }
}

// Autor kanału wyróżniony jak w YouTube: nazwa w pigułce
@Composable
private fun CommentAuthor(comment: Comment) {
    val colors = VynoxTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            comment.authorName,
            Modifier.then(
                if (comment.isByChannelOwner) Modifier.background(colors.textSecondary.copy(alpha = 0.25f), VynoxShapes.Pill).padding(horizontal = 6.dp) else Modifier,
            ),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val time = comment.publishedAt?.let { relativeTimeLabel(it) } ?: comment.publishedText
        val details = listOfNotNull(time, stringResource(R.string.comments_edited).takeIf { comment.isEdited }).joinToString(" · ")
        if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 1)
    }
}

@Composable
private fun CommentText(comment: Comment, videoId: String, onSeek: (Long) -> Unit) {
    var expanded by rememberSaveable(comment.id) { mutableStateOf(false) }
    var overflows by remember(comment.id) { mutableStateOf(false) }
    val text = rememberLinkedText(comment.text, isHtml = true, videoId, onSeek)
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = if (expanded) Int.MAX_VALUE else COMMENT_COLLAPSED_LINES,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
    )
    if (overflows || expanded) {
        Text(
            stringResource(if (expanded) R.string.description_less else R.string.description_more),
            Modifier.clip(VynoxShapes.Small).clickable(role = Role.Button) { expanded = !expanded },
            style = MaterialTheme.typography.labelMedium,
            color = VynoxTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun CommentReactions(comment: Comment) {
    val colors = VynoxTheme.colors
    val likes = comment.likeCount?.takeIf { it > 0 }
    if (likes == null && !comment.isHearted) return
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        likes?.let { count ->
            val description = countLabel(R.plurals.like_count, count)
            Row(
                Modifier.clearAndSetSemantics { contentDescription = description },
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_thumb_up), contentDescription = null, Modifier.size(16.dp), tint = colors.textSecondary)
                Text(compactNumber(count), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            }
        }
        if (comment.isHearted) {
            Icon(painterResource(R.drawable.ic_favorite_filled), contentDescription = stringResource(R.string.comments_hearted), Modifier.size(16.dp), tint = colors.error)
        }
    }
}

@Composable
private fun RepliesFooter(thread: RepliesState, onMore: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(start = 64.dp, end = 16.dp, bottom = 4.dp)) {
        when {
            thread.loading -> CircularProgressIndicator(Modifier.padding(4.dp).size(20.dp), color = VynoxTheme.colors.accent, strokeWidth = 2.dp)
            thread.failed || thread.next != null -> Text(
                stringResource(if (thread.failed) R.string.comments_replies_failed else R.string.comments_more_replies),
                Modifier.clip(VynoxShapes.Small).clickable(role = Role.Button, onClick = onMore).padding(vertical = 4.dp),
                style = MaterialTheme.typography.labelLarge,
                color = VynoxTheme.colors.accent,
            )
        }
    }
}

@Composable
private fun CommentSkeleton() {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassSkeleton(Modifier.size(36.dp), VynoxShapes.Pill)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GlassSkeleton(Modifier.fillMaxWidth(0.4f).height(12.dp))
            GlassSkeleton(Modifier.fillMaxWidth().height(12.dp))
            GlassSkeleton(Modifier.fillMaxWidth(0.7f).height(12.dp))
        }
    }
}

private val PreviewComments = listOf(
    Comment(
        "c1", "Rick Astley", null, "UC1", "Thanks for <b>1 billion</b> views! Best part at <a href=\"https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=43s\">0:43</a>",
        likeCount = 125_000, publishedAt = null, publishedText = "2 years ago",
        isPinned = true, isHearted = true, isByChannelOwner = true, isEdited = false, replyCount = 1200, replies = null,
    ),
    Comment(
        "c2", "Viewer", null, null, "Still a masterpiece.", likeCount = 42, publishedAt = null, publishedText = "1 day ago",
        isPinned = false, isHearted = false, isByChannelOwner = false, isEdited = true, replyCount = 0, replies = null,
    ),
)

private val PreviewCallbacks = CommentsCallbacks({}, {}, {}, {}, {}, {}, {})

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true)
@Composable
private fun CommentsTeaserPreview() {
    VynoxTheme {
        CommentsTeaser(CommentsUiState(page = PagedState(PreviewComments, loading = false), count = 4_200), onOpen = {}, onRetry = {}, Modifier.padding(16.dp))
    }
}

@Preview(backgroundColor = 0xFF0A0A0C, showBackground = true, heightDp = 640)
@Composable
private fun CommentsSheetPreview() {
    VynoxTheme {
        GlassScaffold {
            CommentsSheet(true, CommentsUiState(page = PagedState(PreviewComments, loading = false, endReached = true), count = 4_200), "v1", PreviewCallbacks, onDismiss = {})
        }
    }
}
