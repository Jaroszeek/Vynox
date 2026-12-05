package pl.vynox.app.data.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import pl.vynox.app.core.array
import pl.vynox.app.core.at
import pl.vynox.app.core.string

/** Wydanie z GitHuba z plikiem APK; [notes] to opis wydania jako zwykły tekst, [apkUrl] to adres pliku w API GitHuba. */
data class AppRelease(val version: String, val versionCode: Int, val notes: String, val apkUrl: String, val apkSize: Long)

/** Automatyczne sprawdzanie najwyżej raz na godzinę: nowe wydanie widać niedługo po publikacji, a limit zapytań GitHuba (60 na godzinę) zostaje daleko. */
internal const val UPDATE_CHECK_INTERVAL_MS = 60 * 60_000L

private val Version = Regex("""v?(\d{1,4})\.(\d{1,2})\.(\d{1,2})""")
private val Heading = Regex("""^#{1,6}\s+""")
private val BlankLines = Regex("""\n{3,}""")

/**
 * versionCode wersji `1.2.3` albo tagu `v1.2.3`: 1.2.3 → 10203. Tak samo liczy go `app/build.gradle.kts`,
 * więc tag wydania da się porównać z zainstalowaną wersją. Null dla innego zapisu (np. `v1.2.3-beta`).
 */
internal fun versionCodeOf(version: String): Int? {
    val (major, minor, patch) = Version.matchEntire(version)?.destructured ?: return null
    return major.toInt() * 10_000 + minor.toInt() * 100 + patch.toInt()
}

/** Czy pora na automatyczne sprawdzenie: jeszcze nie było, minęła godzina od ostatniego bez nowej wersji albo zegar cofnął się przed nie. */
internal fun isUpdateCheckDue(lastCheck: Long?, now: Long): Boolean =
    lastCheck == null || now < lastCheck || now - lastCheck >= UPDATE_CHECK_INTERVAL_MS

/**
 * Najnowsze wydanie z listy wydań GitHuba ([text]), które da się zainstalować: nie szkic, z tagiem `vX.Y.Z`
 * i plikiem `.apk`. Wydania wstępne też się liczą, bo tak wydawany jest Vynox. Null, gdy takiego nie ma.
 */
internal fun latestRelease(text: String): AppRelease? = Json.parseToJsonElement(text).array().mapNotNull(::toRelease).maxByOrNull { it.versionCode }

private fun toRelease(release: JsonElement): AppRelease? {
    if ((release.at("draft") as? JsonPrimitive)?.booleanOrNull == true) return null
    val tag = release.at("tag_name").string() ?: return null
    val apk = release.at("assets").array().firstOrNull { it.at("name").string()?.endsWith(".apk", ignoreCase = true) == true } ?: return null
    return AppRelease(
        version = tag.removePrefix("v"),
        versionCode = versionCodeOf(tag) ?: return null,
        notes = plainNotes(release.at("body").string().orEmpty()),
        apkUrl = apk.at("url").string() ?: return null,
        apkSize = (apk.at("size") as? JsonPrimitive)?.longOrNull ?: 0,
    )
}

/** Opis wydania z Markdownu jako zwykły tekst do okna: bez znaków nagłówków, pogrubień i kodu, a punkty listy jako „•”. */
internal fun plainNotes(markdown: String): String = markdown.lineSequence()
    .map { line ->
        val text = line.trim().replace("**", "").replace("`", "")
        when {
            Heading.containsMatchIn(text) -> text.replaceFirst(Heading, "")
            text.startsWith("- ") || text.startsWith("* ") -> "• " + text.substring(2).trim()
            else -> text
        }
    }
    .joinToString("\n")
    .replace(BlankLines, "\n\n")
    .trim()
