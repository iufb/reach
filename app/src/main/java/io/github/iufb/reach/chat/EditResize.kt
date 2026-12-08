package io.github.iufb.reach.chat

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import io.github.iufb.reach.ui.components.rememberAnimationsEnabled
import io.github.iufb.reach.ui.theme.ReachMotion
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Высота поля ввода пружиной при начале и отмене правки (#590): длинное сообщение раскрывает
 * поле плавно, а не за кадр, и лента над полем едет вместе с ним.
 *
 * Анимация только в окне [EDIT_RESIZE_MS] после смены [editKey]; в остальное время высота меняется
 * сразу, без кадра задержки — иначе вернулся бы скачок черновика при открытии чата (#570).
 * Поле растёт вверх: низ стоит на месте, верх (плашка правки) открывается обрезкой.
 */
@Composable
internal fun Modifier.editResize(editKey: Any?): Modifier {
    val enabled = rememberAnimationsEnabled()
    val scope = rememberCoroutineScope()
    val height = remember { Animatable(0f) }
    val holder = remember { ResizeHolder(editKey) }
    if (holder.key != editKey) {
        holder.key = editKey
        holder.switchedAt = SystemClock.uptimeMillis()
    }
    val active = enabled && SystemClock.uptimeMillis() - holder.switchedAt < EDIT_RESIZE_MS
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val target = placeable.height
        val shown = holder.shown
        val h = when {
            shown == null || !active -> {
                if (height.isRunning) scope.launch { height.snapTo(target.toFloat()) }
                target
            }
            target != holder.target -> {
                // Новая цель: пружина от того, что видно сейчас
                val from = if (height.isRunning) height.value else shown.toFloat()
                scope.launch {
                    height.snapTo(from)
                    height.animateTo(target.toFloat(), ReachMotion.defaultEffects())
                }
                from.roundToInt()
            }
            height.isRunning -> height.value.roundToInt()
            else -> target
        }
        holder.target = target
        holder.shown = h
        layout(placeable.width, h) { placeable.place(0, h - placeable.height) }
    }.drawWithContent {
        // Пока высота в пути, содержимое выше видимой части обрезается
        if (holder.shown != holder.target) clipRect { this@drawWithContent.drawContent() } else drawContent()
    }
}

private class ResizeHolder(var key: Any?) {
    var switchedAt = 0L
    var target = 0
    var shown: Int? = null
}

/** Окно после начала или отмены правки, в котором высота поля анимируется. */
private const val EDIT_RESIZE_MS = 700L
