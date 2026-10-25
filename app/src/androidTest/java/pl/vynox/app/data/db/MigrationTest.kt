package pl.vynox.app.data.db

import androidx.room3.testing.MigrationTestHelper
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val TEST_DB = "migration-test"

/**
 * Cała ścieżka migracji od pierwszej wersji bazy: na każdej wersji dokładamy dane, a na końcu
 * sprawdzamy, że przetrwały. Schemat po każdym kroku Room porównuje z app/schemas.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation = instrumentation,
        file = instrumentation.targetContext.getDatabasePath(TEST_DB),
        driver = AndroidSQLiteDriver(),
        databaseClass = VynoxDatabase::class,
    )

    @Test
    fun everyVersionMigratesToTheLatestKeepingData() = runBlocking {
        helper.createDatabase(1).run {
            execSQL("INSERT INTO search_history (query, searched_at) VALUES ('lofi', 1)")
            close()
        }
        helper.runMigrationsAndValidate(2, emptyList()).run {
            execSQL(
                "INSERT INTO watch_history (video_id, title, channel_name, channel_id, thumbnail_url, duration_ms, position_ms, watched_at) " +
                    "VALUES ('v1', 'Film', 'Kanał', 'UC1', NULL, 60000, 30000, 2)",
            )
            execSQL(
                "INSERT INTO queue (position, video_id, title, channel_name, channel_id, thumbnail_url, duration_seconds, is_live, is_current) " +
                    "VALUES (0, 'v1', 'Film', 'Kanał', 'UC1', NULL, 60, 0, 1)",
            )
            close()
        }
        helper.runMigrationsAndValidate(3, emptyList()).run {
            execSQL(
                "INSERT INTO favorites (added_at, video_id, title, channel_name, channel_id, channel_avatar_url, thumbnail_url, duration_seconds, is_live, is_short) " +
                    "VALUES (3, 'v2', 'Ulubiony', NULL, NULL, NULL, NULL, NULL, 0, 0)",
            )
            execSQL("INSERT INTO playlists (id, name, created_at) VALUES (1, 'Na później', 3)")
            execSQL("INSERT INTO subscriptions (channel_id, name, avatar_url, subscribed_at) VALUES ('UC1', 'Kanał', NULL, 3)")
            close()
        }
        helper.runMigrationsAndValidate(4, emptyList()).close()
        helper.runMigrationsAndValidate(5, emptyList()).run {
            execSQL("INSERT INTO channel_notifications (channel_id, last_video_at) VALUES ('UC1', 5)")
            close()
        }
        helper.runMigrationsAndValidate(6, emptyList()).run {
            assertEquals(1L, count("search_history"))
            assertEquals(1L, count("watch_history"))
            assertEquals(1L, count("queue"))
            assertEquals(1L, count("favorites"))
            assertEquals(1L, count("playlists"))
            assertEquals(1L, count("subscriptions"))
            assertEquals(0L, count("downloads"))
            assertEquals(1L, count("channel_notifications"))
            assertEquals(0L, count("shorts_history"))
            close()
        }
    }

    private fun SQLiteConnection.count(table: String): Long = prepare("SELECT COUNT(*) FROM $table").use { statement ->
        statement.step()
        statement.getLong(0)
    }
}
