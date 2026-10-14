package pl.vynox.app.data.youtube

import android.content.res.Resources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import pl.vynox.app.core.AppError
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/** Inicjalizacja NewPipe i wspólne wykonywanie zapytań z mapowaniem błędów na [AppError]. */
@Singleton
class NewPipeService @Inject constructor(downloader: OkHttpDownloader) {

    init {
        // Kraj jak w systemie (decyduje np. o stronach tematycznych). Języka nie ustawiamy: NewPipe
        // dla YouTube obsługuje tylko en-GB i z angielskich tekstów liczy daty, które UI formatuje
        // samo w języku aplikacji.
        val country = Resources.getSystem().configuration.locales[0].country.ifEmpty { "US" }
        NewPipe.init(downloader, Localization.DEFAULT, ContentCountry(country))
    }

    val youtube: StreamingService get() = ServiceList.YouTube

    /** Zapytania NewPipe blokują wątek, więc idą na Dispatchers.IO. */
    suspend fun <T> call(block: suspend () -> T): Result<T> = withContext(Dispatchers.IO) {
        try {
            Result.success(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error.toAppError())
        }
    }
}

internal fun Throwable.toAppError(): AppError = when (this) {
    is AppError -> this
    is AgeRestrictedContentException -> AppError.AgeRestricted(this)
    is SignInConfirmNotBotException, is ReCaptchaException -> AppError.BotCheck(this)
    is ContentNotAvailableException -> AppError.Unavailable(this)
    is IOException -> AppError.NoInternet(this)
    else -> AppError.Unknown(this)
}
