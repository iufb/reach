package io.github.iufb.reach.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.ui.theme.ReachMotion
import kotlin.math.PI
import kotlin.math.sin

/**
 * Линия прогресса Material 3 Expressive (ADR-0016): пройденная часть — волна, пока [waving]
 * (трек играет), остаток — бледный прямой трек после зазора. Остановились — волна пружиной
 * разглаживается в прямую. [progress] читается только при отрисовке — без перекомпоновок.
 * Родственник [io.github.iufb.reach.chat.ProgressRing] (#465).
 */
@Composable
fun WavyProgressLine(
    progress: () -> Float,
    waving: Boolean,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 2.dp,
) {
    val wave = rememberWave(waving)
    Canvas(modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress(), 0f..1f) }) {
        drawWavyLine(progress().coerceIn(0f, 1f), wave, color, trackColor, strokeWidth.toPx(), thumb = null)
    }
}

/**
 * Перемотка Expressive: та же волнистая линия и вертикальный бегунок-пилюля. Тап или перетаскивание
 * двигают [onValueChange], отпустили — [onValueChangeFinished]. Пока тянут, волна гаснет: в прямую
 * линию попасть точнее, а бегунок вытягивается.
 */
@Composable
fun WavySeekBar(
    value: Float,
    onValueChange: (Float) -> Unit,
    waving: Boolean,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    onValueChangeFinished: () -> Unit = {},
    strokeWidth: Dp = 3.dp,
    /** `false` — без бегунка и без перемотки (трек не играет). */
    enabled: Boolean = true,
) {
    var dragging by remember { mutableStateOf(false) }
    val wave = rememberWave(waving && !dragging)
    val thumbGrow by animateFloatAsState(if (dragging) 1f else 0f, ReachMotion.fastSpatial(), label = "thumb")
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    Canvas(
        modifier
            .height(SEEK_TOUCH_HEIGHT)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { change(it.coerceIn(0f, 1f)); finished(); true }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    dragging = true
                    down.consume()
                    change((down.position.x / size.width).coerceIn(0f, 1f))
                    drag(down.id) {
                        it.consume()
                        change((it.position.x / size.width).coerceIn(0f, 1f))
                    }
                    dragging = false
                    finished()
                }
            },
    ) {
        val thumb = if (enabled) Size(THUMB_WIDTH.toPx(), THUMB_HEIGHT.toPx() + THUMB_GROW.toPx() * thumbGrow) else null
        drawWavyLine(value.coerceIn(0f, 1f), wave, color, trackColor, strokeWidth.toPx(), thumb)
    }
}

/** Состояние волны: амплитуда 0…1 (пружина) и бегущая фаза. При выключенных анимациях — всегда прямая. */
private class Wave(val amplitude: State<Float>, val phase: State<Float>)

@Composable
private fun rememberWave(waving: Boolean): Wave {
    val animate = rememberAnimationsEnabled()
    val amplitude = animateFloatAsState(if (waving && animate) 1f else 0f, ReachMotion.defaultEffects(), label = "amplitude")
    val phase = rememberInfiniteTransition(label = "wave").animateFloat(
        0f,
        (2 * PI).toFloat(),
        infiniteRepeatable(tween(WAVE_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    return remember { Wave(amplitude, phase) }
}

private fun DrawScope.drawWavyLine(progress: Float, wave: Wave, color: Color, track: Color, stroke: Float, thumb: Size?) {
    val mid = size.height / 2f
    val start = stroke / 2f
    val end = size.width - stroke / 2f
    val x = start + (end - start) * progress
    val gap = GAP.toPx() + stroke
    val amp = AMPLITUDE.toPx() * wave.amplitude.value
    val wavelength = WAVELENGTH.toPx()
    // Фаза читается, только пока есть волна: прямая линия на паузе не перерисовывается каждый кадр
    val phase = if (amp > 0f) wave.phase.value else 0f
    // Бегунок занимает место: волна и трек расступаются вокруг него
    val activeEnd = if (thumb != null) x - thumb.width / 2f - gap / 2f else x
    val trackStart = if (thumb != null) x + thumb.width / 2f + gap / 2f else x + gap
    if (activeEnd > start) {
        val path = Path()
        var px = start
        path.moveTo(px, mid + amp * sin(2f * PI.toFloat() * px / wavelength - phase))
        while (px < activeEnd) {
            px = minOf(px + STEP_PX, activeEnd)
            path.lineTo(px, mid + amp * sin(2f * PI.toFloat() * px / wavelength - phase))
        }
        drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    if (trackStart < end) {
        drawLine(track, Offset(trackStart, mid), Offset(end, mid), stroke, StrokeCap.Round)
    }
    if (thumb != null) {
        drawRoundRect(
            color,
            topLeft = Offset(x - thumb.width / 2f, mid - thumb.height / 2f),
            size = thumb,
            cornerRadius = CornerRadius(thumb.width / 2f),
        )
    }
}

private val AMPLITUDE = 1.6.dp
private val WAVELENGTH = 16.dp
private val GAP = 3.dp
private const val STEP_PX = 2f
private const val WAVE_MS = 1000
/** Бегунок перемотки — вертикальная пилюля, как у слайдера Expressive; пока тянут — длиннее. */
private val THUMB_WIDTH = 4.dp
private val THUMB_HEIGHT = 16.dp
private val THUMB_GROW = 6.dp
private val SEEK_TOUCH_HEIGHT = 32.dp
