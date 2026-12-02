package io.github.iufb.reach.settings

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iufb.reach.R
import io.github.iufb.reach.ui.components.ActionSheet
import io.github.iufb.reach.ui.components.BackPill
import io.github.iufb.reach.ui.components.CellIcon
import io.github.iufb.reach.ui.components.GLASS_TINT_DENSE
import io.github.iufb.reach.ui.components.GlassScope
import io.github.iufb.reach.ui.components.GroupedCell
import io.github.iufb.reach.ui.components.GroupedCorner
import io.github.iufb.reach.ui.components.LoadingIndicator
import io.github.iufb.reach.ui.components.PillHeight
import io.github.iufb.reach.ui.components.PillTextButton
import io.github.iufb.reach.ui.components.ReachTopBar
import io.github.iufb.reach.ui.components.RoundCheck
import io.github.iufb.reach.ui.components.SheetAction
import io.github.iufb.reach.ui.components.TopBarHeight
import io.github.iufb.reach.ui.components.glass
import io.github.iufb.reach.ui.components.glassSource
import io.github.iufb.reach.ui.theme.CellIconColors
import io.github.iufb.reach.ui.theme.ReachMotion
import io.github.iufb.reach.ui.theme.ReachTheme
import io.github.iufb.reach.wallpaper.SampleBubbles
import io.github.iufb.reach.wallpaper.Wallpaper
import io.github.iufb.reach.wallpaper.effectiveWallpaper

/** Что открыто в просмотре во весь экран. */
private sealed interface PreviewTarget {
    data class Catalog(val wallpaper: Wallpaper) : PreviewTarget
    data class Photo(val photo: PickedPhoto) : PreviewTarget
}

/**
 * Настройки → Оформление → Обои для чатов (#543, #544), как в Telegram iOS: сверху «Выбрать из галереи»
 * и «Сбросить», ниже — сетка обоев каталога для текущей темы, выбранные отмечены. Тап по обоям или
 * выбранное фото открывают просмотр с примерами пузырей и кнопкой «Установить». Обои светлой и тёмной
 * темы выбираются отдельно — для той темы, в которой открыт экран.
 */
@Composable
fun WallpaperScreen(onBack: () -> Unit, viewModel: WallpaperViewModel = hiltViewModel()) {
    val colors = ReachTheme.colors
    val dark = colors.isDark
    LaunchedEffect(dark) { viewModel.load(dark) }
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val defaults by viewModel.defaults.collectAsStateWithLifecycle()
    val builtIn by viewModel.builtIn.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val photo by viewModel.photo.collectAsStateWithLifecycle()
    // Что сейчас в чатах этой темы: выбранные в аккаунте, иначе встроенные Telegram
    val current = effectiveWallpaper(dark, null, defaults, builtIn)
    var previewing by remember { mutableStateOf<Wallpaper?>(null) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.errors.collect { snackbar.showSnackbar(it) } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(viewModel::pickPhoto)
    }
    // Миниатюры в пропорциях экрана — как обои будут выглядеть в чате
    val configuration = LocalConfiguration.current
    val ratio = configuration.screenWidthDp.toFloat() / configuration.screenHeightDp.coerceAtLeast(1)
    val bars = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    GlassScope {
        Box(Modifier.fillMaxSize().background(colors.groupedBackground)) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(COLUMNS),
                modifier = Modifier.fillMaxSize().glassSource(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = bars + TopBarHeight, bottom = bottomInset + 16.dp),
                horizontalArrangement = Arrangement.spacedBy(GRID_GAP),
                verticalArrangement = Arrangement.spacedBy(GRID_GAP),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    WallpaperCard(footer = stringResource(if (dark) R.string.wallpaper_hint_dark else R.string.wallpaper_hint_light)) {
                        GroupedCell(
                            stringResource(R.string.wallpaper_gallery),
                            onClick = { if (!busy) picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            icon = { CellIcon(painterResource(R.drawable.ic_photo), CellIconColors.Blue) },
                            chevron = false,
                        )
                        GroupedCell(
                            stringResource(R.string.wallpaper_reset),
                            onClick = { if (!busy) confirmReset = true },
                            accent = true,
                            chevron = false,
                            divider = false,
                        )
                    }
                }
                val list = catalog
                if (list == null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    }
                } else {
                    items(list) { wallpaper ->
                        Thumbnail(
                            wallpaper,
                            selected = current != null && current.key() == wallpaper.key(),
                            ratio = ratio,
                            load = viewModel::thumbnail,
                            onClick = { previewing = wallpaper },
                        )
                    }
                }
            }
            ReachTopBar(
                title = stringResource(R.string.wallpaper_title),
                navigation = { BackPill(onBack) },
                background = colors.groupedBackground,
            )
            // Фото готовится к просмотру (копия, уменьшение, размытие)
            if (busy && photo == null && previewing == null) LoadingIndicator(Modifier.align(Alignment.Center))

            val target: PreviewTarget? = photo?.let { PreviewTarget.Photo(it) } ?: previewing?.let { PreviewTarget.Catalog(it) }
            AnimatedContent(
                targetState = target,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    (fadeIn(ReachMotion.defaultEffects()) + slideInVertically(ReachMotion.defaultSpatial()) { it / SLIDE_FRACTION }) togetherWith
                        (fadeOut(ReachMotion.defaultEffects()) + slideOutVertically(ReachMotion.defaultSpatial()) { it / SLIDE_FRACTION })
                },
                // Переключатель размытия меняет картинку на месте, без перехода
                contentKey = { state ->
                    when (state) {
                        null -> null
                        is PreviewTarget.Photo -> PHOTO_KEY
                        is PreviewTarget.Catalog -> state.wallpaper.key()
                    }
                },
                label = "wallpaperPreview",
            ) { shown ->
                when (shown) {
                    null -> Unit
                    is PreviewTarget.Catalog -> CatalogPreview(
                        shown.wallpaper,
                        busy = busy,
                        render = viewModel::render,
                        onCancel = { previewing = null },
                        onSet = { viewModel.install(shown.wallpaper, dark) { previewing = null } },
                    )
                    is PreviewTarget.Photo -> WallpaperPreview(
                        image = shown.photo.shown,
                        busy = busy,
                        onCancel = viewModel::cancelPhoto,
                        onSet = { viewModel.installPhoto(dark) },
                        blur = shown.photo.blur,
                        onBlurChange = viewModel::setPhotoBlur,
                    )
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
        }
    }
    if (confirmReset) {
        ActionSheet(
            title = stringResource(R.string.wallpaper_reset_confirm),
            actions = listOf(SheetAction(stringResource(R.string.wallpaper_reset), destructive = true) { viewModel.reset(dark) }),
            onDismiss = { confirmReset = false },
        )
    }
}

/** Карточка сгруппированного списка без своих боковых отступов — их даёт сетка. */
@Composable
private fun WallpaperCard(footer: String, content: @Composable () -> Unit) {
    val colors = ReachTheme.colors
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(GroupedCorner)).background(colors.cell)) { content() }
        Text(
            footer,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = colors.secondaryLabel,
        )
    }
}

/** Миниатюра обоев каталога; выбранные — в акцентной рамке с галочкой. */
@Composable
private fun Thumbnail(
    wallpaper: Wallpaper,
    selected: Boolean,
    ratio: Float,
    load: suspend (Wallpaper, Int, Int) -> Bitmap?,
    onClick: () -> Unit,
) {
    val colors = ReachTheme.colors
    var size by remember { mutableStateOf(IntSize.Zero) }
    var bitmap by remember(wallpaper) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(wallpaper, size) {
        if (size != IntSize.Zero) bitmap = load(wallpaper, size.width, size.height)
    }
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    val alpha by animateFloatAsState(if (image != null) 1f else 0f, ReachMotion.defaultEffects(), label = "thumbnail")
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .clip(ThumbnailShape)
            .background(colors.fill)
            .onSizeChanged { size = it }
            .clickable(onClick = onClick),
    ) {
        if (image != null) Image(image, contentDescription = null, Modifier.fillMaxSize().alpha(alpha), contentScale = ContentScale.Crop)
        if (selected) {
            Box(Modifier.matchParentSize().border(2.dp, colors.accent, ThumbnailShape))
            RoundCheck(selected = true, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp))
        }
    }
}

/** Просмотр обоев каталога: картинка во весь экран рисуется тем же кодом, что в чате. */
@Composable
private fun CatalogPreview(
    wallpaper: Wallpaper,
    busy: Boolean,
    render: suspend (Wallpaper, Int, Int) -> Bitmap?,
    onCancel: () -> Unit,
    onSet: () -> Unit,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var bitmap by remember(wallpaper) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(wallpaper, size) {
        if (size != IntSize.Zero) bitmap = render(wallpaper, size.width, size.height)
    }
    WallpaperPreview(bitmap, busy, onCancel, onSet, Modifier.onSizeChanged { size = it })
}

/**
 * Просмотр во весь экран, как в Telegram iOS: обои, поверх — примеры пузырей, внизу «Отмена» и
 * «Установить». [image] `null` — ещё рисуется: запасной градиент темы и индикатор. [blur] не `null` —
 * своё фото, с переключателем «Размытие» (#544).
 */
@Composable
private fun WallpaperPreview(
    image: Bitmap?,
    busy: Boolean,
    onCancel: () -> Unit,
    onSet: () -> Unit,
    modifier: Modifier = Modifier,
    blur: Boolean? = null,
    onBlurChange: (Boolean) -> Unit = {},
) {
    BackHandler(onBack = onCancel)
    val colors = ReachTheme.colors
    val painted = remember(image) { image?.asImageBitmap() }
    val fallback = remember(colors.wallpaperTop, colors.wallpaperBottom) { Brush.verticalGradient(listOf(colors.wallpaperTop, colors.wallpaperBottom)) }
    // Своё стекло: пилюли размывают обои просмотра, а не сетку под ним
    GlassScope {
        Box(
            modifier
                .fillMaxSize()
                .background(fallback)
                // Тапы не проходят в сетку под просмотром
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = {}),
        ) {
            Box(Modifier.fillMaxSize().glassSource()) {
                if (painted != null) Image(painted, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                SampleBubbles(Modifier.align(Alignment.Center))
            }
            if (painted == null) LoadingIndicator(Modifier.align(Alignment.Center).padding(top = LOADING_OFFSET))
            ReachTopBar(
                title = stringResource(R.string.wallpaper_preview),
                titlePill = true,
                background = Color.Transparent,
                scrimAlpha = { 0f },
            )
            Column(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (blur != null) BlurToggle(blur, onBlurChange)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillTextButton(stringResource(R.string.cancel), onClick = onCancel, modifier = Modifier.weight(1f))
                    PillTextButton(
                        stringResource(R.string.wallpaper_set),
                        onClick = onSet,
                        modifier = Modifier.weight(1f),
                        bold = true,
                        enabled = !busy && painted != null,
                    )
                }
            }
        }
    }
}

/** Стеклянная пилюля «Размытие» с круглой отметкой, как в Telegram iOS. */
@Composable
private fun BlurToggle(blur: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .height(PillHeight)
            .glass(RoundedCornerShape(percent = 50), tintAlpha = GLASS_TINT_DENSE)
            .clickable { onChange(!blur) }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundCheck(selected = blur)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.wallpaper_blur), style = MaterialTheme.typography.bodyLarge, color = ReachTheme.colors.label)
    }
}

/**
 * Ключ обоев для отметки выбранных и просмотра: id и всё, что меняет вид. В каталоге могут быть одни и те же
 * обои с разными цветами, а у выбранных из `updateDefaultBackground` может отличаться [Wallpaper.isDark].
 */
private fun Wallpaper.key(): String = when (this) {
    is Wallpaper.Fill -> "fill:$id:$fill"
    is Wallpaper.Pattern -> "pattern:$id:$fill:$intensity:$inverted"
    is Wallpaper.Image -> "image:$id:$blurred"
}

private const val COLUMNS = 3
private val GRID_GAP = 8.dp
private val ThumbnailShape = RoundedCornerShape(10.dp)
private const val SLIDE_FRACTION = 8
private const val PHOTO_KEY = "photo"
private val LOADING_OFFSET = 240.dp
