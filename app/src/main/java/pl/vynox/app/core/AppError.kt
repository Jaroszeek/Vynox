package pl.vynox.app.core

/**
 * Błędy, które UI rozróżnia i opisuje użytkownikowi. Źródła danych zwracają je w `Result.failure`,
 * więc ekrany nie muszą znać wyjątków NewPipe ani OkHttp.
 */
sealed class AppError(cause: Throwable? = null) : Exception(cause) {
    class NoInternet(cause: Throwable? = null) : AppError(cause)

    /** Film usunięty, prywatny, zablokowany w regionie albo płatny. */
    class Unavailable(cause: Throwable? = null) : AppError(cause)

    class AgeRestricted(cause: Throwable? = null) : AppError(cause)

    /** YouTube żąda potwierdzenia „nie jestem botem”; pomóc może logowanie albo inna sieć. */
    class BotCheck(cause: Throwable? = null) : AppError(cause)

    /** Kanał z LiveTV teraz nie nadaje. */
    class Offline(cause: Throwable? = null) : AppError(cause)

    class Unknown(cause: Throwable? = null) : AppError(cause)
}
