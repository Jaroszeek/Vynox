package pl.vynox.app.data.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.vynox.app.BuildConfig
import pl.vynox.app.core.ApplicationScope
import pl.vynox.app.data.settings.SettingsRepository
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

sealed interface UpdateState {
    data object Idle : UpdateState

    data object Checking : UpdateState

    data object UpToDate : UpdateState

    /** [prompt]: okno z propozycją jest otwarte; false po „Później”. */
    data class Available(val release: AppRelease, val prompt: Boolean = true) : UpdateState

    /** Android nie pozwala jeszcze tej aplikacji instalować innych („Instaluj nieznane aplikacje”). */
    data class NeedsInstallPermission(val release: AppRelease) : UpdateState

    /** [progress] od 0 do 1. */
    data class Downloading(val release: AppRelease, val progress: Float) : UpdateState

    /** Sprawdzanie podpisu i oczekiwanie na instalator systemu. */
    data class Installing(val release: AppRelease) : UpdateState

    /** [release] null: nie udało się samo sprawdzenie. */
    data class Failed(val release: AppRelease?, val error: UpdateError) : UpdateState
}

enum class UpdateError {
    NETWORK,

    /** Plik APK zniknął z wydania. */
    NO_APK,

    /** Pobrany plik nie jest nowszą wersją tej aplikacji podpisaną jej kluczem. */
    SIGNATURE,
    INSTALL,

    /** Użytkownik odrzucił potwierdzenie instalacji. */
    CANCELLED,
}

private val LastCheckKey = longPreferencesKey("update_last_check")

private const val TAG = "VynoxUpdate"
private const val NO_SESSION = -1
private const val UPDATES_DIR = "updates"
private const val BUFFER_BYTES = 64 * 1024

/**
 * Aktualizacje w aplikacji: lista wydań z GitHuba, sprawdzana przy otwarciu aplikacji (najwyżej raz na godzinę)
 * i na żądanie. Nowsze wydanie (porównanie po versionCode) pobiera się do pamięci podręcznej, musi być nowszą
 * wersją tej aplikacji z tym samym podpisem i trafia do instalatora systemu. Bez adresu wydań
 * ([BuildConfig.UPDATE_URL], pusty w buildzie debug) nic nie robi. Jedna praca naraz: kolejne wywołanie w trakcie
 * jest pomijane.
 */
@Singleton
class UpdateManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    private val settings: SettingsRepository,
    private val dataStore: DataStore<Preferences>,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    val enabled: Boolean = BuildConfig.UPDATE_URL.isNotBlank()

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val confirmations = Channel<Intent>(Channel.BUFFERED)

    /** Systemowe potwierdzenia instalacji; uruchamia je aktywność (czekają w buforze, aż będzie widoczna). */
    val userActions: Flow<Intent> = confirmations.receiveAsFlow()

    /** Czas ostatniego sprawdzenia, które nie znalazło nowszej wersji (ms od epoki). */
    val lastCheck: Flow<Long?> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it[LastCheckKey] }

    @Volatile
    private var job: Job? = null

    /** Przy otwarciu aplikacji: z włączonym automatycznym sprawdzaniem, najwyżej raz na godzinę; błąd zostaje bez komunikatu. */
    fun checkIfDue() = start {
        // Zaproponowana albo trwająca aktualizacja zostaje, jak jest
        val current = state.value
        val nothingOffered = current is UpdateState.Idle || current is UpdateState.UpToDate || (current is UpdateState.Failed && current.release == null)
        if (nothingOffered && settings.settings.first().updateAutoCheck && isUpdateCheckDue(lastCheck.first(), System.currentTimeMillis())) check(manual = false)
    }

    /** Z Ustawień; błąd widać jako [UpdateError.NETWORK]. */
    fun checkNow() = start { check(manual = true) }

    /** Pobranie i instalacja zaproponowanego wydania (także ponowna próba po błędzie). */
    fun install() {
        val release = when (val current = state.value) {
            is UpdateState.Available -> current.release
            is UpdateState.NeedsInstallPermission -> current.release
            is UpdateState.Failed -> current.release
            else -> null
        } ?: return
        start { installRelease(release) }
    }

    /** „Później”: propozycja zostaje w Ustawieniach, bez okna. */
    fun postpone() {
        _state.update { current ->
            when (current) {
                is UpdateState.Available -> current.copy(prompt = false)
                is UpdateState.NeedsInstallPermission -> UpdateState.Available(current.release, prompt = false)
                is UpdateState.Failed -> current.release?.let { UpdateState.Available(it, prompt = false) } ?: UpdateState.Idle
                else -> current
            }
        }
    }

    /** Odpowiedź instalatora systemu na przekazaną sesję, przez [UpdateInstallReceiver]. */
    internal fun onInstallResult(intent: Intent) {
        val release = (state.value as? UpdateState.Installing)?.release
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                if (confirmation == null) {
                    _state.value = UpdateState.Failed(release, UpdateError.INSTALL)
                    return
                }
                // Do odbiornika trafia tylko instalator systemu (nieeksportowany, własny PendingIntent), więc jego intencji można ufać
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) confirmation.removeLaunchSecurityProtection()
                confirmations.trySend(confirmation)
            }
            // Nowa wersja zastępuje ten proces; do tego czasu zostaje stan Installing
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> _state.value = UpdateState.Failed(release, UpdateError.CANCELLED)
            else -> {
                Log.w(TAG, "Install failed ($status): ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                _state.value = UpdateState.Failed(release, UpdateError.INSTALL)
            }
        }
    }

    private suspend fun check(manual: Boolean) {
        _state.value = UpdateState.Checking
        _state.value = try {
            val release = fetchLatest()
            if (release != null && release.versionCode > BuildConfig.VERSION_CODE) {
                UpdateState.Available(release)
            } else {
                // Znaleziona aktualizacja nie odsuwa następnego sprawdzenia: po zamknięciu aplikacji propozycja ma wrócić przy starcie
                dataStore.edit { it[LastCheckKey] = System.currentTimeMillis() }
                UpdateState.UpToDate
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // IOException z sieci albo SerializationException z odpowiedzi, która nie jest listą wydań
            Log.w(TAG, "Update check failed", e)
            if (manual) UpdateState.Failed(null, UpdateError.NETWORK) else UpdateState.Idle
        }
    }

    private fun fetchLatest(): AppRelease? = client.newCall(request(BuildConfig.UPDATE_URL, "application/vnd.github+json")).execute().use { response ->
        // 404 to też błąd: lista wydań dostępnego repozytorium odpowiada 200, nawet gdy jest pusta
        if (!response.isSuccessful) throw IOException("GitHub answered ${response.code}")
        latestRelease(response.body.string())
    }

    private fun installRelease(release: AppRelease) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.NeedsInstallPermission(release)
            return
        }
        val error = try {
            val apk = download(release)
            _state.value = UpdateState.Installing(release)
            if (isNewerBuildOfThisApp(apk)) commit(apk) else UpdateError.SIGNATURE
        } catch (e: MissingApkException) {
            UpdateError.NO_APK
        } catch (e: IOException) {
            Log.w(TAG, "Download failed", e)
            UpdateError.NETWORK
        } finally {
            // Sesja instalatora ma własną kopię pliku
            File(context.cacheDir, UPDATES_DIR).deleteRecursively()
        }
        if (error != null) _state.value = UpdateState.Failed(release, error)
    }

    /** Do pustego `cacheDir/updates/`, z postępem. */
    private fun download(release: AppRelease): File {
        _state.value = UpdateState.Downloading(release, 0f)
        val dir = File(context.cacheDir, UPDATES_DIR).apply {
            deleteRecursively()
            mkdirs()
        }
        val apk = File(dir, "vynox-${release.version}.apk")
        // Adres pliku w API GitHuba z tym nagłówkiem przekierowuje do samego pliku
        client.newCall(request(release.apkUrl, "application/octet-stream")).execute().use { response ->
            if (response.code == 404) throw MissingApkException(release.apkUrl)
            if (!response.isSuccessful) throw IOException("Download answered ${response.code}")
            val total = response.body.contentLength().takeIf { it > 0 } ?: release.apkSize
            response.body.byteStream().use { input ->
                apk.outputStream().use { output ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) _state.value = UpdateState.Downloading(release, (done.toFloat() / total).coerceAtMost(1f))
                    }
                }
            }
        }
        return apk
    }

    /**
     * Nasz pakiet, wyższy versionCode i te same certyfikaty podpisu co zainstalowana aplikacja.
     * ponytail: bez sprawdzania sumy sha256 pliku z wydania; treść pliku pokrywa podpis APK sprawdzany tutaj (i drugi raz przez instalator).
     */
    private fun isNewerBuildOfThisApp(apk: File): Boolean {
        val packageManager = context.packageManager
        val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        val downloaded = packageManager.getPackageArchiveInfo(apk.path, flags) ?: return false
        val installed = packageManager.getPackageInfo(context.packageName, flags)
        val signers = installed.signingInfo?.apkContentsSigners?.toSet()
        return downloaded.packageName == context.packageName &&
            downloaded.longVersionCode > installed.longVersionCode &&
            !signers.isNullOrEmpty() &&
            downloaded.signingInfo?.apkContentsSigners?.toSet() == signers
    }

    /** Null, gdy instalator przyjął plik; dalszy ciąg w [onInstallResult]. */
    private fun commit(apk: File): UpdateError? {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setInstallReason(PackageManager.INSTALL_REASON_USER)
            // Bez okna systemu, gdy poprzednią wersję instalowała już sama aplikacja; inaczej system zapyta użytkownika
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            setSize(apk.length())
        }
        var sessionId = NO_SESSION
        return try {
            sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite(apk.name, 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                session.commit(resultIntent(sessionId).intentSender)
            }
            null
        } catch (e: Exception) {
            // IOException albo SecurityException z usługi instalatora
            Log.w(TAG, "Handing the APK to the installer failed", e)
            if (sessionId != NO_SESSION) installer.abandonSession(sessionId)
            UpdateError.INSTALL
        }
    }

    /** Jawny i modyfikowalny: instalator dopisuje do niego wynik. */
    private fun resultIntent(sessionId: Int): PendingIntent = PendingIntent.getBroadcast(
        context,
        sessionId,
        Intent(context, UpdateInstallReceiver::class.java),
        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    @Synchronized
    private fun start(block: suspend () -> Unit) {
        if (!enabled || job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) { block() }
    }

    /** Zły adres daje [IOException], jak każdy błąd sieci. */
    private fun request(url: String, accept: String): Request = Request.Builder()
        .url(url.toHttpUrlOrNull() ?: throw IOException("Not an HTTP URL: $url"))
        .header("Accept", accept)
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", "Vynox/${BuildConfig.VERSION_NAME}")
        .build()

    /** Pobieranie pliku APK odpowiedziało 404. */
    private class MissingApkException(url: String) : IOException(url)
}

/** Odpowiedzi instalatora systemu dla sesji [UpdateManager]; nieeksportowany, więc trafia do niego tylko jego PendingIntent. */
class UpdateInstallReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun updateManager(): UpdateManager
    }

    override fun onReceive(context: Context, intent: Intent) {
        EntryPointAccessors.fromApplication(context, Dependencies::class.java).updateManager().onInstallResult(intent)
    }
}
