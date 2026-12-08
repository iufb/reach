package io.github.iufb.reach.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Время в пузыре: в последней строке или под текстом без пустой строки (#591). */
class MetaPlacementTest {

    // Две строки по 60 px, базовая линия последней — 100; время 140×30, его базовая линия 24
    private fun place(lastRight: Float, rtl: Boolean = false, maxWidth: Int = 800, minWidth: Int = 0, textWidth: Int = 700) =
        placeMeta(
            maxWidth = maxWidth,
            minWidth = minWidth,
            textWidth = textWidth,
            textHeight = 120,
            lastLine = LastLine(right = lastRight, baseline = 100f, rtl = rtl),
            metaWidth = 140,
            metaHeight = 30,
            metaBaseline = 24,
            gap = 16,
            drop = 4,
        )

    @Test fun fitsBesideLastLine() {
        val p = place(lastRight = 600f) // 600 + 16 + 140 = 756 ≤ 800
        assertTrue(p.inline)
        assertEquals(120, p.height)
        assertEquals(756, p.width)
        assertEquals(756 - 140, p.metaX)
        assertEquals(100 + 4 - 24, p.metaY)
    }

    @Test fun exactlyAtEdgeStillInline() {
        assertTrue(place(lastRight = 644f).inline) // 644 + 16 + 140 = 800
        assertFalse(place(lastRight = 645f).inline)
    }

    @Test fun wrappedGrowsOnlyByMetaHeight() {
        val p = place(lastRight = 700f)
        assertFalse(p.inline)
        assertEquals(120 + 30, p.height)
        assertEquals(120, p.metaY)
        assertEquals(700 - 140, p.metaX)
    }

    @Test fun inlineMetaNeverBelowText() {
        val p = placeMeta(
            maxWidth = 800, minWidth = 0, textWidth = 300, textHeight = 60,
            lastLine = LastLine(right = 300f, baseline = 50f, rtl = false),
            metaWidth = 140, metaHeight = 30, metaBaseline = 10, gap = 16, drop = 4,
        )
        assertTrue(p.inline)
        assertEquals(30, p.metaY) // база дала бы 44, но низ времени не ниже низа текста
        assertEquals(60, p.height)
    }

    @Test fun widerBubbleKeepsMetaAtRightEdge() {
        // Цитата или имя шире текста: колонка задаёт минимальную ширину
        val p = place(lastRight = 200f, minWidth = 790, textWidth = 300)
        assertEquals(790, p.width)
        assertEquals(790 - 140, p.metaX)
    }

    @Test fun rtlLastLineGoesBelow() {
        assertFalse(place(lastRight = 200f, rtl = true).inline)
    }

    @Test fun unknownLayoutGoesBelow() {
        val p = placeMeta(
            maxWidth = 800, minWidth = 0, textWidth = 100, textHeight = 60, lastLine = null,
            metaWidth = 140, metaHeight = 30, metaBaseline = 24, gap = 16, drop = 4,
        )
        assertFalse(p.inline)
        assertEquals(140, p.width)
        assertEquals(90, p.height)
    }
}
