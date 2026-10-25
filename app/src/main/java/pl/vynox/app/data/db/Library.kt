package pl.vynox.app.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import pl.vynox.app.domain.model.ChannelSummary
import pl.vynox.app.domain.model.Video

/** Dane karty filmu zapisane razem z nim (ulubione, playlisty), żeby listy działały bez sieci. */
@Serializable
data class VideoColumns(
    @ColumnInfo(name = "video_id") val videoId: String,
    val title: String,
    @ColumnInfo(name = "channel_name") val channelName: String?,
    @ColumnInfo(name = "channel_id") val channelId: String?,
    @ColumnInfo(name = "channel_avatar_url") val channelAvatarUrl: String?,
    @ColumnInfo(name = "thumbnail_url") val thumbnailUrl: String?,
    @ColumnInfo(name = "duration_seconds") val durationSeconds: Long?,
    @ColumnInfo(name = "is_live") val isLive: Boolean,
    @ColumnInfo(name = "is_short") val isShort: Boolean,
) {
    fun toVideo() = Video(videoId, title, channelName, channelId, channelAvatarUrl, thumbnailUrl, durationSeconds, null, null, null, isLive, isShort)
}

fun Video.toColumns() = VideoColumns(id, title, channelName, channelId, channelAvatarUrl, thumbnailUrl, durationSeconds, isLive, isShort)

@Serializable
@Entity(tableName = "favorites", primaryKeys = ["video_id"])
data class FavoriteEntity(
    @Embedded val video: VideoColumns,
    @ColumnInfo(name = "added_at") val addedAt: Long,
)

/** Obejrzane Shorts, osobno od historii filmów: bez wznawiania, pasków postępu i podpowiedzi na Głównej. */
@Serializable
@Entity(tableName = "shorts_history", primaryKeys = ["video_id"])
data class ShortHistoryEntity(
    @Embedded val video: VideoColumns,
    @ColumnInfo(name = "watched_at") val watchedAt: Long,
)

@Serializable
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Serializable
@Entity(tableName = "playlist_items", primaryKeys = ["playlist_id", "video_id"], indices = [Index("video_id")])
data class PlaylistItemEntity(
    @ColumnInfo(name = "playlist_id") val playlistId: Long,
    /** Kolejność w playliście (zmieniana przeciąganiem). */
    val position: Int,
    @Embedded val video: VideoColumns,
)

/** Playlista na liście playlist: liczba filmów i miniatura pierwszego. */
data class PlaylistOverview(
    val id: Long,
    val name: String,
    @ColumnInfo(name = "video_count") val videoCount: Int,
    @ColumnInfo(name = "thumbnail_url") val thumbnailUrl: String?,
)

/** Lokalna subskrypcja kanału (bez konta); [channelId] to zawsze „UC…”, bo z niego powstaje adres RSS. */
@Serializable
@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
    @PrimaryKey @ColumnInfo(name = "channel_id") val channelId: String,
    val name: String,
    @ColumnInfo(name = "avatar_url") val avatarUrl: String?,
    @ColumnInfo(name = "subscribed_at") val subscribedAt: Long,
) {
    fun toChannel() = ChannelSummary(channelId, name, avatarUrl, subscriberCount = null, isVerified = false)
}

@Dao
interface FavoritesDao {
    @Query("SELECT * FROM favorites ORDER BY added_at DESC")
    fun all(): Flow<List<FavoriteEntity>>

    @Query("SELECT video_id FROM favorites")
    fun ids(): Flow<List<String>>

    @Query("SELECT * FROM favorites")
    suspend fun allOnce(): List<FavoriteEntity>

    @Upsert
    suspend fun upsertAll(entries: List<FavoriteEntity>)

    @Upsert
    suspend fun upsert(entry: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE video_id = :videoId")
    suspend fun delete(videoId: String)
}

@Dao
interface ShortsHistoryDao {
    @Query("SELECT * FROM shorts_history ORDER BY watched_at DESC")
    fun all(): Flow<List<ShortHistoryEntity>>

    @Query("SELECT * FROM shorts_history")
    suspend fun allOnce(): List<ShortHistoryEntity>

    @Query("SELECT * FROM shorts_history WHERE video_id = :videoId")
    suspend fun get(videoId: String): ShortHistoryEntity?

    @Upsert
    suspend fun upsert(entry: ShortHistoryEntity)

    @Query("DELETE FROM shorts_history WHERE video_id = :videoId")
    suspend fun delete(videoId: String)

    @Query("DELETE FROM shorts_history")
    suspend fun deleteAll()
}

@Dao
interface PlaylistDao {
    @Query(
        """
        SELECT p.id, p.name, COUNT(i.video_id) AS video_count,
            (SELECT thumbnail_url FROM playlist_items WHERE playlist_id = p.id ORDER BY position LIMIT 1) AS thumbnail_url
        FROM playlists p LEFT JOIN playlist_items i ON i.playlist_id = p.id
        GROUP BY p.id ORDER BY p.created_at DESC
        """,
    )
    fun overviews(): Flow<List<PlaylistOverview>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    fun playlist(id: Long): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun playlistOnce(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists ORDER BY created_at")
    suspend fun playlistsOnce(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_items WHERE playlist_id = :playlistId ORDER BY position")
    fun items(playlistId: Long): Flow<List<PlaylistItemEntity>>

    @Query("SELECT * FROM playlist_items WHERE playlist_id = :playlistId ORDER BY position")
    suspend fun itemsOnce(playlistId: Long): List<PlaylistItemEntity>

    @Query("SELECT playlist_id FROM playlist_items WHERE video_id = :videoId")
    fun playlistsWith(videoId: String): Flow<List<Long>>

    @Insert
    suspend fun insert(playlist: PlaylistEntity): Long

    @Upsert
    suspend fun upsert(playlist: PlaylistEntity)

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Upsert
    suspend fun upsertItems(items: List<PlaylistItemEntity>)

    @Query("SELECT MAX(position) FROM playlist_items WHERE playlist_id = :playlistId")
    suspend fun lastPosition(playlistId: Long): Int?

    /** Film trafia na koniec playlisty. */
    @Transaction
    suspend fun add(playlistId: Long, video: VideoColumns) {
        upsertItems(listOf(PlaylistItemEntity(playlistId, (lastPosition(playlistId) ?: -1) + 1, video)))
    }

    @Query("DELETE FROM playlist_items WHERE playlist_id = :playlistId AND video_id = :videoId")
    suspend fun remove(playlistId: Long, videoId: String)

    @Query("UPDATE playlist_items SET position = :position WHERE playlist_id = :playlistId AND video_id = :videoId")
    suspend fun setPosition(playlistId: Long, videoId: String, position: Int)

    @Transaction
    suspend fun reorder(playlistId: Long, videoIds: List<String>) {
        videoIds.forEachIndexed { position, videoId -> setPosition(playlistId, videoId, position) }
    }

    @Query("DELETE FROM playlist_items WHERE playlist_id = :playlistId")
    suspend fun deleteItems(playlistId: Long)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Transaction
    suspend fun delete(playlistId: Long) {
        deleteItems(playlistId)
        deletePlaylist(playlistId)
    }

    /** Cofnięcie usunięcia: playlista wraca z tym samym identyfikatorem i filmami. */
    @Transaction
    suspend fun restore(playlist: PlaylistEntity, items: List<PlaylistItemEntity>) {
        upsert(playlist)
        upsertItems(items)
    }
}

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions ORDER BY name COLLATE NOCASE")
    fun all(): Flow<List<SubscriptionEntity>>

    @Upsert
    suspend fun upsert(entry: SubscriptionEntity)

    @Query("SELECT * FROM subscriptions")
    suspend fun allOnce(): List<SubscriptionEntity>

    @Upsert
    suspend fun upsertAll(entries: List<SubscriptionEntity>)

    /** Kanały bez avatara, np. z importu subskrypcji (Takeout ich nie podaje). */
    @Query("SELECT channel_id FROM subscriptions WHERE avatar_url IS NULL")
    suspend fun withoutAvatar(): List<String>

    @Query("UPDATE subscriptions SET avatar_url = :avatarUrl, name = CASE WHEN name = '' THEN :name ELSE name END WHERE channel_id = :channelId")
    suspend fun setChannelInfo(channelId: String, name: String, avatarUrl: String?)

    @Query("DELETE FROM subscriptions WHERE channel_id = :channelId")
    suspend fun delete(channelId: String)
}

/**
 * Kanał z włączonym dzwonkiem (powiadomienia o nowych filmach), niezależnie od tego, czy subskrypcja
 * jest lokalna, czy na koncie. [lastVideoAt]: data najnowszego znanego filmu; nowsze dają powiadomienie.
 */
@Serializable
@Entity(tableName = "channel_notifications")
data class ChannelNotificationEntity(
    @PrimaryKey @ColumnInfo(name = "channel_id") val channelId: String,
    @ColumnInfo(name = "last_video_at") val lastVideoAt: Long,
)

@Dao
interface ChannelNotificationDao {
    @Query("SELECT channel_id FROM channel_notifications")
    fun ids(): Flow<List<String>>

    @Query("SELECT * FROM channel_notifications")
    suspend fun allOnce(): List<ChannelNotificationEntity>

    @Upsert
    suspend fun upsertAll(entries: List<ChannelNotificationEntity>)

    /** Tylko dla kanałów, które wciąż mają dzwonek (użytkownik mógł go wyłączyć w trakcie sprawdzania). */
    @Query("UPDATE channel_notifications SET last_video_at = :lastVideoAt WHERE channel_id = :channelId")
    suspend fun setLastVideoAt(channelId: String, lastVideoAt: Long)

    @Query("DELETE FROM channel_notifications WHERE channel_id = :channelId")
    suspend fun delete(channelId: String)
}
