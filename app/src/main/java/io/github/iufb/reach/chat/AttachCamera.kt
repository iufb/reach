package io.github.iufb.reach.chat

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.iufb.reach.R
import io.github.iufb.reach.media.PhotoCamera
import io.github.iufb.reach.ui.theme.ReachMotion
import kotlinx.coroutines.launch
import java.io.File

/** Новый `PreviewView` для превью камеры: TextureView — обрезается по ячейке и анимируется. */
internal fun cameraPreviewView(context: android.content.Context) = PreviewView(context).apply {
    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
    scaleType = PreviewView.ScaleType.FILL_CENTER
}

/**
 * Размер кадра с пропорциями [aspect] (ширина к высоте), который целиком накрывает [width]×[height],
 * как `FILL_CENTER`. Превью раскладывается в этот размер и обрезается рамкой: тогда в ячейке и на весь
 * экран это один и тот же кадр, а раскрытие — только масштаб слоя, без перекладки `PreviewView` (#621).
 */
internal fun coverSize(width: Float, height: Float, aspect: Float): Size {
    val coverHeight = maxOf(height, width / aspect)
    return Size(coverHeight * aspect, coverHeight)
}

/**
 * Превью потока в рамке родителя: `PreviewView` в пропорциях потока ([PhotoCamera.aspect]), по центру,
 * лишнее обрезается. Стоп-кадр — тот же поток целиком, поэтому ложится точно на живое превью.
 */
@Composable
private fun StreamPreview(camera: PhotoCamera, full: Boolean, size: Size, modifier: Modifier = Modifier, held: Bitmap? = null) {
    val density = LocalDensity.current
    val dpSize = with(density) { DpSize(size.width.toDp(), size.height.toDp()) }
    Box(modifier.requiredSize(dpSize)) {
        AndroidView(
            factory = { context -> cameraPreviewView(context).also { camera.attach(it, full = full) } },
            modifier = Modifier.fillMaxSize(),
        )
        FrozenFrame(held ?: camera.frozen)
    }
}

/**
 * Первая ячейка сетки скрепки, как в Telegram iOS (#421): живое превью задней камеры, значок камеры
 * в углу. Без разрешения — тёмная ячейка со значком; тап запрашивает доступ.
 */
@Composable
internal fun CameraCell(
    camera: PhotoCamera,
    granted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier
            .clipToBounds()
            .background(Color.Black)
            .clickable(onClickLabel = stringResource(R.string.attach_camera), role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (granted) {
            val size = coverSize(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), camera.aspect)
            StreamPreview(camera, full = false, size = size)
        }
        Icon(
            painterResource(R.drawable.ic_camera),
            contentDescription = null,
            modifier = Modifier.align(if (granted) Alignment.TopEnd else Alignment.Center).padding(8.dp).size(if (granted) 24.dp else 32.dp),
            tint = Color.White,
        )
    }
}

/**
 * Камера на весь экран: раскрывается из ячейки [from] (координаты родителя), сворачивается обратно в неё.
 * `PreviewView` всё время в одном размере — кадр потока, накрывающий экран; рамка между ячейкой и
 * экраном — обрезка слоя, кадр в ней — масштаб и сдвиг слоя. Ничего не перекладывается по кадрам, и
 * кадр в рамке на любом шаге тот же, что в ячейке и на весь экран: не прыгает (#621).
 * Сверху — закрыть и вспышка, снизу — спуск и смена камеры. Снимок уходит в [onShot].
 */
@Composable
internal fun FullScreenCamera(
    camera: PhotoCamera,
    from: Rect,
    onClosed: () -> Unit,
    onShot: (File) -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        // Первые кадры тяжёлые (новый PreviewView, перенос потока): анимация с них теряла начало и рамка
        // прыгала из ячейки почти на весь экран. Ждём, пока они пройдут; до старта рамка совпадает с ячейкой
        repeat(START_WAIT_FRAMES) { withFrameNanos { } }
        progress.animateTo(1f, ReachMotion.defaultTween())
    }
    var collapsing by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf<Bitmap?>(null) }
    val collapse: () -> Unit = collapse@{
        if (collapsing) return@collapse
        collapsing = true
        scope.launch {
            // Поток сразу уходит обратно в ячейку, а сворачивается стоп-кадр — весь поток, как при раскрытии.
            // Живое превью на весь экран перерисовывало окно на каждый кадр камеры, и сворачивание шло
            // кадрами по 40–90 мс (#621). Снимок кадра и перенос потока дорогие — пережидаем их до старта
            camera.leaveFull()
            // Свой стоп-кадр: общий гаснет, как только поток пойдёт в ячейке, а сворачиваться ещё долго
            held = camera.frozen
            repeat(START_WAIT_FRAMES) { withFrameNanos { } }
            progress.animateTo(0f, ReachMotion.defaultTween())
            onClosed()
        }
    }
    BackHandler(onBack = collapse)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenWidth = constraints.maxWidth.toFloat()
        val screenHeight = constraints.maxHeight.toFloat()
        val aspect = camera.aspect
        val full = coverSize(screenWidth, screenHeight, aspect)
        // Рамка между ячейкой и экраном на шаге p
        fun frame(p: Float) = Rect(
            lerp(from.left, 0f, p),
            lerp(from.top, 0f, p),
            lerp(from.right, screenWidth, p),
            lerp(from.bottom, screenHeight, p),
        )
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val rect = frame(progress.value)
                    shape = object : Shape {
                        override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rectangle(rect)
                    }
                    clip = true
                }
                .background(Color.Black)
                // Касания не проходят к шторке под камерой
                .clickable(remember { MutableInteractionSource() }, indication = null) {},
            contentAlignment = Alignment.Center,
        ) {
            StreamPreview(
                camera,
                full = true,
                size = full,
                held = held,
                modifier = Modifier.graphicsLayer {
                    val rect = frame(progress.value)
                    val scale = coverSize(rect.width, rect.height, aspect).height / full.height
                    scaleX = scale
                    scaleY = scale
                    translationX = rect.center.x - screenWidth / 2
                    translationY = rect.center.y - screenHeight / 2
                },
            )
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = progress.value }) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CameraButton(R.drawable.ic_close, stringResource(R.string.close), collapse)
                Box(Modifier.weight(1f))
                if (camera.flashAvailable && !camera.front) {
                    CameraButton(
                        if (camera.flash) R.drawable.ic_flash_on else R.drawable.ic_flash_off,
                        stringResource(R.string.video_note_flash),
                        camera::toggleFlash,
                    )
                }
            }
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Shutter(enabled = !camera.capturing) {
                    scope.launch { runCatching { camera.takePhoto() }.onSuccess(onShot) }
                }
                CameraButton(
                    R.drawable.ic_flip_camera,
                    stringResource(R.string.video_note_flip),
                    camera::flip,
                    Modifier.align(Alignment.CenterEnd).padding(end = 32.dp),
                )
            }
        }
    }
}

/** Стоп-кадр поверх превью, пока камера переключается на новый экран ([PhotoCamera.frozen]). */
@Composable
private fun FrozenFrame(frame: Bitmap?) {
    frame ?: return
    // Стоп-кадр — весь поток (`PreviewView` в его пропорциях), поэтому без обрезки
    Image(frame.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
}

@Composable
private fun CameraButton(icon: Int, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(onClickLabel = description, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = description, modifier = Modifier.size(24.dp), tint = Color.White)
    }
}

/** Спуск как в камере iOS: белый круг в белом кольце; во время снимка — приглушён. */
@Composable
private fun Shutter(enabled: Boolean, onClick: () -> Unit) {
    val description = stringResource(R.string.attach_camera_take)
    Box(
        Modifier
            .size(SHUTTER)
            .border(4.dp, Color.White, CircleShape)
            .padding(7.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (enabled) 1f else 0.5f))
            .clickable(enabled = enabled, onClickLabel = description, role = Role.Button, onClick = onClick),
    )
}

private val SHUTTER = 76.dp
private const val START_WAIT_FRAMES = 3
