package pl.vynox.app.ui.screens.watch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.vynox.app.domain.model.Comment
import pl.vynox.app.domain.model.CommentSort
import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.repository.CommentsSource
import pl.vynox.app.ui.components.PagedLoader
import pl.vynox.app.ui.components.PagedState
import javax.inject.Inject

/** Odpowiedzi na komentarz: wczytane strony, następna strona i to, czy są rozwinięte. */
data class RepliesState(
    val items: List<Comment> = emptyList(),
    val expanded: Boolean = false,
    val loading: Boolean = false,
    val failed: Boolean = false,
    val next: PageToken? = null,
)

data class CommentsUiState(
    val sort: CommentSort = CommentSort.TOP,
    val page: PagedState<Comment> = PagedState(),
    /** Autor wyłączył komentarze (wiadomo po pierwszej stronie najlepszych). */
    val disabled: Boolean = false,
    val count: Long? = null,
    val replies: Map<String, RepliesState> = emptyMap(),
)

/**
 * Komentarze filmu z ekranu filmu (karta z podglądem i arkusz z pełną listą). Żyje razem z aktywnością,
 * jak ekran filmu, więc przy zmianie filmu zaczyna od nowa ([load]).
 */
@HiltViewModel
class CommentsViewModel @Inject constructor(private val source: CommentsSource) : ViewModel() {
    private var videoId: String? = null
    private val sort = MutableStateFlow(CommentSort.TOP)
    // Wyłączone komentarze i ich liczba z pierwszej strony najlepszych
    private val summary = MutableStateFlow<Pair<Boolean, Long?>>(false to null)
    private val replies = MutableStateFlow(emptyMap<String, RepliesState>())
    private val replyJobs = HashMap<String, Job>()

    private val loader = PagedLoader(viewModelScope, Comment::id) { page ->
        val id = videoId ?: return@PagedLoader Result.success(Paged(emptyList(), null))
        val order = sort.value
        source.comments(id, order, page).map { result ->
            if (page == null && order == CommentSort.TOP) summary.value = result.disabled to result.count
            result.comments
        }
    }

    val uiState: StateFlow<CommentsUiState> = combine(sort, loader.state, summary, replies) { order, page, (disabled, count), threads ->
        CommentsUiState(order, page, disabled, count, threads)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CommentsUiState())

    fun load(videoId: String) {
        if (videoId == this.videoId) return
        this.videoId = videoId
        sort.value = CommentSort.TOP
        summary.value = false to null
        resetReplies()
        loader.refresh()
    }

    fun setSort(order: CommentSort) {
        if (order == sort.value) return
        sort.value = order
        resetReplies()
        loader.refresh()
    }

    fun retry() = loader.refresh()

    fun loadMore() = loader.loadMore()

    /** Rozwija albo zwija odpowiedzi; przy pierwszym rozwinięciu wczytuje ich pierwszą stronę. */
    fun toggleReplies(comment: Comment) {
        val current = replies.value[comment.id]
        when {
            current?.expanded == true -> replies.update { it + (comment.id to current.copy(expanded = false)) }
            current != null && current.items.isNotEmpty() -> replies.update { it + (comment.id to current.copy(expanded = true)) }
            else -> comment.replies?.let { loadReplies(comment.id, it) }
        }
    }

    /** Kolejna strona odpowiedzi, a po nieudanym pierwszym wczytaniu ponowienie od początku. */
    fun moreReplies(comment: Comment) {
        val current = replies.value[comment.id] ?: return
        val page = if (current.items.isEmpty()) comment.replies else current.next
        page?.let { loadReplies(comment.id, it) }
    }

    private fun loadReplies(commentId: String, page: PageToken) {
        val id = videoId ?: return
        if (replyJobs[commentId]?.isActive == true) return
        replies.update { it + (commentId to (it[commentId] ?: RepliesState()).copy(expanded = true, loading = true, failed = false)) }
        replyJobs[commentId] = viewModelScope.launch {
            val result = source.replies(id, page)
            // Odpowiedź dla poprzedniego filmu albo innego sortowania już nikogo nie interesuje
            if (id != videoId) return@launch
            replies.update { threads ->
                val thread = threads[commentId] ?: return@update threads
                threads + (commentId to result.fold(
                    onSuccess = { more -> thread.copy(items = (thread.items + more.items).distinctBy(Comment::id), loading = false, next = more.next) },
                    onFailure = { thread.copy(loading = false, failed = true) },
                ))
            }
        }
    }

    private fun resetReplies() {
        replyJobs.values.forEach { it.cancel() }
        replyJobs.clear()
        replies.value = emptyMap()
    }
}
