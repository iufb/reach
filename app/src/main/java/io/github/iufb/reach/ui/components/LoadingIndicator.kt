package io.github.iufb.reach.ui.components

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.ui.shapes.ReachShapes
import io.github.iufb.reach.ui.shapes.ShapePath
import io.github.iufb.reach.ui.shapes.cyclicMorphs
import io.github.iufb.reach.ui.shapes.drawShapePath
import io.github.iufb.reach.ui.theme.ReachTheme
import kotlin.math.floor

/**
 * Индикатор загрузки Material 3 Expressive (ADR-0016) вместо бесконечного кругового спиннера:
 * фигура по кругу перетекает через [ReachShapes.loading] и поворачивается на каждом шаге.
 * Для ожиданий до нескольких секунд; прогресс с процентом рисуется иначе.
 *
 * При выключенных системных анимациях — неподвижное «печенье».
 */
@Composable
fun LoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = ReachTheme.colors.accent,
    size: Dp = INDICATOR_SIZE,
) = MorphingIndicator(modifier.size(size), color, container = null, shapeScale = FREE_SCALE)

/** То же в круглом тонированном контейнере — для центра пустого экрана поверх контента. */
@Composable
fun ContainedLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = ReachTheme.colors.accent,
    containerColor: Color = color.copy(alpha = CONTAINER_ALPHA),
    size: Dp = CONTAINER_SIZE,
) = MorphingIndicator(modifier.size(size), color, containerColor, shapeScale = CONTAINED_SCALE)

@Composable
private fun MorphingIndicator(modifier: Modifier, color: Color, container: Color?, shapeScale: Float) {
    val animate = rememberAnimationsEnabled()
    val morphs = remember { cyclicMorphs(ReachShapes.loading) }
    val path = remember { ShapePath() }
    val transition = rememberInfiniteTransition(label = "loading")
    // Номер шага с дробной частью; читается только в отрисовке, без рекомпозиций
    val step = transition.animateFloat(
        initialValue = 0f,
        targetValue = morphs.size.toFloat(),
        animationSpec = infiniteRepeatable(tween(morphs.size * STEP_MS, easing = LinearEasing)),
        label = "step",
    )
    Canvas(modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }) {
        if (container != null) drawCircle(container)
        if (!animate) {
            drawShapePath(path.of(ReachShapes.cookie9), color, shapeScale)
            return@Canvas
        }
        val value = step.value
        val index = floor(value).toInt()
        val t = MORPH_EASING.transform(value - index)
        val rotation = (index + t) * STEP_ROTATION + value * DRIFT_ROTATION
        drawShapePath(path.of(morphs[index % morphs.size], t), color, shapeScale, rotation)
    }
}

/** Системное «Масштаб длительности анимации» не выключено (Спец. возможности → «Убрать анимации»). */
@Composable
fun rememberAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
}

// Размеры из спецификации M3 Expressive: индикатор 38 dp, контейнер 48 dp
private val INDICATOR_SIZE = 38.dp
private val CONTAINER_SIZE = 48.dp
private const val FREE_SCALE = 0.86f
private const val CONTAINED_SCALE = 0.6f
private const val CONTAINER_ALPHA = 0.14f
/** Один морфинг: быстро в начале и мягко в конце, затем короткая пауза в форме. */
private const val STEP_MS = 650
private val MORPH_EASING = CubicBezierEasing(0.3f, 0f, 0f, 1f)
/**
 * Поворот за шаг (вместе с морфингом) и медленный постоянный дрейф между шагами. Сумма за шаг
 * (120°) × 6 фигур = 720°: на стыке цикла поворот не скачет.
 */
private const val STEP_ROTATION = 100f
private const val DRIFT_ROTATION = 20f
