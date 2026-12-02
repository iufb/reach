package io.github.iufb.reach.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.abs

class TgvTest {

    private fun gzip(s: String): ByteArray = ByteArrayOutputStream().also { out ->
        GZIPOutputStream(out).use { it.write(s.encodeToByteArray()) }
    }.toByteArray()

    @Test fun gzippedSvgWithViewBoxAndPaths() {
        val svg = """<?xml version="1.0"?><svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1440 2960">
            <path d="M10 20 L30 40 Z"/><path d="M0,0h5v5h-5z"/></svg>"""
        val pattern = Tgv.parse(gzip(svg))
        assertNotNull(pattern)
        pattern!!
        assertEquals(1440f, pattern.width)
        assertEquals(2960f, pattern.height)
        assertEquals(2, pattern.shapes.size)
        assertEquals(listOf(PathOp.Move(10f, 20f), PathOp.Line(30f, 40f), PathOp.Close), pattern.shapes[0])
        assertEquals(
            listOf(PathOp.Move(0f, 0f), PathOp.Line(5f, 0f), PathOp.Line(5f, 5f), PathOp.Line(0f, 5f), PathOp.Close),
            pattern.shapes[1],
        )
    }

    @Test fun sizeFromWidthHeightWithoutViewBox() {
        val p = Tgv.parseSvg("""<svg width="100px" height="200"><rect x="1" y="2" width="3" height="4"/></svg>""")!!
        assertEquals(100f, p.width)
        assertEquals(200f, p.height)
        assertEquals(5, p.shapes.single().size)
    }

    @Test fun relativeCommandsAndImplicitRepeats() {
        // m — относительный, пары после него — относительные l; числа без пробелов: «-1-2», «.5.5»
        assertEquals(
            listOf(PathOp.Move(1f, 1f), PathOp.Line(3f, 3f), PathOp.Line(2f, 1f), PathOp.Line(2.5f, 1.5f)),
            Tgv.parsePath("m1 1 2 2-1-2 .5.5"),
        )
    }

    @Test fun smoothCurvesReflectControlPoint() {
        val ops = Tgv.parsePath("M0 0 C0 10 10 10 10 0 S20 -10 20 0")
        assertEquals(PathOp.Cubic(10f, -10f, 20f, -10f, 20f, 0f), ops[2])
        val quad = Tgv.parsePath("M0 0 Q5 10 10 0 T20 0")
        assertEquals(PathOp.Quad(15f, -10f, 20f, 0f), quad[2])
    }

    @Test fun arcBecomesCubicsEndingAtTarget() {
        // Флаги вплотную: «a5 5 0 01 10 0»
        val ops = Tgv.parsePath("M0 0 a5 5 0 01 10 0")
        assertTrue(ops.drop(1).all { it is PathOp.Cubic })
        val end = ops.last() as PathOp.Cubic
        assertTrue(abs(end.x - 10f) < 0.01f && abs(end.y) < 0.01f)
    }

    @Test fun circleIsClosedShape() {
        val p = Tgv.parseSvg("""<svg viewBox="0 0 10 10"><circle cx="5" cy="5" r="2"/></svg>""")!!
        val ops = p.shapes.single()
        assertEquals(PathOp.Move(7f, 5f), ops.first())
        assertEquals(PathOp.Close, ops.last())
    }

    @Test fun exponentNumbers() {
        assertEquals(listOf(PathOp.Move(1.5e-3f, 2e2f)), Tgv.parsePath("M1.5e-3 2e2"))
    }

    @Test fun brokenInputIsNullNotCrash() {
        assertNull(Tgv.parse(byteArrayOf(0x1F, 0x8B.toByte(), 1, 2, 3)))
        assertNull(Tgv.parseSvg("<html></html>"))
    }
}
