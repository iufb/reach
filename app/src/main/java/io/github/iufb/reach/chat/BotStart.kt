package io.github.iufb.reach.chat

/** Кнопка бота вместо поля ввода: «Запустить» в пустом чате, «Перезапустить» у заблокированного. */
data class BotStart(val restart: Boolean, val onStart: () -> Unit)
