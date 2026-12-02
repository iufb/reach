package io.github.iufb.reach.ai

import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Действие Правки (#566). Порядок — как в меню. */
enum class EditAction(private val instruction: String) {
    Fix(
        "Исправь орфографические, пунктуационные и грамматические ошибки в сообщении ниже. Сохрани смысл, " +
            "стиль и язык, ничего не добавляй.",
    ),
    Friendlier("Перепиши сообщение ниже дружелюбнее и теплее, на том же языке и с тем же смыслом."),
    Formal("Перепиши сообщение ниже официальнее и вежливее, на том же языке и с тем же смыслом."),
    Shorter("Сократи сообщение ниже, сохранив главное, на том же языке."),
    ;

    fun prompt(draft: String): String =
        "$instruction Ответь только готовым текстом сообщения, без кавычек и пояснений.\n\nСообщение:\n${draft.trim()}"
}

/** Правка черновика на устройстве (#566, ADR-0018). */
class DraftEdit @Inject constructor(private val ai: OnDeviceAi) {

    /** Предложенный текст по мере генерации. */
    fun run(action: EditAction, draft: String): Flow<String> = ai.generate(action.prompt(draft))

    companion object {
        /** С какого числа слов показываем ✦ в поле ввода. */
        const val MIN_WORDS = 3

        fun clean(text: String): String = text.trim().removeSurrounding("\"").removeSurrounding("«", "»").trim()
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
