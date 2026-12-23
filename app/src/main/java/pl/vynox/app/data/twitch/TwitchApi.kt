package pl.vynox.app.data.twitch

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import pl.vynox.app.core.array
import pl.vynox.app.core.at
import pl.vynox.app.core.string
import pl.vynox.app.domain.model.LiveCategory
import pl.vynox.app.domain.model.LiveChannel
import java.io.IOException
import java.time.Instant

// Publiczny identyfikator strony twitch.tv
private const val CLIENT_ID = "kimne78kx3ncx6brgo4mv6wki5h1ko"
private const val PREVIEW_TTL_MS = 5 * 60_000L
private val JsonType = "application/json".toMediaType()

private const val USER = "id login displayName profileImageURL(width:150)"
private const val STREAM = "id title viewersCount createdAt previewImageURL(width:640,height:360) game{id displayName}"
private const val STREAMS = "edges{node{$STREAM broadcaster{$USER}}}"
private const val GAME = "id displayName viewersCount boxArtURL(width:285,height:380)"

internal const val TOP_QUERY = "query(\$languages:[Language!]){streams(first:30,options:{broadcasterLanguages:\$languages}){$STREAMS}}"
internal const val CATEGORIES_QUERY = "{games(first:100){edges{node{$GAME}}}}"
internal const val CATEGORY_QUERY = "query(\$id:ID!){game(id:\$id){streams(first:100){$STREAMS}}}"
internal const val SEARCH_QUERY =
    "query(\$q:String!){searchUsers(userQuery:\$q,first:20){edges{node{$USER stream{$STREAM}}}} searchCategories(query:\$q,first:8){edges{node{$GAME}}}}"
internal const val CHANNELS_QUERY = "query(\$logins:[String!]){users(logins:\$logins){$USER stream{$STREAM}}}"
internal const val CHANNEL_QUERY = "query(\$login:String!){user(login:\$login){$USER description followers{totalCount} stream{$STREAM}}}"
internal const val TOKEN_QUERY =
    "query(\$login:String!,\$type:String!){streamPlaybackAccessToken(channelName:\$login,params:{platform:\"web\",playerBackend:\"mediaplayer\",playerType:\$type}){value signature}}"

/**
 * Zapytanie, którego używa strona twitch.tv (bez konta, nieoficjalne). Blokuje wątek. Zapytania, przed
 * którymi Twitch stawia kontrolę antybotową (np. kolejne strony list), pomijamy.
 */
internal fun OkHttpClient.twitch(query: String, variables: JsonObjectBuilder.() -> Unit = {}): JsonElement {
    val body = buildJsonObject {
        put("query", query)
        put("variables", buildJsonObject(variables))
    }
    val request = Request.Builder().url("https://gql.twitch.tv/gql").header("Client-ID", CLIENT_ID).post(body.toString().toRequestBody(JsonType)).build()
    val json = newCall(request).execute().use { response ->
        if (!response.isSuccessful) error("Twitch HTTP ${response.code}")
        Json.parseToJsonElement(response.body.string())
    }
    val data = json.at("data") as? JsonObject
    val message = json.at("errors").array().firstOrNull().at("message").string()
    if (data == null || (message != null && data.values.all { it is JsonNull })) error("Twitch: $message")
    return data
}

/** Pobiera tekst listy HLS. */
internal fun OkHttpClient.playlist(url: String): String = newCall(Request.Builder().url(url).build()).execute().use { response ->
    if (!response.isSuccessful) throw TwitchHttpException(response.code)
    response.body.string()
}

internal class TwitchHttpException(val code: Int) : IOException("Twitch HTTP $code")

private fun JsonElement?.long(): Long? = (this as? JsonPrimitive)?.longOrNull

internal fun JsonElement?.nodes(): List<JsonElement> = at("edges").array().mapNotNull { edge -> edge.at("node").takeIf { it is JsonObject } }

/** Kanał z danych użytkownika; [stream] null, gdy teraz nie nadaje. */
internal fun parseChannel(user: JsonElement?, stream: JsonElement? = user.at("stream")): LiveChannel? {
    val login = user.at("login").string() ?: return null
    return LiveChannel(
        login = login,
        name = user.at("displayName").string() ?: login,
        avatarUrl = user.at("profileImageURL").string(),
        isLive = stream is JsonObject,
        title = stream.at("title").string(),
        viewerCount = stream.at("viewersCount").long(),
        startedAt = stream.at("createdAt").string()?.let { runCatching { Instant.parse(it) }.getOrNull() },
        category = stream.at("game", "displayName").string(),
        // Podgląd ma stały adres, więc bez znacznika czasu zostawałby stary obraz z pamięci podręcznej
        thumbnailUrl = stream.at("previewImageURL").string()?.let { "$it?t=${System.currentTimeMillis() / PREVIEW_TTL_MS}" },
    )
}

internal fun parseStreams(connection: JsonElement?): List<LiveChannel> =
    connection.nodes().mapNotNull { parseChannel(it.at("broadcaster"), it) }.distinctBy { it.login }

internal fun parseCategories(connection: JsonElement?): List<LiveCategory> = connection.nodes().mapNotNull { game ->
    val id = game.at("id").string() ?: return@mapNotNull null
    LiveCategory(id, game.at("displayName").string() ?: return@mapNotNull null, game.at("viewersCount").long(), game.at("boxArtURL").string())
}

internal fun JsonElement?.followerCount(): Long? = at("followers", "totalCount").long()
