package io.github.iufb.reach.ai

import android.util.Log
import io.github.iufb.reach.core.td.TdClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.drinkless.tdlib.TdApi
import javax.inject.Inject

/** Ход и итог Пересказа (#564). */
data class RetellState(
    val chatId: Long,
    /** На каком языке тезисы; переключается в шторке. */
    val language: AiLanguage = AiLanguage.default(),
    /** Непрочитанных сообщений с текстом всего и сколько из них попало в пересказ. */
    val total: Int = 0,
    val used: Int = 0,
    /** Unix-время первого пересказанного сообщения. */
    val since: Int = 0,
    /** Первое непрочитанное: «К первому непрочитанному». */
    val firstUnreadId: Long = 0,
    /** Последнее сообщение чата: «Отметить всё прочитанным». */
    val lastMessageId: Long = 0,
    /** Тезисы по мере генерации. */
    val points: List<String> = emptyList(),
    val running: Boolean = true,
    val failed: Boolean = false,
)

/**
 * Пересказ непрочитанного чата на устройстве (#564, ADR-0018): берёт непрочитанные сообщения из TDLib,
 * укладывает последние в лимит модели и просит тезисы на выбранном языке.
 */
class Retell @Inject constructor(
    private val td: TdClient,
    private val ai: OnDeviceAi,
) {
    fun run(chatId: Long, language: AiLanguage): Flow<RetellState> = flow {
        var state = RetellState(chatId, language)
        emit(state)
        try {
            val chat = td.send(TdApi.GetChat(chatId))
            val unread = loadUnread(chat)
            if (unread.isEmpty()) {
                emit(state.copy(running = false, failed = true))
                return@flow
            }
            val names = HashMap<String, String>()
            val lines = unread.map { m -> m to "${ChatText.senderName(td, m.senderId, chat, names)}: ${ChatText.oneLine(ChatText.textOf(m.content)!!)}" }
            val instruction = instruction(chat.title, language)
            val budget = ai.tokenLimit() - OnDeviceAi.MAX_OUTPUT_TOKENS - (ai.countTokens(instruction) ?: 200) - MARGIN
            val fitted = fit(lines.map { it.second }, budget)
            val used = lines.takeLast(fitted)
            state = state.copy(
                total = lines.size,
                used = used.size,
                since = used.first().first.date,
                firstUnreadId = unread.first().id,
                lastMessageId = chat.lastMessage?.id ?: unread.last().id,
            )
            emit(state)
            val prompt = instruction + "\n\n" + used.joinToString("\n") { it.second }
            ai.generate(prompt).collect { text ->
                state = state.copy(points = points(text))
                emit(state)
            }
            emit(state.copy(running = false, failed = state.points.isEmpty()))
        } catch (e: Throwable) {
            Log.w(TAG, "retell $chatId failed: ${OnDeviceAi.describe(e)}", e)
            emit(state.copy(running = false, failed = true))
        }
    }

    /** Сообщения с текстом новее последнего прочитанного, от старых к новым; не больше [MAX_MESSAGES]. */
    private suspend fun loadUnread(chat: TdApi.Chat): List<TdApi.Message> {
        val lastRead = chat.lastReadInboxMessageId
        val collected = LinkedHashMap<Long, TdApi.Message>()
        var from = 0L
        var pages = 0
        while (pages++ < MAX_PAGES && collected.size < MAX_MESSAGES) {
            val page = td.send(TdApi.GetChatHistory(chat.id, from, 0, PAGE, false)).messages
            if (page.isEmpty()) break
            page.filter { it.id > lastRead }.forEach { collected[it.id] = it }
            val oldest = page.minOf { it.id }
            if (oldest <= lastRead || (from != 0L && oldest >= from)) break
            from = oldest
        }
        return collected.values.sortedBy { it.id }.filter { ChatText.textOf(it.content) != null }.takeLast(MAX_MESSAGES)
    }

    /** Сколько последних строк влезает в [budget] токенов: бинарный поиск по ответам модели. */
    private suspend fun fit(lines: List<String>, budget: Int): Int {
        suspend fun fits(k: Int): Boolean {
            val text = lines.takeLast(k).joinToString("\n")
            val tokens = ai.countTokens(text) ?: (text.length / CHARS_PER_TOKEN)
            return tokens <= budget
        }
        if (fits(lines.size)) return lines.size
        var lo = 1
        var hi = lines.size - 1
        var best = 1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (fits(mid)) {
                best = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return best
    }

    companion object {
        private const val TAG = "Retell"
        private const val PAGE = 100
        private const val MAX_PAGES = 6
        private const val MAX_MESSAGES = 500
        private const val MARGIN = 64
        private const val CHARS_PER_TOKEN = 3

        /** Порог непрочитанных, с которого предлагаем Пересказ (#564). */
        const val THRESHOLD = 20

        private fun instruction(title: String, language: AiLanguage): String = if (language == AiLanguage.Ru) {
            "Ниже непрочитанные сообщения из чата «$title», каждая строка — «Имя: сообщение». Перескажи их " +
                "по-русски в 3–5 коротких тезисах: о чём говорили, что решили, какие вопросы остались открытыми. " +
                "Каждый тезис с новой строки и с «• » в начале. Пиши только то, что есть в сообщениях, ничего не выдумывай."
        } else {
            "Below are unread messages from the chat \"$title\", one per line as \"Name: message\". Summarize them " +
                "in ${language.englishName} as 3–5 short bullet points: what was discussed, what was decided, what is still open. " +
                "Start each point on a new line with \"• \". Use only what is in the messages, do not invent anything."
        }

        /** Тезисы из ответа модели: по строке, без маркеров списка. */
        fun points(text: String): List<String> = text.lines()
            .map { it.trim().trimStart('•', '-', '*', '–', ' ').trim() }
            .filter { it.isNotEmpty() }
    }
}
