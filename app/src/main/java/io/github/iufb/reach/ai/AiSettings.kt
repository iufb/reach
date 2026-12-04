package io.github.iufb.reach.ai

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** Переключатели раздела «Настройки → AI на устройстве» (#563). */
data class AiPrefs(
    /** Общий выключатель: выключен — нет ни одной AI-кнопки. */
    val enabled: Boolean = true,
    /** Качать модель только по безлимитной сети. */
    val wifiOnly: Boolean = true,
    val retell: Boolean = true,
    val edit: Boolean = true,
    val transcribe: Boolean = true,
    /** Расшифровывать голосовые на экране сразу, без нажатия (#568); по умолчанию выключено. */
    val autoTranscribe: Boolean = false,
    /** Язык речи для Расшифровки; `null` — язык интерфейса. */
    val speechLanguage: AiLanguage? = null,
    /** Последний выбранный в шторке язык Пересказа; `null` — язык интерфейса. */
    val retellLanguage: AiLanguage? = null,
    /** Сохранённые свои запросы Правки (#581) — в меню ✦ под готовыми. */
    val editRequests: List<String> = emptyList(),
    /** Когда показывать ✦ в поле ввода (#585). */
    val editButton: EditButtonMode = EditButtonMode.Short,
) {
    val speech get() = speechLanguage ?: AiLanguage.default()
    val retellIn get() = retellLanguage ?: AiLanguage.default()

    val retellOn get() = enabled && retell
    val editOn get() = enabled && edit
    val transcribeOn get() = enabled && transcribe
    val autoTranscribeOn get() = transcribeOn && autoTranscribe
}

@Singleton
class AiSettings @Inject constructor(@ApplicationContext context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<AiPrefs> = _state.asStateFlow()

    /** Запомнить применённый свой запрос Правки (#581, #585): в начало списка, без повторов. */
    fun saveEditRequest(request: String) {
        val r = normalizeRequest(request)
        if (r.isEmpty()) return
        update { p -> p.copy(editRequests = (listOf(r) + p.editRequests.filterNot { it == r }).take(MAX_EDIT_REQUESTS)) }
    }

    fun removeEditRequest(request: String) {
        update { p -> p.copy(editRequests = p.editRequests - request) }
    }

    fun update(block: (AiPrefs) -> AiPrefs) {
        _state.update(block)
        val p = _state.value
        prefs.edit()
            .putBoolean(KEY_ENABLED, p.enabled)
            .putBoolean(KEY_WIFI, p.wifiOnly)
            .putBoolean(KEY_RETELL, p.retell)
            .putBoolean(KEY_EDIT, p.edit)
            .putBoolean(KEY_TRANSCRIBE, p.transcribe)
            .putBoolean(KEY_AUTO_TRANSCRIBE, p.autoTranscribe)
            .putString(KEY_SPEECH_LANGUAGE, p.speechLanguage?.tag)
            .putString(KEY_RETELL_LANGUAGE, p.retellLanguage?.tag)
            .putString(KEY_EDIT_REQUESTS, p.editRequests.joinToString(REQUEST_SEPARATOR))
            .putString(KEY_EDIT_BUTTON, p.editButton.name)
            .apply()
    }

    private fun read(): AiPrefs {
        val d = AiPrefs()
        return AiPrefs(
            enabled = prefs.getBoolean(KEY_ENABLED, d.enabled),
            wifiOnly = prefs.getBoolean(KEY_WIFI, d.wifiOnly),
            retell = prefs.getBoolean(KEY_RETELL, d.retell),
            edit = prefs.getBoolean(KEY_EDIT, d.edit),
            transcribe = prefs.getBoolean(KEY_TRANSCRIBE, d.transcribe),
            autoTranscribe = prefs.getBoolean(KEY_AUTO_TRANSCRIBE, d.autoTranscribe),
            speechLanguage = AiLanguage.of(prefs.getString(KEY_SPEECH_LANGUAGE, null)),
            retellLanguage = AiLanguage.of(prefs.getString(KEY_RETELL_LANGUAGE, null)),
            editRequests = prefs.getString(KEY_EDIT_REQUESTS, null).orEmpty().split(REQUEST_SEPARATOR).filter { it.isNotBlank() },
            editButton = EditButtonMode.entries.find { it.name == prefs.getString(KEY_EDIT_BUTTON, null) } ?: d.editButton,
        )
    }

    private companion object {
        const val PREFS = "ai"
        const val KEY_ENABLED = "enabled"
        const val KEY_WIFI = "wifi_only"
        const val KEY_RETELL = "retell"
        const val KEY_EDIT = "edit"
        const val KEY_TRANSCRIBE = "transcribe"
        const val KEY_AUTO_TRANSCRIBE = "auto_transcribe"
        const val KEY_SPEECH_LANGUAGE = "speech_language"
        const val KEY_RETELL_LANGUAGE = "retell_language"
        const val KEY_EDIT_REQUESTS = "edit_requests"
        const val KEY_EDIT_BUTTON = "edit_button"
        // Запрос однострочный — разделитель, которого в нём не бывает
        const val REQUEST_SEPARATOR = "\n"
    }
}

/** Свой запрос в одну строку, без лишних пробелов. */
fun normalizeRequest(request: String): String = request.replace(Regex("\\s+"), " ").trim()

/** Сколько своих запросов храним: меню ✦ не должно расти бесконечно. */
const val MAX_EDIT_REQUESTS = 8

/**
 * Когда в поле ввода появляется ✦ Правки (#585): с какого числа букв и ждать ли паузы в наборе.
 * [Never] — ✦ нет, Правка только из меню «Отправить».
 */
enum class EditButtonMode(val minLetters: Int, val waitForPause: Boolean) {
    Always(minLetters = 1, waitForPause = false),
    Short(minLetters = 8, waitForPause = true),
    Long(minLetters = 30, waitForPause = true),
    Never(minLetters = Int.MAX_VALUE, waitForPause = false),
}
