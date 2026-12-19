package io.github.iufb.reach.chat

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewFrameTest {

    @Test
    fun `landscape photo fits screen width centered`() {
        val rect = fitRect(Size(4000f, 3000f), 1080f, 2400f)
        assertEquals(Rect(0f, 795f, 1080f, 1605f), rect)
    }

    @Test
    fun `tall photo fits screen height centered`() {
        val rect = fitRect(Size(1000f, 4000f), 1080f, 2400f)
        assertEquals(Rect(240f, 0f, 840f, 2400f), rect)
    }

    @Test
    fun `unknown size falls back to square by width`() {
        val rect = fitRect(Size.Unspecified, 1080f, 2400f)
        assertEquals(Rect(0f, 660f, 1080f, 1740f), rect)
    }

    @Test
    fun `frame goes from cell to screen frame and follows drag`() {
        val cell = Rect(100f, 1000f, 400f, 1300f)
        val full = Rect(0f, 795f, 1080f, 1605f)
        assertEquals(cell, previewFrame(cell, full, 0f, 500f))
        assertEquals(full.translate(0f, 200f), previewFrame(cell, full, 1f, 200f))
    }
}
