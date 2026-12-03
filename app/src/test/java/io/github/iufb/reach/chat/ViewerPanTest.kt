package io.github.iufb.reach.chat

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class ViewerPanTest {
    private val screen = Size(1000f, 2000f)

    @Test
    fun `широкое фото вписывается по ширине`() {
        assertEquals(Size(1000f, 500f), fitInside(2000, 1000, screen))
    }

    @Test
    fun `увеличенное фото не утащить за край`() {
        val content = fitInside(2000, 1000, screen) // 1000×500
        // ×3: 3000×1500 — по ширине запас 1000 в каждую сторону, по высоте фото ещё уже экрана
        val pan = clampPan(Offset(5000f, 800f), 3f, content, screen)
        assertEquals(Offset(1000f, 0f), pan)
        assertEquals(Offset(-1000f, 0f), clampPan(Offset(-5000f, -800f), 3f, content, screen))
    }

    @Test
    fun `внутри границ сдвиг не трогаем`() {
        val content = fitInside(1000, 2000, screen) // весь экран
        assertEquals(Offset(300f, -400f), clampPan(Offset(300f, -400f), 2f, content, screen))
    }
}
