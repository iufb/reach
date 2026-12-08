package io.github.iufb.reach.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutIdParentData
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Текст сообщения и время с галочками в правом нижнем углу, как в Telegram iOS (#591).
 *
 * Время встаёт на базовую линию последней строки, если справа от неё хватает места. Не хватает —
 * уходит под текст, и пузырь растёт только на высоту времени, без пустой строки текста.
 *
 * [text] получает модификатор и колбэк раскладки: по нему видно, где кончается последняя строка.
 */
@Composable
internal fun TextWithMeta(
    text: @Composable (modifier: Modifier, onTextLayout: (TextLayoutResult) -> Unit) -> Unit,
    meta: @Composable (modifier: Modifier) -> Unit,
    modifier: Modifier = Modifier,
    gap: Dp = 8.dp,
) {
    val holder = remember { TextLayoutHolder() }
    val policy = remember(gap) { TextWithMetaPolicy(holder, gap) }
    Layout(
        content = {
            text(Modifier.layoutId(TEXT_ID)) { holder.result = it }
            meta(Modifier.layoutId(META_ID))
        },
        modifier = modifier,
        measurePolicy = policy,
    )
}

/** Раскладка текста, которую `Text` отдаёт в onTextLayout во время своего замера. */
private class TextLayoutHolder {
    var result: TextLayoutResult? = null
}

private class TextWithMetaPolicy(private val holder: TextLayoutHolder, private val gap: Dp) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val text = measurables.first { it.layoutId == TEXT_ID }.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val meta = measurables.first { it.layoutId == META_ID }.measure(Constraints(maxWidth = constraints.maxWidth))
        // Раскладка от прошлого замера другого текста не годится: тогда считаем, что время не влезло
        val layout = holder.result?.takeIf { it.size.width == text.width && it.size.height == text.height }
        val last = layout?.let { it.lineCount - 1 }
        val metaBaseline = meta[FirstBaseline].takeIf { it != AlignmentLine.Unspecified } ?: meta.height
        val placement = placeMeta(
            maxWidth = constraints.maxWidth,
            minWidth = constraints.minWidth,
            textWidth = text.width,
            textHeight = text.height,
            lastLine = if (layout == null || last == null) {
                null
            } else {
                LastLine(
                    right = layout.getLineRight(last),
                    baseline = layout.getLineBaseline(last),
                    rtl = layout.getParagraphDirection(layout.getLineStart(last)) == ResolvedTextDirection.Rtl,
                )
            },
            metaWidth = meta.width,
            metaHeight = meta.height,
            metaBaseline = metaBaseline,
            gap = gap.roundToPx(),
            drop = META_DROP.roundToPx(),
        )
        return layout(placement.width, placement.height) {
            text.place(0, 0)
            meta.place(placement.metaX, placement.metaY)
        }
    }

    // Пузырь мерит ширину по max intrinsic (#591): текст в одну строку и время справа от него
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.text.maxIntrinsicWidth(height) + gap.roundToPx() + measurables.meta.maxIntrinsicWidth(height)

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        maxOf(measurables.text.minIntrinsicWidth(height), measurables.meta.maxIntrinsicWidth(height))

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        measurables.text.minIntrinsicHeight(width) + measurables.meta.minIntrinsicHeight(Constraints.Infinity)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        measurables.text.maxIntrinsicHeight(width) + measurables.meta.maxIntrinsicHeight(Constraints.Infinity)

    private val List<IntrinsicMeasurable>.text get() = first { it.id == TEXT_ID }
    private val List<IntrinsicMeasurable>.meta get() = first { it.id == META_ID }
}

/** Последняя строка текста: где кончается, где её базовая линия, справа ли налево. */
internal data class LastLine(val right: Float, val baseline: Float, val rtl: Boolean)

/** Размер блока «текст + время» и место времени в нём. */
internal data class MetaPlacement(val width: Int, val height: Int, val metaX: Int, val metaY: Int, val inline: Boolean)

/**
 * Куда встаёт время. В строку — если справа от последней строки влезает [gap] + время; тогда время
 * на её базовой линии, опущенное на [drop] (как в Telegram iOS), но не ниже низа текста. Иначе — под
 * текстом, вплотную. Время всегда у правого края блока. Строка справа налево кончается слева, её
 * правый край — край текста, поэтому время для неё всегда под текстом. [lastLine] `null` — раскладка
 * неизвестна, время под текстом.
 */
internal fun placeMeta(
    maxWidth: Int,
    minWidth: Int,
    textWidth: Int,
    textHeight: Int,
    lastLine: LastLine?,
    metaWidth: Int,
    metaHeight: Int,
    metaBaseline: Int,
    gap: Int,
    drop: Int,
): MetaPlacement {
    // Правый край времени, если оно встаёт в последнюю строку; `null` — не встаёт
    val inlineRight = lastLine?.takeUnless { it.rtl }
        ?.let { ceil(it.right).toInt() + gap + metaWidth }
        ?.takeIf { it <= maxWidth }
    if (lastLine != null && inlineRight != null) {
        val width = maxOf(textWidth, inlineRight, minWidth).coerceAtMost(maxWidth)
        val onBaseline = lastLine.baseline.roundToInt() + drop - metaBaseline
        val y = onBaseline.coerceAtMost(textHeight - metaHeight).coerceAtLeast(0)
        return MetaPlacement(width, maxOf(textHeight, y + metaHeight), width - metaWidth, y, inline = true)
    }
    val width = maxOf(textWidth, metaWidth, minWidth).coerceAtMost(maxWidth)
    return MetaPlacement(width, textHeight + metaHeight, width - metaWidth, textHeight, inline = false)
}

/** layoutId ребёнка; у IntrinsicMeasurable нет свойства layoutId, только parentData. */
internal val IntrinsicMeasurable.id: Any? get() = (parentData as? LayoutIdParentData)?.layoutId

private const val TEXT_ID = "text"
private const val META_ID = "meta"

/** Насколько базовая линия времени ниже базовой линии текста. */
private val META_DROP = 2.dp
