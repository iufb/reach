package io.github.iufb.reach.calls

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.iufb.reach.core.voip.VideoCapturerDevice
import io.github.iufb.reach.core.voip.VideoSinkProxy
import kotlinx.coroutines.launch
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import kotlin.math.roundToInt

/**
 * Видео звонка (#411): рендер WebRTC, подключённый к [sink], пока он на экране. [mirror] — своё
 * фронтальное видео зеркально, как в зеркале; [overlay] — поверх другого видео (своё окошко в углу).
 */
@Composable
fun CallVideoView(sink: VideoSinkProxy, modifier: Modifier = Modifier, mirror: Boolean = false, overlay: Boolean = false, fill: Boolean = true) {
    AndroidView(
        factory = { context ->
            SurfaceViewRenderer(context).apply {
                init(VideoCapturerDevice.getSharedEGLContext(), null)
                setEnableHardwareScaler(true)
                setZOrderMediaOverlay(overlay)
                sink.target = this
            }
        },
        modifier = modifier,
        update = { renderer ->
            renderer.setMirror(mirror)
            renderer.setScalingType(if (fill) RendererCommon.ScalingType.SCALE_ASPECT_FILL else RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        },
        onRelease = { renderer ->
            if (sink.target === renderer) sink.target = null
            renderer.release()
        },
    )
}

/**
 * Своё видео окошком поверх видео собеседника, как в Telegram iOS: в правом верхнем углу, перетаскивается
 * пальцем и после отпускания прилипает к ближайшему углу.
 */
@Composable
fun LocalVideoPip(sink: VideoSinkProxy, mirror: Boolean, top: Int, bottom: Int) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val width = with(density) { PIP_WIDTH.toPx() }
        val height = with(density) { PIP_HEIGHT.toPx() }
        val margin = with(density) { PIP_MARGIN.toPx() }
        val maxX = constraints.maxWidth - width - margin
        val minY = top + margin
        val maxY = constraints.maxHeight - bottom - height - margin
        val position = remember { Animatable(Offset(maxX, minY), Offset.VectorConverter) }
        val scope = rememberCoroutineScope()
        CallVideoView(
            sink,
            mirror = mirror,
            overlay = true,
            modifier = Modifier
                .offset { IntOffset(position.value.x.roundToInt(), position.value.y.roundToInt()) }
                .size(PIP_WIDTH, PIP_HEIGHT)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black)
                .pointerInput(maxX, maxY) {
                    detectDragGestures(
                        onDragEnd = {
                            // К ближайшему углу
                            val x = if (position.value.x + width / 2 < constraints.maxWidth / 2f) margin else maxX
                            val y = if (position.value.y + height / 2 < constraints.maxHeight / 2f) minY else maxY
                            scope.launch { position.animateTo(Offset(x, y), spring(dampingRatio = 0.75f, stiffness = 400f)) }
                        },
                    ) { change, drag ->
                        change.consume()
                        scope.launch { position.snapTo(position.value + drag) }
                    }
                },
        )
    }
}

private val PIP_WIDTH = 110.dp
private val PIP_HEIGHT = 180.dp
private val PIP_MARGIN = 12.dp
