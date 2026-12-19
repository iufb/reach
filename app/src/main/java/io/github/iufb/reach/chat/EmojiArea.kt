package io.github.iufb.reach.chat

import androidx.compose.ui.res.painterResource
import io.github.iufb.reach.ui.components.TabItem
import io.github.iufb.reach.ui.components.ReachTabBar
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.animation.core.Animatable
import io.github.iufb.reach.stickers.LocalStickersActive
import kotlinx.coroutines.delay
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.runtime.mutableStateListOf
import io.github.iufb.reach.ui.theme.ReachMotion
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationSource
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.R
import io.github.iufb.reach.emoji.EmojiPanel
import io.github.iufb.reach.ui.theme.ReachTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** Вкладки панели под полем ввода. */
internal enum class PanelTab { Emoji, Stickers }

/** Последняя вкладка — на весь процесс, как в iOS: открыл стикеры — в следующий раз откроются стикеры. */
private val lastPanelTab = mutableStateOf(PanelTab.Emoji)

/** Высота клавиатуры — тоже на весь процесс: от чата она не зависит, и панель в новом чате сразу ей равна. */
private val lastKeyboardPx = mutableIntStateOf(0)

/**
 * Панель эмодзи на месте клавиатуры. Ключевое — лента не прыгает: пока клавиатура уезжает
 * или выезжает, панель занимает ровно освободившееся место (высота клавиатуры минус её текущий сдвиг),
 * так что низ поля ввода стоит на месте.
 */
@Stable
internal class EmojiPanelState(private val scope: CoroutineScope) {
    /** Панель открыта (или открывается). */
    var open by mutableStateOf(false)
        private set

    /** Переключились на клавиатуру: панель уступает место выезжающей клавиатуре, а не исчезает сразу. */
    var yieldingToKeyboard by mutableStateOf(false)
        private set

    /** Фокус в поиске эмодзи: клавиатура открыта, от панели остаётся поиск и строка результатов. */
    var searching by mutableStateOf(false)

    /** Доля раскрытия, когда клавиатуры не было: панель выезжает снизу сама. */
    val reveal = Animatable(0f)

    /** Открытая вкладка; помнится между чатами до конца процесса. Поиск у каждой вкладки свой (#396). */
    var tab: PanelTab
        get() = lastPanelTab.value
        set(value) {
            if (value != lastPanelTab.value) searching = false
            lastPanelTab.value = value
        }

    /** Высота клавиатуры в пикселях, как её видели в последний раз; 0 — ещё не открывалась. */
    var keyboardPx: Int
        get() = lastKeyboardPx.intValue
        set(value) {
            lastKeyboardPx.intValue = value
        }

    /** Высота нижнего блока в последней раскладке; с неё панель начинает уступать место клавиатуре. */
    internal var lastBlockPx = 0

    /** Высота блока в момент [switchToKeyboard]: из неё блок по ходу клавиатуры переходит в её высоту. */
    internal var yieldFromPx = 0
        private set

    /** Куда вставлять выбранный эмодзи; задаёт поле ввода, пока оно на экране. */
    var onPick: (String) -> Unit = {}

    /** Стереть символ перед курсором (или выделение) — кнопка «Стереть» на панели эмодзи; задаёт поле ввода. */
    var onBackspace: () -> Unit = {}

    fun show(keyboardVisible: Boolean) {
        yieldingToKeyboard = false
        open = true
        // Из-под клавиатуры — место уже занято, панель видна сразу; иначе выезжает
        scope.launch { if (keyboardVisible) reveal.snapTo(1f) else reveal.animateTo(1f, tween(REVEAL_MS)) }
    }

    fun switchToKeyboard() {
        // Панель держит место, пока его не займёт клавиатура; когда это случилось, решает ChatBottomArea
        // по фактическим инсетам клавиатуры, а не по времени
        yieldFromPx = lastBlockPx
        open = false
        searching = false
        yieldingToKeyboard = true
    }

    /**
     * Панели больше нечего держать: клавиатура заняла её место ([keyboardShown]) — панели уже не видно,
     * или клавиатура так и не появилась (аппаратная) либо уехала обратно — тогда панель уезжает сама.
     */
    internal fun finishYield(keyboardShown: Boolean) {
        if (!yieldingToKeyboard) return
        yieldingToKeyboard = false
        scope.launch { if (keyboardShown) reveal.snapTo(0f) else reveal.animateTo(0f, tween(REVEAL_MS)) }
    }

    fun close() {
        open = false
        searching = false
        scope.launch { reveal.animateTo(0f, tween(REVEAL_MS)) }
    }
}

@Composable
internal fun rememberEmojiPanelState(): EmojiPanelState {
    val scope = rememberCoroutineScope()
    return remember { EmojiPanelState(scope) }
}

/**
 * Низ экрана чата под полем ввода: клавиатура, панель эмодзи или навигационная полоса — одним блоком.
 * Его высота — max(ime, nav) плюс панель, и при переключении клавиатура ↔ панель сумма постоянна:
 * область ленты и поле над ней не меняют размер ни на кадр. Считается при раскладке, в том же кадре,
 * что и сдвиг клавиатуры. [panelAllowed] `false` — поля ввода нет, панель не нужна.
 * [canSendStickers] `false` — на вкладке «Стикеры» вместо [stickerContent] текст об ограничении.
 * [stickerContent] — содержимое вкладки «Стикеры» (сетка `StickerPanel`; по умолчанию заглушка).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatBottomArea(
    state: EmojiPanelState,
    panelAllowed: Boolean,
    canSendStickers: Boolean,
    /** Вкладка «Стикеры»; аргумент — фокус в её поиске (панель ужимается, как у эмодзи, #396). */
    stickerContent: @Composable (onSearchFocusChange: (Boolean) -> Unit) -> Unit = { StickerTabPlaceholder() },
) {
    val ime = WindowInsets.ime
    val nav = WindowInsets.navigationBars
    // Откуда и куда едет клавиатура: цель известна с первого кадра анимации, раньше первого сдвига
    val imeSource = WindowInsets.imeAnimationSource
    val imeTarget = WindowInsets.imeAnimationTarget
    val density = LocalDensity.current
    // Высота клавиатуры — по цели её анимации, а не по текущему сдвигу: иначе на первом выезде
    // запомненная высота растёт вместе со сдвигом, и уступающая панель пропадает с первого кадра (#314)
    LaunchedEffect(state) {
        snapshotFlow { imeTarget.getBottom(density) }.collect { if (it > 0) state.keyboardPx = it }
    }
    LaunchedEffect(panelAllowed) { if (!panelAllowed && state.open) state.close() }
    LaunchedEffect(state.yieldingToKeyboard) {
        if (!state.yieldingToKeyboard) return@LaunchedEffect
        val keyboard = snapshotFlow { ime.getBottom(density) to imeTarget.getBottom(density) }
        // Клавиатура так и не тронулась (аппаратная, или система её не показала) — панель уезжает сама
        val started = withTimeoutOrNull(YIELD_START_TIMEOUT_MS) { keyboard.first { (_, targetPx) -> targetPx > 0 } }
        if (started == null) {
            state.finishYield(keyboardShown = false)
            return@LaunchedEffect
        }
        // Держим место, пока клавиатура не встала целиком; передумала и уехала — панель уезжает сама
        val (imePx, targetPx) = withTimeoutOrNull(YIELD_MAX_MS) {
            keyboard.first { (imePx, targetPx) -> targetPx == 0 || imePx >= targetPx }
        } ?: (0 to 0)
        state.finishYield(keyboardShown = targetPx > 0 && imePx >= targetPx)
    }
    val showPanel = panelAllowed && (state.open || state.yieldingToKeyboard || state.reveal.value > 0f)
    Box(
        Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val imePx = ime.getBottom(this)
                val navPx = nav.getBottom(this)
                val insetPx = maxOf(imePx, navPx)
                val heightPx = when {
                    !showPanel -> insetPx
                    state.yieldingToKeyboard -> yieldingBlockPx(
                        fromPx = state.yieldFromPx,
                        imePx = imePx,
                        sourcePx = imeSource.getBottom(this),
                        targetPx = imeTarget.getBottom(this),
                        navPx = navPx,
                    )
                    else -> insetPx + panelHeightPx(state, insetPx)
                }
                state.lastBlockPx = heightPx
                val placeable = measurable.measure(constraints.copy(minHeight = heightPx, maxHeight = heightPx))
                layout(placeable.width, heightPx) { placeable.place(0, 0) }
            },
    ) {
        if (showPanel) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(topStart = CORNER, topEnd = CORNER))
                    .background(ReachTheme.colors.cell),
            ) {
                // Панель всегда своей полной высоты, низом над навигационной полосой: клавиатура, выезжая,
                // закрывает её снизу, а уезжая — открывает, и содержимое не двигается (как в Telegram iOS, #397).
                // Раньше панель занимала остаток над клавиатурой и сжималась вместе с её подъёмом.
                // При открытии без клавиатуры блок растёт снизу — панель целиком въезжает за его верхним краем.
                Box(
                    Modifier.fillMaxWidth().layout { measurable, constraints ->
                        val blockPx = constraints.maxHeight
                        val navPx = nav.getBottom(this)
                        if (state.searching) {
                            // Поиск: панель ужата до строки результатов над клавиатурой
                            val insetPx = maxOf(ime.getBottom(this), navPx)
                            val panelPx = (blockPx - insetPx).coerceAtLeast(0)
                            val placeable = measurable.measure(constraints.copy(minHeight = panelPx, maxHeight = panelPx))
                            return@layout layout(placeable.width, panelPx) { placeable.place(0, 0) }
                        }
                        val targetPx = state.keyboardPx.takeIf { it > 0 } ?: DEFAULT_HEIGHT.roundToPx()
                        val panelPx = (targetPx - navPx).coerceAtLeast(0)
                        val placeable = measurable.measure(constraints.copy(minHeight = panelPx, maxHeight = panelPx))
                        layout(placeable.width, blockPx) { placeable.place(0, blockPx - navPx - panelPx) }
                    },
                ) {
                    PanelTabs(
                        tab = state.tab,
                        onTabChange = { state.tab = it },
                        // В поиске панель ужата до строки результатов — переключателю там не место
                        showTabs = !state.searching,
                        emojiContent = {
                            EmojiPanel(
                                onPick = { state.onPick(it) },
                                onBackspace = { state.onBackspace() },
                                modifier = Modifier.fillMaxSize(),
                                onSearchFocusChange = { state.searching = it && state.open },
                            )
                        },
                        stickerContent = {
                            if (canSendStickers) {
                                stickerContent { state.searching = it && state.open }
                            } else {
                                PanelMessage(stringResource(R.string.stickers_restricted))
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * Сколько снизу закрыто плавающей плашкой «Эмодзи | Стикеры»: сетка стикеров добавляет это к нижнему отступу,
 * чтобы последний ряд можно было докрутить из-под плашки (#456).
 */
internal val LocalPanelBottomInset = compositionLocalOf { 0.dp }

/**
 * Содержимое панели и переключатель «Эмодзи | Стикеры» под ним, как в Telegram iOS. Высоту задаёт
 * [ChatBottomArea]; смена вкладки меняет только содержимое, а не размер.
 * Переключатель парит поверх сетки и прячется, пока сетку крутят вниз, а при прокрутке вверх возвращается
 * (#456) — и у стикеров, и у эмодзи (у эмодзи ряд категорий теперь сверху, как ряд паков).
 */
@Composable
private fun PanelTabs(
    tab: PanelTab,
    onTabChange: (PanelTab) -> Unit,
    showTabs: Boolean,
    emojiContent: @Composable () -> Unit,
    stickerContent: @Composable () -> Unit,
) {
    val floating = showTabs
    val tabsHeight = with(LocalDensity.current) { TABS_BLOCK.toPx() }
    // 0 — плашка на месте, tabsHeight — ушла вниз; вверх — сразу возвращается целиком, вниз — за пальцем
    val hidden = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(tab, showTabs) { hidden.snapTo(0f) }
    val connection = remember(floating, tabsHeight, scope) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!floating) return Offset.Zero
                when {
                    available.y > 0f && hidden.targetValue != 0f -> scope.launch { hidden.animateTo(0f, tween(TABS_SHOW_MS)) }
                    available.y < 0f -> scope.launch { hidden.snapTo((hidden.value - available.y).coerceIn(0f, tabsHeight)) }
                }
                return Offset.Zero
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .nestedScroll(connection),
        ) {
            CompositionLocalProvider(LocalPanelBottomInset provides if (floating) TABS_BLOCK else 0.dp) {
                PanelSwap(tab) { shown ->
                    when (shown) {
                        PanelTab.Emoji -> emojiContent()
                        PanelTab.Stickers -> stickerContent()
                    }
                }
            }
        }
        if (showTabs) {
            val tabs = PanelTab.entries
            // Стеклянная капсула с линзой, как нижняя панель (#612): только значки, подписи — для TalkBack
            ReachTabBar(
                items = tabs.map { TabItem(painterResource(it.icon), stringResource(it.label)) },
                selected = tabs.indexOf(tab),
                onSelect = { onTabChange(tabs[it]) },
                compact = true,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer {
                        translationY = hidden.value
                        alpha = 1f - hidden.value / tabsHeight
                    }
                    .padding(top = 2.dp, bottom = 6.dp)
                    .width(TABS_WIDTH),
            )
        }
    }
}

/**
 * Плавная подмена содержимого вкладки: старое уезжает в сторону и гаснет, новое въезжает с той стороны,
 * где его вкладка в переключателе.
 *
 * Сетка стикеров собирается почти секунду кадрами по 80–130 мс, и никакой переход поверх этого не плавный.
 * Поэтому вкладки, раз собравшись, не убираются, пока открыта панель, а стикеры собираются заранее —
 * через [PREWARM_DELAY_MS] после открытия панели, невидимыми. Скрытая вкладка почти прозрачна, её стикеры
 * стоят ([LocalStickersActive]), касания до неё не доходят. Переход — только прозрачность и сдвиг слоёв.
 * Если вкладка всё же собирается в момент перехода, анимация ждёт лёгких кадров ([awaitLightFrames]).
 */
@Composable
private fun PanelSwap(tab: PanelTab, content: @Composable (PanelTab) -> Unit) {
    var shown by remember { mutableStateOf(tab) }
    var leaving by remember { mutableStateOf<PanelTab?>(null) }
    val built = remember { mutableStateListOf(tab) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        delay(PREWARM_DELAY_MS)
        PanelTab.entries.forEach { if (it !in built) built.add(it) }
    }
    LaunchedEffect(tab) {
        if (tab == shown) return@LaunchedEffect
        val fresh = tab !in built
        if (fresh) built.add(tab)
        leaving = shown
        shown = tab
        progress.snapTo(0f)
        if (fresh) awaitLightFrames() else withFrameNanos { }
        progress.animateTo(1f, ReachMotion.defaultSpatial())
        leaving = null
    }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val shift = constraints.maxWidth * SWAP_SHIFT
        // Вперёд — к вкладке правее: новое въезжает справа
        val direction = if (shown.ordinal > (leaving ?: shown).ordinal) 1f else -1f
        // Один и тот же вызов для всех вкладок, по ключу: собранные не пересоздаются
        PanelTab.entries.filter { it in built }.forEach { panel ->
            key(panel) {
                val incoming = panel == shown
                val outgoing = panel == leaving
                Box(
                    Modifier
                        .fillMaxSize()
                        // Показанная — сверху: касания достаются ей
                        .zIndex(if (incoming) 1f else 0f)
                        .graphicsLayer {
                            val p = progress.value
                            when {
                                incoming -> {
                                    translationX = direction * shift * (1f - p)
                                    alpha = p.coerceIn(0f, 1f)
                                }
                                outgoing -> {
                                    translationX = -direction * shift * p
                                    alpha = (1f - p * SWAP_FADE_SPEED).coerceIn(0f, 1f)
                                }
                                // Не 0: слой с нулевой прозрачностью не рисуется, а стикеры должны
                                // отрисоваться заранее — иначе первый кадр каждого рисуется в переходе
                                else -> alpha = HIDDEN_ALPHA
                            }
                        }
                        .then(if (incoming) Modifier else Modifier.blockTouches()),
                ) {
                    // Анимации стикеров — только когда переход доиграл: их запуск дорогой
                    CompositionLocalProvider(LocalStickersActive provides (incoming && leaving == null)) { content(panel) }
                }
            }
        }
    }
}

/** Скрытая или уходящая вкладка не ловит касаний. */
private fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}

/**
 * Ждать, пока новое содержимое соберётся: два кадра подряд не дольше [LIGHT_FRAME_NS], но не дольше
 * [SWAP_WAIT_MAX_NS]. Сетка стикеров собирается почти секунду кадрами по 80–300 мс — пружина за это
 * время доигрывала бы впустую, и стикеры появлялись скачком.
 */
private suspend fun awaitLightFrames() {
    val start = withFrameNanos { it }
    var last = start
    var light = 0
    while (light < SWAP_LIGHT_FRAMES) {
        val now = withFrameNanos { it }
        light = if (now - last <= LIGHT_FRAME_NS) light + 1 else 0
        last = now
        if (now - start >= SWAP_WAIT_MAX_NS) return
    }
}

private val PanelTab.label: Int
    get() = when (this) {
        PanelTab.Emoji -> R.string.emoji_open
        PanelTab.Stickers -> R.string.stickers_tab
    }

private val PanelTab.icon: Int
    get() = when (this) {
        PanelTab.Emoji -> R.drawable.ic_emoji
        PanelTab.Stickers -> R.drawable.ic_sticker
    }

/** Вкладка «Стикеры» до сетки (#289). */
@Composable
internal fun StickerTabPlaceholder() {
    PanelMessage(stringResource(R.string.stickers_coming_soon))
}

@Composable
private fun PanelMessage(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = ReachTheme.colors.secondaryLabel,
            textAlign = TextAlign.Center,
        )
    }
}

/** Сколько панели видно: добирает до высоты клавиатуры, сколько та ещё не заняла. */
private fun Density.panelHeightPx(state: EmojiPanelState, insetPx: Int): Int {
    val targetPx = state.keyboardPx.takeIf { it > 0 } ?: DEFAULT_HEIGHT.roundToPx()
    val freePx = (targetPx - insetPx).coerceAtLeast(0)
    return when {
        state.open && state.searching -> SEARCH_HEIGHT.roundToPx()
        else -> (freePx * state.reveal.value).toInt()
    }
}

/**
 * Высота нижнего блока, пока панель уступает место клавиатуре. Блок начинает с высоты [fromPx], которая
 * была при переключении, и приходит к высоте клавиатуры [targetPx] по ходу её же анимации
 * (сдвиг [imePx] из [sourcePx] в [targetPx]). Пока клавиатура не тронулась, блок держит [fromPx];
 * высоты совпадают — блок не меняется ни на кадр, а с ним и поле ввода над ним. Не ниже клавиатуры
 * и навигационной полосы ([navPx]).
 */
internal fun yieldingBlockPx(fromPx: Int, imePx: Int, sourcePx: Int, targetPx: Int, navPx: Int): Int {
    val insetPx = maxOf(imePx, navPx)
    if (targetPx <= 0) return maxOf(fromPx, insetPx)
    val progress = if (targetPx == sourcePx) 1f else ((imePx - sourcePx).toFloat() / (targetPx - sourcePx)).coerceIn(0f, 1f)
    return maxOf((fromPx + (targetPx - fromPx) * progress).roundToInt(), insetPx)
}

private val DEFAULT_HEIGHT = 340.dp
private val SEARCH_HEIGHT = 112.dp
private val CORNER = 20.dp
private val TABS_WIDTH = 132.dp
private const val REVEAL_MS = 250

/** Сколько панель ждёт, что клавиатура начнёт выезжать; не начала — клавиатуры не будет (аппаратная). */
private const val YIELD_START_TIMEOUT_MS = 1000L

/** Страховка: клавиатура начала выезжать, но так и не встала на место. */
private const val YIELD_MAX_MS = 2000L

/** Плашка вкладок с отступами: высота сегментов (36) + 2 сверху + 6 снизу. */
private val TABS_BLOCK = 44.dp
private const val TABS_SHOW_MS = 180
/** Подмена вкладок: насколько (доля ширины) сдвигается содержимое и сколько кадров ждать сборки нового. */
private const val SWAP_SHIFT = 0.18f
private const val SWAP_LIGHT_FRAMES = 2
/** Собранная заранее вкладка: глазу не видна, но рисуется. */
private const val HIDDEN_ALPHA = 0.01f
/** Стикеры собираются заранее, когда панель эмодзи уже открылась и улеглась. */
private const val PREWARM_DELAY_MS = 600L
/** Лёгкий кадр — не дольше полутора кадров при 60 Гц. */
private const val LIGHT_FRAME_NS = 25_000_000L
private const val SWAP_WAIT_MAX_NS = 500_000_000L
/** Уходящее гаснет быстрее, чем проявляется новое: не просвечивают друг сквозь друга. */
private const val SWAP_FADE_SPEED = 1.6f
