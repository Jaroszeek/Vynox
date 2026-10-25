@file:OptIn(UnstableApi::class)

package pl.vynox.app.player

import android.app.ActivityManager
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl

private const val MAX_BUFFER_BYTES = DefaultLoadControl.DEFAULT_VIDEO_BUFFER_SIZE + DefaultLoadControl.DEFAULT_AUDIO_BUFFER_SIZE

/**
 * Zapas [aheadMs] filmu na zaniki internetu. Bufor leży na stercie Javy, więc zajmuje najwyżej
 * 1/[heapDivisor] jej limitu; przy wysokiej jakości ten limit kończy się wcześniej niż czas.
 */
internal fun forwardLoadControl(context: Context, aheadMs: Int, heapDivisor: Int): DefaultLoadControl {
    val heapBytes = context.getSystemService(ActivityManager::class.java).memoryClass * 1024 * 1024
    return DefaultLoadControl.Builder()
        // Manifest DASH w adresie data: Media3 bierze za plik lokalny i dopełnia bufor dopiero po spadku do 1 s,
        // więc czasy obowiązują oba rodzaje odtwarzania; minimum równe maksimum dopełnia bufor bez przerw
        .setBufferDurationsMs(
            aheadMs,
            aheadMs,
            DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,
            DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
        )
        .setTargetBufferBytes(minOf(heapBytes / heapDivisor, MAX_BUFFER_BYTES))
        // Limit pamięci ma pierwszeństwo przed czasem, także przy plikach lokalnych
        .setPrioritizeTimeOverSizeThresholds(false)
        .build()
}
