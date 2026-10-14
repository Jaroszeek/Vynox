package pl.vynox.app.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Połączenie UI z [PlaybackService] przez MediaController. Trwa, dopóki aktywność jest widoczna:
 * po jej zatrzymaniu odtwarzacz w usłudze działa dalej (tło), a UI po powrocie łączy się od nowa.
 */
@Singleton
class PlayerConnection @Inject constructor(@param:ApplicationContext private val context: Context) {

    private val state = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = state.asStateFlow()

    private var controller: ListenableFuture<MediaController>? = null

    fun connect() {
        if (controller != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controller = future
        future.addListener(
            { if (controller === future) state.value = runCatching { future.get() }.getOrNull() },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun disconnect() {
        controller?.let(MediaController::releaseFuture)
        controller = null
        state.value = null
    }
}
