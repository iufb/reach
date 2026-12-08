package io.github.iufb.reach.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.style.TextOverflow
import io.github.iufb.reach.ui.theme.ReachMotion
import io.github.iufb.reach.ui.theme.ReachTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Полёт текста из пузыря в поле ввода при правке свайпом (#496). Копия текста летит с места пузыря
 * к тексту поля и по пути сужается или расширяется от ширины пузыря до ширины поля; само поле в это
 * время прячет свой текст ([hidesField]). Длинное сообщение летит целиком, сколько строк покажет
 * поле (#590), — поле при этом раскрывается пружиной ([editResize]).
 *
 * Поле может двигаться во время полёта (раскрывается плашка, поднимается клавиатура), поэтому цель
 * берётся из [field] каждый кадр.
 */
@Stable
internal class EditFlight(private val scope: CoroutineScope) {
    var text by mutableStateOf<String?>(null)
        private set
    internal val progress = Animatable(0f)
    internal var start = Offset.Zero
    /** Ширина текста в пузыре — с неё полёт начинается. */
    internal var startWidth = 0
    internal var width = 0
    /** Слой полёта: координаты, в которых считаются начало и цель. */
    internal var overlay: LayoutCoordinates? = null
    /** Текст поля ввода (внутри отступов). */
    internal var field: LayoutCoordinates? = null
    private var job: Job? = null

    val hidesField: Boolean get() = text != null

    /** Запуск от содержимого пузыря [from]; без слоя или поля полёта нет — правка начнётся как обычно. */
    fun launch(message: String, from: LayoutCoordinates?) {
        val overlay = overlay?.takeIf { it.isAttached } ?: return
        val field = field?.takeIf { it.isAttached } ?: return
        if (from == null || !from.isAttached) return
        val line = message.trim().takeIf { it.isNotEmpty() } ?: return
        start = overlay.localPositionOf(from, Offset.Zero)
        startWidth = from.size.width
        width = field.size.width
        job?.cancel()
        text = line
        job = scope.launch {
            try {
                progress.snapTo(0f)
                progress.animateTo(1f, ReachMotion.defaultSpatial())
            } finally {
                text = null
            }
        }
    }

    /**
     * Ширина текста поля сейчас: в режиме правки поле шире (скрепка прячется), и полёт должен
     * переносить строки как поле в конце, а не как в момент свайпа (#590).
     */
    internal fun targetWidth(): Int = field?.takeIf { it.isAttached }?.size?.width ?: width

    internal fun target(): Offset {
        val overlay = overlay ?: return start
        val field = field?.takeIf { it.isAttached } ?: return start
        return overlay.localPositionOf(field, Offset.Zero)
    }
}

/** `null` — полёта нет (выключены анимации или экран без поля ввода). */
internal val LocalEditFlight = staticCompositionLocalOf<EditFlight?> { null }

@Composable
internal fun rememberEditFlight(): EditFlight {
    val scope = rememberCoroutineScope()
    return remember(scope) { EditFlight(scope) }
}

/** Слой поверх чата, в котором летит текст. */
@Composable
internal fun EditFlightOverlay(flight: EditFlight) {
    Box(Modifier.fillMaxSize().onPlaced { flight.overlay = it }) {
        val text = flight.text ?: return@Box
        Text(
            text,
            modifier = Modifier
                .layout { measurable, _ ->
                    // Ширина — от пузыря к полю: строки переносятся по пути, к концу как в поле
                    val t = flight.progress.value
                    val w = (flight.startWidth + (flight.targetWidth() - flight.startWidth) * t).roundToInt().coerceAtLeast(0)
                    val placeable = measurable.measure(Constraints.fixedWidth(w))
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
                .graphicsLayer {
                    val position = lerp(flight.start, flight.target(), flight.progress.value)
                    translationX = position.x
                    translationY = position.y
                },
            style = MaterialTheme.typography.bodyLarge,
            color = ReachTheme.colors.label,
            maxLines = FIELD_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
