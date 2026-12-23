package pl.vynox.app.data.sponsorblock

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.vynox.app.core.string
import pl.vynox.app.domain.model.SponsorCategory
import pl.vynox.app.domain.model.SponsorSegment
import pl.vynox.app.domain.model.twitchLogin
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

private const val API = "https://sponsor.ajay.app/api/skipSegments"
private const val CACHE_SIZE = 64

/**
 * Segmenty z SponsorBlock (sponsor.ajay.app). Pytamy o pierwsze 4 znaki skrótu SHA-256 identyfikatora
 * filmu, a serwer zwraca wszystkie filmy z tym początkiem, więc nie wie, który oglądasz. Wyniki zostają
 * w pamięci; pobieramy wszystkie kategorie, a ustawienia filtrują je dopiero przy odtwarzaniu.
 */
@Singleton
class SponsorBlock @Inject constructor(private val client: OkHttpClient) {
    private val cache = object : LinkedHashMap<String, List<SponsorSegment>>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SponsorSegment>>) = size > CACHE_SIZE
    }

    suspend fun segments(videoId: String): Result<List<SponsorSegment>> {
        if (twitchLogin(videoId) != null) return Result.success(emptyList())
        synchronized(cache) { cache[videoId] }?.let { return Result.success(it) }
        return withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(Request.Builder().url(segmentsUrl(videoId)).build()).execute().use { response ->
                    when {
                        // 404: żaden film z tym początkiem skrótu nie ma segmentów
                        response.code == 404 -> emptyList()
                        response.isSuccessful -> parseSegments(response.body.string(), videoId)
                        else -> throw IOException("SponsorBlock HTTP ${response.code}")
                    }
                }
            }
        }.onSuccess { segments -> synchronized(cache) { cache[videoId] = segments } }
    }
}

internal fun segmentsUrl(videoId: String): HttpUrl = API.toHttpUrl().newBuilder()
    .addPathSegment(hashPrefix(videoId))
    .addQueryParameter("categories", SponsorCategory.entries.joinToString(",", "[", "]") { "\"${it.apiKey}\"" })
    .addQueryParameter("actionTypes", "[\"skip\"]")
    .build()

internal fun hashPrefix(videoId: String): String =
    MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray()).joinToString("") { "%02x".format(it) }.take(4)

/** Segmenty filmu [videoId] z odpowiedzi dla prefiksu skrótu (lista filmów), od najwcześniejszego. */
internal fun parseSegments(json: String, videoId: String): List<SponsorSegment> {
    val video = (Json.parseToJsonElement(json) as? JsonArray).orEmpty()
        .mapNotNull { it as? JsonObject }
        .firstOrNull { it["videoID"].string() == videoId } ?: return emptyList()
    return (video["segments"] as? JsonArray).orEmpty().mapNotNull { element ->
        val segment = element as? JsonObject ?: return@mapNotNull null
        if (segment["actionType"].string().let { it != null && it != "skip" }) return@mapNotNull null
        val category = SponsorCategory.entries.firstOrNull { it.apiKey == segment["category"].string() } ?: return@mapNotNull null
        val range = segment["segment"] as? JsonArray ?: return@mapNotNull null
        val start = range.getOrNull(0).seconds() ?: return@mapNotNull null
        val end = range.getOrNull(1).seconds()?.takeIf { it > start } ?: return@mapNotNull null
        SponsorSegment(
            startMs = (start * 1000).toLong(),
            endMs = (end * 1000).toLong(),
            category = category,
            uuid = segment["UUID"].string().orEmpty(),
            videoDurationMs = segment["videoDuration"].seconds()?.takeIf { it > 0 }?.let { (it * 1000).toLong() },
        )
    }.sortedBy { it.startMs }
}

private fun JsonElement?.seconds(): Double? = (this as? JsonPrimitive)?.doubleOrNull
