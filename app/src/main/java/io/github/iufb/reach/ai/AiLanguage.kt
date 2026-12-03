package io.github.iufb.reach.ai

import io.github.iufb.reach.ui.format.AppLocale
import java.util.Locale

/**
 * Язык Пересказа и Расшифровки. Названия — на самом языке, как в системном выборе. Список — языки, которые
 * ML Kit распознаёт и в базовом, и в продвинутом режиме, и на которых Gemini Nano пишет сносно.
 */
enum class AiLanguage(val tag: String, val title: String, val englishName: String) {
    Ru("ru-RU", "Русский", "Russian"),
    En("en-US", "English", "English"),
    De("de-DE", "Deutsch", "German"),
    Es("es-ES", "Español", "Spanish"),
    Fr("fr-FR", "Français", "French"),
    It("it-IT", "Italiano", "Italian"),
    Pl("pl-PL", "Polski", "Polish"),
    Tr("tr-TR", "Türkçe", "Turkish"),
    ;

    val locale: Locale get() = Locale.forLanguageTag(tag)

    companion object {
        /** Язык интерфейса, если он есть в списке, иначе английский. */
        fun default(): AiLanguage = entries.firstOrNull { it.locale.language == AppLocale.language } ?: En

        fun of(tag: String?): AiLanguage? = entries.firstOrNull { it.tag == tag }
    }
}
