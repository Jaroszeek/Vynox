package pl.vynox.app.data.twitch

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.OkHttpClient
import pl.vynox.app.core.AppError
import pl.vynox.app.core.array
import pl.vynox.app.core.at
import pl.vynox.app.core.string
import pl.vynox.app.data.youtube.toAppError
import pl.vynox.app.domain.model.LiveCategory
import pl.vynox.app.domain.model.LiveChannel
import pl.vynox.app.domain.model.LiveResults
import pl.vynox.app.domain.model.StreamSet
import pl.vynox.app.domain.model.VideoDetails
import pl.vynox.app.domain.model.toVideo
import pl.vynox.app.domain.repository.LiveSource
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

private const val MAX_CHANNELS = 100
private val OnlineFirst = compareByDescending<LiveChannel> { it.isLive }.thenByDescending { it.viewerCount ?: 0 }

/** LiveTV z Twitcha, bez logowania; te same zapytania co w wersji na komputer. */
class TwitchSource @Inject constructor(private val client: OkHttpClient) : LiveSource {

    override suspend fun top(language: String?): Result<List<LiveChannel>> = call {
        parseStreams(client.twitch(TOP_QUERY) { if (language != null) putJsonArray("languages") { add(language.uppercase()) } }.at("streams"))
    }

    override suspend fun categories(): Result<List<LiveCategory>> = call { parseCategories(client.twitch(CATEGORIES_QUERY).at("games")) }

    override suspend fun category(id: String): Result<List<LiveChannel>> = call {
        val game = client.twitch(CATEGORY_QUERY) { put("id", id) }.at("game") as? JsonObject ?: throw AppError.Unavailable()
        parseStreams(game["streams"])
    }

    override suspend fun search(query: String): Result<LiveResults> = call {
        val data = client.twitch(SEARCH_QUERY) { put("q", query) }
        // Trafność ustala Twitch; przestawiamy tylko nadające na początek
        LiveResults(data.at("searchUsers").nodes().mapNotNull { parseChannel(it) }.sortedByDescending { it.isLive }, parseCategories(data.at("searchCategories")))
    }

    override suspend fun channels(logins: List<String>): Result<List<LiveChannel>> = call {
        if (logins.isEmpty()) return@call emptyList()
        val data = client.twitch(CHANNELS_QUERY) { putJsonArray("logins") { logins.take(MAX_CHANNELS).forEach { add(JsonPrimitive(it)) } } }
        data.at("users").array().mapNotNull { parseChannel(it) }.sortedWith(OnlineFirst)
    }

    override suspend fun details(login: String): Result<VideoDetails> = call {
        val user = client.twitch(CHANNEL_QUERY) { put("login", login) }.at("user")
        val channel = parseChannel(user) ?: throw AppError.Unavailable()
        if (!channel.isLive) throw AppError.Offline()
        VideoDetails(
            video = channel.toVideo(),
            description = user.at("description").string().orEmpty(),
            descriptionIsHtml = false,
            likeCount = null,
            channelSubscriberCount = user.followerCount(),
            ageLimit = 0,
            streams = StreamSet(emptyList(), emptyList(), emptyList(), twitchStreamUrl(login), null, emptyList(), null, null),
            related = emptyList(),
            category = channel.category,
        )
    }

    private suspend fun <T> call(block: () -> T): Result<T> = withContext(Dispatchers.IO) {
        try {
            Result.success(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error.toAppError())
        }
    }
}
