package pl.vynox.app.data.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import pl.vynox.app.core.array
import pl.vynox.app.core.at
import pl.vynox.app.core.string
import pl.vynox.app.data.db.ChannelNotificationEntity
import pl.vynox.app.data.db.FavoriteEntity
import pl.vynox.app.data.db.PlaylistEntity
import pl.vynox.app.data.db.PlaylistItemEntity
import pl.vynox.app.data.db.SearchHistoryEntity
import pl.vynox.app.data.db.ShortHistoryEntity
import pl.vynox.app.data.db.SubscriptionEntity
import pl.vynox.app.data.db.WatchHistoryEntity
import pl.vynox.app.domain.model.AppSettings
import pl.vynox.app.domain.model.LiveFollow

private const val BACKUP_APP = "Vynox"
private const val BACKUP_FORMAT = 1
private const val YOUTUBE_SERVICE_ID = 0

private val ChannelId = Regex("""UC[\w-]{22}""")
private val ChannelUrl = Regex("""/channel/(UC[\w-]{22})""")

@Serializable
data class PlaylistBackup(val playlist: PlaylistEntity, val items: List<PlaylistItemEntity>)

/**
 * Kopia zapasowa Vynox: dane z bazy i ustawienia, bez sesji konta (zostaje w Keystore tego
 * urządzenia) i bez pobranych plików. Nieznane pola są pomijane, a brakujące mają wartości
 * domyślne, więc starsze i nowsze wersje aplikacji czytają nawzajem swoje kopie.
 */
@Serializable
data class VynoxBackup(
    val app: String = BACKUP_APP,
    val format: Int = BACKUP_FORMAT,
    val createdAt: Long,
    val settings: AppSettings? = null,
    val watchHistory: List<WatchHistoryEntity> = emptyList(),
    val shortsHistory: List<ShortHistoryEntity> = emptyList(),
    val favorites: List<FavoriteEntity> = emptyList(),
    val playlists: List<PlaylistBackup> = emptyList(),
    val subscriptions: List<SubscriptionEntity> = emptyList(),
    val searchHistory: List<SearchHistoryEntity> = emptyList(),
    val channelNotifications: List<ChannelNotificationEntity> = emptyList(),
    val liveFollows: List<LiveFollow> = emptyList(),
)

/** Kanał z obcego eksportu subskrypcji; [name] bywa pusta. */
data class ImportedChannel(val id: String, val name: String)

sealed interface ImportFile {
    data class Backup(val backup: VynoxBackup) : ImportFile

    data class Subscriptions(val channels: List<ImportedChannel>) : ImportFile
}

internal val BackupJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun encodeBackup(backup: VynoxBackup): String = BackupJson.encodeToString(backup)

/**
 * Rozpoznaje plik do importu: kopia Vynox, eksport subskrypcji NewPipe (JSON) albo
 * `subscriptions.csv` z Google Takeout. Zwraca null, gdy to żaden z nich.
 */
internal fun parseImport(text: String): ImportFile? {
    val content = text.removePrefix("\uFEFF").trim()
    return if (content.startsWith("{")) parseJson(content) else parseTakeoutCsv(content)
}

private fun parseJson(content: String): ImportFile? {
    val json = runCatching { BackupJson.parseToJsonElement(content).jsonObject }.getOrNull() ?: return null
    if (json["app"].string() == BACKUP_APP) {
        return runCatching { ImportFile.Backup(BackupJson.decodeFromJsonElement<VynoxBackup>(json)) }.getOrNull()
    }
    // NewPipe: {"subscriptions": [{"service_id": 0, "url": "https://www.youtube.com/channel/UC…", "name": "…"}]}
    val channels = json["subscriptions"].array().mapNotNull { item ->
        val service = (item.at("service_id") as? JsonPrimitive)?.intOrNull ?: YOUTUBE_SERVICE_ID
        if (service != YOUTUBE_SERVICE_ID || item !is JsonObject) return@mapNotNull null
        val id = item.at("url").string()?.let { ChannelUrl.find(it)?.groupValues?.get(1) } ?: return@mapNotNull null
        ImportedChannel(id, item.at("name").string().orEmpty())
    }
    return channels.distinctBy { it.id }.takeIf { it.isNotEmpty() }?.let(ImportFile::Subscriptions)
}

// Takeout: „Channel Id,Channel Url,Channel Title” (nagłówek bywa przetłumaczony, więc szukamy samego „UC…”)
private fun parseTakeoutCsv(content: String): ImportFile? {
    val channels = content.lineSequence().mapNotNull { line ->
        val fields = csvFields(line)
        val id = fields.firstNotNullOfOrNull { field -> ChannelId.matchEntire(field.trim())?.value ?: ChannelUrl.find(field)?.groupValues?.get(1) }
            ?: return@mapNotNull null
        ImportedChannel(id, fields.getOrNull(2)?.trim().orEmpty())
    }.distinctBy { it.id }.toList()
    return channels.takeIf { it.isNotEmpty() }?.let(ImportFile::Subscriptions)
}

/** Pola wiersza CSV; nazwy kanałów w cudzysłowach mogą zawierać przecinki i podwójne cudzysłowy. */
internal fun csvFields(line: String): List<String> {
    val fields = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var index = 0
    while (index < line.length) {
        val char = line[index]
        when {
            quoted && char == '"' && line.getOrNull(index + 1) == '"' -> {
                field.append('"')
                index++
            }
            char == '"' -> quoted = !quoted
            char == ',' && !quoted -> {
                fields += field.toString()
                field.clear()
            }
            else -> field.append(char)
        }
        index++
    }
    fields += field.toString()
    return fields
}
