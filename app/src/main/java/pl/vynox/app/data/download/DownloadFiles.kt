package pl.vynox.app.data.download

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pliki pobranych filmów w pamięci aplikacji (bez uprawnień do pamięci, usuwane razem z aplikacją).
 * Obraz i dźwięk osobno, bez rozszerzeń: odtwarzacz sam rozpoznaje kontener (MP4 albo WebM).
 */
@Singleton
class DownloadFiles @Inject constructor(@ApplicationContext context: Context) {
    private val dir = File(context.filesDir, "downloads")

    fun video(videoId: String) = File(dir, "$videoId.video")

    fun audio(videoId: String) = File(dir, "$videoId.audio")

    fun thumbnail(videoId: String) = File(dir, "$videoId.jpg")

    /** Manifest DASH dla telewizora z adresami obu plików; zapisany dopiero po pobraniu całości. */
    fun castManifest(videoId: String) = File(dir, "$videoId.mpd")

    fun ensureDir() {
        dir.mkdirs()
    }

    fun delete(videoId: String) {
        video(videoId).delete()
        audio(videoId).delete()
        thumbnail(videoId).delete()
        castManifest(videoId).delete()
    }

    /** Pliki bez wpisu w bazie, np. gdy aplikacja zamknęła się przed usunięciem plików po „Cofnij”. */
    fun deleteOrphans(known: Set<String>) {
        dir.listFiles()?.filter { it.name.substringBefore('.') !in known }?.forEach { it.delete() }
    }
}
