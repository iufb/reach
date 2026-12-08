package io.github.iufb.reach.chat

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

/** Чипы реакций рядами и время в последнем ряду или под ним (#588). */
class FlowWithMetaTest {

    private val chip = IntSize(100, 40)
    private val meta = IntSize(120, 20)

    private fun flow(count: Int, maxWidth: Int = 500, minWidth: Int = 0) = flowWithMeta(
        chips = List(count) { chip },
        meta = meta,
        maxWidth = maxWidth,
        minWidth = minWidth,
        top = 5,
        spacing = 10,
        metaGap = 16,
    )

    @Test fun metaBesideSingleChip() {
        val f = flow(1)
        assertEquals(listOf(IntOffset(0, 5)), f.chips)
        assertEquals(100 + 16 + 120, f.width)
        assertEquals(45, f.height) // ряд, без лишней строки под время
        assertEquals(IntOffset(236 - 120, 45 - 20), f.meta) // низом по низу ряда
    }

    @Test fun metaAtRightEdgeOfWiderBubble() {
        val f = flow(1, minWidth = 400)
        assertEquals(400, f.width)
        assertEquals(280, f.meta.x)
    }

    @Test fun chipsWrapIntoRows() {
        // 100 + 10 + 100 + 10 + 100 = 320 ≤ 330, четвёртый — на второй ряд
        val f = flow(4, maxWidth = 330)
        assertEquals(IntOffset(220, 5), f.chips[2])
        assertEquals(IntOffset(0, 55), f.chips[3])
        assertEquals(95, f.height) // время встало рядом с четвёртым чипом
        assertEquals(320, f.width) // по самому широкому ряду
        assertEquals(IntOffset(320 - 120, 95 - 20), f.meta)
    }

    @Test fun metaBelowWhenLastRowFull() {
        val f = flow(3, maxWidth = 330) // 320 + 16 + 120 > 330
        assertEquals(320, f.width)
        assertEquals(45 + 20, f.height)
        assertEquals(IntOffset(200, 45), f.meta)
    }

    @Test fun noChipsIsJustMeta() {
        val f = flow(0, minWidth = 300)
        assertEquals(300, f.width)
        assertEquals(20, f.height)
        assertEquals(IntOffset(180, 0), f.meta)
    }
}
