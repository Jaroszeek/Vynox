package pl.vynox.app.data.account

import android.webkit.CookieManager
import android.webkit.WebStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import okhttp3.Cookie
import pl.vynox.app.core.AppError
import pl.vynox.app.core.ApplicationScope
import pl.vynox.app.data.innertube.AccountInnerTube
import pl.vynox.app.data.innertube.InnerTubeClient
import pl.vynox.app.data.innertube.parseAccountMenu
import pl.vynox.app.data.youtube.toAppError
import pl.vynox.app.domain.model.AccountProfile
import pl.vynox.app.domain.model.AccountState
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/**
 * Konto Google: logowanie z ciasteczek WebView, zaszyfrowana sesja, zapytania jako zalogowany
 * i wylogowanie. Sesja wygasła po stronie YouTube (`loggedOut`) jest czyszczona, a aplikacja
 * wraca do źródeł anonimowych i proponuje ponowne logowanie ([expired]).
 */
@Singleton
class AccountRepository @Inject constructor(
    private val store: SessionStore,
    private val innerTube: AccountInnerTube,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val current = MutableStateFlow<AccountSession?>(null)
    private val mutableState = MutableStateFlow<AccountState>(AccountState.Loading)
    private val expiredEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val state: StateFlow<AccountState> = mutableState.asStateFlow()

    /**
     * Zalogowanie od chwili odczytu zapisanej sesji: pierwsza wartość odpowiada temu, czego użyło
     * pierwsze wczytanie ekranu, a kolejne (logowanie, wylogowanie) wczytują feedy od nowa.
     */
    val signedIn: Flow<Boolean> = state.filterNot { it is AccountState.Loading }.map { it is AccountState.SignedIn }.distinctUntilChanged()

    val expired: SharedFlow<Unit> = expiredEvents.asSharedFlow()

    init {
        scope.launch {
            val saved = store.load()
            current.value = saved
            mutableState.value = saved?.let { AccountState.SignedIn(it.profile()) } ?: AccountState.SignedOut
        }
    }

    /** Sesja po odczycie z pliku; null bez konta. */
    suspend fun session(): AccountSession? {
        state.first { it !is AccountState.Loading }
        return current.value
    }

    /** Czy ciasteczka z WebView wystarczą do zalogowania (logowanie na stronie Google się skończyło). */
    fun canSignIn(cookieHeader: String?): Boolean = AccountSession(parseCookies(cookieHeader)).isComplete

    /** Ciasteczka youtube.com z zakończonego logowania w WebView („a=b; c=d”). */
    fun signIn(cookieHeader: String) {
        mutableState.value = AccountState.SigningIn
        scope.launch {
            // Sesja żyje już tylko w tym ciągu znaków i (po zapisie) w zaszyfrowanym pliku
            clearWebViewData()
            try {
                val session = withContext(Dispatchers.IO) { complete(AccountSession(parseCookies(cookieHeader))) }
                store.save(session)
                current.value = session
                mutableState.value = AccountState.SignedIn(session.profile())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                clear()
                mutableState.value = AccountState.Failed(error.toAppError())
            }
        }
    }

    fun signOut() {
        scope.launch {
            clear()
            mutableState.value = AccountState.SignedOut
        }
    }

    /** Zapytanie InnerTube jako zalogowany; bez sesji albo po jej wygaśnięciu zwraca błąd. */
    suspend fun post(
        endpoint: String,
        client: InnerTubeClient = InnerTubeClient.WEB,
        fields: JsonObjectBuilder.() -> Unit = {},
    ): Result<JsonObject> = withContext(Dispatchers.IO) {
        val session = session() ?: return@withContext Result.failure(AppError.Unknown())
        try {
            val response = innerTube.post(session, endpoint, client, fields)
            if (response.loggedOut) {
                expire()
                Result.failure(AppError.Unknown())
            } else {
                merge(response.cookies)
                Result.success(response.json)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error.toAppError())
        }
    }

    /** Zgłoszenie oglądania jako zalogowany pod adres statystyk z odpowiedzi odtwarzacza (na www.youtube.com). */
    suspend fun ping(url: String): Result<Unit> = withContext(Dispatchers.IO) {
        val session = session() ?: return@withContext Result.failure(AppError.Unknown())
        try {
            merge(innerTube.ping(session, url))
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error.toAppError())
        }
    }

    // Dane kanału ze strony YouTube i menu konta; bez potwierdzenia zalogowania sesji nie zapisujemy
    private fun complete(cookiesOnly: AccountSession): AccountSession {
        if (!cookiesOnly.isComplete) throw AppError.Unknown()
        val config = parsePageConfig(innerTube.page(cookiesOnly))
        if (!config.loggedIn) throw AppError.Unknown()
        val session = cookiesOnly.copy(
            visitorData = config.visitorData,
            userSessionId = config.userSessionId,
            delegatedSessionId = config.delegatedSessionId,
            sessionIndex = config.sessionIndex,
        )
        val profile = parseAccountMenu(innerTube.post(session, "account/account_menu").json)
        return session.copy(name = profile?.name, handle = profile?.handle, avatarUrl = profile?.avatarUrl)
    }

    // YouTube odświeża część ciasteczek w odpowiedziach; bez tego sesja wygasałaby szybciej
    private suspend fun merge(cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        mutex.withLock {
            val session = current.value ?: return
            val now = System.currentTimeMillis()
            val updated = session.cookies.toMutableMap()
            cookies.forEach { cookie -> if (cookie.expiresAt < now) updated.remove(cookie.name) else updated[cookie.name] = cookie.value }
            val next = session.copy(cookies = updated)
            if (updated == session.cookies || !next.isComplete) return
            current.value = next
            store.save(next)
        }
    }

    private suspend fun expire() {
        clear()
        mutableState.value = AccountState.SignedOut
        expiredEvents.tryEmit(Unit)
    }

    private suspend fun clear() {
        mutex.withLock {
            current.value = null
            store.clear()
        }
        clearWebViewData()
    }

    // Logowanie zostawia ciasteczka i dane stron w WebView; po odczycie sesji ani po wylogowaniu nie mogą zostać
    private suspend fun clearWebViewData() = withContext(Dispatchers.Main) {
        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
        }
        WebStorage.getInstance().deleteAllData()
    }

    private fun AccountSession.profile() = AccountProfile(name ?: handle.orEmpty(), handle, avatarUrl)
}
