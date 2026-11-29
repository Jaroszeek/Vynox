package pl.vynox.app.data.account

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import pl.vynox.app.core.ApplicationScope
import pl.vynox.app.core.at
import pl.vynox.app.core.string
import pl.vynox.app.data.db.WatchHistoryDao
import pl.vynox.app.data.db.WatchHistoryEntity
import pl.vynox.app.data.innertube.AccountWatch
import pl.vynox.app.data.innertube.parseHistory
import pl.vynox.app.data.settings.SettingsRepository
import pl.vynox.app.domain.model.AppSettings
import java.security.SecureRandom
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

private const val SYNC_INTERVAL_MS = 60_000L
private const val REPORT_INTERVAL_MS = 30_000L

// YouTube wiąże zgłoszenia oglądania z jednym odtworzeniem filmu: adresy z odpowiedzi odtwarzacza plus losowy `cpn`
private const val TRACKING_TTL_MS = 2 * 60 * 60_000L
private const val MAX_TRACKED = 20
private const val CPN_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

// Konto podaje pozycję w pełnych sekundach; mniejsza różnica nie znaczy, że film oglądano gdzie indziej
private const val SAME_POSITION_MS = 2_000L
private const val DAY_MS = 24 * 60 * 60_000L

private val KnownKey = stringPreferencesKey("account_history_known")

/** Pozycje (ms), o których wiadomo, że konto [accountId] je ma: z ostatniego odczytu historii konta i z własnych zgłoszeń. */
@Serializable
private data class KnownPositions(val accountId: String, val positions: Map<String, Long>)

private class Reported(val at: Long, val positionMs: Long)

private class Tracking(val playback: String, val watchtime: String, val cpn: String, val at: Long, var started: Boolean = false)

/**
 * Synchronizacja historii oglądania z kontem YouTube w obie strony (przełącznik w Ustawieniach,
 * domyślnie wyłączony; wstrzymana historia nie idzie nigdzie).
 *
 * Na konto: zgłoszenia pod adresy statystyk z odpowiedzi odtwarzacza dla zalogowanego, jak robi to
 * odtwarzacz w przeglądarce (i yt-dlp `--mark-watched`): `playback` dopisuje film do historii konta,
 * a `watchtime` zapisuje pozycję. Z konta: pierwsza strona historii (`FEhistory`) dokładana do lokalnej.
 */
@Singleton
class AccountHistory @Inject constructor(
    private val accounts: AccountRepository,
    private val settings: SettingsRepository,
    private val history: WatchHistoryDao,
    private val dataStore: DataStore<Preferences>,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    // Cały stan poniżej czyta i zmienia jeden wątek naraz
    private val serial = Dispatchers.Default.limitedParallelism(1)

    /** Zgłoszenia idą po kolei, żeby starsza pozycja nie dotarła po nowszej. */
    private val sending = Mutex()

    /** Ostatnie zgłoszenie każdego filmu: świeżo zgłoszonego konto może jeszcze nie pokazywać z nową pozycją. */
    private val reported = HashMap<String, Reported>()
    private val tracking = LinkedHashMap<String, Tracking>()
    private var lastSync = 0L
    private var syncJob: Job? = null

    init {
        scope.launch(serial) {
            // Start aplikacji, logowanie i włączenie przełącznika: od razu odczyt z konta
            combine(accounts.signedIn, settings.settings.map { it.syncsAccountHistory() }.distinctUntilChanged(), ::Pair)
                .collectLatest { (signedIn, enabled) ->
                    // Adresy zgłoszeń należą do sesji, która je wydała
                    tracking.clear()
                    reported.clear()
                    // Po wylogowaniu nie zostaje lista filmów z konta
                    if (!signedIn) dataStore.edit { it.remove(KnownKey) } else if (enabled) refresh()
                }
        }
    }

    /** Odczyt historii konta w tle; częściej niż raz na minutę nic nie robi. */
    fun refresh() {
        scope.launch { sync() }
    }

    /**
     * Dokłada do historii filmy oglądane na koncie poza Vynoxem, z miejscem, w którym je przerwano,
     * i czeka na wynik. Najwyżej raz na minutę; częstsze wywołania czekają na trwający odczyt.
     */
    suspend fun sync() {
        withContext(serial) {
            if (enabled() && System.currentTimeMillis() - lastSync > SYNC_INTERVAL_MS) {
                lastSync = System.currentTimeMillis()
                syncJob = background { pull() }
            }
            syncJob
        }?.join()
    }

    /**
     * Zapisuje na koncie, dokąd obejrzano film: trafia do historii YouTube i wznawia się tam od tego
     * miejsca. W trakcie odtwarzania co pół minuty, a [now] (pauza, koniec, zmiana filmu) od razu.
     */
    fun report(videoId: String, positionMs: Long, now: Boolean) {
        background {
            if (!enabled()) return@background
            val time = System.currentTimeMillis()
            val last = reported[videoId]
            // Ta sama pozycja drugi raz (pauza tuż przed końcem) niczego na koncie nie zmienia
            if (last != null && (last.positionMs == positionMs || (!now && time - last.at < REPORT_INTERVAL_MS))) return@background
            reported[videoId] = Reported(time, positionMs)
            val accountId = accounts.session()?.accountId ?: return@background
            if (!sending.withLock { send(videoId, positionMs) }) return@background
            dataStore.edit { it[KnownKey] = encodeKnown(accountId, it.known(accountId) + (videoId to positionMs)) }
        }
    }

    // Synchronizacja biegnie w tle: jej błąd (sieć, zapis na dysk) nie może zamknąć aplikacji
    private fun background(block: suspend () -> Unit): Job = scope.launch(serial) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Następny odczyt albo zgłoszenie spróbuje ponownie
        }
    }

    private suspend fun enabled(): Boolean = settings.settings.first().syncsAccountHistory() && accounts.session() != null

    private suspend fun pull() {
        val accountId = accounts.session()?.accountId ?: return
        val json = accounts.post("browse") { put("browseId", "FEhistory") }.getOrNull() ?: return
        val remote = parseHistory(json, LocalDate.now())
        val time = System.currentTimeMillis()
        val fresh = reported.filterValues { time - it.at < SYNC_INTERVAL_MS }.keys.toSet()
        val local = history.getAll(remote.map { it.video.id }).associateBy { it.videoId }
        dataStore.edit {
            val merged = mergeAccountHistory(local, it.known(accountId), remote, fresh)
            // Najpierw historia: przerwany zapis powtórzy się przy następnym odczycie, zamiast zgubić wpisy
            if (merged.changed.isNotEmpty()) history.upsertAll(merged.changed)
            it[KnownKey] = encodeKnown(accountId, merged.known)
        }
    }

    private suspend fun send(videoId: String, positionMs: Long): Boolean {
        val entry = track(videoId) ?: return false
        val position = String.format(Locale.US, "%.3f", positionMs / 1000.0)
        // Pierwsze zgłoszenie dopisuje film do historii konta, każde kolejne przesuwa zapisaną pozycję
        if (!entry.started) {
            val playback = statsUrl(entry.playback, mapOf("cpn" to entry.cpn, "cmt" to position)) ?: return false
            if (accounts.ping(playback).isFailure) return false
            entry.started = true
        }
        // ponytail: zgłaszamy samą pozycję (odcinek o zerowej długości, który YouTube zapisuje tylko z `final=1`),
        // więc twórca dostaje wyświetlenie bez czasu oglądania; pełne statystyki wymagałyby zgłaszania obejrzanych odcinków
        val watchtime = statsUrl(entry.watchtime, mapOf("cpn" to entry.cpn, "cmt" to position, "st" to position, "et" to position, "final" to "1"))
        return watchtime != null && accounts.ping(watchtime).isSuccess
    }

    private suspend fun track(videoId: String): Tracking? {
        tracking[videoId]?.takeIf { System.currentTimeMillis() - it.at < TRACKING_TTL_MS }?.let { return it }
        val urls = accounts.post("player") { put("videoId", videoId) }.getOrNull().at("playbackTracking")
        val playback = urls.at("videostatsPlaybackUrl", "baseUrl").string() ?: return null
        val watchtime = urls.at("videostatsWatchtimeUrl", "baseUrl").string() ?: return null
        val random = SecureRandom()
        val cpn = String(CharArray(16) { CPN_ALPHABET[random.nextInt(CPN_ALPHABET.length)] })
        val entry = Tracking(playback, watchtime, cpn, System.currentTimeMillis())
        tracking.remove(videoId)
        tracking[videoId] = entry
        while (tracking.size > MAX_TRACKED) tracking.remove(tracking.keys.first())
        return entry
    }
}

private fun AppSettings.syncsAccountHistory() = accountHistorySync && !watchHistoryPaused

// Nieczytelny zapis albo inne konto: zaczynamy jak przy pierwszym odczycie
private fun Preferences.known(accountId: String): Map<String, Long> =
    this[KnownKey]?.let { runCatching { Json.decodeFromString<KnownPositions>(it) }.getOrNull() }?.takeIf { it.accountId == accountId }?.positions.orEmpty()

private fun encodeKnown(accountId: String, positions: Map<String, Long>) = Json.encodeToString(KnownPositions(accountId, positions))

/**
 * Adres zgłoszenia oglądania: ścieżka i parametry z odpowiedzi odtwarzacza plus [params], ale zawsze
 * pod www.youtube.com, żeby sesja nie trafiła nigdzie indziej.
 */
internal fun statsUrl(baseUrl: String, params: Map<String, String>): String? {
    val source = baseUrl.toHttpUrlOrNull() ?: return null
    return YOUTUBE_ORIGIN.toHttpUrl().newBuilder()
        .encodedPath(source.encodedPath)
        .encodedQuery(source.encodedQuery)
        .setQueryParameter("ver", "2")
        .apply { params.forEach { (name, value) -> setQueryParameter(name, value) } }
        .build()
        .toString()
}

/** Wpisy historii do zapisania i pozycje, które konto ma po tym odczycie. */
internal data class HistoryMerge(val changed: List<WatchHistoryEntity>, val known: Map<String, Long>)

/**
 * Łączy historię z ostatnio oglądanymi na koncie ([remote], od najnowszych). [known] to pozycje,
 * o których wiadomo, że konto je ma. Wpis z konta wygrywa, gdy jego pozycja różni się od znanej,
 * czyli film oglądano poza Vynoxem; inaczej zostaje stan lokalny: pozycja dokładniejsza i może
 * jeszcze niezgłoszona, a wpis usunięty z historii nie wraca. Filmy z [fresh] (dopiero co zgłoszone)
 * zostają bez zmian, bo konto może ich jeszcze nie pokazywać z nową pozycją.
 */
internal fun mergeAccountHistory(
    local: Map<String, WatchHistoryEntity>,
    known: Map<String, Long>,
    remote: List<AccountWatch>,
    fresh: Set<String> = emptySet(),
    zone: ZoneId = ZoneId.systemDefault(),
): HistoryMerge {
    val changed = mutableListOf<WatchHistoryEntity>()
    val positions = mutableMapOf<String, Long>()
    var floor = 0L
    // Od najstarszych: konto podaje tylko dzień, więc godzinę nowego wpisu wyznaczają starsze od niego wpisy o znanym czasie
    for (watch in remote.asReversed()) {
        val video = watch.video
        val entry = local[video.id]
        val before = known[video.id]
        val dayMs = watch.day.atStartOfDay(zone).toInstant().toEpochMilli()
        (if (video.id in fresh) before else watch.positionMs)?.let { positions[video.id] = it }
        val keep = video.id in fresh || if (before == null) {
            // Pierwsze spotkanie wpisu z kontem: lokalny zostaje tylko wtedy, gdy na pewno jest późniejszy
            entry != null && entry.watchedAt >= dayMs + DAY_MS
        } else {
            abs(before - watch.positionMs) <= SAME_POSITION_MS
        }
        if (keep) {
            floor = maxOf(floor, entry?.watchedAt ?: 0)
            continue
        }
        floor = maxOf(dayMs, floor + 1, entry?.watchedAt ?: 0)
        changed += WatchHistoryEntity(
            videoId = video.id,
            title = video.title,
            channelName = video.channelName,
            channelId = video.channelId,
            thumbnailUrl = video.thumbnailUrl,
            durationMs = video.durationSeconds?.times(1000) ?: entry?.durationMs,
            positionMs = watch.positionMs,
            watchedAt = floor,
        )
    }
    return HistoryMerge(changed, positions)
}
