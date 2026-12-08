package io.github.iufb.reach.chat

import android.util.Log
import io.github.iufb.reach.core.td.TdClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

/**
 * Поиск по сообщениям чата (#589), как в Telegram iOS: строка вместо шапки, найденное подсвечено в
 * ленте, внизу «N из M» и стрелки. Результаты — сначала новые: стрелка «вверх» ведёт к более старым.
 *
 * Переход к результату — [onJump]: лента открывается вокруг сообщения, как по тапу на ответ.
 */
internal class ChatSearch(
    private val td: TdClient,
    private val chatId: Long,
    private val scope: ChatScope,
    private val coroutines: CoroutineScope,
    private val onJump: (messageId: Long) -> Unit,
) {
    private val _state = MutableStateFlow(ChatSearchState())
    val state: StateFlow<ChatSearchState> = _state.asStateFlow()

    private var job: Job? = null
    /** Откуда грузить следующую страницу; 0 — больше нет. */
    private var nextFrom = 0L

    fun open() {
        if (!_state.value.active) _state.value = ChatSearchState(active = true)
    }

    fun close() {
        job?.cancel()
        nextFrom = 0
        _state.value = ChatSearchState()
    }

    fun setQuery(query: String) {
        if (query == _state.value.query) return
        job?.cancel()
        nextFrom = 0
        _state.update { ChatSearchState(active = true, query = query, loading = query.isNotBlank(), asList = it.asList) }
        if (query.isBlank()) return
        job = coroutines.launch {
            delay(DEBOUNCE_MS)
            val found = load(query, from = 0)
            val results = found?.messages.orEmpty().map { it.toModel() }
            nextFrom = found?.nextFromMessageId ?: 0
            _state.update {
                it.copy(results = results, total = maxOf(found?.totalCount ?: 0, results.size), index = if (results.isEmpty()) -1 else 0, loading = false)
            }
            // Сразу к самому новому совпадению, если смотрим ленту
            if (!_state.value.asList) results.firstOrNull()?.let { onJump(it.id) }
        }
    }

    /** Стрелка «вверх»: к более старому совпадению, догружая страницу, если дошли до конца. */
    fun older() {
        val s = _state.value
        if (s.index + 1 < s.results.size) select(s.index + 1) else loadMore { select(s.index + 1) }
    }

    /** Следующая страница более старых совпадений; [then] — после того, как она пришла. */
    fun loadMore(then: () -> Unit = {}) {
        val s = _state.value
        if (nextFrom == 0L || job?.isActive == true) return
        job = coroutines.launch {
            val found = load(s.query, from = nextFrom) ?: return@launch
            nextFrom = found.nextFromMessageId
            val known = _state.value.results.mapTo(HashSet()) { it.id }
            val more = found.messages.map { it.toModel() }.filter { it.id !in known }
            if (more.isEmpty()) {
                nextFrom = 0
                return@launch
            }
            _state.update { it.copy(results = it.results + more) }
            then()
        }
    }

    /** Стрелка «вниз»: к более новому совпадению. */
    fun newer() {
        val s = _state.value
        if (s.index > 0) select(s.index - 1)
    }

    /** Результат из списка или по стрелке: лента — к нему. */
    fun select(index: Int) {
        val message = _state.value.results.getOrNull(index) ?: return
        _state.update { it.copy(index = index, asList = false) }
        onJump(message.id)
    }

    fun showList(asList: Boolean) {
        _state.update { it.copy(asList = asList) }
    }

    private suspend fun load(query: String, from: Long): TdApi.FoundChatMessages? = runCatching {
        td.send(TdApi.SearchChatMessages(chatId, scope.toTd(), query, null, from, 0, PAGE, null))
    }.onFailure { Log.w(TAG, "search failed", it) }.getOrNull()

    private companion object {
        const val TAG = "ChatSearch"
        const val PAGE = 50
        const val DEBOUNCE_MS = 300L
    }
}

/**
 * Состояние поиска по чату. [results] — сначала новые; [index] — выбранный, `-1` — ничего.
 * [total] — сколько всего нашёл сервер (может быть больше загруженного).
 */
data class ChatSearchState(
    val active: Boolean = false,
    val query: String = "",
    val results: List<Message> = emptyList(),
    val total: Int = 0,
    val index: Int = -1,
    val loading: Boolean = false,
    val asList: Boolean = false,
) {
    /** Номер выбранного для «N из M»: самый новый — 1. */
    val position: Int get() = index + 1
    val canOlder: Boolean get() = index >= 0 && index + 1 < total
    val canNewer: Boolean get() = index > 0
    /** Подсветка в ленте: только когда есть что подсвечивать. */
    val highlight: String? get() = query.trim().takeIf { active && it.isNotEmpty() }
}
