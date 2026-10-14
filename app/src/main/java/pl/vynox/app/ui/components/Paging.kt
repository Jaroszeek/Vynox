package pl.vynox.app.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.vynox.app.core.AppError
import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged

/** Lista ładowana stronami: pierwsza strona, odświeżanie, kolejne strony i ich błędy. */
data class PagedState<T>(
    val items: List<T> = emptyList(),
    /** Pierwsze ładowanie: zamiast listy szkielety. */
    val loading: Boolean = true,
    /** Przeciągnięcie w dół: lista zostaje, u góry kręci się wskaźnik. */
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    /** Błąd, gdy nie ma czego pokazać; przy niepowodzeniu kolejnej strony zostaje lista. */
    val error: AppError? = null,
    val moreFailed: Boolean = false,
    val endReached: Boolean = false,
)

/**
 * Ładowanie listy stronami dla ViewModeli. Elementy powtarzające się między stronami (po [key])
 * są pomijane, bo YouTube potrafi zwrócić ten sam film na dwóch stronach.
 */
class PagedLoader<T>(
    private val scope: CoroutineScope,
    private val key: (T) -> Any,
    private val load: suspend (PageToken?) -> Result<Paged<T>>,
) {
    private val mutableState = MutableStateFlow(PagedState<T>())
    val state: StateFlow<PagedState<T>> = mutableState.asStateFlow()
    private var next: PageToken? = null
    private var job: Job? = null

    /** [keepItems]: odświeżenie przeciągnięciem, bez chowania listy. */
    fun refresh(keepItems: Boolean = false) {
        job?.cancel()
        mutableState.update { if (keepItems && it.items.isNotEmpty()) it.copy(refreshing = true) else PagedState() }
        job = scope.launch {
            load(null).fold(
                onSuccess = { page ->
                    next = page.next
                    mutableState.value = PagedState(page.items.distinctBy(key), loading = false, endReached = page.next == null)
                },
                onFailure = { error ->
                    mutableState.update {
                        it.copy(loading = false, refreshing = false, error = if (it.items.isEmpty()) error.toAppError() else null)
                    }
                },
            )
        }
    }

    fun loadMore() {
        val token = next ?: return
        if (job?.isActive == true) return
        mutableState.update { it.copy(loadingMore = true, moreFailed = false) }
        job = scope.launch {
            load(token).fold(
                onSuccess = { page ->
                    next = page.next
                    mutableState.update { state ->
                        val known = state.items.mapTo(HashSet(), key)
                        state.copy(
                            items = state.items + page.items.filterNot { key(it) in known },
                            loadingMore = false,
                            endReached = page.next == null,
                        )
                    }
                },
                onFailure = { mutableState.update { it.copy(loadingMore = false, moreFailed = true) } },
            )
        }
    }
}

private fun Throwable.toAppError(): AppError = this as? AppError ?: AppError.Unknown(this)

/** Doczytuje kolejną stronę, gdy do końca listy zostało kilka elementów (przewijanie bez końca). */
@Composable
fun LoadMoreEffect(listState: LazyListState, onLoadMore: () -> Unit, remaining: Int = 5) {
    val loadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(listState, remaining) {
        // Para (blisko końca, liczba elementów): po doczytaniu strony warunek sprawdza się na nowo
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            (info.totalItemsCount > 0 && last >= info.totalItemsCount - remaining) to info.totalItemsCount
        }
            .distinctUntilChanged()
            .filter { (nearEnd, _) -> nearEnd }
            .collect { loadMore() }
    }
}
