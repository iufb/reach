package io.github.iufb.reach.chat

import kotlinx.coroutines.flow.map
import android.util.Log
import io.github.iufb.reach.ai.AiSettings
import io.github.iufb.reach.ai.DraftEdit
import io.github.iufb.reach.ai.EditAction
import io.github.iufb.reach.ai.ModelStatus
import io.github.iufb.reach.ai.OnDeviceAi
import io.github.iufb.reach.ai.Retell
import io.github.iufb.reach.ai.RetellController
import io.github.iufb.reach.ai.Transcriber
import io.github.iufb.reach.ai.Transcript
import io.github.iufb.reach.ai.supported
import io.github.iufb.reach.chats.Chat
import io.github.iufb.reach.chats.MessageBody
import io.github.iufb.reach.files.FilesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** Предложенная Правка черновика (#566). */
data class EditProposal(
    val action: EditAction,
    val original: String,
    val text: String = "",
    val running: Boolean = true,
    val failed: Boolean = false,
)

/** Какую шторку скачивания модели показать. */
enum class ModelNeed { Nano, Speech }

/**
 * AI-функции экрана чата (эпик #562): Пересказ, Правка, Расшифровка. Всё на устройстве (ADR-0018);
 * живёт в scope [ChatViewModel], чтобы не раздувать её.
 */
class ChatAi(
    private val scope: CoroutineScope,
    private val chatId: Long,
    /** Открыт весь чат, а не тред или топик: только там предлагаем Пересказ. */
    private val wholeChat: Boolean,
    chat: StateFlow<Chat?>,
    private val history: StateFlow<ChatHistory.State>,
    private val visibleIds: StateFlow<List<Long>>,
    private val draftText: () -> String,
    private val setDraft: (String) -> Unit,
    private val markRead: suspend () -> Unit,
    val onDevice: OnDeviceAi,
    private val settings: AiSettings,
    retell: Retell,
    private val draftEdit: DraftEdit,
    val transcriber: Transcriber,
    private val files: FilesRepository,
) {
    val retellController = RetellController(scope, retell, onDevice, settings)

    private val _modelNeed = MutableStateFlow<ModelNeed?>(null)

    /** Шторка скачивания модели для функции, нажатой без готовой модели. */
    val modelNeed: StateFlow<ModelNeed?> = _modelNeed.asStateFlow()

    // ---- Пересказ (#564)

    /** Плашка «Пересказать N»: число непрочитанных или `null` — плашки нет. */
    val retellOffer: StateFlow<Int?> = run {
        var offered = false
        combine(chat, settings.state, onDevice.status) { chat, prefs, status ->
            val unread = chat?.unreadCount ?: 0
            if (unread == 0) {
                offered = false
                dismissedAt.remove(chatId)
            }
            val dismissed = dismissedAt[chatId]
            when {
                !wholeChat || !prefs.retellOn || !status.supported || unread == 0 -> null
                dismissed != null && unread < dismissed + Retell.THRESHOLD -> null
                else -> {
                    if (unread >= Retell.THRESHOLD) offered = true
                    if (offered) unread else null
                }
            }
        }.stateIn(scope, SharingStarted.Eagerly, null)
    }

    fun dismissRetellOffer() {
        dismissedAt[chatId] = retellOffer.value ?: return
        // Плашка пересчитается со следующим апдейтом чата; до него прячем её сразу
        _hiddenOffer.value = true
    }

    private val _hiddenOffer = MutableStateFlow(false)

    /** С учётом только что закрытой плашки. */
    val visibleRetellOffer: StateFlow<Int?> = combine(retellOffer, _hiddenOffer) { offer, hidden ->
        if (hidden && offer != null && dismissedAt[chatId]?.let { offer < it + Retell.THRESHOLD } == true) null else offer
    }.stateIn(scope, SharingStarted.Eagerly, null)

    fun startRetell() = retellController.start(chatId)

    fun markAllRead() {
        scope.launch { runCatching { markRead() }.onFailure { Log.w(TAG, "mark read failed", it) } }
    }

    // ---- Правка (#566)

    /** ✦ в поле ввода и пункты в меню «Отправить». */
    val canEdit: StateFlow<Boolean> = combine(settings.state, onDevice.status) { prefs, status -> prefs.editOn && status.supported }
        .stateIn(scope, SharingStarted.Eagerly, false)

    private val _proposal = MutableStateFlow<EditProposal?>(null)
    val proposal: StateFlow<EditProposal?> = _proposal.asStateFlow()

    private val _undo = MutableStateFlow<String?>(null)

    /** Черновик до последней Правки, пока висит тост «Вернуть». */
    val undo: StateFlow<String?> = _undo.asStateFlow()

    private var editJob: Job? = null
    private var undoJob: Job? = null

    fun startEdit(action: EditAction) {
        val draft = draftText()
        if (draft.isBlank()) return
        if (onDevice.status.value != ModelStatus.Ready) {
            _modelNeed.value = ModelNeed.Nano
            return
        }
        editJob?.cancel()
        _proposal.value = EditProposal(action, draft)
        editJob = scope.launch {
            try {
                draftEdit.run(action, draft).collect { text ->
                    _proposal.value = _proposal.value?.copy(text = DraftEdit.clean(text, draft))
                }
                _proposal.value = _proposal.value?.let { it.copy(running = false, failed = it.text.isBlank()) }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "edit failed: ${OnDeviceAi.describe(e)}", e)
                _proposal.value = _proposal.value?.copy(running = false, failed = true)
            }
        }
    }

    /** Сохранённые свои запросы Правки (#581). */
    val editRequests: StateFlow<List<String>> = settings.state.map { it.editRequests }
        .stateIn(scope, SharingStarted.Eagerly, settings.state.value.editRequests)

    fun saveEditRequest(request: String) = settings.saveEditRequest(request)

    fun retryEdit() {
        _proposal.value?.let { startEdit(it.action) }
    }

    fun cancelEdit() {
        editJob?.cancel()
        _proposal.value = null
    }

    fun applyEdit() {
        val p = _proposal.value ?: return
        if (p.running || p.text.isBlank()) return
        _proposal.value = null
        setDraft(p.text)
        _undo.value = p.original
        undoJob?.cancel()
        undoJob = scope.launch {
            delay(UNDO_MS)
            _undo.value = null
        }
    }

    fun undoEdit() {
        val original = _undo.value ?: return
        _undo.value = null
        setDraft(original)
    }

    // ---- Расшифровка (#568)

    val canTranscribe: StateFlow<Boolean> = combine(settings.state, transcriber.status) { prefs, status ->
        prefs.transcribeOn && status.supported
    }.stateIn(scope, SharingStarted.Eagerly, false)

    val transcripts: StateFlow<Map<Int, Transcript>> = transcriber.transcripts

    /** «→А» или пункт меню: расшифровать, а если уже готово — свернуть или раскрыть. */
    fun transcribe(message: Message, fromUser: Boolean = true) {
        val (file, video) = when (val body = message.content) {
            is MessageBody.Voice -> body.voice.file to false
            is MessageBody.VideoNote -> body.note.file to true
            else -> return
        }
        val existing = transcriber.transcripts.value[file.id]
        if (existing != null && !existing.failed && !existing.running) {
            if (fromUser) transcriber.toggle(file.id)
            return
        }
        if (transcriber.status.value != ModelStatus.Ready) {
            if (fromUser) _modelNeed.value = ModelNeed.Speech
            return
        }
        transcriber.transcribe(file.id, video) { files.awaitDownloaded(file.id) }
    }

    fun closeModelSheet() {
        _modelNeed.value = null
        retellController.closeModelSheet()
    }

    fun download(need: ModelNeed) = when (need) {
        ModelNeed.Nano -> onDevice.download()
        ModelNeed.Speech -> transcriber.download()
    }

    init {
        // «Расшифровывать голосовые сразу»: всё, что на экране и ещё не расшифровано (#568)
        scope.launch {
            combine(settings.state, transcriber.status, visibleIds, history) { prefs, status, ids, state ->
                if (!prefs.autoTranscribeOn || status != ModelStatus.Ready) return@combine emptyList<Message>()
                val visible = ids.toHashSet()
                state.messages.filter { it.id in visible && (it.content is MessageBody.Voice || it.content is MessageBody.VideoNote) }
            }.collect { messages -> messages.forEach { transcribe(it, fromUser = false) } }
        }
        // Пересказ просит модель: шторка скачивания общая
        scope.launch {
            retellController.needModel.collect { need ->
                if (need) {
                    _modelNeed.value = ModelNeed.Nano
                } else if (_modelNeed.value == ModelNeed.Nano) {
                    // Модель скачалась и Пересказ начался — шторка скачивания больше не нужна
                    _modelNeed.value = null
                }
            }
        }
    }

    /** Статус модели для открытой шторки скачивания. */
    fun status(need: ModelNeed): StateFlow<ModelStatus> = when (need) {
        ModelNeed.Nano -> onDevice.status
        ModelNeed.Speech -> transcriber.status
    }

    private companion object {
        const val TAG = "ChatAi"
        const val UNDO_MS = 5_000L

        /** Сколько было непрочитанных, когда плашку закрыли; по чатам, пока открыто приложение. */
        val dismissedAt = ConcurrentHashMap<Long, Int>()
    }
}

