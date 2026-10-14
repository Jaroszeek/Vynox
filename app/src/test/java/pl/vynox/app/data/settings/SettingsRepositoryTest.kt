package pl.vynox.app.data.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import pl.vynox.app.domain.model.AppSettings
import pl.vynox.app.domain.model.AppTheme
import pl.vynox.app.domain.model.SegmentAction
import pl.vynox.app.domain.model.SponsorCategory
import java.io.File

class SettingsRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun TestScope.newDataStore() =
        PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.root, "settings.preferences_pb") }

    @Test
    fun emptyStoreGivesDefaults() = runTest {
        assertEquals(AppSettings(), SettingsRepository(newDataStore()).settings.first())
    }

    @Test
    fun updateStoresOnlyChangedValues() = runTest {
        val store = newDataStore()
        val repository = SettingsRepository(store)

        repository.update {
            it.copy(
                theme = AppTheme.OLED,
                sponsorBlockActions = it.sponsorBlockActions + (SponsorCategory.INTRO to SegmentAction.SKIP),
            )
        }

        val settings = repository.settings.first()
        assertEquals(AppTheme.OLED, settings.theme)
        assertEquals(SegmentAction.SKIP, settings.sponsorBlockActions[SponsorCategory.INTRO])
        assertEquals(2, store.data.first().asMap().size)
    }

    @Test
    fun invalidStoredValuesFallBackToSafeOnes() = runTest {
        val store = newDataStore()
        store.edit {
            it[stringPreferencesKey("theme")] = "NEON"
            it[floatPreferencesKey("playback_speed")] = 5f
        }

        val settings = SettingsRepository(store).settings.first()
        assertEquals(AppTheme.DARK, settings.theme)
        assertEquals(2f, settings.playbackSpeed, 0f)
    }
}
