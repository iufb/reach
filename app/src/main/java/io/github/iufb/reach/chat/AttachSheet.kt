package io.github.iufb.reach.chat

import android.Manifest
import coil3.memory.MemoryCache
import androidx.compose.foundation.lazy.grid.itemsIndexed
import io.github.iufb.reach.ui.components.GroupedSection
import io.github.iufb.reach.ui.components.GroupedCell
import io.github.iufb.reach.gallery.GalleryDates
import io.github.iufb.reach.gallery.FileRow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.material3.Icon
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.AnimatedVisibility
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import io.github.iufb.reach.R
import io.github.iufb.reach.media.PhotoCamera
import io.github.iufb.reach.ui.components.AccentPillButton
import io.github.iufb.reach.ui.components.GlassScope
import io.github.iufb.reach.ui.components.PillHeight
import io.github.iufb.reach.ui.components.PillIconButton
import io.github.iufb.reach.ui.components.PillTextButton
import io.github.iufb.reach.ui.components.ReachTabBar
import io.github.iufb.reach.ui.components.TabBarHeight
import io.github.iufb.reach.ui.components.TabItem
import io.github.iufb.reach.ui.components.glass
import io.github.iufb.reach.ui.components.glassSource
import io.github.iufb.reach.ui.components.rememberAnimationsEnabled
import io.github.iufb.reach.ui.theme.ReachMotion
import io.github.iufb.reach.ui.theme.ReachTheme
import kotlinx.coroutines.Dispatchers
import io.github.iufb.reach.ui.components.rememberLiveBlurForAnimatedContent
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.min
import kotlin.math.roundToInt

/** Что делать со скрепкой: фото из сетки, системная галерея, файл, опрос (`null` — недоступен). */
internal class AttachActions(
    /** Отмеченные фото с подписью из строки шторки (#618). */
    val onSendPhotos: (photos: List<Uri>, caption: String) -> Unit,
    val onSystemPicker: () -> Unit,
    val onFile: () -> Unit,
    val onPoll: (() -> Unit)?,
    val maxPhotos: Int,
    /** «Недавно отправленные файлы» на странице «Файл». */
    val recentFiles: suspend () -> List<RecentFile>,
    val onResendFile: (RecentFile) -> Unit,
)

/** Страница шторки под вкладкой; «Опрос» не страница, а действие. */
private enum class AttachPage { Gallery, Files }

/** Доступ к фото: полный, только к выбранным пользователем (Android 14+) или никакого. */
private enum class PhotoAccess { Full, Partial, None }

/**
 * Разрешения для сетки фото: Android 14+ — все фото или только выбранные, Android 13 —
 * READ_MEDIA_IMAGES, Android 12 — READ_EXTERNAL_STORAGE (в манифесте до maxSdkVersion 32).
 */
internal val photoPermissions: Array<String> = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun Context.photoAccess(): PhotoAccess {
    fun granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    return when {
        granted(photoPermissions[0]) -> PhotoAccess.Full
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> PhotoAccess.Partial
        else -> PhotoAccess.None
    }
}

/** Фото из MediaStore и когда его добавили (секунды): для подписи месяца в раскрытой шторке. */
internal class RecentPhoto(val uri: Uri, val addedSec: Long)

/**
 * Меню скрепки Telegram iOS (#611): плавающая карточка с сеткой последних фото и стеклянными
 * вкладками внизу (Галерея / Файл / Опрос). Вырастает каплей из скрепки [anchor] и при любом закрытии
 * втекает обратно. [anchor] — рамка скрепки в координатах окна; читается на каждом кадре, потому что
 * скрепка едет вниз вместе с уходящей клавиатурой. Карточка тянется пальцем: вверх — на весь экран
 * (с подписью месяца над сеткой), вниз — закрыть. Тап по фото отмечает его номером; с отмеченными
 * вместо вкладок — «Отправить N», дальше привычное превью с подписью ([SendPhotosDialog]).
 *
 * Рисуется поверх экрана чата, а не отдельным окном: приглушение фона и карточка идут одной пружиной.
 */
@Composable
internal fun AttachSheet(actions: AttachActions, anchor: () -> Rect, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = ReachTheme.colors
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val animated = rememberAnimationsEnabled()
    val dismiss by rememberUpdatedState(onDismiss)

    // 0 — капля в скрепке, 1 — карточка на месте (пружина открытия чуть перелетает 1)
    val morph = remember { Animatable(0f) }
    var settled by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    // Закрытие — сначала карточка втекает в скрепку, потом действие (файл, опрос, отправка)
    fun close(then: (() -> Unit)? = null) {
        if (closing) return
        closing = true
        scope.launch {
            if (animated) morph.animateTo(0f, ReachMotion.defaultEffects()) else morph.snapTo(0f)
            dismiss()
            then?.invoke()
        }
    }

    var access by remember { mutableStateOf(context.photoAccess()) }
    // Доступ могли поменять в настройках системы, пока шторка открыта; перечитываем фото, только если он сменился
    var reloads by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        val now = context.photoAccess()
        if (now != access) access = now
        onPauseOrDispose { }
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = context.photoAccess()
        reloads++
    }
    val askAccess = {
        request.launch(photoPermissions)
    }
    val photos by produceState<List<RecentPhoto>?>(null, access, reloads) {
        value = if (access == PhotoAccess.None) emptyList() else withContext(Dispatchers.IO) { context.contentResolver.recentPhotos() }
    }
    val picked = remember { mutableStateListOf<Uri>() }
    var page by remember { mutableStateOf(AttachPage.Gallery) }
    var caption by remember { mutableStateOf("") }
    // Предпросмотр фото: индекс в списке; где сейчас ячейки фото и их миниатюры в кэше Coil
    var previewIndex by remember { mutableStateOf<Int?>(null) }
    val cellBounds = remember { HashMap<Uri, Rect>() }
    val thumbKeys = remember { HashMap<Uri, MemoryCache.Key>() }
    var gridBounds by remember { mutableStateOf(Rect.Zero) }
    val recentFiles by produceState<List<RecentFile>?>(null) { value = actions.recentFiles() }
    LaunchedEffect(Unit) {
        // Первый кадр сетки тяжёлый, а фото приходят из MediaStore чуть позже: пусть это случится, пока
        // капля невидима, — иначе пружина стартует на долгом кадре и проскакивает почти весь путь
        withTimeoutOrNull(OPEN_WAIT_MS) { snapshotFlow { photos }.first { it != null } }
        repeat(OPEN_WAIT_FRAMES) { withFrameNanos { } }
        // Закрыли, пока капля ждала: открытие не должно перебить пружину закрытия
        if (closing) return@LaunchedEffect
        if (animated) morph.animateTo(1f, ReachMotion.defaultSpatial()) else morph.snapTo(1f)
        settled = true
    }

    // Слой шторки в окне: рамки скрепки и ячейки камеры приходят в координатах окна
    var origin by remember { mutableStateOf(Offset.Zero) }

    // Камера в первой ячейке (#421): открывается, когда карточка встала на место, и отпускается при закрытии
    val lifecycleOwner = LocalLifecycleOwner.current
    val camera = remember { PhotoCamera(context) }
    var cameraGranted by remember { mutableStateOf(context.cameraGranted()) }
    var cameraFull by remember { mutableStateOf(false) }
    var cameraFrom by remember { mutableStateOf(Rect.Zero) }
    val requestCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraGranted = granted
        if (granted) cameraFull = true
    }
    LaunchedEffect(cameraGranted, settled, closing) {
        if (cameraGranted && settled && !closing) runCatching { camera.open(lifecycleOwner) }.onFailure { Log.w("AttachSheet", "camera failed", it) }
    }
    LaunchedEffect(closing) { if (closing) camera.close() }
    DisposableEffect(camera) { onDispose { camera.close() } }
    val openCamera = {
        if (cameraGranted) {
            // Стоп-кадр берём до перехода: иначе ячейка на кадр чернеет, пока камера переключается
            camera.freeze()
            cameraFull = true
        } else {
            requestCamera.launch(Manifest.permission.CAMERA)
        }
    }
    val cameraCell: @Composable (Modifier) -> Unit = { modifier ->
        CameraCell(
            camera,
            cameraGranted,
            onClick = openCamera,
            modifier = modifier.onGloballyPositioned { cameraFrom = it.boundsInWindow() },
        )
    }

    // Перетаскивание: шапка тянет карточку сама, сетка — через вложенную прокрутку
    val sheet = remember { SheetDrag() }
    val grid = rememberLazyGridState()
    val toggle: (Uri) -> Unit = { uri ->
        if (uri in picked) picked.remove(uri) else if (picked.size < actions.maxPhotos) picked.add(uri)
    }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    val fling = with(density) { FLING_VELOCITY.toPx() }
    fun settle(velocity: Float) {
        settleJob?.cancel()
        when (sheet.target(velocity, fling)) {
            SheetTarget.Close -> close()
            SheetTarget.Rest -> settleJob = scope.launch { sheet.settleTo(sheet.rest, velocity) }
            SheetTarget.Expanded -> settleJob = scope.launch { sheet.settleTo(sheet.expanded, velocity) }
        }
    }
    fun drag(delta: Float): Float {
        if (closing) return 0f
        settleJob?.cancel()
        return sheet.dragBy(delta)
    }
    val gridScroll = remember(sheet) {
        object : NestedScrollConnection {
            // Вверх — сначала растёт карточка, потом листается сетка; стащенную вниз карточку палец ведёт сам
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (available.y >= 0f && sheet.pull <= 0f) return Offset.Zero
                return Offset(0f, drag(available.y))
            }

            // Сетка уже наверху, а палец тянет вниз — карточка сжимается и уезжает
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                return Offset(0f, drag(available.y))
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (closing || !sheet.moving) return Velocity.Zero
                settle(available.y)
                return available
            }
        }
    }
    val headerDrag = rememberDraggableState { delta -> drag(delta) }

    BackHandler(enabled = !closing) { close() }

    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
        val fullWidth = constraints.maxWidth.toFloat()
        val fullHeight = constraints.maxHeight.toFloat()
        val margin = with(density) { SHEET_MARGIN.toPx() }
        val top = WindowInsets.statusBars.getTop(density) + margin
        val navGap = WindowInsets.navigationBars.getBottom(density) + margin
        // Клавиатура подписи поднимает карточку; читается при раскладке и отрисовке, без перекомпоновки
        val ime = WindowInsets.ime
        fun Density.bottomGap(): Float = maxOf(navGap, ime.getBottom(this) + margin)
        val cardWidth = fullWidth - margin * 2
        val corner = with(density) { SHEET_CORNER.toPx() }
        sheet.rest = fullHeight * SHEET_FRACTION
        sheet.expanded = fullHeight - top - navGap

        // Приглушение чата идёт с той же пружиной; стащенная вниз карточка его ослабляет
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val shown = morph.value.coerceIn(0f, 1f) * (1f - sheet.pull / sheet.rest.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    drawRect(Color.Black, alpha = SCRIM_ALPHA * shown)
                }
                .clickable(remember { MutableInteractionSource() }, indication = null) { close() },
        )
        // Под стеклом вкладок живое превью камеры: живое размытие — только на мощных устройствах (#304)
        GlassScope(liveBlur = rememberLiveBlurForAnimatedContent()) {
            Box(
                Modifier
                    .layout { measurable, _ ->
                        val gap = bottomGap()
                        val height = minOf(sheet.height, fullHeight - top - gap).roundToInt()
                        val placeable = measurable.measure(Constraints.fixed(cardWidth.roundToInt(), height))
                        layout(fullWidth.roundToInt(), fullHeight.roundToInt()) {
                            placeable.place(margin.roundToInt(), (fullHeight - gap - height + sheet.pull).roundToInt())
                        }
                    }
                    .graphicsLayer {
                        // Капля: от скрепки к своему месту, растёт и проявляется, из круга — в карточку
                        val m = morph.value
                        val cardTop = fullHeight - bottomGap() - size.height + sheet.pull
                        val button = anchor().translate(-origin)
                        val from = if (button == Rect.Zero) Offset(margin + size.width - corner, cardTop + size.height) else button.center
                        val scale = lerp(DROP_SCALE, 1f, m)
                        scaleX = scale
                        scaleY = scale
                        translationX = (from.x - (margin + size.width / 2f)) * (1f - m)
                        translationY = (from.y - (cardTop + size.height / 2f)) * (1f - m)
                        alpha = (m / DROP_FADE).coerceIn(0f, 1f)
                        shape = RoundedCornerShape(lerp(min(size.width, size.height) / 2f, corner, m.coerceIn(0f, 1f)))
                        clip = true
                    }
                    .background(colors.background)
                    // Карточка уже над навигационной полосой: панели внутри не добавляют её отступ
                    .consumeWindowInsets(WindowInsets.navigationBars)
                    .nestedScroll(gridScroll)
                    // Тап по карточке не закрывает её
                    .clickable(remember { MutableInteractionSource() }, indication = null) {},
            ) {
                Column(Modifier.fillMaxSize()) {
                    SheetHeader(
                        title = stringResource(if (page == AttachPage.Files) R.string.attach_file else R.string.attach_recents),
                        selected = picked.size,
                        onClose = { close() },
                        modifier = Modifier.draggable(
                            headerDrag,
                            Orientation.Vertical,
                            enabled = !closing,
                            onDragStopped = { velocity -> settle(velocity) },
                        ),
                    )
                    // Страницы вкладок растворяются одна в другую, как в Telegram iOS (#618)
                    AnimatedContent(
                        targetState = page,
                        transitionSpec = { fadeIn(ReachMotion.defaultTween()) togetherWith fadeOut(ReachMotion.defaultTween()) },
                        label = "attachPage",
                    ) { shown ->
                        when (shown) {
                            AttachPage.Gallery -> Column(Modifier.fillMaxSize()) {
                                if (access == PhotoAccess.Partial) PartialAccessRow(onChange = askAccess)
                                if (access == PhotoAccess.None) {
                                    NoAccess(
                                        onAllow = askAccess,
                                        onSystem = { close(actions.onSystemPicker) },
                                        onCamera = openCamera,
                                    )
                                } else {
                                    Box(Modifier.fillMaxSize()) {
                                        PhotoGrid(
                                            photos,
                                            picked,
                                            grid,
                                            cameraCell = cameraCell,
                                            bottomPadding = TabBarHeight + BOTTOM_EXTRA,
                                            onToggle = toggle,
                                            onOpen = { index -> previewIndex = index },
                                            cellBounds = cellBounds,
                                            thumbKeys = thumbKeys,
                                            modifier = Modifier.onGloballyPositioned { gridBounds = it.boundsInWindow() },
                                        )
                                        photos?.let { MonthLabel(it, grid, visible = { sheet.expandFraction }, Modifier.align(Alignment.TopEnd)) }
                                    }
                                }
                            }
                            AttachPage.Files -> FilePage(
                                recent = recentFiles,
                                bottomPadding = TabBarHeight + BOTTOM_EXTRA,
                                onGallery = { close(actions.onSystemPicker) },
                                onFiles = { close(actions.onFile) },
                                onResend = { file -> close { actions.onResendFile(file) } },
                            )
                        }
                    }
                }
                // С отмеченными фото вкладки превращаются в строку подписи с отправкой
                AnimatedContent(
                    targetState = picked.isEmpty(),
                    modifier = Modifier.align(Alignment.BottomCenter),
                    transitionSpec = {
                        (fadeIn(ReachMotion.fastTween()) + scaleIn(ReachMotion.fastSpatial(), initialScale = SWAP_SCALE)) togetherWith
                            fadeOut(ReachMotion.fastTween())
                    },
                    label = "attachBottom",
                ) { noneSelected ->
                    if (noneSelected) {
                        AttachTabs(actions, page, onPage = { page = it }, onPoll = { poll -> close(poll) })
                    } else {
                        CaptionBar(
                            caption,
                            onCaption = { caption = it },
                            onSend = {
                                val uris = picked.toList()
                                val text = caption
                                close { actions.onSendPhotos(uris, text) }
                            },
                        )
                    }
                }
            }
        }
        if (cameraFull) {
            // После снимка камера гаснет вместе с уходящей в скрепку карточкой
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = morph.value.coerceIn(0f, 1f) }) {
                FullScreenCamera(
                    camera,
                    from = cameraFrom.translate(-origin),
                    onClosed = {
                        cameraFull = false
                        camera.leaveFull()
                    },
                    onShot = { file -> close { actions.onSendPhotos(listOf(Uri.fromFile(file)), "") } },
                )
            }
        }
        val previewPhotos = photos
        val shownIndex = previewIndex
        if (previewPhotos != null && shownIndex != null) {
            AttachPreview(
                photos = previewPhotos,
                start = shownIndex,
                picked = picked,
                caption = caption,
                onCaption = { caption = it },
                // Ячейка годится, только пока её видно в сетке: иначе фото не во что садиться
                cellBounds = { uri -> cellBounds[uri]?.takeIf { gridBounds.contains(it.center) }?.translate(-origin) },
                thumbKeys = thumbKeys,
                onShow = { index ->
                    // Элемент 0 — камера и первые фото, дальше по фото на элемент
                    val item = if (index < HEAD_PHOTOS) 0 else index - HEAD_PHOTOS + 1
                    val visible = grid.layoutInfo.visibleItemsInfo
                    val inside = visible.any { it.index == item } && item != visible.firstOrNull()?.index && item != visible.lastOrNull()?.index
                    if (!inside) scope.launch { grid.scrollToItem(item) }
                },
                onToggle = toggle,
                onSend = { current ->
                    val uris = picked.toList().ifEmpty { listOf(current) }
                    val text = caption
                    previewIndex = null
                    close { actions.onSendPhotos(uris, text) }
                },
                onClosed = { previewIndex = null },
            )
        }
    }
}

/** Доехать до высоты [height] с отпущенной скоростью пальца [velocity]; стащенная вниз карточка возвращается. */
private suspend fun SheetDrag.settleTo(height: Float, velocity: Float) = coroutineScope {
    if (pull > 0f) launch { animate(pull, 0f, animationSpec = ReachMotion.defaultEffects()) { value, _ -> pull = value } }
    // Палец вверх (скорость меньше нуля) — высота растёт
    val start = this@settleTo.height
    animate(start, height, initialVelocity = if (pull > 0f) 0f else -velocity, animationSpec = ReachMotion.defaultSpatial()) { value, _ ->
        heightOrNaN = value
    }
}

private fun Context.cameraGranted() = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

/**
 * Шапка шторки: ✕ слева, заголовок страницы по центру. С отмеченными фото рядом с ✕ вырастает
 * синяя капсула «✓N», как в Telegram iOS (#618); заголовок при этом не сдвигается.
 */
@Composable
private fun SheetHeader(title: String, selected: Int, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val colors = ReachTheme.colors
    Box(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(
            title,
            modifier = Modifier.padding(horizontal = PillHeight * 2),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            color = colors.label,
            maxLines = 1,
        )
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            PillIconButton(painterResource(R.drawable.ic_close), stringResource(R.string.close), onClose)
            // Число держим и на выходе, чтобы капсула не опустела раньше, чем погаснет
            var shownCount by remember { mutableIntStateOf(1) }
            if (selected > 0) shownCount = selected
            val description = stringResource(R.string.attach_selected, shownCount)
            AnimatedVisibility(
                visible = selected > 0,
                enter = fadeIn(ReachMotion.fastTween()) + scaleIn(ReachMotion.fastSpatial(), initialScale = COUNTER_SCALE),
                exit = fadeOut(ReachMotion.fastTween()) + scaleOut(ReachMotion.fastTween(), targetScale = COUNTER_SCALE),
            ) {
                Row(
                    Modifier
                        .padding(start = 6.dp)
                        .height(COUNTER_HEIGHT)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .padding(horizontal = 10.dp)
                        .semantics { contentDescription = description },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.onAccent)
                    Text(
                        shownCount.toString(),
                        modifier = Modifier.padding(start = 2.dp),
                        color = colors.onAccent,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

/**
 * Строка подписи вместо вкладок, пока отмечены фото: поле на стекле и круглая «Отправить».
 * [onDark] — поверх тёмного предпросмотра: поле полупрозрачное без стекла — размытие под ним там
 * не видно, а пересчитывать его на каждом кадре свайпа дорого.
 */
@Composable
internal fun CaptionBar(caption: String, onCaption: (String) -> Unit, onSend: () -> Unit, onDark: Boolean = false) {
    val colors = ReachTheme.colors
    val sendDescription = stringResource(R.string.chat_send)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .weight(1f)
                .heightIn(min = PillHeight)
                .then(
                    if (onDark) {
                        Modifier.clip(RoundedCornerShape(PillHeight / 2)).background(Color.White.copy(alpha = DARK_FIELD_ALPHA))
                    } else {
                        Modifier.glass(RoundedCornerShape(PillHeight / 2))
                    },
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            val style = MaterialTheme.typography.bodyLarge
            val hint = if (onDark) Color.White.copy(alpha = 0.6f) else colors.secondaryLabel
            if (caption.isEmpty()) Text(stringResource(R.string.photo_caption_add), style = style, color = hint)
            BasicTextField(
                caption,
                onCaption,
                modifier = Modifier.fillMaxWidth(),
                textStyle = style.copy(color = if (onDark) Color.White else colors.label),
                cursorBrush = SolidColor(colors.accent),
                maxLines = CAPTION_MAX_LINES,
            )
        }
        Box(
            Modifier
                .size(PillHeight)
                .clip(CircleShape)
                .background(colors.accent)
                .clickable(role = Role.Button, onClick = onSend)
                .semantics { contentDescription = sendDescription },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_send), contentDescription = null, modifier = Modifier.size(22.dp), tint = colors.onAccent)
        }
    }
}

/**
 * Страница «Файл» (#618): выбрать из галереи или из файлов системы и «Недавно отправленные файлы» —
 * свои документы в этом чате; тап отправляет файл ещё раз.
 */
@Composable
private fun FilePage(
    recent: List<RecentFile>?,
    bottomPadding: Dp,
    onGallery: () -> Unit,
    onFiles: () -> Unit,
    onResend: (RecentFile) -> Unit,
) {
    val colors = ReachTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    val dates = remember(locale) { GalleryDates(locale) }
    LazyColumn(
        Modifier.fillMaxSize().background(colors.groupedBackground).glassSource(),
        contentPadding = PaddingValues(bottom = bottomPadding),
    ) {
        item(key = "pick") {
            GroupedSection {
                GroupedCell(
                    stringResource(R.string.attach_pick_gallery),
                    onClick = onGallery,
                    icon = { Icon(painterResource(R.drawable.ic_photo), contentDescription = null, Modifier.size(24.dp), tint = colors.accent) },
                    accent = true,
                    chevron = false,
                )
                GroupedCell(
                    stringResource(R.string.attach_pick_files),
                    onClick = onFiles,
                    icon = { Icon(painterResource(R.drawable.ic_folder), contentDescription = null, Modifier.size(24.dp), tint = colors.accent) },
                    accent = true,
                    chevron = false,
                    divider = false,
                )
            }
        }
        val files = recent.orEmpty()
        if (files.isNotEmpty()) {
            item(key = "recent") {
                GroupedSection(header = stringResource(R.string.attach_recent_files)) {
                    files.forEach { file ->
                        // Тап отправляет файл заново, а не скачивает: значок скачивания здесь лишний
                        FileRow(
                            file.document.copy(downloaded = true),
                            state = null,
                            date = dates.short(file.date),
                            sender = "",
                            highlight = null,
                            modifier = Modifier.fillMaxWidth().clickable { onResend(file) }.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PartialAccessRow(onChange: () -> Unit) {
    val colors = ReachTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onChange).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.attach_access_partial),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.secondaryLabel,
        )
        Text(stringResource(R.string.attach_access_change), style = MaterialTheme.typography.bodyMedium, color = colors.accent)
    }
}

@Composable
private fun NoAccess(onAllow: () -> Unit, onSystem: () -> Unit, onCamera: () -> Unit) {
    val colors = ReachTheme.colors
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp).padding(bottom = TabBarHeight),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            stringResource(R.string.attach_access_title),
            style = MaterialTheme.typography.titleLarge,
            color = colors.label,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) R.string.attach_access_text else R.string.attach_access_text_full,
            ),
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.secondaryLabel,
            textAlign = TextAlign.Center,
        )
        AccentPillButton(stringResource(R.string.attach_access_allow), onClick = onAllow)
        Spacer(Modifier.height(12.dp))
        PillTextButton(stringResource(R.string.attach_access_system), onClick = onSystem)
        Spacer(Modifier.height(12.dp))
        PillTextButton(stringResource(R.string.attach_camera_take), onClick = onCamera)
    }
}

@Composable
private fun PhotoGrid(
    photos: List<RecentPhoto>?,
    picked: List<Uri>,
    state: LazyGridState,
    cameraCell: @Composable (Modifier) -> Unit,
    bottomPadding: Dp,
    onToggle: (Uri) -> Unit,
    onOpen: (index: Int) -> Unit,
    cellBounds: MutableMap<Uri, Rect>,
    thumbKeys: MutableMap<Uri, MemoryCache.Key>,
    modifier: Modifier = Modifier,
) {
    @Composable
    fun cell(photo: RecentPhoto?, index: Int, modifier: Modifier = Modifier) {
        if (photo == null) {
            PlaceholderCell(modifier)
        } else {
            // Номер читает только своя ячейка: отметка фото не перекомпонует всю сетку
            val number by remember(photo.uri, picked) { derivedStateOf { picked.indexOf(photo.uri).takeIf { it >= 0 }?.plus(1) } }
            DisposableEffect(photo.uri) { onDispose { cellBounds.remove(photo.uri) } }
            PhotoCell(
                photo.uri,
                number,
                modifier.onGloballyPositioned { cellBounds[photo.uri] = it.boundsInWindow() },
                onOpen = { onOpen(index) },
                onToggle = { onToggle(photo.uri) },
                onThumb = { key -> thumbKeys[photo.uri] = key },
            )
        }
    }
    // Пока MediaStore отвечает — те же клетки фоном, без пустого места и скачка
    val loading = photos == null
    val list = photos.orEmpty()
    LazyVerticalGrid(
        columns = GridCells.Fixed(GRID_COLUMNS),
        state = state,
        modifier = modifier.fillMaxSize().glassSource(),
        contentPadding = PaddingValues(bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(GRID_GAP),
        verticalArrangement = Arrangement.spacedBy(GRID_GAP),
        userScrollEnabled = !loading,
    ) {
        // Камера — столбец в две плитки высотой, справа — четыре первых фото квадратом 2×2 (#633)
        item(key = "camera", span = { GridItemSpan(maxLineSpan) }) {
            val gap = with(LocalDensity.current) { GRID_GAP.roundToPx() }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GRID_GAP)) {
                cameraCell(
                    Modifier.weight(1f).layout { measurable, constraints ->
                        val width = constraints.maxWidth
                        val height = width * 2 + gap
                        val placeable = measurable.measure(Constraints.fixed(width, height))
                        layout(width, height) { placeable.place(0, 0) }
                    },
                )
                Column(Modifier.weight(2f), verticalArrangement = Arrangement.spacedBy(GRID_GAP)) {
                    for (row in 0 until 2) {
                        Row(horizontalArrangement = Arrangement.spacedBy(GRID_GAP)) {
                            for (column in 0 until 2) {
                                val index = row * 2 + column
                                if (loading || index < list.size) {
                                    cell(list.getOrNull(index), index, Modifier.weight(1f))
                                } else {
                                    Box(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
        if (loading) {
            items(PLACEHOLDER_CELLS, key = { "placeholder:$it" }) { PlaceholderCell() }
        } else {
            itemsIndexed(list.drop(HEAD_PHOTOS), key = { _, photo -> photo.uri.toString() }) { i, photo -> cell(photo, i + HEAD_PHOTOS) }
        }
    }
}

@Composable
private fun PlaceholderCell(modifier: Modifier = Modifier) {
    Box(modifier.aspectRatio(1f).background(ReachTheme.colors.fill))
}

/**
 * Миниатюра с кружком выбора в углу; [number] — порядковый номер среди отмеченных. Тап по фото —
 * предпросмотр ([onOpen]), по кружку — отметка ([onToggle]), как в Telegram iOS. [onThumb] получает
 * ключ миниатюры в кэше Coil: предпросмотр показывает её, пока грузится крупное фото.
 */
@Composable
private fun PhotoCell(
    uri: Uri,
    number: Int?,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onThumb: (MemoryCache.Key) -> Unit,
) {
    val colors = ReachTheme.colors
    val context = LocalContext.current
    val description = stringResource(R.string.attach_photo_select)
    val previewLabel = stringResource(R.string.attach_photo_preview)
    // Миниатюра проявляется поверх фона клетки, а не выскакивает
    val request = remember(uri) { ImageRequest.Builder(context).data(uri).crossfade(ReachMotion.FAST_MS).build() }
    // Отметка наливается пружиной; номер держим и на выходе, чтобы он не пропал раньше кружка
    val shown by animateFloatAsState(if (number != null) 1f else 0f, ReachMotion.fastSpatial(), label = "pick")
    var lastNumber by remember { mutableIntStateOf(0) }
    if (number != null) lastNumber = number
    Box(
        modifier
            .aspectRatio(1f)
            .background(colors.fill)
            .clickable(onClickLabel = previewLabel, role = Role.Image, onClick = onOpen),
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            onSuccess = { state -> state.result.memoryCacheKey?.let(onThumb) },
        )
        Box(
            Modifier
                .align(Alignment.TopEnd)
                // Кружок маленький, а попасть в него легко: касание ловит угол побольше
                .size(BADGE_TOUCH)
                .clickable(role = Role.Checkbox, onClick = onToggle)
                .semantics {
                    contentDescription = description
                    selected = number != null
                }
                .padding(6.dp),
            contentAlignment = Alignment.TopEnd,
        ) {
            Box(
                Modifier
                    .size(BADGE)
                    .clip(CircleShape)
                    .background(colors.label.copy(alpha = 0.15f))
                    .border(1.5.dp, colors.onAccent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (shown > 0f) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = shown
                                scaleY = shown
                                alpha = shown.coerceIn(0f, 1f)
                            }
                            .clip(CircleShape)
                            .background(colors.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(lastNumber.toString(), color = colors.onAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/**
 * Месяц верхних видимых фото, как в Telegram iOS: стеклянная плашка в углу сетки, видна, пока
 * шторка раскрыта ([visible] — доля раскрытия, читается при отрисовке).
 */
@Composable
private fun MonthLabel(photos: List<RecentPhoto>, grid: LazyGridState, visible: () -> Float, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("LLLL yyyy", locale) }
    val seconds by remember(photos) {
        derivedStateOf {
            // Нулевой элемент — камера с первыми фото, дальше по фото на элемент
            val index = grid.firstVisibleItemIndex
            (if (index == 0) photos.firstOrNull() else photos.getOrNull(index + HEAD_PHOTOS - 1))?.addedSec
        }
    }
    val sec = seconds ?: return
    val text = remember(sec, formatter) {
        formatter.format(Instant.ofEpochSecond(sec).atZone(ZoneId.systemDefault())).replaceFirstChar { it.titlecase(locale) }
    }
    Text(
        text,
        modifier = modifier
            .padding(8.dp)
            .graphicsLayer { alpha = visible() }
            .glass(CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = ReachTheme.colors.label,
    )
}

@Composable
private fun AttachTabs(actions: AttachActions, page: AttachPage, onPage: (AttachPage) -> Unit, onPoll: (() -> Unit) -> Unit) {
    val gallery = TabItem(painterResource(R.drawable.ic_photo), stringResource(R.string.attach_gallery))
    val file = TabItem(painterResource(R.drawable.ic_folder), stringResource(R.string.attach_file))
    val poll = actions.onPoll?.let { TabItem(painterResource(R.drawable.ic_poll), stringResource(R.string.attach_poll)) }
    ReachTabBar(
        items = listOfNotNull(gallery, file, poll),
        selected = page.ordinal,
        onSelect = { index ->
            when (index) {
                0 -> onPage(AttachPage.Gallery)
                1 -> onPage(AttachPage.Files)
                2 -> actions.onPoll?.let(onPoll)
            }
        },
    )
}

/** Последние фото устройства (или те, к которым дан доступ), новые первыми. */
private fun ContentResolver.recentPhotos(): List<RecentPhoto> {
    val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val args = Bundle().apply {
        putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.Images.Media.DATE_ADDED))
        putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
        putInt(ContentResolver.QUERY_ARG_LIMIT, RECENT_LIMIT)
    }
    val columns = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED)
    return query(collection, columns, args, null)?.use { cursor ->
        val id = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
        val added = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
        buildList {
            while (cursor.moveToNext()) add(RecentPhoto(ContentUris.withAppendedId(collection, cursor.getLong(id)), cursor.getLong(added)))
        }
    }.orEmpty()
}

/** Обычная высота карточки — доля экрана; вверх тянется до статус-бара. */
private const val SHEET_FRACTION = 0.62f
/** Карточка плавает: отступ от краёв экрана и над навигационной полосой. */
private val SHEET_MARGIN = 8.dp
private val SHEET_CORNER = 28.dp
/** Каким маленьким капля появляется у скрепки и за какую долю пути проявляется. */
private const val DROP_SCALE = 0.2f
private const val DROP_FADE = 0.35f
/** Лёгкое приглушение чата вместо тёмной шторки. */
private const val SCRIM_ALPHA = 0.12f
/** Скорость пальца, с которой отпущенная карточка летит дальше, а не к ближайшей высоте. */
private val FLING_VELOCITY = 1200.dp
private const val SWAP_SCALE = 0.92f
/** Зона касания кружка выбора в углу ячейки. */
private val BADGE_TOUCH = 44.dp
/** Фото рядом с камерой, в первом элементе сетки. */
private const val HEAD_PHOTOS = 4
private const val DARK_FIELD_ALPHA = 0.16f
/** Капсула «✓N» в шапке: высота и с какого масштаба вырастает. */
private val COUNTER_HEIGHT = 30.dp
private const val COUNTER_SCALE = 0.6f
private const val CAPTION_MAX_LINES = 4
private const val GRID_COLUMNS = 3
private val GRID_GAP = 2.dp
private val BADGE = 24.dp
private val BOTTOM_EXTRA = 16.dp
private const val RECENT_LIMIT = 300
private const val PLACEHOLDER_CELLS = 15
/** Сколько капля ждёт фото и сколько кадров пропускает перед пружиной открытия. */
private const val OPEN_WAIT_MS = 150L
private const val OPEN_WAIT_FRAMES = 2
