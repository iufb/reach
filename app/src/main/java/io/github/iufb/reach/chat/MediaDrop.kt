package io.github.iufb.reach.chat

import android.content.ClipDescription
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Shader
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import coil3.compose.AsyncImage
import io.github.iufb.reach.ui.components.PillHeight
import io.github.iufb.reach.ui.components.rememberAnimationsEnabled
import io.github.iufb.reach.ui.theme.ReachTheme
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Картинка, перетащенная в чат (#571): превью скриншота из угла экрана (Android 14+) или фото
 * из другого приложения в разделённом экране. «Капля»: пока картинку несут, край поля ввода
 * светится, а ближе к полю из него вытягивается жидкая капля и тянется за пальцем. Брошенная
 * на поле картинка встаёт миниатюрой в строку ввода и уходит вместе с текстом как подпись.
 *
 * Превью под пальцем рисует система, его не уменьшить — анимируется только своё: подсветка,
 * капля и копия картинки, которая после броска летит из точки броска в миниатюру.
 * Всё в координатах корня: события перетаскивания приходят в координатах окна Compose.
 */
@Stable
internal class MediaDropState(private val pullRange: Float, private val overRange: Float) {
    /** Идёт перетаскивание картинки — с той секунды, как палец поднял её, где бы он ни был. */
    var active by mutableStateOf(false)
        internal set
    /** Палец; `null` — вне экрана чата или ещё не двигался. */
    var pointer by mutableStateOf<Offset?>(null)
        internal set
    /** Стекло поля ввода. */
    var field by mutableStateOf<Rect?>(null)
    /** Куда приземлится летящая копия — ячейка под новую миниатюру в поле. */
    var slot by mutableStateOf<Rect?>(null)
    /** Брошенные картинки, которые ещё копируются в кэш: под них в поле уже держится место. */
    var pending by mutableIntStateOf(0)
        internal set
    /** Летящая копия; `null` — ничего не летит. */
    var flight by mutableStateOf<DropFlight?>(null)
        internal set
    /** Счётчик приземлений: каждое пускает волну по полю из [landingX]. */
    var landings by mutableIntStateOf(0)
        private set
    var landingX by mutableFloatStateOf(0f)
        private set

    private val distance: Float
        get() {
            val p = pointer ?: return Float.MAX_VALUE
            val r = this.field ?: return Float.MAX_VALUE
            val dx = max(max(r.left - p.x, 0f), p.x - r.right)
            val dy = max(max(r.top - p.y, 0f), p.y - r.bottom)
            return hypot(dx, dy)
        }

    /** Насколько капля вытянута к пальцу: 0 — далеко, 1 — палец у поля. */
    val pull: Float get() = if (active) (1f - distance / pullRange).coerceIn(0f, 1f) else 0f

    /** Палец совсем рядом с полем — капля дотянулась: отпустить — значит прикрепить. */
    val over: Boolean get() = active && distance <= overRange

    internal fun land(flight: DropFlight) {
        if (this.flight !== flight) return
        landingX = (slot ?: flight.from).center.x
        landings++
        this.flight = null
    }
}

/** Копия брошенной картинки: летит из [from] в [MediaDropState.slot]. */
internal class DropFlight(val model: Any, val from: Rect)

@Composable
internal fun rememberMediaDropState(): MediaDropState {
    val density = LocalDensity.current
    return remember(density) { with(density) { MediaDropState(PULL_RANGE.toPx(), OVER_RANGE.toPx()) } }
}

/**
 * Принимать перетаскиваемые картинки — вешается на весь экран чата: так приходят координаты пальца
 * и вдали от поля, и капля может к нему тянуться. [onDrop] получает картинки, выдала ли система
 * права на их чтение, и `done`, который
 * надо вызвать, когда они скопированы: до тех пор держим права на чтение чужих `content://`.
 */
@Composable
internal fun Modifier.mediaDropTarget(
    state: MediaDropState,
    enabled: Boolean,
    onDrop: (uris: List<Uri>, granted: Boolean, done: () -> Unit) -> Unit,
): Modifier {
    val activity = LocalActivity.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val currentOnDrop by rememberUpdatedState(onDrop)
    val currentEnabled by rememberUpdatedState(enabled)
    val target = remember(state, activity, haptics, density) {
        object : DragAndDropTarget {
            override fun onStarted(event: DragAndDropEvent) {
                state.active = true
            }

            override fun onMoved(event: DragAndDropEvent) {
                val drag = event.toAndroidDragEvent()
                val wasOver = state.over
                state.pointer = Offset(drag.x, drag.y)
                if (!wasOver && state.over) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }

            override fun onExited(event: DragAndDropEvent) {
                state.pointer = null
            }

            override fun onEnded(event: DragAndDropEvent) {
                state.active = false
                state.pointer = null
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                val drag = event.toAndroidDragEvent()
                val at = Offset(drag.x, drag.y)
                state.pointer = at
                // Далеко от поля — не берём: система вернёт превью на место
                if (!state.over) return false
                val clip = drag.clipData ?: return false
                val uris = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
                if (uris.isEmpty()) return false
                val permissions = activity?.requestDragAndDropPermissions(drag)
                val size = with(density) { FLIGHT_FROM.toSize() }
                val from = Rect(at - Offset(size.width / 2, size.height / 2), size)
                state.flight = DropFlight(uris.first(), from)
                state.pending += uris.size
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                currentOnDrop(uris, permissions != null) {
                    state.pending = (state.pending - uris.size).coerceAtLeast(0)
                    permissions?.release()
                }
                return true
            }
        }
    }
    return dragAndDropTarget(
        shouldStartDragAndDrop = { event ->
            currentEnabled && event.mimeTypes().any { ClipDescription.compareMimeTypes(it, "image/*") }
        },
        target = target,
    )
}

/**
 * Подсветка края поля и капля — слой над лентой, под полем ввода. Капля — круги в цвет акцента,
 * слитые размытием и порогом прозрачности (metaball): так «шея» между полем и каплей тянется,
 * а не рвётся.
 */
@Composable
internal fun MediaDropBlob(state: MediaDropState, modifier: Modifier = Modifier) {
    val accent = ReachTheme.colors.accent
    val lively = rememberAnimationsEnabled()
    val glow by animateFloatAsState(
        when {
            !state.active -> 0f
            state.over -> GLOW_OVER
            else -> GLOW_ARMED
        },
        tween(GLOW_MS),
        label = "dropGlow",
    )
    // Капля следует за пальцем каждый кадр, а после броска или отмены втягивается обратно
    val pull = remember { Animatable(0f) }
    val target = if (lively) state.pull else 0f
    LaunchedEffect(target, state.active) {
        if (state.active) pull.snapTo(target) else pull.animateTo(0f, tween(RETRACT_MS, easing = EaseOutCubic))
    }
    val density = LocalDensity.current
    val effect = remember(density) { gooEffect(with(density) { GOO_BLUR.toPx() }) }
    val memo = remember { BlobMemo() }
    Box(
        modifier
            .onGloballyPositioned { memo.origin = it.positionInRoot() }
            .graphicsLayer {
                alpha = glow
                renderEffect = if (glow > 0f) effect else null
            }
            .drawBehind {
                if (glow <= 0f) return@drawBehind
                val field = state.field?.translate(-memo.origin) ?: return@drawBehind
                val pad = RIM.toPx()
                drawRoundRect(
                    accent,
                    topLeft = field.topLeft - Offset(pad, pad),
                    size = Size(field.width + pad * 2, field.height + pad * 2),
                    cornerRadius = CornerRadius(PillHeight.toPx() / 2 + pad),
                )
                state.pointer?.let { memo.pointer = it - memo.origin }
                val k = pull.value
                if (k <= 0f) return@drawBehind
                val p = memo.pointer
                val inset = ANCHOR_INSET.toPx()
                val anchor = Offset(p.x.coerceIn(field.left + inset, max(field.left + inset, field.right - inset)), field.top + ANCHOR_TOP.toPx())
                drawCircle(accent, lerp(NECK_MIN, NECK_MAX, k).toPx(), lerp(anchor, p, NECK_REACH * k))
                drawCircle(accent, lerp(DROP_MIN, DROP_MAX, k).toPx(), lerp(anchor, p, DROP_REACH * k))
            },
    )
}

/** Последнее положение пальца (капля втягивается к полю уже без него) и сдвиг слоя от корня. */
private class BlobMemo {
    var origin = Offset.Zero
    var pointer = Offset.Zero
}

/** Копия брошенной картинки летит в свою ячейку в поле — слой поверх поля ввода. */
@Composable
internal fun MediaDropFlight(state: MediaDropState, modifier: Modifier = Modifier) {
    val flight = state.flight ?: return
    val lively = rememberAnimationsEnabled()
    val progress = remember(flight) { Animatable(0f) }
    LaunchedEffect(flight) {
        if (lively) progress.animateTo(1f, spring(FLIGHT_DAMPING, Spring.StiffnessMediumLow)) else progress.snapTo(1f)
        state.land(flight)
    }
    val memo = remember { BlobMemo() }
    Box(modifier.onGloballyPositioned { memo.origin = it.positionInRoot() }) {
        AsyncImage(
            model = flight.model,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .layout { measurable, constraints ->
                    val to = state.slot ?: flight.from
                    val r = lerpRect(flight.from, to, progress.value).translate(-memo.origin)
                    val placeable = measurable.measure(
                        Constraints.fixed(r.width.roundToInt().coerceAtLeast(1), r.height.roundToInt().coerceAtLeast(1)),
                    )
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(r.left.roundToInt(), r.top.roundToInt()) }
                }
                .graphicsLayer {
                    val t = progress.value.coerceIn(0f, 1f)
                    shape = RoundedCornerShape(lerp(FLIGHT_CORNER_FROM, THUMB_CORNER, t))
                    clip = true
                    shadowElevation = lerp(FLIGHT_ELEVATION, 0.dp, t).toPx()
                },
        )
    }
}

private fun lerpRect(a: Rect, b: Rect, t: Float) = Rect(
    a.left + (b.left - a.left) * t,
    a.top + (b.top - a.top) * t,
    a.right + (b.right - a.right) * t,
    a.bottom + (b.bottom - a.bottom) * t,
)

/** Размытие и порог прозрачности: круги сливаются в одну каплю с чётким краем. */
private fun gooEffect(blurPx: Float) = android.graphics.RenderEffect.createColorFilterEffect(
    ColorMatrixColorFilter(
        ColorMatrix(
            floatArrayOf(
                1f, 0f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f, 0f,
                0f, 0f, 1f, 0f, 0f,
                0f, 0f, 0f, GOO_ALPHA_GAIN, GOO_ALPHA_SHIFT,
            ),
        ),
    ),
    android.graphics.RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.DECAL),
).asComposeRenderEffect()

/** Капля начинает тянуться к пальцу с этого расстояния от поля. */
private val PULL_RANGE = 170.dp
/** Ближе — палец «над полем». */
/** Зона приёма: «очень близко к полю», а не точно на нём — сюда капля уже дотянулась. */
private val OVER_RANGE = 72.dp
private const val GLOW_ARMED = 0.32f
private const val GLOW_OVER = 0.55f
private const val GLOW_MS = 250
private const val RETRACT_MS = 320
private val GOO_BLUR = 7.dp
private const val GOO_ALPHA_GAIN = 22f
/** Смещение альфы в единицах 0..255: порог около 0,45. */
private const val GOO_ALPHA_SHIFT = -10f * 255f
/** Светящийся край выступает из-под стекла поля. */
private val RIM = 3.dp
private val ANCHOR_INSET = 24.dp
private val ANCHOR_TOP = 16.dp
private val DROP_MIN = 10.dp
private val DROP_MAX = 26.dp
private val NECK_MIN = 9.dp
private val NECK_MAX = 15.dp
private const val DROP_REACH = 0.82f
private const val NECK_REACH = 0.42f
/** Примерный размер системного превью под пальцем — отсюда стартует копия. */
private val FLIGHT_FROM = DpSize(64.dp, 120.dp)
private const val FLIGHT_DAMPING = 0.72f
private val FLIGHT_CORNER_FROM = 10.dp
private val FLIGHT_ELEVATION = 12.dp

/** Миниатюра брошенной картинки в строке ввода. */
internal val THUMB_WIDTH = 26.dp
internal val THUMB_HEIGHT = 32.dp
internal val THUMB_CORNER = 6.dp
