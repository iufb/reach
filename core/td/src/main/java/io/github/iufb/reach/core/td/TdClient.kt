package io.github.iufb.reach.core.td

import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Единственная точка входа в TDLib (PRODUCT.md §7).
 *
 * - [send] превращает callback-запрос в suspend-функцию; `TdApi.Error` → [TdException].
 * - [updates] — поток всех апдейтов. Подписываться нужно заранее: апдейты не хранятся,
 *   опоздавший подписчик пропустит прошлые (актуальное состояние берётся запросом, например `getAuthorizationState`).
 * - `setTdlibParameters` отправляется здесь же, это инфраструктура, а не логика авторизации.
 * - После `AuthorizationStateClosed` (выход из аккаунта) нативный клиент пересоздаётся: старый
 *   больше не принимает запросы, а новый начинает с `WaitTdlibParameters` → экран входа.
 *   Репозитории, которые копят состояние из апдейтов, сбрасывают его, увидев в [updates] `AuthorizationStateClosed`.
 * - База зашифрована ключом из [DatabaseKey] (#499); незашифрованная база со старых версий
 *   перешифровывается при первом запуске.
 */
@Singleton
class TdClient @Inject constructor(
    private val config: TdConfig,
    private val databaseKey: DatabaseKey,
) {

    private val _updates = MutableSharedFlow<TdApi.Object>(extraBufferCapacity = UPDATE_BUFFER)
    val updates: SharedFlow<TdApi.Object> = _updates.asSharedFlow()

    @Volatile
    private var client: Client

    /** Ключ, которым TDLib отказался перешифровать базу до входа (401); повторяем на `AuthorizationStateReady`. */
    @Volatile
    private var pendingKey: ByteArray? = null

    init {
        // Нативный лог TDLib: только ошибки
        Client.execute(TdApi.SetLogVerbosityLevel(1))
        client = createClient()
    }

    private fun createClient(): Client =
        Client.create(::onUpdate, { Log.e(TAG, "Update handler failed", it) }, { Log.e(TAG, "TDLib exception", it) })

    suspend fun <T : TdApi.Object> send(function: TdApi.Function<T>): T =
        suspendCancellableCoroutine { cont ->
            client.send(function) { result ->
                if (result is TdApi.Error) {
                    cont.resumeWithException(TdException(result))
                } else {
                    @Suppress("UNCHECKED_CAST")
                    cont.resume(result as T)
                }
            }
        }

    /**
     * Синхронный вызов TDLib (функции с пометкой «Can be called synchronously», например `getPhoneNumberInfoSync`).
     * Ошибка TDLib → `null`.
     */
    fun <T : TdApi.Object> execute(function: TdApi.Function<T>): T? {
        val result: Any? = runCatching { Client.execute(function) }
            .onFailure { Log.w(TAG, "execute ${function.javaClass.simpleName} failed", it) }
            .getOrNull()
        if (result is TdApi.Error) return null
        @Suppress("UNCHECKED_CAST")
        return result as T?
    }

    /** Вызывается в потоке TDLib. */
    private fun onUpdate(update: TdApi.Object) {
        if (config.logUpdates) Log.d(UPDATES_TAG, update.toString())
        if (update is TdApi.UpdateAuthorizationState &&
            update.authorizationState is TdApi.AuthorizationStateWaitTdlibParameters
        ) {
            sendTdlibParameters()
        }
        if (update is TdApi.UpdateAuthorizationState && update.authorizationState is TdApi.AuthorizationStateReady) {
            pendingKey?.let { encrypt(client, it) }
        }
        if (update is TdApi.UpdateAuthorizationState &&
            update.authorizationState is TdApi.AuthorizationStateClosed
        ) {
            // Новый клиент — до эмита Closed: подписчики, сбросив состояние, уже шлют запросы в него
            client = createClient()
        }
        if (!_updates.tryEmit(update)) Log.e(TAG, "Update buffer overflow, dropped ${update.javaClass.simpleName}")
    }

    private fun sendTdlibParameters() {
        if (!config.hasCredentials) {
            Log.e(TAG, "api_id / api_hash не заданы — сборка без GitHub Secrets (ADR-0003)")
            return
        }
        val stored = databaseKey.load()
        if (stored?.applied != true && File(config.databaseDirectory).list().isNullOrEmpty()) {
            // Новая база: сразу с ключом (SetDatabaseEncryptionKey до входа TDLib не принимает)
            openWithNewKey(client, stored?.key, wiped = false)
            return
        }
        // Сначала ключ, которым база вероятнее зашифрована; второй — на случай оборванной миграции
        val candidates = when {
            stored == null -> listOf(NO_KEY)
            stored.applied -> listOf(stored.key, NO_KEY)
            else -> listOf(NO_KEY, stored.key)
        }
        sendTdlibParameters(client, candidates, stored, wiped = false)
    }

    private fun sendTdlibParameters(client: Client, candidates: List<ByteArray>, stored: DatabaseKey.Stored?, wiped: Boolean) {
        val key = candidates.first()
        client.send(tdlibParameters(key)) { result ->
            when {
                result !is TdApi.Error -> onDatabaseOpened(client, key, stored)
                result.code == WRONG_KEY && candidates.size > 1 ->
                    sendTdlibParameters(client, candidates.drop(1), stored, wiped)
                result.code == WRONG_KEY && !wiped -> {
                    // Ключ Keystore потерян: базу не открыть ничем — начинаем с чистой, пользователь войдёт заново
                    Log.e(TAG, "Ключ базы не подходит, база удалена")
                    File(config.databaseDirectory).deleteRecursively()
                    databaseKey.clear()
                    openWithNewKey(client, null, wiped = true)
                }
                else -> Log.e(TAG, "setTdlibParameters failed: ${result.code} ${result.message}")
            }
        }
    }

    private fun onDatabaseOpened(client: Client, key: ByteArray, stored: DatabaseKey.Stored?) {
        if (key.isNotEmpty()) {
            if (stored?.applied == false) saveKey(key, applied = true)
            return
        }
        // База без шифрования: новая или со старой версии. Ключ сохраняем до смены — если процесс
        // умрёт посреди неё, при следующем запуске подойдёт один из двух кандидатов
        val newKey = stored?.key ?: databaseKey.generate()
        if (saveKey(newKey, applied = false)) encrypt(client, newKey)
    }

    private fun openWithNewKey(client: Client, key: ByteArray?, wiped: Boolean) {
        val newKey = key ?: databaseKey.generate()
        val stored = DatabaseKey.Stored(newKey, applied = false)
        // Не сохранить ключ — открываем без него, чтобы не остаться с базой, которую потом не открыть
        if (saveKey(newKey, applied = false)) {
            sendTdlibParameters(client, listOf(newKey), stored, wiped)
        } else {
            sendTdlibParameters(client, listOf(NO_KEY), null, wiped)
        }
    }

    private fun encrypt(client: Client, key: ByteArray) {
        client.send(TdApi.SetDatabaseEncryptionKey(key)) { result ->
            when {
                result !is TdApi.Error -> {
                    pendingKey = null
                    saveKey(key, applied = true)
                }
                // До входа TDLib ключ не меняет — повторим, когда авторизация завершится
                result.code == WRONG_KEY -> pendingKey = key
                else -> Log.e(TAG, "setDatabaseEncryptionKey failed: ${result.code} ${result.message}")
            }
        }
    }

    private fun saveKey(key: ByteArray, applied: Boolean): Boolean =
        runCatching { databaseKey.save(key, applied) }
            .onFailure { Log.e(TAG, "Не удалось сохранить ключ базы", it) }
            .isSuccess

    private fun tdlibParameters(key: ByteArray) = TdApi.SetTdlibParameters(
        config.useTestDc,
        config.databaseDirectory,
        config.filesDirectory,
        key,
        true,
        true,
        true,
        false,
        config.apiId,
        config.apiHash,
        Locale.getDefault().language,
        Build.MODEL,
        Build.VERSION.RELEASE,
        config.applicationVersion,
    )

    private companion object {
        const val TAG = "TdClient"
        const val UPDATES_TAG = "TdUpdates"
        const val UPDATE_BUFFER = 4096
        const val WRONG_KEY = 401
        val NO_KEY = ByteArray(0)
    }
}
