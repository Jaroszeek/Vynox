package pl.vynox.app.domain.model

import java.time.Instant

/** Komentarz pod filmem; [text] w HTML (linki, znaczniki czasu). */
data class Comment(
    val id: String,
    val authorName: String,
    val authorAvatarUrl: String?,
    val authorChannelId: String?,
    val text: String,
    val likeCount: Long?,
    val publishedAt: Instant?,
    /** Data tak, jak podaje ją YouTube, gdy dokładna jest nieznana. */
    val publishedText: String?,
    val isPinned: Boolean,
    /** Serduszko od autora filmu. */
    val isHearted: Boolean,
    /** Komentarz autora kanału. */
    val isByChannelOwner: Boolean,
    val isEdited: Boolean,
    val replyCount: Int,
    /** Pierwsza strona odpowiedzi; null, gdy ich nie ma. */
    val replies: PageToken?,
)

enum class CommentSort { TOP, NEWEST }

/** Strona komentarzy; [disabled] i [count] znane tylko z pierwszej strony najlepszych. */
data class CommentsPage(val comments: Paged<Comment>, val disabled: Boolean = false, val count: Long? = null)
