package pl.vynox.app.domain.repository

import pl.vynox.app.domain.model.LiveCategory
import pl.vynox.app.domain.model.LiveChannel
import pl.vynox.app.domain.model.LiveResults
import pl.vynox.app.domain.model.VideoDetails

/** LiveTV: transmisje na żywo spoza YouTube. Każda lista to jedna strona. */
interface LiveSource {
    /** Najpopularniejsze transmisje; [language] („pl”, „en”) zostawia tylko nadawane w tym języku. */
    suspend fun top(language: String? = null): Result<List<LiveChannel>>

    suspend fun categories(): Result<List<LiveCategory>>

    suspend fun category(id: String): Result<List<LiveChannel>>

    suspend fun search(query: String): Result<LiveResults>

    /** Stan podanych kanałów, nadające najpierw. */
    suspend fun channels(logins: List<String>): Result<List<LiveChannel>>

    /** Transmisja jako film dla ekranu filmu i odtwarzacza. */
    suspend fun details(login: String): Result<VideoDetails>
}
