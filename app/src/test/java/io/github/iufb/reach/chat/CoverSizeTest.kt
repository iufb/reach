package io.github.iufb.reach.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class CoverSizeTest {

    @Test
    fun `square cell is covered by full stream width`() {
        val size = coverSize(300f, 300f, 3f / 4f)
        assertEquals(300f, size.width, 0.01f)
        assertEquals(400f, size.height, 0.01f)
    }

    @Test
    fun `tall screen is covered by full stream height`() {
        val size = coverSize(1080f, 2400f, 3f / 4f)
        assertEquals(1800f, size.width, 0.01f)
        assertEquals(2400f, size.height, 0.01f)
    }

    @Test
    fun `frame matching stream aspect is covered exactly`() {
        val size = coverSize(600f, 800f, 3f / 4f)
        assertEquals(600f, size.width, 0.01f)
        assertEquals(800f, size.height, 0.01f)
    }
}
