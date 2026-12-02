package io.github.iufb.reach.ailab

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iufb.reach.core.td.TdClient
import io.github.iufb.reach.navigation.AiLabRoute
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import javax.inject.Inject

/** Задача лаборатории: что просим у модели. Готовые API ML Kit русский не знают, поэтому всё — промптами. */
enum class AiTask(val title: String, val instruction: String) {
    Retell(
        "Пересказ",
        "Ниже переписка из чата, каждая строка — «Имя: сообщение». Перескажи её по-русски в 3–5 коротких " +
            "тезисах: о чём говорили, что решили, какие вопросы остались открытыми. Пиши только то, что есть " +
            "в переписке, ничего не выдумывай. Ответь только списком тезисов.",
    ),
    Proofread(
        "Исправить",
        "Исправь орфографические, пунктуационные и грамматические ошибки в тексте ниже. Сохрани смысл, " +
            "стиль и язык. Ответь только исправленным текстом.",
    ),
    Friendlier(
        "Дружелюбнее",
        "Перепиши текст ниже дружелюбнее и теплее, на том же языке и с тем же смыслом. " +
            "Ответь только переписанным текстом.",
    ),
    Shorter(
        "Короче",
        "Сократи текст ниже примерно вдвое, на том же языке, сохранив главное. Ответь только сокращённым текстом.",
    ),
    Custom("Свой промпт", ""),
}

/** Состояние модели на устройстве. */
sealed interface ModelState {
    data object Checking : ModelState
    data object Unavailable : ModelState
    data object Downloadable : ModelState
    /** [total] — 0, если размер ещё неизвестен. */
    data class Downloading(val downloaded: Long, val total: Long) : ModelState
    data object Available : ModelState
}

/** Итог одного прогона. */
data class AiRun(
    val text: String = "",
    val running: Boolean = false,
    /** Время до первого куска ответа и до конца, мс; `null` — ещё нет. */
    val firstChunkMs: Long? = null,
    val totalMs: Long? = null,
    val promptTokens: Int? = null,
    val error: String? = null,
)

data class AiLabState(
    val model: ModelState = ModelState.Checking,
    val modelName: String? = null,
    val tokenLimit: Int? = null,
    /** Ошибка проверки статуса или скачивания. */
    val modelError: String? = null,
    val loadingInput: Boolean = false,
    val input: String = "",
    val inputMessages: Int = 0,
    val inputTokens: Int? = null,
    val customPrompt: String = "",
    val runs: Map<AiTask, AiRun> = emptyMap(),
)

/**
 * «AI-лаборатория» (#558, только debug): гоняет Gemini Nano через ML Kit Prompt API на тексте из чата,
 * чтобы понять, справляется ли модель с русским (ADR-0018). Всё считается на устройстве.
 */
@HiltViewModel
class AiLabViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val td: TdClient,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<AiLabRoute>()
    private val model: GenerativeModel = Generation.getClient()

    private val _state = MutableStateFlow(AiLabState())
    val state: StateFlow<AiLabState> = _state.asStateFlow()

    private var download: Job? = null

    init {
        viewModelScope.launch { refreshModel() }
        if (route.chatId != 0L && route.messageId != 0L) viewModelScope.launch { loadChat(route.chatId, route.messageId) }
    }

    fun onInputChange(text: String) = _state.update { it.copy(input = text, inputTokens = null) }

    fun onCustomPromptChange(text: String) = _state.update { it.copy(customPrompt = text) }

    fun refresh() {
        viewModelScope.launch { refreshModel() }
    }

    private suspend fun refreshModel() {
        _state.update { it.copy(model = ModelState.Checking, modelError = null) }
        try {
            val status = model.checkStatus()
            val state = when (status) {
                FeatureStatus.AVAILABLE -> ModelState.Available
                FeatureStatus.DOWNLOADABLE -> ModelState.Downloadable
                FeatureStatus.DOWNLOADING -> ModelState.Downloading(0, 0)
                else -> ModelState.Unavailable
            }
            _state.update { it.copy(model = state) }
            if (state == ModelState.Available) {
                val name = runCatching { model.getBaseModelName() }.getOrNull()
                val limit = runCatching { model.getTokenLimit() }.getOrNull()
                _state.update { it.copy(modelName = name, tokenLimit = limit) }
                countInputTokens()
            }
        } catch (e: Throwable) {
            Log.w(TAG, "checkStatus failed", e)
            _state.update { it.copy(model = ModelState.Unavailable, modelError = describe(e)) }
        }
    }

    fun download() {
        if (download?.isActive == true) return
        download = viewModelScope.launch {
            var total = 0L
            try {
                model.download().collect { status ->
                    when (status) {
                        is DownloadStatus.DownloadStarted -> {
                            total = status.bytesToDownload
                            _state.update { it.copy(model = ModelState.Downloading(0, total), modelError = null) }
                        }
                        is DownloadStatus.DownloadProgress ->
                            _state.update { it.copy(model = ModelState.Downloading(status.totalBytesDownloaded, total)) }
                        is DownloadStatus.DownloadFailed ->
                            _state.update { it.copy(model = ModelState.Downloadable, modelError = describe(status.e)) }
                        is DownloadStatus.DownloadCompleted -> refreshModel()
                        else -> Unit
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "download failed", e)
                _state.update { it.copy(model = ModelState.Downloadable, modelError = describe(e)) }
            }
        }
    }

    fun countInputTokens() {
        val input = _state.value.input
        if (input.isBlank()) return
        viewModelScope.launch {
            val tokens = runCatching { model.countTokens(generateContentRequest(TextPart(input)) {}).totalTokens }
                .onFailure { Log.w(TAG, "countTokens failed", it) }
                .getOrNull()
            _state.update { if (it.input == input) it.copy(inputTokens = tokens) else it }
        }
    }

    fun run(task: AiTask) {
        val state = _state.value
        if (state.runs[task]?.running == true) return
        val prompt = promptFor(task, state.input, state.customPrompt)
        if (prompt.isBlank()) return
        _state.update { it.copy(runs = it.runs + (task to AiRun(running = true))) }
        viewModelScope.launch {
            val request = generateContentRequest(TextPart(prompt)) {
                temperature = 0.2f
                topK = 16
                maxOutputTokens = MAX_OUTPUT_TOKENS
            }
            val tokens = runCatching { model.countTokens(request).totalTokens }.getOrNull()
            val started = SystemClock.elapsedRealtime()
            var firstChunk: Long? = null
            val text = StringBuilder()
            try {
                model.generateContentStream(request).collect { chunk ->
                    if (firstChunk == null) firstChunk = SystemClock.elapsedRealtime() - started
                    text.append(chunk.candidates.firstOrNull()?.text.orEmpty())
                    update(task) { it.copy(text = text.toString(), firstChunkMs = firstChunk, promptTokens = tokens) }
                }
                update(task) {
                    it.copy(running = false, totalMs = SystemClock.elapsedRealtime() - started, promptTokens = tokens)
                }
            } catch (e: Throwable) {
                Log.w(TAG, "generate ${task.name} failed", e)
                update(task) {
                    it.copy(
                        running = false,
                        totalMs = SystemClock.elapsedRealtime() - started,
                        promptTokens = tokens,
                        error = describe(e),
                    )
                }
            }
        }
    }

    private fun update(task: AiTask, block: (AiRun) -> AiRun) =
        _state.update { it.copy(runs = it.runs + (task to block(it.runs[task] ?: AiRun()))) }

    /** До [MESSAGES] текстовых сообщений чата, заканчивая [messageId], строками «Имя: текст». */
    private suspend fun loadChat(chatId: Long, messageId: Long) {
        _state.update { it.copy(loadingInput = true) }
        try {
            val chat = td.send(TdApi.GetChat(chatId))
            val collected = LinkedHashMap<Long, TdApi.Message>()
            runCatching { td.send(TdApi.GetMessage(chatId, messageId)) }.getOrNull()?.let { collected[it.id] = it }
            var from = messageId
            var pages = 0
            while (pages++ < MAX_PAGES && collected.values.count { textOf(it.content) != null } < MESSAGES) {
                val page = td.send(TdApi.GetChatHistory(chatId, from, 0, PAGE, false)).messages
                page.filter { it.id <= messageId }.forEach { collected[it.id] = it }
                // Дошли до начала истории или TDLib не дал ничего старее
                val oldest = page.minOfOrNull { it.id } ?: break
                if (oldest >= from) break
                from = oldest
            }
            val names = HashMap<String, String>()
            val lines = collected.values
                .sortedBy { it.id }
                .mapNotNull { m -> textOf(m.content)?.let { m to it } }
                .takeLast(MESSAGES)
                .map { (m, text) -> "${senderName(m.senderId, chat, names)}: ${text.replace('\n', ' ').trim()}" }
            _state.update { it.copy(input = lines.joinToString("\n"), inputMessages = lines.size, inputTokens = null) }
            if (_state.value.model == ModelState.Available) countInputTokens()
        } catch (e: Throwable) {
            Log.w(TAG, "load chat failed", e)
            _state.update { it.copy(modelError = "История не загрузилась: ${describe(e)}") }
        } finally {
            _state.update { it.copy(loadingInput = false) }
        }
    }

    private suspend fun senderName(sender: TdApi.MessageSender, chat: TdApi.Chat, cache: MutableMap<String, String>): String {
        val key = when (sender) {
            is TdApi.MessageSenderUser -> "u${sender.userId}"
            is TdApi.MessageSenderChat -> "c${sender.chatId}"
            else -> "?"
        }
        cache[key]?.let { return it }
        val name = when (sender) {
            is TdApi.MessageSenderUser -> runCatching { td.send(TdApi.GetUser(sender.userId)) }.getOrNull()
                ?.let { listOf(it.firstName, it.lastName).filter(String::isNotBlank).joinToString(" ") }
                ?.ifBlank { null }
            is TdApi.MessageSenderChat -> if (sender.chatId == chat.id) {
                chat.title
            } else {
                runCatching { td.send(TdApi.GetChat(sender.chatId)).title }.getOrNull()
            }
            else -> null
        } ?: chat.title
        cache[key] = name
        return name
    }

    override fun onCleared() {
        model.close()
    }

    companion object {
        private const val TAG = "AiLab"
        /** Сколько текстовых сообщений берём из чата (#558). */
        const val MESSAGES = 50
        private const val PAGE = 50
        private const val MAX_PAGES = 6
        private const val MAX_OUTPUT_TOKENS = 512

        fun promptFor(task: AiTask, input: String, customPrompt: String): String = when (task) {
            AiTask.Custom -> listOf(customPrompt.trim(), input.trim()).filter(String::isNotEmpty).joinToString("\n\n")
            else -> if (input.isBlank()) "" else "${task.instruction}\n\n${input.trim()}"
        }

        /** Текст сообщения или подпись к медиа; `null` — текста нет (стикер, голосовое и т. п.). */
        fun textOf(content: TdApi.MessageContent): String? = when (val c = content) {
            is TdApi.MessageText -> c.text.text
            is TdApi.MessagePhoto -> c.caption.text
            is TdApi.MessageVideo -> c.caption.text
            is TdApi.MessageDocument -> c.caption.text
            is TdApi.MessageAnimation -> c.caption.text
            is TdApi.MessageAudio -> c.caption.text
            is TdApi.MessageVoiceNote -> c.caption.text
            else -> null
        }?.takeIf { it.isNotBlank() }

        fun describe(e: Throwable): String = when (e) {
            is GenAiException -> "GenAiException ${e.errorCode}: ${e.message}"
            else -> "${e::class.java.simpleName}: ${e.message}"
        }
    }
}
