package pl.vynox.app.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey

/** Pozycja kolejki odtwarzania; kolejka przetrwa zamknięcie aplikacji. */
@Entity(tableName = "queue")
data class QueueItemEntity(
    /** Kolejność w kolejce. */
    @PrimaryKey val position: Int,
    @ColumnInfo(name = "video_id") val videoId: String,
    val title: String,
    @ColumnInfo(name = "channel_name") val channelName: String?,
    @ColumnInfo(name = "channel_id") val channelId: String?,
    @ColumnInfo(name = "thumbnail_url") val thumbnailUrl: String?,
    @ColumnInfo(name = "duration_seconds") val durationSeconds: Long?,
    @ColumnInfo(name = "is_live") val isLive: Boolean,
    @ColumnInfo(name = "is_current") val isCurrent: Boolean,
)
