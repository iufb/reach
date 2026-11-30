package io.github.iufb.reach.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Шапка панелей стикеров и эмодзи, как в Telegram iOS (#456): сверху ряд значков (паки, категории), под ним
 * поиск, дальше сетка. У самого верха оба едут вместе с сеткой; прокрутка вниз прячет ряд, любая прокрутка
 * вверх сразу возвращает его поверх сетки; поиск появляется только у самого верха. Пока ищем — поле
 * закреплено сверху, ряд под ним.
 *
 * Сетка получает верхний отступ «ряд + поиск» и обработчик [rememberPanelStripScroll]; ряд — [panelStrip],
 * поле поиска — [panelSearch]. Порядок слоёв: сетка < поиск < ряд.
 */
@Stable
class PanelHeader {
    /** Ряд значков: 0 — на месте, −высота — спрятан. Вверх — выезжает целиком (анимация), вниз — за пальцем. */
    val strip = Animatable(0f)
    /** Высота поля поиска с отступами, px. */
    var searchHeight by mutableIntStateOf(0)
    var grid: LazyGridState? by mutableStateOf(null)

    /** На сколько px сетка прокручена от самого верха; ушла дальше первого элемента — «очень далеко». */
    fun contentScroll(): Int {
        val state = grid ?: return 0
        val first = state.layoutInfo.visibleItemsInfo.firstOrNull() ?: return 0
        return if (first.index == 0) -first.offset.y else FAR
    }

    private companion object {
        const val FAR = 100_000
    }
}

/** Сетка [grid] — та, чью прокрутку читает шапка [header]. */
@Composable
fun TrackPanelGrid(header: PanelHeader, grid: LazyGridState) {
    DisposableEffect(header, grid) {
        header.grid = grid
        onDispose { if (header.grid === grid) header.grid = null }
    }
}

/**
 * Прокрутка сетки вниз прячет ряд значков высотой [stripHeight], вверх — сразу возвращает. Пока [searching],
 * ряд стоит на месте.
 */
@Composable
fun rememberPanelStripScroll(header: PanelHeader, stripHeight: Dp, searching: Boolean): NestedScrollConnection {
    val stripPx = with(LocalDensity.current) { stripHeight.toPx() }
    LaunchedEffect(searching) { if (searching) header.strip.snapTo(0f) }
    val searchingNow by rememberUpdatedState(searching)
    val scope = rememberCoroutineScope()
    return remember(header, stripPx, scope) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (searchingNow) return Offset.Zero
                when {
                    available.y > 0f && header.strip.targetValue != 0f -> scope.launch { header.strip.animateTo(0f, tween(STRIP_SHOW_MS)) }
                    available.y < 0f -> scope.launch { header.strip.snapTo((header.strip.value + available.y).coerceIn(-stripPx, 0f)) }
                }
                return Offset.Zero
            }
        }
    }
}

/** Положение ряда значков: при поиске — под полем, иначе у верха едет с сеткой и прячется по [PanelHeader.strip]. */
fun Modifier.panelStrip(header: PanelHeader, searching: Boolean): Modifier = offset {
    val y = if (searching) header.searchHeight else maxOf(header.strip.value, -header.contentScroll().toFloat()).roundToInt()
    IntOffset(0, y)
}

/**
 * Положение поля поиска (под рядом высотой [stripHeightPx], уезжает с сеткой) и замер его высоты. Отступы поля
 * — после этого модификатора, чтобы вошли в [PanelHeader.searchHeight].
 */
fun Modifier.panelSearch(header: PanelHeader, stripHeightPx: Int, searching: Boolean): Modifier = this
    .offset { IntOffset(0, if (searching) 0 else stripHeightPx - header.contentScroll()) }
    .onSizeChanged { header.searchHeight = it.height }

private const val STRIP_SHOW_MS = 180
