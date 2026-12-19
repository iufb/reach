package io.github.iufb.reach.chat

import io.github.iufb.reach.chats.DocumentInfo

/** Свой отправленный документ для «Недавно отправленных файлов» в скрепке (#618); [date] — unix, секунды. */
data class RecentFile(val messageId: Long, val date: Int, val document: DocumentInfo)
