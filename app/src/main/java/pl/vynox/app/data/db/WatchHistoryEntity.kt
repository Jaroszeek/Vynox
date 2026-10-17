package pl.vynox.app.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import kotlinx.serialization.Serializable
import pl.vynox.app.domain.model.Video

/** Obejrzany film z miejscem, w którym skończono oglądanie (wznawianie, historia, pasek postępu na kartach). */
@Serializable
@Entity(tableName = "watch_history")
data class WatchHistoryEntity(
    @PrimaryKey @ColumnInfo(name = "video_id") val videoId: String,
    val title: String,
    @ColumnInfo(name = "channel_name") val channelName: String?,
    @ColumnInfo(name = "channel_id") val channelId: String?,
    @ColumnInfo(name = "thumbnail_url") val thumbnailUrl: String?,
    @ColumnInfo(name = "duration_ms") val durationMs: Long?,
    @ColumnInfo(name = "position_ms") val positionMs: Long,
    @ColumnInfo(name = "watched_at") val watchedAt: Long,
)

/** Film z historii jako karta (bez danych, których historia nie przechowuje, np. liczby wyświetleń). */
fun WatchHistoryEntity.toVideo() = Video(
    videoId, title, channelName, channelId, null, thumbnailUrl, durationMs?.div(1000), null, null, null, isLive = false, isShort = false,
)
