package pl.vynox.app.data.account

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.vynox.app.domain.repository.AccountFeedSource
import javax.inject.Inject
import javax.inject.Singleton

private const val JOB_ID = 1003
private const val EXTRA_CHANNELS = "channels"
private const val EXTRA_ACCOUNT = "account"

// Tempo zbliżone do ręcznego klikania, żeby YouTube nie wziął importu za bota
private const val SUBSCRIBE_INTERVAL_MS = 2_000L

/**
 * Import subskrypcji na konto YouTube: jednorazowe zadanie w JobScheduler subskrybuje kanały z pliku
 * po kolei, pomijając już subskrybowane. Lista jest w samym zadaniu, więc przetrwa zamknięcie
 * aplikacji, a przerwane zadanie zaczyna od listy konta, więc nie powtarza zrobionych kanałów.
 */
@Singleton
class AccountSubscriptionImport @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val accounts: AccountRepository,
    private val source: AccountFeedSource,
    private val subscriptions: AccountSubscriptions,
) {
    private val jobs = context.getSystemService(JobScheduler::class.java)

    /** Dokłada kanały do importu na koncie; false bez zalogowania. */
    suspend fun start(channelIds: List<String>): Boolean {
        val account = accounts.session()?.accountId ?: return false
        val waiting = jobs.getPendingJob(JOB_ID)?.extras?.takeIf { it.getString(EXTRA_ACCOUNT) == account }?.getStringArray(EXTRA_CHANNELS).orEmpty()
        val extras = PersistableBundle().apply {
            putString(EXTRA_ACCOUNT, account)
            putStringArray(EXTRA_CHANNELS, (waiting.asList() + channelIds).distinct().toTypedArray())
        }
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, AccountImportJobService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .setExtras(extras)
            .build()
        jobs.schedule(job)
        return true
    }

    /** true: spróbować później (nie udało się odczytać subskrypcji konta). */
    suspend fun run(extras: PersistableBundle): Boolean {
        // Po wylogowaniu albo przy innym koncie niż w chwili importu nic nie subskrybujemy
        val session = accounts.session() ?: return false
        if (session.accountId != extras.getString(EXTRA_ACCOUNT)) return false
        val subscribed = source.subscribedChannels().getOrElse { return true }.mapTo(HashSet()) { it.id }
        val missing = extras.getStringArray(EXTRA_CHANNELS).orEmpty().filterNot { it in subscribed }
        // Kanał, którego nie da się subskrybować (np. usunięty), zostaje tylko w lokalnych
        missing.forEachIndexed { index, channelId ->
            if (index > 0) delay(SUBSCRIBE_INTERVAL_MS)
            source.setSubscribed(channelId, true)
        }
        if (missing.isNotEmpty()) subscriptions.refresh()
        return false
    }
}

@AndroidEntryPoint
class AccountImportJobService : JobService() {

    @Inject lateinit var accountImport: AccountSubscriptionImport

    private val scope = MainScope()

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch { jobFinished(params, accountImport.run(params.extras)) }
        return true
    }

    // Utrata sieci albo limit czasu zadania: system wznowi, a zrobione kanały zostaną pominięte
    override fun onStopJob(params: JobParameters): Boolean {
        scope.coroutineContext.cancelChildren()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
