package pl.vynox.app.ui.screens.livetv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.vynox.app.core.AppError
import pl.vynox.app.data.twitch.LiveFollows
import pl.vynox.app.domain.model.LiveResults
import pl.vynox.app.domain.repository.LiveSource
import java.util.Locale
import javax.inject.Inject

/** [LOCAL]: transmisje w języku aplikacji. */
enum class LiveTab { LIVE, LOCAL, CATEGORIES, FOLLOWED }

data class LiveTvUiState(
    val tab: LiveTab = LiveTab.LIVE,
    /** Tekst w polu wyszukiwania. */
    val query: String = "",
    /** Wyszukana fraza; null, gdy ekran pokazuje zakładkę. */
    val submitted: String? = null,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: AppError? = null,
    val results: LiveResults = LiveResults(),
    /** Zakładka „Obserwowane” bez żadnego kanału. */
    val nothingFollowed: Boolean = false,
)

/** Dział LiveTV i ekran jednej kategorii: zawsze jedna lista naraz, z jednego zapytania. */
@HiltViewModel
class LiveTvViewModel @Inject constructor(private val source: LiveSource, private val follows: LiveFollows) : ViewModel() {

    private val state = MutableStateFlow(LiveTvUiState())
    val uiState: StateFlow<LiveTvUiState> = state.asStateFlow()
    private var category: String? = null
    private var opened = false
    private var job: Job? = null

    init {
        viewModelScope.launch {
            follows.follows.drop(1).collect { if (state.value.tab == LiveTab.FOLLOWED && state.value.submitted == null) load(keep = true) }
        }
    }

    /** Pierwsze wejście na ekran; [categoryId] null to cały dział. */
    fun open(categoryId: String?) {
        if (opened) return
        opened = true
        category = categoryId
        load()
    }

    fun selectTab(tab: LiveTab) {
        state.update { it.copy(tab = tab) }
        load()
    }

    fun onQueryChange(text: String) {
        state.update { it.copy(query = text) }
        // Wyczyszczone pole wraca do zakładki
        if (text.isEmpty() && state.value.submitted != null) {
            state.update { it.copy(submitted = null) }
            load()
        }
    }

    fun search(text: String) {
        val phrase = text.trim()
        if (phrase.isEmpty()) return
        state.update { it.copy(query = phrase, submitted = phrase) }
        load()
    }

    fun refresh() = load(keep = true)

    fun retry() = load()

    private fun load(keep: Boolean = false) {
        job?.cancel()
        state.update { if (keep && !it.loading) it.copy(refreshing = true) else it.copy(loading = true, refreshing = false, error = null, results = LiveResults()) }
        job = viewModelScope.launch {
            val current = state.value
            val categoryId = category
            var nothingFollowed = false
            val result = when {
                categoryId != null -> source.category(categoryId).map { LiveResults(it) }
                current.submitted != null -> source.search(current.submitted)
                current.tab == LiveTab.LIVE -> source.top().map { LiveResults(it) }
                current.tab == LiveTab.LOCAL -> source.top(if (Locale.getDefault().language == "pl") "pl" else "en").map { LiveResults(it) }
                current.tab == LiveTab.CATEGORIES -> source.categories().map { LiveResults(categories = it) }
                else -> {
                    val logins = follows.all().map { it.login }
                    nothingFollowed = logins.isEmpty()
                    source.channels(logins).map { LiveResults(it) }
                }
            }
            state.update { before ->
                val settled = before.copy(loading = false, refreshing = false, nothingFollowed = nothingFollowed)
                result.fold(
                    onSuccess = { settled.copy(results = it, error = null) },
                    // Nieudane odświeżenie zostawia to, co było na ekranie
                    onFailure = { error -> if (keep && before.error == null) settled else settled.copy(error = error as? AppError ?: AppError.Unknown(error)) },
                )
            }
        }
    }
}
