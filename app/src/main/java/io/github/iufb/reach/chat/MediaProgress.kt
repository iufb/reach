package io.github.iufb.reach.chat

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.R
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import io.github.iufb.reach.ui.components.rememberAnimationsEnabled
import io.github.iufb.reach.ui.theme.ReachMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Загрузка медиа, как в Telegram iOS (#435): тёмный полупрозрачный круг поверх миниатюры, внутри
 * белое кольцо. [progress] 0…1 — доля загрузки, `null` — неизвестна (кольцо просто вращается);
 * [onCancel] — крестик в центре, тап отменяет.
 */
@Composable
internal fun MediaProgress(
    progress: Float?,
    modifier: Modifier = Modifier,
    onCancel: (() -> Unit)? = null,
    cancelDescription: String = stringResource(R.string.upload_cancel),
) {
    Box(
        modifier
            .size(MEDIA_PROGRESS_SIZE)
            .clip(CircleShape)
            .background(MEDIA_PROGRESS_BACKGROUND)
            .then(if (onCancel != null) Modifier.clickable(role = Role.Button, onClickLabel = cancelDescription, onClick = onCancel) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        ProgressRing(progress, Color.White, Modifier.size(MEDIA_PROGRESS_SIZE - 8.dp))
        if (onCancel != null) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = cancelDescription, Modifier.size(20.dp), tint = Color.White)
        }
    }
}

/**
 * Кольцо прогресса без фона. Всегда медленно вращается, как в iOS; при известном [progress] дуга
 * плавно растёт, при `null` — короткая дуга крутится сама.
 *
 * Дуга волнистая, как Wavy progress в Material 3 Expressive (ADR-0016): пока идёт загрузка, по ней
 * бежит волна, а у известного прогресса остаток кольца — бледный прямой трек. Загрузка дошла до конца
 * или анимации в системе выключены — волна плавно разглаживается в обычную дугу.
 */
@Composable
internal fun ProgressRing(progress: Float?, color: Color, modifier: Modifier = Modifier, strokeWidth: Dp = 2.dp) {
    val animate = rememberAnimationsEnabled()
    val transition = rememberInfiniteTransition(label = "ring")
    val rotation = transition.animateFloat(
        0f,
        360f,
        infiniteRepeatable(tween(ROTATION_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "rotation",
    )
    val phase = transition.animateFloat(
        0f,
        TWO_PI,
        infiniteRepeatable(tween(WAVE_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    val sweep by animateFloatAsState((progress ?: INDETERMINATE_SWEEP).coerceIn(MIN_SWEEP, 1f), tween(PROGRESS_MS), label = "sweep")
    val waving = animate && (progress == null || progress < 1f)
    val amplitude by animateFloatAsState(if (waving) 1f else 0f, ReachMotion.defaultEffects(), label = "amplitude")
    val path = remember { Path() }
    Canvas(modifier) {
        val stroke = strokeWidth.toPx()
        val maxAmp = WAVE_AMPLITUDE.toPx()
        val amp = maxAmp * amplitude
        // Место под гребни волны: кольцо чуть меньше рамки
        val radius = size.minDimension / 2f - stroke / 2f - maxAmp
        if (radius <= 0f) return@Canvas
        val waves = max(MIN_WAVES, (2f * PI.toFloat() * radius / WAVELENGTH.toPx()).roundToInt())
        val startDeg = rotation.value - 90f
        val sweepDeg = 360f * sweep
        val gapDeg = Math.toDegrees((TRACK_GAP.toPx() + stroke) / radius.toDouble()).toFloat()
        if (progress != null && sweepDeg + 2 * gapDeg < 360f) {
            drawArc(
                color = color.copy(alpha = color.alpha * TRACK_ALPHA),
                startAngle = startDeg + sweepDeg + gapDeg,
                sweepAngle = 360f - sweepDeg - 2 * gapDeg,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2, radius * 2),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        path.reset()
        val steps = max(8, (sweepDeg / STEP_DEG).roundToInt())
        val start = Math.toRadians(startDeg.toDouble()).toFloat()
        val span = Math.toRadians(sweepDeg.toDouble()).toFloat()
        val wavePhase = phase.value
        for (i in 0..steps) {
            val angle = start + span * i / steps
            val r = radius + amp * sin(waves * angle - wavePhase)
            val x = center.x + r * cos(angle)
            val y = center.y + r * sin(angle)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

internal val MEDIA_PROGRESS_SIZE = 48.dp
private val MEDIA_PROGRESS_BACKGROUND = Color.Black.copy(alpha = 0.45f)
private const val ROTATION_MS = 1200
private const val PROGRESS_MS = 250
private const val INDETERMINATE_SWEEP = 0.28f
private const val MIN_SWEEP = 0.04f
/** Волна: высота гребня, длина волны по дуге, не меньше [MIN_WAVES] на круг; бег волны за [WAVE_MS]. */
private val WAVE_AMPLITUDE = 1.2.dp
private val WAVELENGTH = 9.dp
private const val MIN_WAVES = 8
private const val WAVE_MS = 900
private const val STEP_DEG = 3f
/** Бледный трек остатка и зазор между ним и дугой. */
private const val TRACK_ALPHA = 0.25f
private val TRACK_GAP = 3.dp
private const val TWO_PI = (2 * PI).toFloat()
