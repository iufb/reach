package io.github.iufb.reach.chat

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import coil3.compose.rememberAsyncImagePainter
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import io.github.iufb.reach.R
import io.github.iufb.reach.ui.theme.ReachMotion
import io.github.iufb.reach.ui.theme.ReachTheme
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Рамка фото на весь экран: картинка [image] вписана в [width]×[height] целиком, по центру.
 * Пока размер картинки неизвестен — квадрат по ширине.
 */
internal fun fitRect(image: Size, width: Float, height: Float): Rect {
    if (image.width <= 0f || image.height <= 0f || !image.width.isFinite() || !image.height.isFinite()) {
        val side = minOf(width, height)
        return Rect((width - side) / 2, (height - side) / 2, (width + side) / 2, (height + side) / 2)
    }
    val scale = minOf(width / image.width, height / image.height)
    val w = image.width * scale
    val h = image.height * scale
    return Rect((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
}

/** Рамка между ячейкой [from] и экраном [to] на шаге [p], сдвинутая вниз на [drag]. */
internal fun previewFrame(from: Rect, to: Rect, p: Float, drag: Float): Rect = Rect(
    lerp(from.left, to.left, p),
    lerp(from.top, to.top + drag, p),
    lerp(from.right, to.right, p),
    lerp(from.bottom, to.bottom + drag, p),
)

/**
 * Предпросмотр фото из скрепки, как в Telegram iOS: фото вырастает из своей ячейки на весь экран,
 * листается вбок, сверху — закрыть и кружок выбора с номером, снизу — подпись и «Отправить».
 * Закрывается ✕, «Назад» или свайпом вниз — фото садится обратно в ячейку. Рамка фото между ячейкой и
 * экраном обрезает картинку по центру, поэтому квадратная миниатюра плавно раскрывается в целое фото.
 *
 * [cellBounds] — где сейчас ячейка фото (координаты этого экрана), `null` — её не видно: тогда фото
 * просто гаснет. [thumbKeys] — ключи миниатюр сетки в кэше Coil: они показываются, пока грузится
 * крупное фото, и переход начинается без пустой рамки.
 */
@Composable
internal fun AttachPreview(
    photos: List<RecentPhoto>,
    start: Int,
    picked: List<Uri>,
    caption: String,
    onCaption: (String) -> Unit,
    cellBounds: (Uri) -> Rect?,
    thumbKeys: Map<Uri, MemoryCache.Key>,
    onShow: (Int) -> Unit,
    onToggle: (Uri) -> Unit,
    onSend: (current: Uri) -> Unit,
    onClosed: () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val drag = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = start) { photos.size }
    var closing by remember { mutableStateOf(false) }
    val current = photos.getOrNull(pager.currentPage)?.uri
    LaunchedEffect(Unit) {
        // Первые кадры тяжёлые (новый пейджер, крупное фото): анимация с них теряла бы начало
        repeat(START_WAIT_FRAMES) { withFrameNanos { } }
        progress.animateTo(1f, ReachMotion.defaultSpatial())
    }
    // Сетка докручивается к листаемому фото: на закрытии ему есть куда сесть
    LaunchedEffect(pager.currentPage) { onShow(pager.currentPage) }
    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            launch { drag.animateTo(0f, ReachMotion.defaultSpatial()) }
            progress.animateTo(0f, ReachMotion.defaultSpatial())
            onClosed()
        }
    }
    BackHandler { close() }

    val density = LocalDensity.current
    val dismissDistance = with(density) { DISMISS_DISTANCE.toPx() }
    val dragState = rememberDraggableState { delta -> scope.launch { drag.snapTo(drag.value + delta) } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        // Фон темнеет с раскрытием и светлеет, пока фото тянут вниз
        // Цветом, а не прозрачностью слоя: без лишнего слоя на каждый кадр свайпа
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val pulled = (abs(drag.value) / (height / 2)).coerceIn(0f, 1f)
                    drawRect(Color.Black.copy(alpha = progress.value.coerceIn(0f, 1f) * (1f - pulled)))
                },
        )
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .fillMaxSize()
                .draggable(
                    dragState,
                    Orientation.Vertical,
                    enabled = !closing,
                    onDragStopped = { velocity ->
                        if (abs(drag.value) > dismissDistance || abs(velocity) > DISMISS_VELOCITY) {
                            close()
                        } else {
                            drag.animateTo(0f, ReachMotion.defaultSpatial())
                        }
                    },
                ),
            userScrollEnabled = !closing,
            beyondViewportPageCount = 1,
            key = { photos[it].uri.toString() },
        ) { page ->
            val uri = photos[page].uri
            val active = page == pager.currentPage
            PreviewImage(
                uri,
                thumbKeys[uri],
                width,
                height,
                // Рамка листаемого фото: из ячейки и обратно; не видно ячейки — остаётся на месте и гаснет.
                // Свайп вниз — только сдвиг слоя ([shift]), рамка при этом не перекладывается
                frame = { image ->
                    val full = fitRect(image, width, height)
                    val cell = if (active) cellBounds(uri) else null
                    if (cell == null || progress.value >= 1f) full else previewFrame(cell, full, progress.value, 0f)
                },
                shift = { if (active) drag.value * progress.value.coerceIn(0f, 1f) else 0f },
                alpha = {
                    if (!active || cellBounds(uri) != null) 1f else progress.value.coerceIn(0f, 1f)
                },
            )
        }
        val number = current?.let { picked.indexOf(it).takeIf { i -> i >= 0 }?.plus(1) }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val pulled = (abs(drag.value) / dismissDistance).coerceIn(0f, 1f)
                    alpha = progress.value.coerceIn(0f, 1f) * (1f - pulled)
                    // Кнопки и подпись не перекрываются: гасим без отдельного буфера во весь экран
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
        ) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PreviewButton(R.drawable.ic_close, stringResource(R.string.close)) { close() }
                Box(Modifier.weight(1f))
                if (current != null) PreviewCheck(number) { onToggle(current) }
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().imePadding()) {
                CaptionBar(caption, onCaption, onSend = { current?.let(onSend) }, onDark = true)
            }
        }
    }
}

/**
 * Одно фото пейджера: крупное фото поверх миниатюры сетки, обрезанное рамкой [frame] по центру.
 * Рамка и прозрачность читаются при раскладке и отрисовке — переход идёт без перекомпоновки.
 */
@Composable
private fun PreviewImage(
    uri: Uri,
    thumbKey: MemoryCache.Key?,
    width: Float,
    height: Float,
    frame: (image: Size) -> Rect,
    shift: () -> Float,
    alpha: () -> Float,
) {
    val context = LocalContext.current
    val request = remember(uri, thumbKey) {
        ImageRequest.Builder(context)
            .data(uri)
            .size(width.roundToInt(), height.roundToInt())
            .placeholderMemoryCacheKey(thumbKey)
            .build()
    }
    val painter = rememberAsyncImagePainter(request)
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                this.alpha = alpha()
                translationY = shift()
            },
    ) {
        Image(
            painter,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.layout { measurable, constraints ->
                val rect = frame(painter.intrinsicSize)
                val placeable = measurable.measure(Constraints.fixed(rect.width.roundToInt().coerceAtLeast(1), rect.height.roundToInt().coerceAtLeast(1)))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(rect.left.roundToInt(), rect.top.roundToInt())
                }
            },
        )
    }
}

/** Кружок выбора в углу предпросмотра: пустой или синий с номером среди отмеченных. */
@Composable
private fun PreviewCheck(number: Int?, onClick: () -> Unit) {
    val colors = ReachTheme.colors
    val description = stringResource(R.string.attach_photo_select)
    val shown by animateFloatAsState(if (number != null) 1f else 0f, ReachMotion.fastSpatial(), label = "previewPick")
    var lastNumber by remember { mutableIntStateOf(1) }
    if (number != null) lastNumber = number
    Box(
        Modifier
            .size(PREVIEW_BUTTON)
            .clip(CircleShape)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics {
                contentDescription = description
                selected = number != null
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(CHECK)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.25f))
                .border(2.dp, Color.White, CircleShape),
        )
        if (shown > 0f) {
            Box(
                Modifier
                    .size(CHECK)
                    .graphicsLayer {
                        scaleX = shown
                        scaleY = shown
                        alpha = shown.coerceIn(0f, 1f)
                    }
                    .clip(CircleShape)
                    .background(colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                Text(lastNumber.toString(), color = colors.onAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun PreviewButton(icon: Int, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(PREVIEW_BUTTON)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(onClickLabel = description, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = description, modifier = Modifier.size(24.dp), tint = Color.White)
    }
}

private val PREVIEW_BUTTON = 44.dp
private val CHECK = 28.dp
/** Свайп вниз дальше этого — закрыть. */
private val DISMISS_DISTANCE = 120.dp
/** Или быстрее этого, px/с. */
private const val DISMISS_VELOCITY = 1500f
private const val START_WAIT_FRAMES = 2
