package io.github.iufb.reach.wallpaper

import io.github.iufb.reach.files.TdFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class WallpaperTintTest {

    private fun channels(rgb: Int) = intArrayOf((rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF)

    private fun alpha(argb: Int) = (argb ushr 24) / 255f

    @Test fun averageOfFills() {
        assertEquals(0x112233, WallpaperFill.Solid(0xFF112233.toInt()).averageColor())
        assertEquals(0x808080, WallpaperFill.Gradient(0x000000, 0xFFFFFF, 0).averageColor())
        assertEquals(0x404040, WallpaperFill.Freeform(listOf(0xFF0000, 0x00FF00, 0x0000FF, 0x000000)).averageColor())
    }

    @Test fun averageIgnoresAlpha() {
        assertEquals(0x808080, averageRgb(intArrayOf(0xFF000000.toInt(), 0x80FFFFFF.toInt())))
        assertEquals(0, averageRgb(intArrayOf()))
    }

    @Test fun patternUsesFillImageHasNoFillAverage() {
        val pattern = Wallpaper.Pattern(1, "p", false, WallpaperFill.Solid(0x336699), TdFile(1, "u"), 50, false)
        assertEquals(0x336699, pattern.averageColor())
        val image = Wallpaper.Image(2, "i", false, TdFile(2, "u2"), null, false)
        assertNull(image.averageColor())
    }

    @Test fun dimming() {
        assertEquals(0x808080, dimRgb(0xFFFFFF, 0.5f))
        assertEquals(0x123456, dimRgb(0x123456, 0f))
        assertEquals(0, dimRgb(0x123456, 1f))
    }

    @Test fun hsvRoundTrip() {
        assertEquals(Triple(0f, 1f, 1f), rgbToHsv(0xFF0000))
        assertEquals(120f, rgbToHsv(0x00FF00).first, 0.01f)
        assertEquals(240f, rgbToHsv(0x0000FF).first, 0.01f)
        for (c in intArrayOf(0x000000, 0xFFFFFF, 0xD3DCB2, 0x94C38C, 0x6BA587, 0x123456, 0xFE01AB, 0x7F7F80)) {
            val (h, s, v) = rgbToHsv(c)
            val back = hsvToRgb(h, s, v)
            channels(c).zip(channels(back)).forEach { (a, b) -> assertTrue("%06X → %06X".format(c, back), abs(a - b) <= 1) }
        }
    }

    @Test fun dayPillOnDefaultGradientKeepsHueAndIsDarker() {
        // Запасной градиент светлой темы: D3DCB2 → 94C38C
        val average = averageRgb(intArrayOf(0xD3DCB2, 0x94C38C))
        val pill = serviceBubbleColor(average, dark = false)
        val (h0, s0, _) = rgbToHsv(average)
        val (h1, s1, _) = rgbToHsv(pill and 0xFFFFFF)
        assertEquals(h0, h1, 3f)
        assertTrue(s1 > s0)
        assertTrue(luma(pill and 0xFFFFFF) < luma(average) * 0.7f)
        assertTrue(alpha(pill) in 0.45f..0.6f)
    }

    @Test fun dayPillOnWhiteIsNeutralGrey() {
        assertEquals(0x998C8C8C.toInt(), serviceBubbleColor(0xFFFFFF, dark = false))
    }

    @Test fun lighterWallpaperGetsDenserPill() {
        assertTrue(alpha(serviceBubbleColor(0xEEEEEE, dark = false)) > alpha(serviceBubbleColor(0x444444, dark = false)))
    }

    @Test fun nightPillStaysDarkButVisibleOnBlack() {
        assertEquals(0x99333333.toInt(), serviceBubbleColor(0x000000, dark = true))
        val bright = serviceBubbleColor(0xFFEE00, dark = true)
        assertTrue(channels(bright).all { it <= 77 })
        assertEquals(0.6f, alpha(bright), 0.01f)
    }
}
