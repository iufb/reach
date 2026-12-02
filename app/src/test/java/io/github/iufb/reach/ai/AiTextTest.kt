package io.github.iufb.reach.ai

import org.junit.Assert.assertEquals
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
}
