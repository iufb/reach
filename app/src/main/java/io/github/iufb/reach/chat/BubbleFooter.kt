package io.github.iufb.reach.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * Колонка пузыря. Как Column, но дети с [bubbleFooter] меряются последними и не уже остальных:
 * время в подвале встаёт к правому краю пузыря, даже если пузырь шире подвала (цитата, фото), и
 * без замера intrinsic у медиа (#588).
 */
@Composable
internal fun BubbleColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier, BubbleColumnPolicy)
}

/** Ребёнок [BubbleColumn] шириной во весь пузырь. */
internal fun Modifier.bubbleFooter(): Modifier = layoutId(FOOTER_ID)

private object BubbleColumnPolicy : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val body = measurables.associateWith { m -> if (m.layoutId == FOOTER_ID) null else m.measure(loose) }
        val bodyWidth = body.values.maxOfOrNull { it?.width ?: 0 } ?: 0
        val footerMin = maxOf(bodyWidth, constraints.minWidth).coerceAtMost(constraints.maxWidth)
        val placeables = measurables.map { m ->
            body[m] ?: m.measure(loose.copy(minWidth = footerMin))
        }
        val width = maxOf(placeables.maxOfOrNull { it.width } ?: 0, constraints.minWidth)
        val height = maxOf(placeables.sumOf { it.height }, constraints.minHeight)
        return layout(width, height) {
            var y = 0
            placeables.forEach {
                it.place(0, y)
                y += it.height
            }
        }
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) } ?: 0

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.maxOfOrNull { it.minIntrinsicWidth(Constraints.Infinity) } ?: 0

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        measurables.sumOf { it.minIntrinsicHeight(width) }

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        measurables.sumOf { it.maxIntrinsicHeight(width) }
}

/**
 * Чипы реакций рядами и время справа в последнем ряду, как в Telegram iOS. Не влезает — время
 * под чипами. Время у правого края блока: в [BubbleColumn] это правый край пузыря.
 */
@Composable
internal fun ReactionsWithMeta(
    chips: @Composable () -> Unit,
    meta: @Composable (modifier: Modifier) -> Unit,
    modifier: Modifier = Modifier,
    top: Dp = 4.dp,
    spacing: Dp = 4.dp,
    metaGap: Dp = 8.dp,
) {
    val policy = remember(top, spacing, metaGap) { ReactionsWithMetaPolicy(top, spacing, metaGap) }
    Layout(
        content = {
            chips()
            meta(Modifier.layoutId(META_ID))
        },
        modifier = modifier,
        measurePolicy = policy,
    )
}

private class ReactionsWithMetaPolicy(private val top: Dp, private val spacing: Dp, private val metaGap: Dp) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val loose = Constraints(maxWidth = constraints.maxWidth)
        val chips = measurables.filter { it.layoutId != META_ID }.map { it.measure(loose) }
        val meta = measurables.first { it.layoutId == META_ID }.measure(loose)
        val flow = flowWithMeta(
            chips = chips.map { IntSize(it.width, it.height) },
            meta = IntSize(meta.width, meta.height),
            maxWidth = constraints.maxWidth,
            minWidth = constraints.minWidth,
            top = top.roundToPx(),
            spacing = spacing.roundToPx(),
            metaGap = metaGap.roundToPx(),
        )
        return layout(flow.width, flow.height) {
            chips.forEachIndexed { i, chip -> chip.place(flow.chips[i]) }
            meta.place(flow.meta)
        }
    }

    // Ширина пузыря по intrinsic (текстовый пузырь): все чипы в ряд и время за ними
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int {
        val chips = measurables.filter { it.id != META_ID }
        val meta = measurables.first { it.id == META_ID }
        return chips.sumOf { it.maxIntrinsicWidth(Constraints.Infinity) } +
            spacing.roundToPx() * (chips.size - 1).coerceAtLeast(0) +
            metaGap.roundToPx() + meta.maxIntrinsicWidth(Constraints.Infinity)
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) } ?: 0

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        top.roundToPx() + measurables.sumOf { it.minIntrinsicHeight(Constraints.Infinity) }

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        top.roundToPx() + measurables.sumOf { it.maxIntrinsicHeight(Constraints.Infinity) }
}

/** Где стоят чипы и время и какого размера весь блок. */
internal data class FlowPlacement(val width: Int, val height: Int, val chips: List<IntOffset>, val meta: IntOffset)

/**
 * Раскладка чипов рядами слева направо через [spacing], первый ряд с отступом [top]. Время — у
 * правого края блока, низом по низу последнего ряда, если между ним и последним чипом остаётся
 * [metaGap]; иначе под чипами. Без чипов — одно время.
 */
internal fun flowWithMeta(
    chips: List<IntSize>,
    meta: IntSize,
    maxWidth: Int,
    minWidth: Int,
    top: Int,
    spacing: Int,
    metaGap: Int,
): FlowPlacement {
    if (chips.isEmpty()) {
        val width = maxOf(meta.width, minWidth).coerceAtMost(maxWidth)
        return FlowPlacement(width, meta.height, emptyList(), IntOffset(width - meta.width, 0))
    }
    val positions = ArrayList<IntOffset>(chips.size)
    var x = 0
    var rowTop = top
    var rowHeight = 0
    var widest = 0
    chips.forEach { chip ->
        if (x > 0 && x + chip.width > maxWidth) {
            rowTop += rowHeight + spacing
            x = 0
            rowHeight = 0
        }
        positions += IntOffset(x, rowTop)
        widest = maxOf(widest, x + chip.width)
        x += chip.width + spacing
        rowHeight = maxOf(rowHeight, chip.height)
    }
    val lastRowRight = x - spacing
    val rowBottom = rowTop + rowHeight
    val inlineRight = lastRowRight + metaGap + meta.width
    return if (inlineRight <= maxWidth) {
        val width = maxOf(widest, inlineRight, minWidth).coerceAtMost(maxWidth)
        val metaY = (rowBottom - meta.height).coerceAtLeast(rowTop)
        FlowPlacement(width, maxOf(rowBottom, metaY + meta.height), positions, IntOffset(width - meta.width, metaY))
    } else {
        val width = maxOf(widest, meta.width, minWidth).coerceAtMost(maxWidth)
        FlowPlacement(width, rowBottom + meta.height, positions, IntOffset(width - meta.width, rowBottom))
    }
}

private const val FOOTER_ID = "bubble-footer"
private const val META_ID = "meta"
