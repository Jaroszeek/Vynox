package pl.vynox.app.data.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import pl.vynox.app.domain.model.AppSettings
import pl.vynox.app.domain.model.AppTheme
import pl.vynox.app.domain.model.SegmentAction
import pl.vynox.app.domain.model.SponsorCategory
import java.io.File

// DataStore zapisuje plik na wątku IO, więc testy czekają na pojawienie się wartości, a nie tylko na czas wirtualny
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun TestScope.newDataStore() =
        PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.root, "settings.preferences_pb") }

    @Test
    fun emptyStoreGivesDefaults() = runTest {
        assertEquals(AppSettings(), SettingsRepository(newDataStore(), backgroundScope).settings.first())
    }

    @Test
    fun changeIsVisibleAtOnceAndSavedLaterWithOnlyChangedValues() = runTest {
        val store = newDataStore()
        val repository = SettingsRepository(store, backgroundScope)
        repository.settings.first()

        repository.update {
            it.copy(
                theme = AppTheme.OLED,
                sponsorBlockActions = it.sponsorBlockActions + (SponsorCategory.INTRO to SegmentAction.SKIP),
            )
        }

        val visible = repository.settings.first()
        assertEquals(AppTheme.OLED, visible.theme)
        assertEquals(SegmentAction.SKIP, visible.sponsorBlockActions[SponsorCategory.INTRO])
        assertTrue(store.data.first().asMap().isEmpty())

        advanceTimeBy(SETTINGS_SAVE_DELAY_MS + 1)
        advanceUntilIdle()
        assertEquals(2, store.data.first { it.asMap().isNotEmpty() }.asMap().size)
    }

    @Test
    fun rapidChangesSaveTheLastValue() = runTest {
        val store = newDataStore()
        val repository = SettingsRepository(store, backgroundScope)
        repository.settings.first()

        listOf(0.1f, 0.2f, 0.3f).forEach { value -> repository.update { it.copy(glassTransparency = value) } }
        advanceUntilIdle()

        val key = floatPreferencesKey("glass_transparency")
        assertEquals(0.3f, store.data.first { it[key] != null }[key]!!, 0f)
    }

    @Test
    fun invalidStoredValuesFallBackToSafeOnes() = runTest {
        val store = newDataStore()
        store.edit {
            it[stringPreferencesKey("theme")] = "NEON"
            it[floatPreferencesKey("playback_speed")] = 5f
        }

        val settings = SettingsRepository(store, backgroundScope).settings.first()
        assertEquals(AppTheme.DARK, settings.theme)
        assertEquals(2f, settings.playbackSpeed, 0f)
    }
}
