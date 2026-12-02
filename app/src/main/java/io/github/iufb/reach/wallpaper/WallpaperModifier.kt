package io.github.iufb.reach.wallpaper

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dagger.hilt.android.EntryPointAccessors
import io.github.iufb.reach.media.MediaEntryPoint
import io.github.iufb.reach.ui.theme.ReachTheme

/**
 * Обои за лентой чата (эпик #539): обои чата, иначе выбранные в аккаунте, иначе встроенные Telegram.
 * Пока картинка обоев готовится (или их нет) — запасной градиент темы. Рисуется в `drawBehind` того же
 * слоя, что и лента, поэтому размывается вместе с ней под меню сообщения.
 */
@Composable
fun Modifier.chatWallpaper(chat: ChatWallpaper?): Modifier {
    val context = LocalContext.current.applicationContext
    val entry = remember(context) { EntryPointAccessors.fromApplication(context, MediaEntryPoint::class.java) }
    val repository = remember(entry) { entry.wallpapers() }
    val renderer = remember(entry) { entry.wallpaperRenderer() }
    val defaults by repository.defaults.collectAsState()
    val builtIn by repository.builtIn.collectAsState()
    val colors = ReachTheme.colors
    val wallpaper = effectiveWallpaper(colors.isDark, chat, defaults, builtIn)
    // Затемнение своих обоев чата в тёмной теме (кроме инвертированных узоров — они и так тёмные)
    val dimming = if (colors.isDark && chat != null && wallpaper is Wallpaper.Image) chat.darkDimming / 100f else 0f
    var layoutSize by remember { mutableStateOf(IntSize.Zero) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(wallpaper, layoutSize) {
        if (layoutSize == IntSize.Zero) return@LaunchedEffect
        bitmap = wallpaper?.let { renderer.cached(it, layoutSize.width, layoutSize.height) ?: renderer.render(it, layoutSize.width, layoutSize.height) }
    }
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    val fallback = remember(colors.wallpaperTop, colors.wallpaperBottom) {
        Brush.verticalGradient(listOf(colors.wallpaperTop, colors.wallpaperBottom))
    }
    return onSizeChanged { layoutSize = it }.drawBehind {
        if (image != null && image.width == layoutSize.width && image.height == layoutSize.height) {
            drawImage(image, dstOffset = IntOffset.Zero)
            if (dimming > 0f) drawRect(Color.Black.copy(alpha = dimming))
        } else {
            drawRect(fallback)
        }
    }
}
