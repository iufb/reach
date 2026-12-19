package io.github.iufb.reach.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.ui.theme.ReachTheme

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
