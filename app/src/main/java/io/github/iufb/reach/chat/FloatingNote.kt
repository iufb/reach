package io.github.iufb.reach.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.media.AudioState
import io.github.iufb.reach.ui.theme.ReachMotion
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Плавающий кружок (#515): играющий кружок ушёл из ленты при прокрутке — он продолжает играть в
 * маленьком круге поверх ленты. Круг перетаскивается и прилипает к ближайшему углу; тап — [onOpen]
 * (к сообщению). Пропадает, как только кружок снова в ленте.
 *
 * Появляется, только если текущий кружок уже был виден в ленте: когда очередь сама перешла к
 * следующему и лента едет к нему, круг не мигает.
 */
@Composable
internal fun BoxScope.FloatingNote(
    listState: LazyListState,
    /** Индекс элемента ленты с играющим кружком; -1 — его нет среди загруженных. */
    noteIndex: Int,
    playback: AudioState,
    contentPadding: PaddingValues,
    onOpen: (messageId: Long) -> Unit,
) {
    val track = playback.track?.takeIf { it.isVideoNote }
    val messageId = track?.messageId
    val index by rememberUpdatedState(noteIndex)
    val onScreen by remember(listState, messageId) {
        derivedStateOf {
            messageId != null && index >= 0 && listState.layoutInfo.visibleItemsInfo.any { it.index == index }
        }
    }
    var seen by remember(messageId) { mutableStateOf(false) }
    LaunchedEffect(onScreen) { if (onScreen) seen = true }
    val shown = messageId != null && seen && !onScreen

    var container by remember { mutableStateOf(IntSize.Zero) }
    Box(Modifier.matchParentSize().onSizeChanged { container = it })
    if (container == IntSize.Zero) return

    val density = LocalDensity.current
    val corners = with(density) {
        val side = FLOATING_SIZE.toPx()
        val margin = FLOATING_MARGIN.toPx()
        val top = contentPadding.calculateTopPadding().toPx() + NOW_PLAYING_ROOM.toPx() + margin
        val bottom = container.height - contentPadding.calculateBottomPadding().toPx() - margin - side
        val start = margin
        val end = container.width - margin - side
        listOf(Offset(end, top), Offset(start, top), Offset(end, bottom), Offset(start, bottom))
    }
    val position = remember { Animatable(corners.first(), Offset.VectorConverter) }
    val scope = rememberCoroutineScope()
    // Пока круг скрыт, держим его в выбранном углу: размеры ленты могли измениться
    var corner by remember { mutableStateOf(0) }
    LaunchedEffect(corners, shown) { if (!shown) position.snapTo(corners[corner]) }

    AnimatedVisibility(
        visible = shown,
        modifier = Modifier.offset { IntOffset(position.value.x.roundToInt(), position.value.y.roundToInt()) },
        enter = fadeIn(ReachMotion.defaultEffects()) + scaleIn(ReachMotion.defaultSpatial(), initialScale = 0.4f),
        exit = fadeOut(ReachMotion.fastEffects()) + scaleOut(ReachMotion.fastEffects(), targetScale = 0.4f),
    ) {
        val id = messageId ?: return@AnimatedVisibility
        Box(
            Modifier
                .size(FLOATING_SIZE)
                .shadow(FLOATING_ELEVATION, CircleShape)
                .clip(CircleShape)
                .pointerInput(corners) {
                    detectDragGestures(
                        onDrag = { change, drag ->
                            change.consume()
                            scope.launch { position.snapTo(position.value + drag) }
                        },
                        onDragEnd = {
                            corner = corners.indices.minBy { (corners[it] - position.value).getDistance() }
                            scope.launch { position.animateTo(corners[corner], ReachMotion.defaultSpatial()) }
                        },
                    )
                }
                .clickable(role = Role.Button) { onOpen(id) },
        ) {
            QueueNoteSurface()
            val progress = playback.progress
            Canvas(Modifier.fillMaxSize()) {
                val stroke = FLOATING_RING.toPx()
                val inset = stroke / 2 + 2.dp.toPx()
                val arc = Size(size.width - inset * 2, size.height - inset * 2)
                drawArc(Color.White.copy(alpha = 0.35f), 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
                drawArc(Color.White, -90f, 360f * progress, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
    }
}

private val FLOATING_SIZE = 120.dp
private val FLOATING_MARGIN = 12.dp
private val FLOATING_RING = 3.dp
private val FLOATING_ELEVATION = 8.dp
/** Плашка «сейчас играет» под шапкой не входит в отступ ленты — круг не прячем под неё. */
private val NOW_PLAYING_ROOM = 64.dp
