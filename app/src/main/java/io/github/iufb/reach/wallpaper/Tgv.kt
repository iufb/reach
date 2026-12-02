package io.github.iufb.reach.wallpaper

import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Узор обоев TGV (ADR-0017): SVG, сжатый gzip, в котором только фигуры без стилей. Разбираем сами,
 * в простые команды абсолютными координатами — их потом переводит в `android.graphics.Path` отрисовка.
 * Здесь без Android, чтобы разбор проверялся обычными тестами.
 */
internal class TgvPattern(val width: Float, val height: Float, val shapes: List<List<PathOp>>)

internal sealed interface PathOp {
    data class Move(val x: Float, val y: Float) : PathOp
    data class Line(val x: Float, val y: Float) : PathOp
    data class Cubic(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val x: Float, val y: Float) : PathOp
    data class Quad(val x1: Float, val y1: Float, val x: Float, val y: Float) : PathOp
    data object Close : PathOp
}

internal object Tgv {

    /** gzip → SVG → узор; `null` — файл не разобрался. */
    fun parse(bytes: ByteArray): TgvPattern? = runCatching {
        val svg = if (bytes.size > 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()) {
            GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }.decodeToString()
        } else {
            bytes.decodeToString()
        }
        parseSvg(svg)
    }.getOrNull()

    fun parseSvg(svg: String): TgvPattern? {
        val root = TAG.find(svg)?.takeIf { it.groupValues[1] == "svg" } ?: return null
        val rootAttrs = attributes(root.groupValues[2])
        val viewBox = rootAttrs["viewBox"]?.let(::numbers)
        val width = viewBox?.getOrNull(2) ?: number(rootAttrs["width"]) ?: return null
        val height = viewBox?.getOrNull(3) ?: number(rootAttrs["height"]) ?: return null
        val shapes = TAG.findAll(svg).mapNotNull { match ->
            val a = attributes(match.groupValues[2])
            when (match.groupValues[1]) {
                "path" -> a["d"]?.let(::parsePath)
                "rect" -> rect(a)
                "circle" -> ellipse(number(a["cx"]) ?: 0f, number(a["cy"]) ?: 0f, number(a["r"]) ?: 0f, number(a["r"]) ?: 0f)
                "ellipse" -> ellipse(number(a["cx"]) ?: 0f, number(a["cy"]) ?: 0f, number(a["rx"]) ?: 0f, number(a["ry"]) ?: 0f)
                "polygon" -> a["points"]?.let { poly(it, close = true) }
                "polyline" -> a["points"]?.let { poly(it, close = false) }
                else -> null
            }?.takeIf { it.isNotEmpty() }
        }.toList()
        return TgvPattern(width, height, shapes)
    }

    /** Команды `d`: M L H V C S Q T A Z, большие и маленькие буквы. */
    fun parsePath(d: String): List<PathOp> {
        val out = ArrayList<PathOp>()
        val tokens = Tokens(d)
        var cmd = ' '
        var x = 0f
        var y = 0f
        var startX = 0f
        var startY = 0f
        // Отражённая контрольная точка для S и T
        var lastCtrlX = 0f
        var lastCtrlY = 0f
        var lastWasCubic = false
        var lastWasQuad = false
        while (true) {
            // Без новой буквы числа продолжают прежнюю команду («L 1 2 3 4» — две линии)
            val next = tokens.command()
            if (next != null) cmd = next else if (!tokens.hasNumber() || cmd == ' ' || cmd.uppercaseChar() == 'Z') break
            val rel = cmd.isLowerCase()
            fun nx(v: Float) = if (rel) x + v else v
            fun ny(v: Float) = if (rel) y + v else v
            var cubic = false
            var quad = false
            when (cmd.uppercaseChar()) {
                'M' -> {
                    x = nx(tokens.num()); y = ny(tokens.num())
                    startX = x; startY = y
                    out += PathOp.Move(x, y)
                    // Следующие пары после M — это L
                    cmd = if (rel) 'l' else 'L'
                }
                'L' -> { x = nx(tokens.num()); y = ny(tokens.num()); out += PathOp.Line(x, y) }
                'H' -> { x = if (rel) x + tokens.num() else tokens.num(); out += PathOp.Line(x, y) }
                'V' -> { y = if (rel) y + tokens.num() else tokens.num(); out += PathOp.Line(x, y) }
                'C' -> {
                    val x1 = nx(tokens.num()); val y1 = ny(tokens.num())
                    val x2 = nx(tokens.num()); val y2 = ny(tokens.num())
                    val ex = nx(tokens.num()); val ey = ny(tokens.num())
                    out += PathOp.Cubic(x1, y1, x2, y2, ex, ey)
                    lastCtrlX = x2; lastCtrlY = y2; x = ex; y = ey; cubic = true
                }
                'S' -> {
                    val x1 = if (lastWasCubic) 2 * x - lastCtrlX else x
                    val y1 = if (lastWasCubic) 2 * y - lastCtrlY else y
                    val x2 = nx(tokens.num()); val y2 = ny(tokens.num())
                    val ex = nx(tokens.num()); val ey = ny(tokens.num())
                    out += PathOp.Cubic(x1, y1, x2, y2, ex, ey)
                    lastCtrlX = x2; lastCtrlY = y2; x = ex; y = ey; cubic = true
                }
                'Q' -> {
                    val x1 = nx(tokens.num()); val y1 = ny(tokens.num())
                    val ex = nx(tokens.num()); val ey = ny(tokens.num())
                    out += PathOp.Quad(x1, y1, ex, ey)
                    lastCtrlX = x1; lastCtrlY = y1; x = ex; y = ey; quad = true
                }
                'T' -> {
                    val x1 = if (lastWasQuad) 2 * x - lastCtrlX else x
                    val y1 = if (lastWasQuad) 2 * y - lastCtrlY else y
                    val ex = nx(tokens.num()); val ey = ny(tokens.num())
                    out += PathOp.Quad(x1, y1, ex, ey)
                    lastCtrlX = x1; lastCtrlY = y1; x = ex; y = ey; quad = true
                }
                'A' -> {
                    val rx = tokens.num(); val ry = tokens.num(); val rot = tokens.num()
                    val large = tokens.flag(); val sweep = tokens.flag()
                    val ex = nx(tokens.num()); val ey = ny(tokens.num())
                    arc(out, x, y, rx, ry, rot, large, sweep, ex, ey)
                    x = ex; y = ey
                }
                'Z' -> { out += PathOp.Close; x = startX; y = startY }
                else -> break
            }
            lastWasCubic = cubic
            lastWasQuad = quad
        }
        return out
    }

    private fun rect(a: Map<String, String>): List<PathOp> {
        val x = number(a["x"]) ?: 0f
        val y = number(a["y"]) ?: 0f
        val w = number(a["width"]) ?: return emptyList()
        val h = number(a["height"]) ?: return emptyList()
        return listOf(PathOp.Move(x, y), PathOp.Line(x + w, y), PathOp.Line(x + w, y + h), PathOp.Line(x, y + h), PathOp.Close)
    }

    private fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float): List<PathOp> {
        if (rx <= 0f || ry <= 0f) return emptyList()
        val out = ArrayList<PathOp>()
        out += PathOp.Move(cx + rx, cy)
        arc(out, cx + rx, cy, rx, ry, 0f, large = false, sweep = true, cx - rx, cy)
        arc(out, cx - rx, cy, rx, ry, 0f, large = false, sweep = true, cx + rx, cy)
        out += PathOp.Close
        return out
    }

    private fun poly(points: String, close: Boolean): List<PathOp> {
        val n = numbers(points)
        if (n.size < 4) return emptyList()
        val out = ArrayList<PathOp>()
        out += PathOp.Move(n[0], n[1])
        var i = 2
        while (i + 1 < n.size) {
            out += PathOp.Line(n[i], n[i + 1])
            i += 2
        }
        if (close) out += PathOp.Close
        return out
    }

    /** Дуга SVG (эллиптическая) → кубические кривые, по SVG Implementation Notes F.6. */
    private fun arc(
        out: MutableList<PathOp>, x0: Float, y0: Float, rxIn: Float, ryIn: Float, rotationDeg: Float,
        large: Boolean, sweep: Boolean, x: Float, y: Float,
    ) {
        if (x0 == x && y0 == y) return
        var rx = abs(rxIn.toDouble())
        var ry = abs(ryIn.toDouble())
        if (rx == 0.0 || ry == 0.0) {
            out += PathOp.Line(x, y)
            return
        }
        val phi = Math.toRadians(rotationDeg.toDouble())
        val cosPhi = cos(phi)
        val sinPhi = sin(phi)
        val dx = (x0 - x) / 2.0
        val dy = (y0 - y) / 2.0
        val x1p = cosPhi * dx + sinPhi * dy
        val y1p = -sinPhi * dx + cosPhi * dy
        val lambda = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry)
        if (lambda > 1) {
            val s = sqrt(lambda)
            rx *= s; ry *= s
        }
        val num = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p
        val den = rx * rx * y1p * y1p + ry * ry * x1p * x1p
        var coef = sqrt((num / den).coerceAtLeast(0.0))
        if (large == sweep) coef = -coef
        val cxp = coef * rx * y1p / ry
        val cyp = -coef * ry * x1p / rx
        val cx = cosPhi * cxp - sinPhi * cyp + (x0 + x) / 2.0
        val cy = sinPhi * cxp + cosPhi * cyp + (y0 + y) / 2.0
        val theta1 = atan2((y1p - cyp) / ry, (x1p - cxp) / rx)
        var delta = atan2((-y1p - cyp) / ry, (-x1p - cxp) / rx) - theta1
        if (!sweep && delta > 0) delta -= 2 * PI
        if (sweep && delta < 0) delta += 2 * PI
        val segments = ceil(abs(delta) / (PI / 2)).toInt().coerceAtLeast(1)
        val step = delta / segments
        val k = 4.0 / 3.0 * tan(step / 4)
        var t = theta1
        repeat(segments) {
            val c1 = cos(t); val s1 = sin(t)
            val c2 = cos(t + step); val s2 = sin(t + step)
            fun px(c: Double, s: Double) = cx + rx * c * cosPhi - ry * s * sinPhi
            fun py(c: Double, s: Double) = cy + rx * c * sinPhi + ry * s * cosPhi
            val q1x = px(c1 - k * s1, s1 + k * c1)
            val q1y = py(c1 - k * s1, s1 + k * c1)
            val q2x = px(c2 + k * s2, s2 - k * c2)
            val q2y = py(c2 + k * s2, s2 - k * c2)
            out += PathOp.Cubic(q1x.toFloat(), q1y.toFloat(), q2x.toFloat(), q2y.toFloat(), px(c2, s2).toFloat(), py(c2, s2).toFloat())
            t += step
        }
    }

    private class Tokens(private val s: String) {
        private var i = 0

        private fun skip() {
            while (i < s.length && (s[i].isWhitespace() || s[i] == ',')) i++
        }

        fun command(): Char? {
            skip()
            return if (i < s.length && s[i].isLetter() && s[i] != 'e' && s[i] != 'E') s[i++] else null
        }

        fun hasNumber(): Boolean {
            skip()
            return i < s.length && (s[i].isDigit() || s[i] == '-' || s[i] == '+' || s[i] == '.')
        }

        /** Флаг дуги: одна цифра, может стоять вплотную к следующему числу («a1 1 0 01 5 5»). */
        fun flag(): Boolean {
            skip()
            if (i >= s.length) throw IllegalStateException("flag")
            return s[i++] == '1'
        }

        /** Число SVG: «-1.5e-3», «.5.5» — это два числа, «1-2» — тоже. */
        fun num(): Float {
            skip()
            val start = i
            if (i < s.length && (s[i] == '-' || s[i] == '+')) i++
            var dot = false
            while (i < s.length) {
                val c = s[i]
                when {
                    c.isDigit() -> i++
                    c == '.' && !dot -> { dot = true; i++ }
                    (c == 'e' || c == 'E') && i + 1 < s.length && (s[i + 1].isDigit() || s[i + 1] == '-' || s[i + 1] == '+') -> {
                        i += 2
                        while (i < s.length && s[i].isDigit()) i++
                        break
                    }
                    else -> break
                }
            }
            if (start == i) throw IllegalStateException("number at $i")
            return s.substring(start, i).toFloat()
        }
    }

    private val TAG = Regex("""<\s*([a-zA-Z]+)\b([^>]*)>""")
    private val ATTR = Regex("""([a-zA-Z:-]+)\s*=\s*["']([^"']*)["']""")

    private fun attributes(s: String): Map<String, String> = ATTR.findAll(s).associate { it.groupValues[1] to it.groupValues[2] }

    private fun number(s: String?): Float? = s?.trim()?.removeSuffix("px")?.toFloatOrNull()

    private fun numbers(s: String): List<Float> = Regex("""-?\d*\.?\d+(?:[eE][-+]?\d+)?""").findAll(s).map { it.value.toFloat() }.toList()
}
