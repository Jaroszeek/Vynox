package pl.vynox.app.data.settings

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import dagger.hilt.android.qualifiers.ApplicationContext
import pl.vynox.app.domain.model.AppLanguage
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Język aplikacji niezależny od systemu. System sam go zapamiętuje i pozwala zmienić także
 * w ustawieniach Androida, dlatego nie dublujemy go w DataStore.
 */
@Singleton
class AppLanguageStore @Inject constructor(@ApplicationContext context: Context) {
    private val localeManager = context.getSystemService(LocaleManager::class.java)

    fun current(): AppLanguage {
        val tag = localeManager.applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language
        return AppLanguage.entries.firstOrNull { it.tag == tag } ?: AppLanguage.SYSTEM
    }

    fun set(language: AppLanguage) {
        localeManager.applicationLocales = language.tag?.let(LocaleList::forLanguageTags) ?: LocaleList.getEmptyLocaleList()
    }
}
