package io.github.iufb.reach.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iufb.reach.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Где модель Gemini Nano сейчас (#563). */
sealed interface ModelStatus {
    /** Ещё не спросили AICore; кнопок пока нет. */
    data object Checking : ModelStatus

    /** Устройство не поддерживает Nano: AI-функций нет (ADR-0018). */
    data object Unsupported : ModelStatus

    /** Можно скачать; размер известен, только когда загрузка началась. */
    data object Downloadable : ModelStatus

    /** [total] — 0, пока AICore не сообщил размер. */
    data class Downloading(val done: Long, val total: Long) : ModelStatus

    /** Включено «Только по Wi-Fi», а сеть мобильная: начнём, когда появится Wi-Fi. */
    data object WaitingWifi : ModelStatus

    /** Загрузка не удалась; можно повторить. */
    data object Failed : ModelStatus

    data object Ready : ModelStatus
}

/** Устройство умеет Nano (известно точно). */
val ModelStatus.supported: Boolean get() = this !is ModelStatus.Checking && this !is ModelStatus.Unsupported

/**
 * Gemini Nano на устройстве через ML Kit Prompt API (ADR-0018): статус, скачивание, генерация. Один на
 * приложение — им пользуются Пересказ, Правка и настройки. Скачивание идёт через AICore, он может
 * держать его в очереди и молчать, поэтому статус ещё и опрашиваем (#560).
 */
@Singleton
class OnDeviceAi @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val settings: AiSettings,
) {
    private val model: GenerativeModel by lazy { Generation.getClient() }

    private val _status = MutableStateFlow<ModelStatus>(ModelStatus.Checking)
    val status: StateFlow<ModelStatus> = _status.asStateFlow()

    private var download: Job? = null
    private var watcher: Job? = null
    private var tokenLimit: Int? = null

    init {
        scope.launch { refresh() }
        watchNetwork()
    }

    /** Спросить AICore заново (экран настроек, возврат в приложение). */
    fun refresh() {
        scope.launch { check() }
    }

    private suspend fun check() {
        val status = try {
            model.checkStatus()
        } catch (e: Throwable) {
            Log.w(TAG, "checkStatus failed", e)
            FeatureStatus.UNAVAILABLE
        }
        val current = _status.value
        _status.value = when (status) {
            FeatureStatus.AVAILABLE -> ModelStatus.Ready
            FeatureStatus.DOWNLOADING -> current as? ModelStatus.Downloading ?: ModelStatus.Downloading(0, 0)
            FeatureStatus.DOWNLOADABLE -> when (current) {
                // Свои состояния не затираем: AICore про них не знает
                is ModelStatus.Downloading, ModelStatus.WaitingWifi, ModelStatus.Failed -> current
                else -> ModelStatus.Downloadable
            }
            else -> ModelStatus.Unsupported
        }
        if (_status.value is ModelStatus.Downloading) watchStatus()
    }

    /** Начать скачивание (кнопка в шторке или настройках). Учитывает «Только по Wi-Fi». */
    fun download() {
        if (download?.isActive == true) return
        if (settings.state.value.wifiOnly && isMetered()) {
            _status.value = ModelStatus.WaitingWifi
            return
        }
        _status.value = ModelStatus.Downloading(0, 0)
        watchStatus()
        download = scope.launch {
            var total = 0L
            try {
                model.download().collect { event ->
                    when (event) {
                        is DownloadStatus.DownloadStarted -> {
                            total = event.bytesToDownload
                            _status.value = ModelStatus.Downloading(0, total)
                        }
                        is DownloadStatus.DownloadProgress ->
                            _status.value = ModelStatus.Downloading(event.totalBytesDownloaded, total)
                        is DownloadStatus.DownloadFailed -> {
                            Log.w(TAG, "download failed: ${describe(event.e)}")
                            _status.value = ModelStatus.Failed
                        }
                        is DownloadStatus.DownloadCompleted -> check()
                        else -> Unit
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "download failed", e)
                _status.value = ModelStatus.Failed
            }
        }
    }

    /** Пока качается, раз в [POLL_MS] спрашиваем статус: AICore может не присылать событий. */
    private fun watchStatus() {
        if (watcher?.isActive == true) return
        watcher = scope.launch {
            while (true) {
                delay(POLL_MS)
                val status = runCatching { model.checkStatus() }.getOrNull() ?: continue
                if (status == FeatureStatus.AVAILABLE) {
                    _status.value = ModelStatus.Ready
                    break
                }
                if (_status.value !is ModelStatus.Downloading) break
            }
        }
    }

    /** «Только по Wi-Fi»: ждём безлимитную сеть и тогда начинаем сами. */
    private fun watchNetwork() {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val unmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    if (unmetered && _status.value == ModelStatus.WaitingWifi) download()
                }
            })
        }.onFailure { Log.w(TAG, "network callback failed", it) }
    }

    /** Настройки: «Только по Wi-Fi» выключили, пока ждали Wi-Fi, — начинаем сразу. */
    fun onWifiOnlyChanged() {
        if (_status.value == ModelStatus.WaitingWifi) download()
    }

    private fun isMetered(): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: false

    /** Ответ модели по мере генерации: каждый элемент — весь текст на этот момент. */
    fun generate(prompt: String, maxOutputTokens: Int = MAX_OUTPUT_TOKENS, temperature: Float = TEMPERATURE): Flow<String> = flow {
        val request = generateContentRequest(TextPart(prompt)) {
            this.temperature = temperature
            topK = 16
            this.maxOutputTokens = maxOutputTokens
        }
        val text = StringBuilder()
        model.generateContentStream(request).collect { chunk ->
            text.append(chunk.candidates.firstOrNull()?.text.orEmpty())
            emit(text.toString())
        }
    }

    /** Сколько токенов займёт [text]; `null` — модель не ответила. */
    suspend fun countTokens(text: String): Int? =
        runCatching { model.countTokens(generateContentRequest(TextPart(text)) {}).totalTokens }
            .onFailure { Log.w(TAG, "countTokens failed", it) }
            .getOrNull()

    /** Лимит входа модели (документация: около 4000). */
    suspend fun tokenLimit(): Int = tokenLimit
        ?: (runCatching { model.getTokenLimit() }.getOrNull() ?: DEFAULT_TOKEN_LIMIT).also { tokenLimit = it }

    companion object {
        private const val TAG = "OnDeviceAi"
        private const val POLL_MS = 5_000L
        const val MAX_OUTPUT_TOKENS = 512

        /** Обычная температура: ответы ближе к тексту и стабильнее. */
        const val TEMPERATURE = 0.2f
        private const val DEFAULT_TOKEN_LIMIT = 4000

        fun describe(e: Throwable): String = when (e) {
            is GenAiException -> "GenAiException ${e.errorCode}: ${e.message}"
            else -> "${e::class.java.simpleName}: ${e.message}"
        }
    }
}
