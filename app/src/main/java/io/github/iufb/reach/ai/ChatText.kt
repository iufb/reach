package io.github.iufb.reach.ai

import io.github.iufb.reach.core.td.TdClient
import org.drinkless.tdlib.TdApi

/** Переписка как текст для модели: «Имя: сообщение» (#564). */
object ChatText {

    /** Текст сообщения или подпись к медиа; `null` — текста нет (стикер, голосовое и т. п.). */
    fun textOf(content: TdApi.MessageContent): String? = when (content) {
        is TdApi.MessageText -> content.text.text
        is TdApi.MessagePhoto -> content.caption.text
        is TdApi.MessageVideo -> content.caption.text
        is TdApi.MessageDocument -> content.caption.text
        is TdApi.MessageAnimation -> content.caption.text
        is TdApi.MessageAudio -> content.caption.text
        is TdApi.MessageVoiceNote -> content.caption.text
        else -> null
    }?.takeIf { it.isNotBlank() }

    fun oneLine(text: String): String = text.replace('\n', ' ').trim()

    /** Имя автора; [cache] — на один пересказ, чтобы не спрашивать TDLib о каждом сообщении. */
    suspend fun senderName(td: TdClient, sender: TdApi.MessageSender, chat: TdApi.Chat, cache: MutableMap<String, String>): String {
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
}
