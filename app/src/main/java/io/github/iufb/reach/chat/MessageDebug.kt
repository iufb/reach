package io.github.iufb.reach.chat

import io.github.iufb.reach.chats.MessageBody
import io.github.iufb.reach.chats.RichText
import io.github.iufb.reach.chats.emojiOnlyCount

/**
 * «Данные сообщения» для отладки (#534), только в debug-сборках: тип содержимого, текст по кодам
 * символов, участки форматирования, превью и сколько эмодзи насчитал крупный показ. Нужно, чтобы
 * разбирать сообщения, которые выглядят не так, как ждали (эмодзи в пузыре вместо крупных).
 */
internal fun Message.debugDump(): String = buildString {
    appendLine("id=$id sender=$sender outgoing=$isOutgoing")
    appendLine("content=${content::class.simpleName}")
    when (val body = content) {
        is MessageBody.Text -> {
            appendLine("preview=${body.preview != null}")
            appendText("text", body.text)
        }
        is MessageBody.AnimatedEmoji -> appendLine("emoji=${codes(body.emoji)} animation=${body.animation != null}")
        else -> Unit
    }
}

private fun StringBuilder.appendText(label: String, text: RichText) {
    appendLine("$label.length=${text.text.length} emojiOnlyCount=${text.emojiOnlyCount()}")
    appendLine("$label.codes=${codes(text.text)}")
    if (text.spans.isEmpty()) {
        appendLine("$label.spans=[]")
    } else {
        text.spans.forEach { appendLine("$label.span ${it.start}..${it.end} ${it.kind}") }
    }
}

/** «U+1F923 U+FE0F …» по кодовым точкам. */
private fun codes(s: String): String = s.codePoints().toArray().joinToString(" ") { "U+%04X".format(it) }
