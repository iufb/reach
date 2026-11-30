package io.github.iufb.reach.ui.shapes

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.rectangle
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import android.graphics.Matrix
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/**
 * Фигуры из библиотеки Material 3 Expressive, нарисованные своими средствами (ADR-0016).
 *
 * Все фигуры — с центром в (0, 0) и радиусом 1, чтобы морфинг между ними шёл без сдвига, а рисовать
 * их можно одной [drawMorph] / [drawShape] с масштабом под размер.
 */
object ReachShapes {
    val circle = RoundedPolygon.circle(numVertices = 8)
    val cookie9 = RoundedPolygon.star(9, innerRadius = 0.82f, rounding = CornerRounding(0.25f))
    val cookie4 = RoundedPolygon.star(4, innerRadius = 0.62f, rounding = CornerRounding(0.4f))
    val softBurst = RoundedPolygon.star(10, innerRadius = 0.76f, rounding = CornerRounding(0.12f))
    val sunny = RoundedPolygon.star(8, innerRadius = 0.86f, rounding = CornerRounding(0.12f))
    val pentagon = RoundedPolygon(5, rounding = CornerRounding(0.3f))
    val pill = RoundedPolygon.rectangle(width = 2f, height = 1.25f, rounding = CornerRounding(0.62f))
    /** Мягкий клевер: впадины неглубокие, чтобы значок внутри плашки не выходил за край. */
    val clover4 = RoundedPolygon.star(4, innerRadius = 0.8f, rounding = CornerRounding(0.35f))

    /** Последовательность индикатора загрузки; последняя фигура перетекает обратно в первую. */
    val loading: List<RoundedPolygon> = listOf(softBurst, cookie9, pentagon, pill, sunny, cookie4)
}

/** Морфинги по кругу: каждая фигура в следующую, последняя — в первую. */
fun cyclicMorphs(shapes: List<RoundedPolygon>): List<Morph> =
    shapes.indices.map { Morph(shapes[it], shapes[(it + 1) % shapes.size]) }

/**
 * Переиспользуемый путь для покадровой отрисовки: [Morph.toPath] перезаписывает один и тот же
 * `android.graphics.Path`, а [compose] — обёртка над ним же, без новых объектов на кадр.
 */
class ShapePath {
    private val native = android.graphics.Path()
    val compose: Path = native.asComposePath()

    fun of(morph: Morph, progress: Float): Path = compose.also { morph.toPath(progress, native) }
    fun of(polygon: RoundedPolygon): Path = compose.also { polygon.toPath(native) }
}

/**
 * Рисует фигуру из [path] (в координатах радиуса 1) по центру области: радиус — половина меньшей
 * стороны, умноженная на [shapeScale], поворот — [rotation] градусов вокруг центра.
 */
fun DrawScope.drawShapePath(path: Path, color: Color, shapeScale: Float = 1f, rotation: Float = 0f) {
    val radius = size.minDimension / 2f * shapeScale
    translate(center.x, center.y) {
        rotate(rotation, pivot = Offset.Zero) {
            scale(radius, radius, pivot = Offset.Zero) {
                drawPath(path, color)
            }
        }
    }
}

/**
 * Фигура как Compose [Shape] — для `clip`/`background` (плашки иконок, кнопки). [rotation] в градусах
 * поворачивает фигуру (у пятиугольника вершина по умолчанию смотрит вправо, −90° — вверх).
 */
class PolygonShape(private val polygon: RoundedPolygon, private val rotation: Float = 0f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = polygon.toPath()
        path.transform(
            Matrix().apply {
                setRotate(rotation)
                postScale(size.width / 2f, size.height / 2f)
                postTranslate(size.width / 2f, size.height / 2f)
            },
        )
        return Outline.Generic(path.asComposePath())
    }
}
