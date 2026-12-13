package pl.vynox.app.data.home

import pl.vynox.app.domain.model.PageToken
import pl.vynox.app.domain.model.Paged
import pl.vynox.app.domain.model.Video

// Tyle nowych filmów wystarczy na pierwszy ekran; po tyle dalszych stron sięgamy, żeby je zebrać
private const val MIN_FRESH = 8
private const val MAX_EXTRA_PAGES = 2

/**
 * Strony jednej listy z pamięcią tego, co lista już pokazała, żeby odświeżenie dawało inne filmy niż przed
 * chwilą. Odświeżenie bierze początek źródła bez pokazanych filmów (źródło mogło dostać coś nowego), a gdy
 * to za mało, czyta dalej od miejsca, w którym lista skończyła się ostatnio. Gdy źródło nie ma już nic
 * nowego, lista zaczyna od początku. Pamięć jest tylko na czas działania aplikacji.
 */
class FreshPages {
    private val shown = HashSet<String>()

    /** Znacznik strony, na której lista ostatnio się skończyła. */
    private var resume: PageToken? = null

    suspend fun page(token: PageToken?, load: suspend (PageToken?) -> Result<Paged<Video>>): Result<Paged<Video>> =
        if (token == null) first(load) else load(token).onSuccess(::remember)

    private suspend fun first(load: suspend (PageToken?) -> Result<Paged<Video>>): Result<Paged<Video>> {
        val start = load(null).getOrElse { return Result.failure(it) }
        val (seen, resumeAt) = synchronized(shown) { shown.toSet() to resume }
        var fresh = start.items.filter { it.id !in seen }
        var next = start.next
        if (fresh.size < MIN_FRESH) {
            next = resumeAt ?: start.next
            var extra = 0
            while (fresh.size < MIN_FRESH && next != null && extra < MAX_EXTRA_PAGES) {
                // Nieudane doczytanie (np. znacznik strony już wygasł) nie psuje odświeżenia: zostaje to, co jest
                val more = load(next).getOrNull() ?: break
                fresh = (fresh + more.items.filter { it.id !in seen }).distinctBy { it.id }
                next = more.next
                extra++
            }
        }
        if (fresh.isEmpty()) synchronized(shown) { shown.clear() }
        return Result.success(if (fresh.isEmpty()) start else Paged(fresh, next)).onSuccess(::remember)
    }

    private fun remember(page: Paged<Video>) = synchronized(shown) {
        shown += page.items.map { it.id }
        resume = page.next
    }
}
