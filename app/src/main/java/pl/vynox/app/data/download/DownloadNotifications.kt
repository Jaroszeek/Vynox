package pl.vynox.app.data.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.text.format.Formatter
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import pl.vynox.app.MainActivity
import pl.vynox.app.R
import pl.vynox.app.data.db.DownloadEntity
import javax.inject.Inject
import javax.inject.Singleton

private const val CHANNEL_ID = "downloads"
const val DOWNLOAD_NOTIFICATION_ID = 2001
private const val FINISHED_NOTIFICATION_ID = 2002
private const val PROGRESS_MAX = 1000
private const val ACTION_PAUSE = "pl.vynox.app.download.PAUSE"
private const val ACTION_CANCEL = "pl.vynox.app.download.CANCEL"
private const val EXTRA_VIDEO_ID = "videoId"

/** Otwiera ekran Pobrane (powiadomienia pobierania). */
const val ACTION_OPEN_DOWNLOADS = "pl.vynox.app.OPEN_DOWNLOADS"

/** Powiadomienia pobierania: postęp z „Wstrzymaj” i „Anuluj” oraz krótka informacja o zakończeniu. */
@Singleton
class DownloadNotifications @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** [entry] null: zadanie dopiero startuje; [waiting]: ile filmów czeka jeszcze w kolejce. */
    fun progress(entry: DownloadEntity?, waiting: Int): Notification {
        ensureChannel()
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentIntent(openDownloads())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
        if (entry == null) {
            return builder.setContentTitle(context.getString(R.string.download_preparing)).setProgress(0, 0, true).build()
        }
        val id = entry.video.videoId
        val text = buildList {
            if (entry.totalBytes > 0) {
                add(context.getString(R.string.download_progress, (entry.progress * 100).toInt(), size(entry.doneBytes), size(entry.totalBytes)))
            }
            if (waiting > 0) add(context.resources.getQuantityString(R.plurals.download_waiting, waiting, waiting))
        }.joinToString(" · ")
        return builder
            .setContentTitle(entry.video.title)
            .setContentText(text)
            .setProgress(PROGRESS_MAX, (entry.progress * PROGRESS_MAX).toInt(), entry.totalBytes <= 0)
            .addAction(action(R.drawable.ic_pause, R.string.download_pause, ACTION_PAUSE, id))
            .addAction(action(R.drawable.ic_close, R.string.action_cancel, ACTION_CANCEL, id))
            .build()
    }

    fun finished(count: Int) {
        if (count == 0) return
        ensureChannel()
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(context.resources.getQuantityString(R.plurals.download_finished, count, count))
            .setContentIntent(openDownloads())
            .setAutoCancel(true)
            .build()
        manager.notify(FINISHED_NOTIFICATION_ID, notification)
    }

    private fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)

    private fun ensureChannel() {
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, context.getString(R.string.download_channel), NotificationManager.IMPORTANCE_LOW))
    }

    private fun openDownloads(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(@DrawableRes icon: Int, @StringRes title: Int, action: String, videoId: String): Notification.Action {
        val intent = Intent(context, DownloadActionReceiver::class.java).setAction(action).putExtra(EXTRA_VIDEO_ID, videoId)
        val pending = PendingIntent.getBroadcast(context, action.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Action.Builder(Icon.createWithResource(context, icon), context.getString(title), pending).build()
    }
}

/** „Wstrzymaj” i „Anuluj” z powiadomienia; trwające zadanie samo zauważy zmianę stanu. */
class DownloadActionReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun queue(): DownloadQueue
    }

    override fun onReceive(context: Context, intent: Intent) {
        val videoId = intent.getStringExtra(EXTRA_VIDEO_ID) ?: return
        val queue = EntryPointAccessors.fromApplication(context, Dependencies::class.java).queue()
        when (intent.action) {
            ACTION_PAUSE -> queue.pause(videoId)
            ACTION_CANCEL -> queue.delete(videoId)
        }
    }
}
