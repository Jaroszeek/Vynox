package pl.vynox.app.player

import androidx.annotation.OptIn
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.MediaQueueItem

/**
 * Film dla odbiornika Cast: zamiast manifestu w adresie `data:` (którego telewizor nie odczyta)
 * adres pośrednika w telefonie ([CastProxy]). Pobrany film też idzie z sieci, bo pliki są w telefonie.
 */
@OptIn(UnstableApi::class)
internal class CastMediaItems(private val proxy: CastProxy) : MediaItemConverter {
    private val converter = DefaultMediaItemConverter()

    // Przez Cast przechodzą tylko tytuł, autor i miniatura; czas filmu i kanał (do historii) zostają tutaj
    private val metadata = HashMap<String, MediaMetadata>()

    override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
        val live = mediaItem.localConfiguration?.mimeType == MimeTypes.APPLICATION_M3U8
        metadata[mediaItem.mediaId] = mediaItem.mediaMetadata
        val remote = MediaItem.Builder()
            .setMediaId(mediaItem.mediaId)
            .setMediaMetadata(mediaItem.mediaMetadata)
            .setUri(proxy.mediaUrl(mediaItem.mediaId, live))
            .setMimeType(if (live) MimeTypes.APPLICATION_M3U8 else MimeTypes.APPLICATION_MPD)
            .build()
        return converter.toMediaQueueItem(remote)
    }

    override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem {
        val item = converter.toMediaItem(mediaQueueItem)
        return metadata[item.mediaId]?.let { item.buildUpon().setMediaMetadata(it).build() } ?: item
    }
}

/**
 * Telefon → telewizor jak domyślnie w Media3. Telewizor → telefon: adresy pośrednika poza sesją
 * Cast nie działają, więc bieżący film z kolejki ładuje się od nowa w tym samym miejscu.
 */
@OptIn(UnstableApi::class)
internal class CastTransfer(
    private val local: Player,
    private val queue: PlaybackQueue,
    private val proxy: CastProxy,
) : CastPlayer.TransferCallback {

    override fun transferState(sourcePlayer: Player, targetPlayer: Player) {
        if (targetPlayer !== local) return CastPlayer.TransferCallback.DEFAULT.transferState(sourcePlayer, targetPlayer)
        val sameVideo = sourcePlayer.currentMediaItem?.mediaId == queue.queue.value.current?.id
        val position = if (sameVideo) sourcePlayer.currentPosition else C.TIME_UNSET
        val play = sourcePlayer.playWhenReady
        // Bez tego lokalny odtwarzacz na chwilę wznowiłby film sprzed sesji Cast
        local.clearMediaItems()
        queue.reload(position, play)
        proxy.stop()
    }
}
