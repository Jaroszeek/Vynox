package pl.vynox.app.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    // Zapytanie jako klucz: ponowne wyszukanie tylko odświeża datę, bez duplikatów
    @PrimaryKey val query: String,
    @ColumnInfo(name = "searched_at") val searchedAt: Long,
)
