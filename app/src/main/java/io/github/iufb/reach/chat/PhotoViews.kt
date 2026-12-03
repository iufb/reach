package io.github.iufb.reach.chat

import androidx.compose.animation.core.Animatable
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.iufb.reach.media.ExportedMedia
import io.github.iufb.reach.media.rememberMediaExport
import io.github.iufb.reach.ui.components.PillHeight
import kotlinx.coroutines.delay
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlin.coroutines.resume
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import android.view.ViewTreeObserver
import android.view.View
import kotlin.math.max
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import io.github.iufb.reach.R
import io.github.iufb.reach.chats.PhotoInfo
import io.github.iufb.reach.chats.VideoInfo
import io.github.iufb.reach.media.MediaKind
import io.github.iufb.reach.media.currentAutoDownloadRules
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.ui.graphics.drawscope.clipRect

/**
 * Фото в пузыре: сразу миниатюра (размытая), поверх — превью нужного размера.
 * Пропорции известны заранее, поэтому пузырь не прыгает при загрузке.
 * [autoDownload] — слушаться правил автозагрузки фото (постеры видео и GIF грузятся всегда:
 * это маленькие миниатюры); если качать нельзя — миниатюра и кнопка скачивания с размером.
 */
@Composable
internal fun PhotoThumbnail(photo: PhotoInfo, modifier: Modifier = Modifier, square: Boolean = false, autoDownload: Boolean = true) {
    val ratio = if (square) {
        1f
    } else if (photo.width > 0 && photo.height > 0) {
        (photo.width.toFloat() / photo.height).coerceIn(MIN_RATIO, MAX_RATIO)
    } else {
        1f
    }
    val rules = currentAutoDownloadRules()
    var requested by remember(photo.preview) { mutableStateOf(false) }
    val load = !autoDownload || photo.downloaded || requested || rules.allows(MediaKind.Photo, photo.size)
    val painter = rememberAsyncImagePainter(if (load) photo.preview else null)
    val state by painter.state.collectAsState()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (state !is AsyncImagePainter.State.Success) {
            photo.minithumbnail?.let {
                AsyncImage(it, null, Modifier.fillMaxSize().blur(8.dp), contentScale = ContentScale.Crop)
            }
        }
        Image(painter, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (!load && photo.preview != null) {
            DownloadBadge(photo.size, onClick = { requested = true })
        } else if (photo.preview != null) {
            when (state) {
                is AsyncImagePainter.State.Loading -> MediaProgress(progress = null)
                is AsyncImagePainter.State.Error -> Text(stringResource(R.string.photo_load_error), style = MaterialTheme.typography.labelMedium)
                else -> Unit
            }
        }
    }
}

/** Что листается в полноэкранном просмотре: фото и видео (альбомы бывают смешанными). */
sealed interface ViewerItem {
    /**
     * Откуда открыто — ключ миниатюры для перехода (#472): сообщение, а не файл, иначе одинаковые картинки
     * делят один ключ и полёт идёт из чужой миниатюры. `null` — по файлу.
     */
    val source: String?

    data class Photo(val photo: PhotoInfo, override val source: String? = null) : ViewerItem
    data class Video(val video: VideoInfo, override val source: String? = null) : ViewerItem
    data class Animation(val animation: VideoInfo, override val source: String? = null) : ViewerItem
}

/** Просмотр одних фото (аватарки в профиле). */
@Composable
internal fun PhotoViewer(photos: List<PhotoInfo>, initial: Int, source: String? = null, onDismiss: () -> Unit) =
    MediaViewer(photos.map { ViewerItem.Photo(it, source) }, initial, onDismiss)

/**
 * Полноэкранный просмотр как в Telegram iOS: листание между [items], у фото — зум щипком и двойным тапом,
 * у видео — плеер. Сверху стеклянные кнопки: закрыть, «N из M», поделиться и сохранить в галерею.
 * Тап прячет и показывает кнопки; свайп вниз закрывает, фон при этом гаснет вслед за пальцем.
 * Цвета не зависят от темы: просмотр всегда на чёрном.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaViewer(items: List<ViewerItem>, initial: Int, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val startPage = initial.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    // Откуда вылетаем (#445): границы миниатюры на экране; нет миниатюры — просто проявляемся
    val source = remember { items.getOrNull(startPage)?.let { MediaTransitions.bounds[it.transitionKey] } }
    // 0 — медиа в границах миниатюры, 1 — во весь экран
    val progress = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<ThumbBounds?>(null) }
    val pager = rememberPagerState(initialPage = startPage) { items.size }
    val currentDismiss by rememberUpdatedState(onDismiss)
    // Закрытие — обратно в миниатюру текущего медиа, если она на экране; иначе затухание
    val dismiss: () -> Unit = {
        if (!closing) {
            closing = true
            target = items.getOrNull(pager.currentPage)?.let { MediaTransitions.bounds[it.transitionKey] }
            scope.launch {
                progress.animateTo(0f, tween(CLOSE_MS, easing = FastOutSlowInEasing))
                MediaTransitions.hidden = null
                // Миниатюра проявится только в следующем кадре окна чата, а окно просмотра пропадает сразу,
                // как только его убрали из композиции: между ними был кадр без картинки — она мигала.
                // Держим просмотр (он сейчас ровно поверх миниатюры), пока окно чата не отрисует её
                repeat(CLOSE_HANDOFF_FRAMES) { withFrameNanos { } }
                currentDismiss()
            }
        }
    }
    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Своё затемнение и свой полёт: системные затемнение и анимация окна не нужны
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
        }
        var chrome by remember { mutableStateOf(true) }
        // Насколько медиа утянуто вниз жестом закрытия, px
        val drag = remember { mutableFloatStateOf(0f) }
        val toggleChrome = { chrome = !chrome }
        val onDrag = { dy: Float -> drag.floatValue = dy }
        val dialogView = LocalView.current
        LaunchedEffect(Unit) {
            // Окно диалога появляется на экране заметно позже первой отрисовки: полёт начинаем, когда оно
            // получило фокус (уже видно), иначе начало полёта пропадает и открытие выглядит рывком
            withTimeoutOrNull(WINDOW_SHOW_TIMEOUT_MS) { dialogView.awaitWindowFocus() }
            withFrameNanos { }
            progress.animateTo(1f, tween(OPEN_MS, easing = FastOutSlowInEasing))
        }
        // Миниатюра открытого медиа скрыта, пока оно в просмотре; пролистали — показывается прежняя
        LaunchedEffect(pager) {
            snapshotFlow { pager.currentPage }.collect { if (!closing) MediaTransitions.hidden = items.getOrNull(it)?.transitionKey }
        }
        DisposableEffect(Unit) { onDispose { MediaTransitions.hidden = null } }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = constraints.maxWidth.toFloat()
            val height = constraints.maxHeight.toFloat()
            val dragFraction = { (abs(drag.floatValue) / (height * DISMISS_FRACTION * 2)).coerceIn(0f, 1f) }
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(VIEWER_BACKGROUND, alpha = progress.value * (1f - dragFraction() * DRAG_FADE)) },
            )
            val bounds = if (closing) target else source
            val item = items.getOrNull(pager.currentPage)
            Box(
                Modifier
                    .fillMaxSize()
                    // Окно, в котором видно медиа: от миниатюры (со скруглением) до всего экрана
                    .drawWithContent {
                        val p = progress.value
                        if (bounds == null || p >= 1f) {
                            drawContent()
                        } else {
                            val screen = Rect(0f, 0f, width, height)
                            val rect = lerp(bounds.rect, screen, p)
                            val corner = bounds.corner * (1f - p)
                            val path = Path().apply { addRoundRect(RoundRect(rect, CornerRadius(corner))) }
                            // Миниатюра частично под шапкой: в начале открытия и в конце закрытия медиа тоже под ней
                            val visible = lerp(bounds.clip ?: screen, screen, p)
                            clipRect(visible.left, visible.top, visible.right, visible.bottom) {
                                clipPath(path) { this@drawWithContent.drawContent() }
                            }
                        }
                    }
                    // Медиа вписано в экран; в начале полёта оно увеличено ровно так, чтобы закрыть миниатюру
                    .graphicsLayer {
                        val p = progress.value
                        if (bounds == null) {
                            alpha = p
                        } else {
                            val fit = fittedSize(item, bounds, width, height)
                            val startScale = max(bounds.rect.width / fit.width, bounds.rect.height / fit.height)
                            val scale = startScale + (1f - startScale) * p
                            scaleX = scale
                            scaleY = scale
                            val k = 1f - p
                            translationX = k * (bounds.rect.center.x - width / 2f)
                            translationY = k * (bounds.rect.center.y - height / 2f - scale * drag.floatValue)
                        }
                    },
            ) {
                HorizontalPager(pager, Modifier.fillMaxSize(), key = { it }, userScrollEnabled = !closing) { page ->
                    when (val pageItem = items[page]) {
                        is ViewerItem.Photo -> ZoomableImage(pageItem.photo, dismiss, toggleChrome, onDrag)
                        is ViewerItem.Video -> VideoPage(pageItem.video, active = page == pager.settledPage, dismiss, onDrag = onDrag)
                        is ViewerItem.Animation -> VideoPage(pageItem.animation, active = page == pager.settledPage, dismiss, gif = true, onDrag = onDrag)
                    }
                }
            }
            val chromeAlpha by animateFloatAsState(if (chrome) 1f else 0f, tween(CHROME_FADE_MS), label = "chrome")
            ViewerTopBar(
                item = item,
                counter = if (items.size > 1) stringResource(R.string.viewer_counter, pager.currentPage + 1, items.size) else null,
                onClose = dismiss,
                modifier = Modifier.graphicsLayer { alpha = chromeAlpha * progress.value * (1f - dragFraction()) },
                enabled = chrome && !closing,
            )
        }
    }
}

/** Дождаться, пока окно этого View получит фокус — значит, оно уже на экране. */
private suspend fun View.awaitWindowFocus() {
    if (hasWindowFocus()) return
    suspendCancellableCoroutine { continuation ->
        val listener = object : ViewTreeObserver.OnWindowFocusChangeListener {
            override fun onWindowFocusChanged(hasFocus: Boolean) {
                if (hasFocus) {
                    viewTreeObserver.removeOnWindowFocusChangeListener(this)
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
        }
        viewTreeObserver.addOnWindowFocusChangeListener(listener)
        continuation.invokeOnCancellation { viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
    }
}

/** Размер медиа, вписанного в экран; пропорции неизвестны — как у миниатюры. */
private fun fittedSize(item: ViewerItem?, bounds: ThumbBounds, width: Float, height: Float): Size {
    val (w, h) = when (item) {
        is ViewerItem.Photo -> item.photo.width to item.photo.height
        is ViewerItem.Video -> item.video.width to item.video.height
        is ViewerItem.Animation -> item.animation.width to item.animation.height
        null -> 0 to 0
    }
    val ratio = if (w > 0 && h > 0) w.toFloat() / h else bounds.rect.width / bounds.rect.height.coerceAtLeast(1f)
    return if (ratio > width / height) Size(width, width / ratio) else Size(height * ratio, height)
}

/** Верх просмотра: закрыть, счётчик, поделиться и сохранить; под кнопками — короткое сообщение об итоге. */
@Composable
private fun ViewerTopBar(item: ViewerItem?, counter: String?, onClose: () -> Unit, modifier: Modifier, enabled: Boolean) {
    val context = LocalContext.current
    val export = rememberMediaExport()
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<String?>(null) }
    val savedText = stringResource(R.string.viewer_saved)
    val failedText = stringResource(R.string.viewer_save_failed)
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(NOTICE_MS)
            notice = null
        }
    }
    Box(
        modifier
            .fillMaxWidth()
            // Мягкое затемнение под кнопками: на светлом фото белые иконки иначе теряются
            .drawBehind {
                val bottom = size.height * SCRIM_EXTENT
                drawRect(
                    Brush.verticalGradient(0f to VIEWER_SCRIM, 0.55f to VIEWER_SCRIM.copy(alpha = VIEWER_SCRIM.alpha / 3f), 1f to Color.Transparent, endY = bottom),
                    size = Size(size.width, bottom),
                )
            }
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            // Высота — по кнопкам: сообщение ниже не должно растягивать шапку и сдвигать их
            .height(PillHeight),
    ) {
        ViewerButton(R.drawable.ic_close, stringResource(R.string.back), enabled, Modifier.align(Alignment.CenterStart), onClick = onClose)
        if (counter != null) {
            Text(
                counter,
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(VIEWER_PILL)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                color = VIEWER_CONTENT,
                style = MaterialTheme.typography.titleSmall,
            )
        }
        val media = item?.exported()
        if (media != null) {
            Row(
                Modifier.align(Alignment.CenterEnd).clip(RoundedCornerShape(percent = 50)).background(VIEWER_PILL),
            ) {
                ViewerButton(R.drawable.ic_share, stringResource(R.string.viewer_share), enabled, background = false) {
                    scope.launch { export.shareIntent(media)?.let(context::startActivity) ?: run { notice = failedText } }
                }
                ViewerButton(R.drawable.ic_download, stringResource(R.string.viewer_save), enabled, background = false) {
                    scope.launch { notice = if (export.save(media)) savedText else failedText }
                }
            }
        }
        notice?.let {
            Text(
                it,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .wrapContentHeight(unbounded = true)
                    .offset(y = PillHeight + 16.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(VIEWER_PILL)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                color = VIEWER_CONTENT,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Круглая кнопка просмотра: белый значок, по умолчанию на полупрозрачном круге. */
@Composable
private fun ViewerButton(
    @DrawableRes icon: Int,
    description: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    background: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(PillHeight)
            .clip(CircleShape)
            .then(if (background) Modifier.background(VIEWER_PILL) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(22.dp), tint = VIEWER_CONTENT)
    }
}

/** Файл для «поделиться» и «сохранить»: у фото — оригинал (или превью), у видео и GIF — сам ролик. */
private fun ViewerItem.exported(): ExportedMedia? = when (this) {
    is ViewerItem.Photo -> (photo.full ?: photo.preview)?.let { ExportedMedia(it, isVideo = false) }
    is ViewerItem.Video -> ExportedMedia(video.file, isVideo = true)
    is ViewerItem.Animation -> ExportedMedia(animation.file, isVideo = true)
}

/**
 * Картинка с зумом. Жесты отдаются листанию, пока фото не увеличено и палец идёт вбок;
 * вертикальный жест без зума тянет фото и закрывает просмотр. [onTap] — показать / спрятать кнопки,
 * [onDrag] — на сколько px фото утянуто к закрытию: для фона и полёта обратно в миниатюру.
 */
@Composable
private fun ZoomableImage(photo: PhotoInfo, onDismiss: () -> Unit, onTap: () -> Unit, onDrag: (Float) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val dismissY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val slop = LocalViewConfiguration.current.touchSlop
    LaunchedEffect(dismissY) {
        snapshotFlow { dismissY.value }.collect { onDrag(it) }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        scale = if (scale > 1f) 1f else DOUBLE_TAP_SCALE
                        offset = Offset.Zero
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var total = Offset.Zero
                    var dismissing = false
                    do {
                        val event = awaitPointerEvent()
                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan()
                        val multiTouch = event.changes.count { it.pressed } > 1
                        if (multiTouch || scale > 1f) {
                            scale = (scale * zoom).coerceIn(1f, MAX_SCALE)
                            val viewport = Size(size.width.toFloat(), size.height.toFloat())
                            offset = if (scale == 1f) Offset.Zero else clampPan(offset + pan, scale, fitInside(photo.width, photo.height, viewport), viewport)
                            event.changes.forEach { it.consume() }
                        } else {
                            total += pan
                            if (!dismissing && total.getDistance() > slop && abs(total.y) > abs(total.x)) dismissing = true
                            if (dismissing) {
                                scope.launch { dismissY.snapTo(dismissY.value + pan.y) }
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    if (dismissing) {
                        if (abs(dismissY.value) > size.height * DISMISS_FRACTION) onDismiss()
                        else scope.launch { dismissY.animateTo(0f) }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val painter = rememberAsyncImagePainter(photo.full ?: photo.preview)
        val state by painter.state.collectAsState()
        val transform = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
            translationX = offset.x
            translationY = offset.y + dismissY.value
        }
        // Пока оригинал грузится — превью или миниатюра; двигается вместе с жестом
        if (state !is AsyncImagePainter.State.Success) {
            AsyncImage(photo.preview ?: photo.minithumbnail, null, Modifier.fillMaxSize().then(transform), contentScale = ContentScale.Fit)
        }
        Image(painter, null, Modifier.fillMaxSize().then(transform), contentScale = ContentScale.Fit)
        if (state is AsyncImagePainter.State.Loading) MediaProgress(progress = null)
        if (state is AsyncImagePainter.State.Error) Text(stringResource(R.string.photo_load_error), color = VIEWER_CONTENT)
    }
}

/** Фото [width]×[height], вписанное в [viewport] (`ContentScale.Fit`); размер неизвестен — весь экран. */
internal fun fitInside(width: Int, height: Int, viewport: Size): Size {
    if (width <= 0 || height <= 0) return viewport
    val ratio = width.toFloat() / height
    return if (ratio > viewport.width / viewport.height) Size(viewport.width, viewport.width / ratio) else Size(viewport.height * ratio, viewport.height)
}

/**
 * Сдвиг увеличенного фото (#576): край не заходит внутрь экрана. По оси, где фото в [scale] раз
 * всё ещё уже экрана, — по центру.
 */
internal fun clampPan(offset: Offset, scale: Float, content: Size, viewport: Size): Offset {
    val maxX = ((content.width * scale - viewport.width) / 2f).coerceAtLeast(0f)
    val maxY = ((content.height * scale - viewport.height) / 2f).coerceAtLeast(0f)
    return Offset(offset.x.within(maxX), offset.y.within(maxY))
}

/** В пределах ±[limit]; без запаса — ровно 0 (не −0: так сравнения не путаются). */
private fun Float.within(limit: Float): Float = if (limit == 0f) 0f else coerceIn(-limit, limit)

private val VIEWER_BACKGROUND = Color.Black
internal val VIEWER_CONTENT = Color.White
// Тёмная подложка пилюль: белые иконки читаются и на светлом, и на тёмном фото
/** Подложка кнопок просмотра поверх медиа (и плашки видео, #487). */
internal val VIEWER_PILL = Color.Black.copy(alpha = 0.32f)
private val VIEWER_SCRIM = Color.Black.copy(alpha = 0.42f)
// Градиент уходит ниже панели — во столько раз от её высоты (со статус-баром)
private const val SCRIM_EXTENT = 1.6f
private const val DRAG_FADE = 0.85f
private const val CHROME_FADE_MS = 180
/** Полёт из миниатюры и обратно — по записи Telegram iOS. */
private const val OPEN_MS = 280
private const val CLOSE_MS = 240
/** Кадров, которые просмотр ещё держится поверх уже видимой миниатюры при закрытии (передача без мигания). */
private const val CLOSE_HANDOFF_FRAMES = 3
private const val WINDOW_SHOW_TIMEOUT_MS = 500L
private const val NOTICE_MS = 2_000L

internal const val MIN_RATIO = 0.6f
internal const val MAX_RATIO = 2f
private const val MAX_SCALE = 5f
private const val DOUBLE_TAP_SCALE = 2.5f
internal const val DISMISS_FRACTION = 0.2f
