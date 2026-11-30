package io.github.iufb.reach.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.ui.theme.ReachTheme

/**
 * Сегментный переключатель iOS: на дорожке плашка выбранного сегмента, которая переезжает к новому выбору.
 * Плашка светлее дорожки в обеих темах: днём белая `cell` на сером `fill`, ночью наоборот.
 */
@Composable
fun SegmentedControl(
    items: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReachTheme.colors
    val track = RoundedCornerShape(percent = 50)
    val trackColor = if (colors.isDark) colors.cell else colors.fill
    val thumbColor = if (colors.isDark) colors.fill else colors.cell
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(SEGMENT_HEIGHT)
            .clip(track)
            .background(trackColor)
            .padding(SEGMENT_INSET),
    ) {
        val segment = maxWidth / items.size
        val offset by animateDpAsState(segment * selected, tween(SLIDE_MS), label = "segment")
        Box(
            Modifier
                .offset(x = offset)
                .width(segment)
                .fillMaxHeight()
                .shadow(1.dp, track)
                .background(thumbColor, track),
        )
        Row(Modifier.fillMaxWidth()) {
            items.forEachIndexed { index, label ->
                Box(
                    Modifier
                        .width(segment)
                        .fillMaxHeight()
                        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Tab) { onSelect(index) }
                        .semantics { this.selected = index == selected },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (index == selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = colors.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Вкладки-пилюли с прокруткой (медиа в профиле, «Все / Пропущенные» в звонках): стеклянная дорожка по размеру содержимого,
 * выбранная вкладка — плашка `fill` / `cell`. Подходит, когда вкладок много и они разной ширины.
 */
@Composable
fun PillTabs(
    items: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
) {
    val colors = ReachTheme.colors
    val pill = RoundedCornerShape(percent = 50)
    val thumb = if (colors.isDark) colors.fill else colors.groupedBackground
    Row(
        modifier
            .horizontalScroll(rememberScrollState())
            .padding(contentPadding)
            .glass(pill)
            .padding(SEGMENT_INSET),
    ) {
        items.forEachIndexed { index, label ->
            val isSelected = index == selected
            Box(
                Modifier
                    .height(SEGMENT_HEIGHT)
                    .clip(pill)
                    .background(if (isSelected) thumb else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(index) }
                    .semantics { this.selected = isSelected }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Ширина — по жирному начертанию: при переключении сегмент не меняет размер, пилюля не прыгает
                Text(
                    label,
                    modifier = Modifier.alpha(0f).clearAndSetSemantics {},
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = colors.label,
                    maxLines = 1,
                )
            }
        }
    }
}

private val SEGMENT_HEIGHT = 36.dp
private val SEGMENT_INSET = 3.dp
private const val SLIDE_MS = 220
