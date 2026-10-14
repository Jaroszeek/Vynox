package pl.vynox.app.data.youtube

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NewPipeRequest
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import javax.inject.Inject
import javax.inject.Singleton

/** Most między NewPipe Extractor a wspólnym klientem OkHttp. */
@Singleton
class OkHttpDownloader @Inject constructor(private val client: OkHttpClient) : Downloader() {

    override fun execute(request: NewPipeRequest): Response {
        val builder = Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), request.dataToSend()?.toRequestBody())
            .header("User-Agent", DESKTOP_USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        client.newCall(builder.build()).execute().use { response ->
            // 429 to blokada YouTube („potwierdź, że nie jesteś botem”), a nie zwykły błąd sieci
            if (response.code == 429) throw ReCaptchaException("reCaptcha", request.url())
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                response.body.string(),
                response.request.url.toString(),
            )
        }
    }
}

/** Ten sam rodzaj User-Agenta co w aplikacji NewPipe: YouTube oczekuje przeglądarki desktopowej. */
internal const val DESKTOP_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
