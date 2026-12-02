package io.github.iufb.reach.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import io.github.iufb.reach.ui.ExpressiveFlags
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.R
import io.github.iufb.reach.ui.components.BackPill
import io.github.iufb.reach.ui.components.GlassScope
import io.github.iufb.reach.ui.components.GroupedCell
import io.github.iufb.reach.ui.components.GroupedSection
import io.github.iufb.reach.ui.components.ReachTopBar
import io.github.iufb.reach.ui.components.TopBarHeight
import io.github.iufb.reach.ui.components.glassSource
import io.github.iufb.reach.ui.theme.ReachTheme
import io.github.iufb.reach.wallpaper.SampleBubbles
import io.github.iufb.reach.wallpaper.chatWallpaper

/**
 * Настройки → Оформление (#543), как в Telegram iOS: сверху — как выглядит чат с выбранными обоями
 * текущей темы, ниже — переход в «Обои для чатов» и переключатель фигур у иконок настроек.
 */
@Composable
fun AppearanceScreen(onBack: () -> Unit, onOpenWallpaper: () -> Unit) {
    val colors = ReachTheme.colors
    val context = LocalContext.current
    GlassScope {
        Box(Modifier.fillMaxSize().background(colors.groupedBackground)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .glassSource()
                    .verticalScroll(rememberScrollState())
                    .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + TopBarHeight)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            ) {
                GroupedSection {
                    // Те же обои, что в чатах: выбранные в аккаунте, иначе встроенные Telegram
                    Box(Modifier.fillMaxWidth().height(PREVIEW_HEIGHT).chatWallpaper(null), contentAlignment = Alignment.Center) {
                        SampleBubbles()
                    }
                    GroupedCell(stringResource(R.string.wallpaper_title), onClick = onOpenWallpaper, divider = false)
                }
                // Фигуры Expressive у плашек иконок настроек (#468, ADR-0016) — перенесено сюда из главных настроек
                GroupedSection {
                    GroupedCell(
                        stringResource(R.string.settings_icon_shapes),
                        onClick = { ExpressiveFlags.setSettingsShapes(context, !ExpressiveFlags.settingsShapes) },
                        chevron = false,
                        divider = false,
                        trailing = {
                            Switch(
                                checked = ExpressiveFlags.settingsShapes,
                                onCheckedChange = { ExpressiveFlags.setSettingsShapes(context, it) },
                            )
                        },
                    )
                }
            }
            ReachTopBar(
                title = stringResource(R.string.appearance_title),
                navigation = { BackPill(onBack) },
                background = colors.groupedBackground,
            )
        }
    }
}

private val PREVIEW_HEIGHT = 200.dp
