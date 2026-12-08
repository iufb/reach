package io.github.iufb.reach.profile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.iufb.reach.R
import io.github.iufb.reach.gallery.GalleryTab
import io.github.iufb.reach.ui.theme.ReachTheme

/**
 * Переключатель разделов профиля (#599, вариант D из макета): крупное название раздела, число и шеврон.
 * Тап открывает меню непустых разделов с количеством. Название меняется сдвигом в сторону, куда
 * переключились (свайпом по контенту или из меню). Справа — поиск, если он есть в разделе.
 */
@Composable
internal fun SectionSwitcher(
    selected: GalleryTab,
    tabs: List<GalleryTab>,
    counts: Map<GalleryTab, Int>,
    onSelect: (GalleryTab) -> Unit,
    onSearch: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = ReachTheme.colors
    var open by remember { mutableStateOf(false) }
    val chevron by animateFloatAsState(if (open) 180f else 0f, tween(CHEVRON_MS), label = "chevron")
    Row(modifier.fillMaxWidth().height(SWITCHER_HEIGHT).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            Row(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = tabs.size > 1, role = Role.DropdownList) { open = true }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedContent(
                    targetState = selected,
                    transitionSpec = {
                        val forward = targetState.ordinal > initialState.ordinal
                        val direction = if (forward) 1 else -1
                        (slideInHorizontally(tween(SWITCH_MS)) { it / 3 * direction } + fadeIn(tween(SWITCH_MS))) togetherWith
                            (slideOutHorizontally(tween(SWITCH_MS)) { -it / 3 * direction } + fadeOut(tween(SWITCH_MS / 2))) using
                            SizeTransform(clip = false)
                    },
                    label = "section",
                ) { tab ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(tab.label), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = colors.label)
                        Spacer(Modifier.width(6.dp))
                        Text((counts[tab] ?: 0).toString(), style = MaterialTheme.typography.bodyLarge, color = colors.secondaryLabel)
                    }
                }
                if (tabs.size > 1) {
                    Icon(
                        painterResource(R.drawable.ic_chevron_down),
                        contentDescription = stringResource(R.string.gallery_sections),
                        modifier = Modifier.padding(start = 4.dp).size(18.dp).rotate(chevron),
                        tint = colors.accent,
                    )
                }
            }
            if (open) {
                SectionMenu(selected, tabs, counts, onSelect = { open = false; onSelect(it) }, onDismiss = { open = false })
            }
        }
        Spacer(Modifier.weight(1f))
        if (onSearch != null) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(colors.fill).clickable(role = Role.Button, onClick = onSearch),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_search), stringResource(R.string.gallery_search), Modifier.size(20.dp), tint = colors.label)
            }
        }
    }
}

/** Меню разделов под переключателем: значок, название, количество; текущий — с галочкой. */
@Composable
private fun SectionMenu(
    selected: GalleryTab,
    tabs: List<GalleryTab>,
    counts: Map<GalleryTab, Int>,
    onSelect: (GalleryTab) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = ReachTheme.colors
    val offset = with(LocalDensity.current) { IntOffset(0, MENU_OFFSET.roundToPx()) }
    Popup(alignment = Alignment.TopStart, offset = offset, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Column(
            Modifier
                .width(MENU_WIDTH)
                .shadow(16.dp, RoundedCornerShape(MENU_CORNER))
                .clip(RoundedCornerShape(MENU_CORNER))
                .background(colors.cell),
        ) {
            tabs.forEachIndexed { index, tab ->
                if (index > 0) HorizontalDivider(Modifier.padding(start = 48.dp), thickness = 0.5.dp, color = colors.separator)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { onSelect(tab) }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(tab.icon), contentDescription = null, Modifier.size(22.dp), tint = colors.accent)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        stringResource(tab.label),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (tab == selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = colors.label,
                    )
                    Text((counts[tab] ?: 0).toString(), style = MaterialTheme.typography.bodyMedium, color = colors.secondaryLabel)
                    if (tab == selected) {
                        Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.padding(start = 8.dp).size(18.dp), tint = colors.accent)
                    } else {
                        Spacer(Modifier.width(26.dp))
                    }
                }
            }
        }
    }
}

/** Высота строки переключателя — по ней же липкая копия под шапкой. */
internal val SWITCHER_HEIGHT = 52.dp
private val MENU_OFFSET = 44.dp
private val MENU_WIDTH = 248.dp
private val MENU_CORNER = 14.dp
private const val SWITCH_MS = 220
private const val CHEVRON_MS = 180
