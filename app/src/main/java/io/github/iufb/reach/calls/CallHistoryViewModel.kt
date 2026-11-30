package io.github.iufb.reach.calls

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iufb.reach.contacts.ContactsRepository
import io.github.iufb.reach.core.td.TdClient
import io.github.iufb.reach.errors.UserErrors
import io.github.iufb.reach.ui.format.Dates
import io.github.iufb.reach.users.User
import io.github.iufb.reach.users.UsersRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import javax.inject.Inject

/** Один звонок из `searchCallMessages`. */
data class CallRecord(
    val chatId: Long,
    val messageId: Long,
    val userId: Long,
    val date: Int,
    val isOutgoing: Boolean,
    val isVideo: Boolean,
    val duration: Int,
    val declined: Boolean,
) {
    /** Входящий без разговора — красным, как в Telegram iOS. */
    val missed: Boolean get() = !isOutgoing && duration == 0
}

/**
 * Строка истории: подряд идущие звонки с одним человеком за один день — одной строкой, как в Telegram iOS
 * («Исходящий, Входящий»). Пропущенные не смешиваются с остальными. [calls] — от нового к старому.
 */
data class CallGroup(val calls: List<CallRecord>) {
    val latest: CallRecord get() = calls.first()
    val key: String get() = "${latest.chatId}:${latest.messageId}"
}

/** Вкладка «Звонки» (#408): история через `searchCallMessages`, «Все / Пропущенные», удаление. */
@HiltViewModel
class CallHistoryViewModel @Inject constructor(
    private val td: TdClient,
    private val userErrors: UserErrors,
    users: UsersRepository,
    private val contactsRepository: ContactsRepository,
) : ViewModel() {

    /** Контакты для «Начать новый звонок»; `null` — ещё грузятся. */
    val contacts: StateFlow<List<User>?> = contactsRepository.contacts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Подгрузить контакты, когда открыли выбор собеседника. */
    fun loadContacts() {
        viewModelScope.launch { runCatching { contactsRepository.load() }.onFailure { Log.w(TAG, "getContacts failed", it) } }
    }

    /** Собеседники строк: имя и аватар. */
    val users: StateFlow<Map<Long, User>> = users.users

    private class Page(val records: List<CallRecord> = emptyList(), val nextOffset: String = "", val loaded: Boolean = false) {
        val hasMore: Boolean get() = !loaded || nextOffset.isNotEmpty()
    }

    val onlyMissed = MutableStateFlow(false)

    private val pages = MutableStateFlow(mapOf(false to Page(), true to Page()))
    private var loading: Job? = null

    /** `null` — первая страница ещё грузится. */
    val groups: StateFlow<List<CallGroup>?> = combine(pages, onlyMissed) { all, missed ->
        all.getValue(missed).takeIf { it.loaded }?.records?.let(::group)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    init {
        viewModelScope.launch { td.updates.collect(::onUpdate) }
        viewModelScope.launch { onlyMissed.collect { if (!pages.value.getValue(it).loaded) loadMore() } }
    }

    /** Следующая страница текущего фильтра; конец списка или уже грузится — ничего. */
    fun loadMore() {
        val missed = onlyMissed.value
        val page = pages.value.getValue(missed)
        if (!page.hasMore || loading?.isActive == true) return
        loading = viewModelScope.launch {
            runCatching { td.send(TdApi.SearchCallMessages(page.nextOffset, PAGE_SIZE, missed)) }
                .onSuccess { found ->
                    val records = found.messages.mapNotNull { it.toRecord() }
                    update(missed) { current ->
                        val known = current.records.mapTo(HashSet()) { it.chatId to it.messageId }
                        Page(current.records + records.filter { (it.chatId to it.messageId) !in known }, found.nextOffset, loaded = true)
                    }
                }
                .onFailure {
                    Log.w(TAG, "searchCallMessages failed", it)
                    update(missed) { current -> Page(current.records, "", loaded = true) }
                    _errors.emit(userErrors.message(it))
                }
        }
    }

    /** Убрать строку из истории — все её звонки, только у себя. */
    fun delete(group: CallGroup) {
        val ids = group.calls.map { it.chatId to it.messageId }.toSet()
        remove(ids)
        viewModelScope.launch {
            group.calls.groupBy { it.chatId }.forEach { (chatId, calls) ->
                runCatching { td.send(TdApi.DeleteMessages(chatId, calls.map { it.messageId }.toLongArray(), false)) }
                    .onFailure {
                        Log.w(TAG, "deleteMessages failed", it)
                        _errors.emit(userErrors.message(it))
                    }
            }
        }
    }

    private fun onUpdate(update: TdApi.Object) {
        when (update) {
            is TdApi.UpdateNewMessage -> {
                val record = update.message.toRecord() ?: return
                // Новый звонок — сверху; в «Пропущенные» — только пропущенный
                listOf(false, true).forEach { missed ->
                    if (!missed || record.missed) {
                        update(missed) { page ->
                            if (!page.loaded || page.records.any { it.chatId == record.chatId && it.messageId == record.messageId }) page
                            else Page(listOf(record) + page.records, page.nextOffset, loaded = true)
                        }
                    }
                }
            }
            is TdApi.UpdateDeleteMessages -> if (update.isPermanent) remove(update.messageIds.mapTo(HashSet()) { update.chatId to it })
            is TdApi.UpdateMessageContent -> {
                // Звонок закончился: TDLib дописывает длительность в уже пришедшее сообщение
                val content = update.newContent as? TdApi.MessageCall ?: return
                listOf(false, true).forEach { missed ->
                    update(missed) { page ->
                        Page(
                            page.records.map {
                                if (it.chatId == update.chatId && it.messageId == update.messageId) it.copy(duration = content.duration, isVideo = content.isVideo, declined = content.discardReason is TdApi.CallDiscardReasonDeclined) else it
                            },
                            page.nextOffset,
                            page.loaded,
                        )
                    }
                }
            }
        }
    }

    private fun remove(ids: Set<Pair<Long, Long>>) {
        listOf(false, true).forEach { missed ->
            update(missed) { page -> Page(page.records.filter { (it.chatId to it.messageId) !in ids }, page.nextOffset, page.loaded) }
        }
    }

    private fun update(missed: Boolean, transform: (Page) -> Page) {
        pages.value = pages.value.toMutableMap().apply { put(missed, transform(getValue(missed))) }
    }

    private companion object {
        const val TAG = "CallHistoryViewModel"
        const val PAGE_SIZE = 50
    }
}

private fun TdApi.Message.toRecord(): CallRecord? {
    val call = content as? TdApi.MessageCall ?: return null
    // В личном чате id чата — id собеседника
    return CallRecord(chatId, id, chatId, date, isOutgoing, call.isVideo, call.duration, call.discardReason is TdApi.CallDiscardReasonDeclined)
}

/** Подряд идущие звонки с одним человеком за один день — в одну строку; пропущенные — отдельно. */
internal fun group(records: List<CallRecord>): List<CallGroup> {
    val result = ArrayList<CallGroup>()
    var current = ArrayList<CallRecord>()
    for (record in records.sortedByDescending { it.date }) {
        val head = current.firstOrNull()
        if (head != null && !(head.userId == record.userId && head.missed == record.missed && sameDay(head, record))) {
            result += CallGroup(current)
            current = ArrayList()
        }
        current += record
    }
    if (current.isNotEmpty()) result += CallGroup(current)
    return result
}

private fun sameDay(a: CallRecord, b: CallRecord): Boolean =
    Dates.at(a.date.toLong()).toLocalDate() == Dates.at(b.date.toLong()).toLocalDate()
