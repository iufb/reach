package io.github.iufb.reach.chat

import kotlinx.coroutines.flow.map
import android.util.Log
import io.github.iufb.reach.ai.AiSettings
import io.github.iufb.reach.ai.DraftEdit
import io.github.iufb.reach.ai.EditAction
import io.github.iufb.reach.ai.EditButtonMode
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

/** Применённая Правка: [original] вернёт ↶, пока в поле [applied]. */
data class EditUndo(val original: String, val applied: String)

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

    private val _undo = MutableStateFlow<EditUndo?>(null)

    /** Последняя применённая Правка: пока в поле её текст, на месте ✦ стоит ↶ (#585). */
    val undo: StateFlow<EditUndo?> = _undo.asStateFlow()

    /** Готовые результаты по действиям для одного исходного черновика (#585). */
    private var cacheDraft: String? = null
    private val cache = HashMap<EditAction, String>()

    private var editJob: Job? = null

    /**
     * Правка исходного черновика действием [action] (#585): уже полученный результат — сразу из кэша,
     * [another] — «Ещё вариант», новая генерация вместо кэша.
     */
    fun startEdit(action: EditAction, another: Boolean = false) {
        val draft = draftText()
        if (draft.isBlank()) return
        if (cacheDraft != draft) {
            cacheDraft = draft
            cache.clear()
        }
        editJob?.cancel()
        val cached = cache[action]
        if (cached != null && !another) {
            _proposal.value = EditProposal(action, draft, cached, running = false)
            return
        }
        if (onDevice.status.value != ModelStatus.Ready) {
            _proposal.value = null
            _modelNeed.value = ModelNeed.Nano
            return
        }
        _proposal.value = EditProposal(action, draft)
        editJob = scope.launch {
            try {
                draftEdit.run(action, draft, another).collect { text ->
                    _proposal.value = _proposal.value?.copy(text = DraftEdit.clean(text, draft))
                }
                val done = _proposal.value?.let { it.copy(running = false, failed = it.text.isBlank()) }
                _proposal.value = done
                if (done != null && !done.failed) cache[action] = done.text
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "edit failed: ${OnDeviceAi.describe(e)}", e)
                _proposal.value = _proposal.value?.copy(running = false, failed = true)
            }
        }
    }

    /** Свои запросы Правки (#581): применённые, последний первым. */
    val editRequests: StateFlow<List<String>> = settings.state.map { it.editRequests }
        .stateIn(scope, SharingStarted.Eagerly, settings.state.value.editRequests)

    /** Когда показывать ✦ (#585). */
    val editButton: StateFlow<EditButtonMode> = settings.state.map { it.editButton }
        .stateIn(scope, SharingStarted.Eagerly, settings.state.value.editButton)

    /** ↻ и «Повторить»: новый вариант того же действия. */
    fun anotherEdit() {
        _proposal.value?.let { startEdit(it.action, another = true) }
    }

    fun cancelEdit() {
        editJob?.cancel()
        _proposal.value = null
    }

    /** Пользователь сам изменил черновик: предпросмотр устарел, ↶ больше не нужна. */
    fun onDraftTyped() {
        cancelEdit()
        _undo.value = null
    }

    fun applyEdit() {
        val p = _proposal.value ?: return
        if (p.running || p.text.isBlank()) return
        _proposal.value = null
        setDraft(p.text)
        _undo.value = EditUndo(original = p.original, applied = p.text)
        // Свой запрос, результат которого применили, запоминаем — он встанет первым в ленте
        (p.action as? EditAction.Custom)?.let { settings.saveEditRequest(it.request) }
    }

    fun undoEdit() {
        val undo = _undo.value ?: return
        _undo.value = null
        setDraft(undo.original)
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

        /** Сколько было непрочитанных, когда плашку закрыли; по чатам, пока открыто приложение. */
        val dismissedAt = ConcurrentHashMap<Long, Int>()
    }
}

