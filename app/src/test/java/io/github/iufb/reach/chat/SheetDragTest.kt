package io.github.iufb.reach.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetDragTest {

    private fun sheet() = SheetDrag().apply {
        rest = 1000f
        expanded = 1800f
    }

    @Test fun upGrowsUntilExpandedThenLetsGridScroll() {
        val s = sheet()
        assertEquals(-500f, s.dragBy(-500f))
        assertEquals(1500f, s.height)
        // Осталось 300 до раскрытия: остальное отдаём сетке
        assertEquals(-300f, s.dragBy(-500f))
        assertEquals(1800f, s.height)
        assertEquals(0f, s.dragBy(-100f))
    }

    @Test fun downShrinksToRestThenPullsSheetDown() {
        val s = sheet()
        s.dragBy(-200f)
        assertEquals(300f, s.dragBy(300f))
        assertEquals(1000f, s.height)
        assertEquals(100f, s.pull)
    }

    @Test fun upFirstReturnsPull() {
        val s = sheet()
        s.dragBy(150f)
        // 150 возвращают шторку на место, остальные 50 её растят
        assertEquals(-200f, s.dragBy(-200f))
        assertEquals(0f, s.pull)
        assertEquals(1050f, s.height)
    }

    @Test fun pulledFarOrFlungDownCloses() {
        val s = sheet()
        s.dragBy(300f)
        assertEquals(SheetTarget.Close, s.target(0f, fling = 2000f))
        val near = sheet().apply { dragBy(100f) }
        assertEquals(SheetTarget.Rest, near.target(0f, fling = 2000f))
        assertEquals(SheetTarget.Close, near.target(2500f, fling = 2000f))
    }

    @Test fun flingDownFromRestCloses() {
        assertEquals(SheetTarget.Close, sheet().target(2500f, fling = 2000f))
    }

    @Test fun releaseBetweenHeightsGoesToNearest() {
        val s = sheet()
        s.dragBy(-500f)
        assertTrue(s.moving)
        assertEquals(SheetTarget.Expanded, s.target(0f, fling = 2000f))
        s.dragBy(300f)
        assertEquals(SheetTarget.Rest, s.target(0f, fling = 2000f))
        assertEquals(SheetTarget.Expanded, s.target(-2500f, fling = 2000f))
    }

    @Test fun expandFraction() {
        val s = sheet()
        assertEquals(0f, s.expandFraction)
        assertFalse(s.moving)
        s.dragBy(-400f)
        assertEquals(0.5f, s.expandFraction)
    }
}
