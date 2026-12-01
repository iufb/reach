package io.github.iufb.reach.core.td

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ключ шифрования базы TDLib (#499): 32 случайных байта, обёрнутые AES-GCM ключом из Android Keystore.
 * Обёртка лежит в `noBackupFilesDir`, а ключ Keystore не покидает устройство, поэтому скопированная
 * база без него не откроется.
 *
 * Файл: `[applied][iv 12][ciphertext]`. `applied = false` — ключ сохранён, но TDLib ещё не
 * подтвердил `SetDatabaseEncryptionKey` (миграция могла оборваться).
 */
@Singleton
class DatabaseKey @Inject constructor(@ApplicationContext context: Context) {

    class Stored(val key: ByteArray, val applied: Boolean)

    private val file = File(context.noBackupFilesDir, FILE_NAME)

    /** `null` — ключа нет или его не расшифровать (запись в Keystore потеряна). */
    fun load(): Stored? {
        if (!file.exists()) return null
        return runCatching {
            val bytes = file.readBytes()
            val wrapping = wrappingKey(create = false) ?: error("нет ключа в Keystore")
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, wrapping, GCMParameterSpec(TAG_BITS, bytes, 1, IV_SIZE))
            Stored(cipher.doFinal(bytes, 1 + IV_SIZE, bytes.size - 1 - IV_SIZE), applied = bytes[0] == APPLIED)
        }.onFailure { Log.e(TAG, "Не удалось прочитать ключ базы", it) }.getOrNull()
    }

    fun save(key: ByteArray, applied: Boolean) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey(create = true))
        val bytes = byteArrayOf(if (applied) APPLIED else PENDING) + cipher.iv + cipher.doFinal(key)
        val tmp = File(file.parentFile, "$FILE_NAME.tmp")
        tmp.writeBytes(bytes)
        check(tmp.renameTo(file)) { "rename failed" }
    }

    fun clear() {
        file.delete()
    }

    fun generate(): ByteArray = ByteArray(KEY_SIZE).also { SecureRandom().nextBytes(it) }

    private fun wrappingKey(create: Boolean): SecretKey? {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as SecretKey?)?.let { return it }
        if (!create) return null
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
    }

    private companion object {
        const val TAG = "DatabaseKey"
        const val FILE_NAME = "tdlib-db-key"
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "tdlib-db-key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val TAG_BITS = 128
        const val KEY_SIZE = 32
        const val APPLIED: Byte = 1
        const val PENDING: Byte = 0
    }
}
