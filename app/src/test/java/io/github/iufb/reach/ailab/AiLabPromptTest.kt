package io.github.iufb.reach.ailab

import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiLabPromptTest {

    private fun formatted(text: String) = TdApi.FormattedText(text, emptyArray())

    @Test fun taskPromptPutsInstructionBeforeInput() {
        val prompt = AiLabViewModel.promptFor(AiTask.Retell, "  Аня: привет\n", "")
        assertEquals("${AiTask.Retell.instruction}\n\nАня: привет", prompt)
    }

    @Test fun taskWithoutInputHasNoPrompt() {
        assertEquals("", AiLabViewModel.promptFor(AiTask.Proofread, "   ", "ignored"))
    }

    @Test fun customPromptWorksWithAndWithoutInput() {
        assertEquals("Скажи привет", AiLabViewModel.promptFor(AiTask.Custom, "", " Скажи привет "))
        assertEquals("Переведи\n\nтекст", AiLabViewModel.promptFor(AiTask.Custom, "текст", "Переведи"))
    }

    @Test fun textComesFromMessageTextAndCaptions() {
        assertEquals("привет", AiLabViewModel.textOf(TdApi.MessageText(formatted("привет"), null, null)))
        assertEquals("подпись", AiLabViewModel.textOf(TdApi.MessageDocument(null, formatted("подпись"))))
    }

    @Test fun messagesWithoutTextAreSkipped() {
        assertNull(AiLabViewModel.textOf(TdApi.MessageDocument(null, formatted("  "))))
        assertNull(AiLabViewModel.textOf(TdApi.MessageSticker(null, false)))
    }
}
