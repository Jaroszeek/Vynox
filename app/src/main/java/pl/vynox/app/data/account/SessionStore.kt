package pl.vynox.app.data.account

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

private const val KEYSTORE = "AndroidKeyStore"
private const val KEY_ALIAS = "vynox.session"
private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val IV_BYTES = 12
private const val TAG_BITS = 128

/**
 * Sesja konta w pliku zaszyfrowanym AES-256-GCM kluczem z Android Keystore (klucz nie opuszcza
 * sprzętowego magazynu). Plik leży w `noBackupFilesDir`, bo bez klucza z tego urządzenia kopia
 * i tak byłaby bezużyteczna.
 */
@Singleton
class SessionStore @Inject constructor(@ApplicationContext context: Context) {
    private val file = File(context.noBackupFilesDir, "account.session")
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load(): AccountSession? = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext null
        // Nieczytelny plik (np. klucz usunięty przez system) oznacza po prostu brak sesji
        runCatching {
            val bytes = file.readBytes()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            json.decodeFromString<AccountSession>(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString())
        }.getOrElse {
            clear()
            null
        }
    }

    suspend fun save(session: AccountSession) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.iv + cipher.doFinal(json.encodeToString(session).encodeToByteArray())
        // Najpierw obok, potem podmiana: przerwany zapis nie zostawi uszkodzonej sesji
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeBytes(encrypted)
        temp.renameTo(file)
    }

    /** Usuwa plik i klucz, więc nawet odzyskany plik nie da się odczytać. */
    suspend fun clear() = withContext(Dispatchers.IO) {
        file.delete()
        KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(KEY_ALIAS)
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
    }
}
