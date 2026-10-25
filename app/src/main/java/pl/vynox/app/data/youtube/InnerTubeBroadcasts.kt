package pl.vynox.app.data.youtube

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.put
import pl.vynox.app.core.at
import pl.vynox.app.core.findAll
import pl.vynox.app.core.string
import pl.vynox.app.domain.model.UpcomingBroadcast
import pl.vynox.app.domain.repository.BroadcastSource
import java.time.Instant
import java.time.OffsetDateTime
import javax.inject.Inject

/**
 * Zapowiedzi z InnerTube `player` (klient WEB, bez konta): przed startem YouTube oznacza film jako
 * `isUpcoming`, a planowany start podaje w planszy oczekiwania i w mikroformacie strony.
 */
class InnerTubeBroadcastSource @Inject constructor(private val newPipe: NewPipeService) : BroadcastSource {
    override suspend fun upcoming(videoId: String): Result<UpcomingBroadcast?> = newPipe.call {
        parseUpcoming(postWebInnerTube("player") { put("videoId", videoId) })
    }
}

internal fun parseUpcoming(player: JsonElement): UpcomingBroadcast? {
    if ((player.at("videoDetails", "isUpcoming") as? JsonPrimitive)?.booleanOrNull != true) return null
    val slate = player.findAll("scheduledStartTime").firstNotNullOfOrNull { it.string()?.toLongOrNull() }?.let(Instant::ofEpochSecond)
    val page = player.at("microformat", "playerMicroformatRenderer", "liveBroadcastDetails", "startTimestamp").string()
        ?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }
    return UpcomingBroadcast(slate ?: page)
}
