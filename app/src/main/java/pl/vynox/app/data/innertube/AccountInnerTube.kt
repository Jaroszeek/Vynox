package pl.vynox.app.data.innertube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Cookie
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import pl.vynox.app.core.at
import pl.vynox.app.data.account.AccountSession
import pl.vynox.app.data.account.YOUTUBE_ORIGIN
import pl.vynox.app.data.youtube.DESKTOP_USER_AGENT
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val JsonType = "application/json".toMediaType()

/** Odpowiedź InnerTube i ciasteczka, które YouTube przy niej odświeżył (np. `SIDCC`). */
class InnerTubeResponse(val json: JsonObject, val cookies: List<Cookie>) {
    /** YouTube nie uznał sesji: wylogowano z konta albo ciasteczka wygasły. */
    val loggedOut: Boolean get() = (json.at("responseContext", "mainAppWebResponseContext", "loggedOut") as? JsonPrimitive)?.content == "true"
}

/**
 * Zapytania jako zalogowany, tylko do www.youtube.com (adres jest stały, więc ciasteczka sesji nie
 * trafią nigdzie indziej). Klient WEB w wersji z NewPipe, jak przy anonimowych Shorts.
 */
@Singleton
class AccountInnerTube @Inject constructor(private val client: OkHttpClient) {

    /** Strona główna YouTube, z której [pl.vynox.app.data.account.parsePageConfig] czyta dane kanału. */
    fun page(session: AccountSession): String = execute(
        Request.Builder().url("$YOUTUBE_ORIGIN/").header("Cookie", session.headers(nowSeconds())["Cookie"].orEmpty()),
    ).use { response ->
        if (!response.isSuccessful) throw IOException("YouTube page: HTTP ${response.code}")
        response.body.string()
    }

    fun post(session: AccountSession, endpoint: String, fields: JsonObjectBuilder.() -> Unit = {}): InnerTubeResponse {
        val localization = NewPipe.getPreferredLocalization()
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB")
                    put("clientVersion", YoutubeParsingHelper.getClientVersion())
                    put("hl", localization.localizationCode)
                    put("gl", NewPipe.getPreferredContentCountry().countryCode)
                    session.visitorData?.let { put("visitorData", it) }
                }
            }
            fields()
        }
        val request = Request.Builder()
            .url("$YOUTUBE_ORIGIN/youtubei/v1/$endpoint?prettyPrint=false")
            .post(body.toString().toRequestBody(JsonType))
            .apply { session.headers(nowSeconds()).forEach { (name, value) -> header(name, value) } }
            .header("X-YouTube-Client-Name", "1")
            .header("X-YouTube-Client-Version", YoutubeParsingHelper.getClientVersion())
        return execute(request).use { response ->
            if (!response.isSuccessful) throw IOException("InnerTube $endpoint: HTTP ${response.code}")
            InnerTubeResponse(Json.parseToJsonElement(response.body.string()).jsonObject, response.setCookies())
        }
    }

    private fun execute(request: Request.Builder): Response =
        client.newCall(request.header("User-Agent", DESKTOP_USER_AGENT).header("Referer", "$YOUTUBE_ORIGIN/").build()).execute()

    // OkHttp sprawdza domenę ciasteczek względem adresu, więc przyjmujemy tylko te dla youtube.com
    private fun Response.setCookies(): List<Cookie> = Cookie.parseAll(request.url, headers)

    private fun nowSeconds() = System.currentTimeMillis() / 1000
}
