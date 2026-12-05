package pl.vynox.app.data.download

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import pl.vynox.app.domain.model.SubtitleTrack
import java.io.File
import java.util.Locale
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

    /** Napisy w surowym formacie YouTube (json3); kwestie składa z nich ten sam kod co przy filmie z sieci. */
    fun subtitle(videoId: String, key: String) = File(dir, "$videoId.sub.$key.json")

    /** Zapisane ścieżki spośród [keys] jako ścieżki z plików. */
    fun subtitleTracks(videoId: String, keys: List<String>): List<SubtitleTrack> = keys.mapNotNull { key ->
        val file = subtitle(videoId, key).takeIf { it.exists() } ?: return@mapNotNull null
        SubtitleTrack.fromKey(key, file.toURI().toString()) { Locale.forLanguageTag(it).displayName }
    }

    private fun subtitles(videoId: String): List<File> = dir.listFiles { file -> file.name.startsWith("$videoId.sub.") }.orEmpty().toList()

    fun ensureDir() {
        dir.mkdirs()
    }

    fun delete(videoId: String) {
        video(videoId).delete()
        audio(videoId).delete()
        thumbnail(videoId).delete()
        castManifest(videoId).delete()
        subtitles(videoId).forEach { it.delete() }
    }

    /** Pliki bez wpisu w bazie, np. gdy aplikacja zamknęła się przed usunięciem plików po „Cofnij”. */
    fun deleteOrphans(known: Set<String>) {
        dir.listFiles()?.filter { it.name.substringBefore('.') !in known }?.forEach { it.delete() }
    }
}
