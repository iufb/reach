package io.github.iufb.reach.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTextTest {

    @Test fun diffMarksOnlyChangedWords() {
        val parts = wordDiff("я могу купит продукты", "Я могу купить продукты.")
        assertEquals(listOf(DiffPart("Я могу ", false), DiffPart("купить продукты.", true)), parts)
    }

    @Test fun diffOfIdenticalTextHasNoChanges() {
        val parts = wordDiff("привет, как дела", "привет, как дела")
        assertEquals(listOf(DiffPart("привет, как дела", false)), parts)
    }

    @Test fun diffJoinsBackToResult() {
        val after = "Совсем другой текст сообщения"
        assertEquals(after, wordDiff("абв где", after).joinToString("") { it.text })
    }

    @Test fun pointsDropBulletMarkers() {
        val text = "• В субботу у бабушки\n- Артём после обеда\n\n* Лена везёт торт"
        assertEquals(listOf("В субботу у бабушки", "Артём после обеда", "Лена везёт торт"), Retell.points(text))
    }

    @Test fun cleanStripsQuotes() {
        assertEquals("текст", DraftEdit.clean("  «текст» "))
        assertEquals("текст", DraftEdit.clean("\"текст\""))
    }

    // ---- #582: когда показывать ✦

    @Test fun editableCountsLettersNotWords() {
        assertTrue(DraftEdit.editable("приветкакдела"))
        assertFalse(DraftEdit.editable("ok ok ok"))
        assertTrue(DraftEdit.editable("буду через час"))
        assertFalse(DraftEdit.editable("ок спс"))
    }

    @Test fun editableIgnoresEmojiLinksAndCommands() {
        assertFalse(DraftEdit.editable("😂😂😂😂😂😂😂😂😂"))
        assertFalse(DraftEdit.editable("https://example.com/some/long/path"))
        assertFalse(DraftEdit.editable("/settings_notifications"))
        assertFalse(DraftEdit.editable("гляди https://example.com/article"))
        assertTrue(DraftEdit.editable("посмотри статью https://example.com"))
    }

    // ---- #581: свой запрос

    @Test fun editButtonModesSetThreshold() {
        // «Сразу» — с первой буквы, «С длинного текста» — 30 букв, «Не показывать» — никогда (#585)
        assertTrue(DraftEdit.editable("да", EditButtonMode.Always.minLetters))
        assertFalse(DraftEdit.editable("😂", EditButtonMode.Always.minLetters))
        assertFalse(DraftEdit.editable("буду через час", EditButtonMode.Long.minLetters))
        assertTrue(DraftEdit.editable("буду через час, только захвачу документы", EditButtonMode.Long.minLetters))
        assertFalse(DraftEdit.editable("очень длинный черновик сообщения ".repeat(10), EditButtonMode.Never.minLetters))
        assertEquals(DraftEdit.MIN_LETTERS, EditButtonMode.Short.minLetters)
    }

    @Test fun customPromptCarriesRequest() {
        val prompt = EditAction.Custom("с юмором").prompt("буду через час")
        assertTrue(prompt.contains("«с юмором»"))
        assertTrue(prompt.endsWith("буду через час"))
        assertTrue(prompt.contains("только готовым текстом"))
    }

    @Test fun cleanDropsPreambleLine() {
        assertEquals("Буду через час!", DraftEdit.clean("Вот исправленный текст:\nБуду через час!", "буду через час"))
        // Своя строка с двоеточием в черновике остаётся
        val list = "Купить:\nмолоко"
        assertEquals(list, DraftEdit.clean(list, list))
    }

    @Test fun requestIsOneLine() {
        assertEquals("с юмором и коротко", normalizeRequest("  с юмором\n  и   коротко "))
    }
}
