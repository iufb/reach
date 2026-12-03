package io.github.iufb.reach.chat

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaDropStateTest {
    private fun state() = MediaDropState(pullRange = 100f, overRange = 10f).apply {
        field = Rect(0f, 500f, 300f, 544f)
        active = true
    }

    @Test
    fun `капля не тянется, пока картинку не несут`() {
        val s = state().apply { active = false; pointer = Offset(150f, 520f) }
        assertEquals(0f, s.pull)
        assertFalse(s.over)
    }

    @Test
    fun `капля тянется сильнее по мере приближения к полю`() {
        val s = state()
        s.pointer = Offset(150f, 300f) // 200 над полем — дальше радиуса
        assertEquals(0f, s.pull)
        s.pointer = Offset(150f, 450f) // 50 над полем
        assertEquals(0.5f, s.pull, 1e-4f)
        assertFalse(s.over)
        s.pointer = Offset(150f, 495f) // 5 над полем
        assertTrue(s.over)
    }

    @Test
    fun `палец на поле — над полем`() {
        val s = state().apply { pointer = Offset(10f, 520f) }
        assertEquals(1f, s.pull)
        assertTrue(s.over)
    }

    @Test
    fun `вне экрана чата капля прячется`() {
        val s = state().apply { pointer = null }
        assertEquals(0f, s.pull)
        assertFalse(s.over)
    }
}
