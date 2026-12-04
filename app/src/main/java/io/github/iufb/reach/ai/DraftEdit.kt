package io.github.iufb.reach.ai

import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Действие Правки (#566): готовое из меню или свой запрос (#581). */
sealed interface EditAction {
    val instruction: String

    data object Fix : EditAction {
        override val instruction =
            "Исправь орфографические, пунктуационные и грамматические ошибки в сообщении ниже. Сохрани смысл, " +
                "стиль и язык, ничего не добавляй."
    }

    data object Friendlier : EditAction {
        override val instruction = "Перепиши сообщение ниже дружелюбнее и теплее, на том же языке и с тем же смыслом."
    }

    data object Formal : EditAction {
        override val instruction = "Перепиши сообщение ниже официальнее и вежливее, на том же языке и с тем же смыслом."
    }

    data object Shorter : EditAction {
        override val instruction = "Сократи сообщение ниже, сохранив главное, на том же языке."
    }

    /** Свой запрос: указание словами автора («с юмором», «переведи на английский»). */
    data class Custom(val request: String) : EditAction {
        override val instruction: String
            get() = "Перепиши сообщение ниже так, как просит автор: «${request.trim()}». " +
                "Пиши на том же языке, если автор не просит другой."
    }

    fun prompt(draft: String): String =
        "$instruction Ответь только готовым текстом сообщения, без кавычек и пояснений.\n\nСообщение:\n${draft.trim()}"

    companion object {
        /** Готовые действия — порядок как в меню. */
        val presets: List<EditAction> = listOf(Fix, Friendlier, Formal, Shorter)

        /** Длина своего запроса: маленькая модель с длинной инструкцией справляется хуже. */
        const val MAX_REQUEST = 200
    }
}

/** Правка черновика на устройстве (#566, ADR-0018). */
class DraftEdit @Inject constructor(private val ai: OnDeviceAi) {

    /**
     * Предложенный текст по мере генерации. [another] — «Ещё вариант» (#585): температура выше, чтобы ответ
     * отличался от прошлого.
     */
    fun run(action: EditAction, draft: String, another: Boolean = false): Flow<String> =
        ai.generate(action.prompt(draft), temperature = if (another) ANOTHER_TEMPERATURE else OnDeviceAi.TEMPERATURE)

    companion object {
        /** С какого числа букв показываем ✦ в поле ввода по умолчанию (#582). */
        const val MIN_LETTERS = 8

        private const val ANOTHER_TEMPERATURE = 0.8f

        private val LINK = Regex("""(?i)(?:https?://|www\.)\S+|\S+\.(?:com|ru|org|net|io|me|app|dev|kz|ua|by)(?:/\S*)?""")
        private val COMMAND = Regex("""^/\w+(?:@\w+)?$""")

        /**
         * Есть ли в черновике что править (#582): буквы, а не слова — «приветкакдела» тоже текст, а эмодзи,
         * ссылки и команды бота (`/start`) не в счёт.
         */
        fun editable(text: String, minLetters: Int = MIN_LETTERS): Boolean {
            val t = text.trim()
            if (COMMAND.matches(t)) return false
            return LINK.replace(t, " ").count { it.isLetter() } >= minLetters
        }

        /**
         * Ответ модели без обёртки: кавычки вокруг и вводная строка вида «Вот исправленный текст:», если
         * её не было в [original] (маленькая модель иногда добавляет её вопреки просьбе).
         */
        fun clean(text: String, original: String = ""): String {
            var t = text.trim()
            val lines = t.lines()
            val first = lines.first().trim()
            if (lines.size > 1 && first.endsWith(':') && first != original.trim().lines().first().trim()) {
                t = lines.drop(1).joinToString("\n").trim()
            }
            return t.removeSurrounding("\"").removeSurrounding("«", "»").trim()
        }
    }
}

/** Кусок предложенного текста: [changed] — слова, которых не было в черновике. */
data class DiffPart(val text: String, val changed: Boolean)

/**
 * Подсветка правок по словам (#566): общая подпоследовательность слов черновика и результата, остальное
 * в результате помечено. Пробелы и знаки остаются при словах, поэтому склейка частей даёт ровно [after].
 */
fun wordDiff(before: String, after: String): List<DiffPart> {
    val a = tokens(before)
    val b = tokens(after)
    if (b.isEmpty()) return emptyList()
    val key = { s: String -> s.trim().lowercase() }
    // Длина общей подпоследовательности с конца: lcs[i][j] для a[i..], b[j..]
    val lcs = Array(a.size + 1) { IntArray(b.size + 1) }
    for (i in a.indices.reversed()) {
        for (j in b.indices.reversed()) {
            lcs[i][j] = if (key(a[i]) == key(b[j])) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        }
    }
    val parts = ArrayList<DiffPart>()
    fun add(text: String, changed: Boolean) {
        val last = parts.lastOrNull()
        if (last != null && last.changed == changed) parts[parts.lastIndex] = last.copy(text = last.text + text) else parts += DiffPart(text, changed)
    }
    var i = 0
    var j = 0
    while (j < b.size) {
        when {
            i < a.size && key(a[i]) == key(b[j]) -> { add(b[j], false); i++; j++ }
            i < a.size && lcs[i + 1][j] >= lcs[i][j + 1] -> i++
            else -> { add(b[j], true); j++ }
        }
    }
    return parts
}

/** Слова вместе с пробелами после них. */
private fun tokens(text: String): List<String> = Regex("""\S+\s*""").findAll(text).map { it.value }.toList()
