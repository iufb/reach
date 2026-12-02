package io.github.iufb.reach.wallpaper

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dagger.hilt.android.EntryPointAccessors
import io.github.iufb.reach.media.MediaEntryPoint
import io.github.iufb.reach.ui.components.rememberAnimationsEnabled
import io.github.iufb.reach.ui.theme.ReachMotion
import io.github.iufb.reach.ui.theme.ReachTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Обои за лентой чата (эпик #539): обои чата, иначе выбранные в аккаунте, иначе встроенные Telegram.
 * Пока картинка обоев готовится (или их нет) — запасной градиент темы. Рисуется в `drawBehind` того же
 * слоя, что и лента, поэтому размывается вместе с ней под меню сообщения.
 *
 * Градиент из 3–4 цветов (один или под узором) перетекает на следующую фазу по каждому сигналу [sends]
 * (#545). Такие обои рисуются слоями: маленькая сетка градиента ([WallpaperRenderer.freeform]),
 * растянутая на экран, и поверх — готовый слой узора ([WallpaperRenderer.patternLayer]). Кадр анимации
 * пересчитывает только сетку, узор не перерисовывается. Фаза живёт, пока открыт экран чата, и при новом
 * входе начинается с нуля. Без отправок цикла кадров нет; с выключенными системными анимациями фаза
 * меняется сразу.
 */
@Composable
fun Modifier.chatWallpaper(chat: ChatWallpaper?, sends: Flow<Unit> = emptyFlow()): Modifier {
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
    // Перетекающий градиент: слои и текущий кадр сетки; читаются только в отрисовке
    var flowing by remember { mutableStateOf<FlowingLayers?>(null) }
    var grid by remember { mutableStateOf<ImageBitmap?>(null) }
    val phase = remember { Animatable(0f) }
    val freeformColors = wallpaper?.freeformColors()
    LaunchedEffect(wallpaper, layoutSize) {
        if (layoutSize == IntSize.Zero) return@LaunchedEffect
        val width = layoutSize.width
        val height = layoutSize.height
        if (freeformColors != null) {
            val pattern = (wallpaper as? Wallpaper.Pattern)?.let { renderer.patternLayer(it, width, height) }
            grid = withContext(Dispatchers.Default) { WallpaperRenderer.freeform(freeformColors, phase.value) }.asImageBitmap()
            flowing = FlowingLayers(pattern?.asImageBitmap(), inverted = (wallpaper as? Wallpaper.Pattern)?.inverted == true, layoutSize)
            bitmap = null
        } else {
            bitmap = wallpaper?.let { renderer.cached(it, width, height) ?: renderer.render(it, width, height) }
            flowing = null
        }
    }
    val animate = rememberAnimationsEnabled()
    val currentColors by rememberUpdatedState(freeformColors)
    LaunchedEffect(sends, animate) {
        sends.collect {
            val gradient = currentColors ?: return@collect
            // Цель всегда целая: частые отправки подряд перенаправляют пружину на следующую фазу
            val target = phase.targetValue + 1f
            if (!animate) {
                phase.snapTo(target)
                grid = WallpaperRenderer.freeform(gradient, target).asImageBitmap()
                return@collect
            }
            launch {
                phase.animateTo(target, ReachMotion.slowEffects()) {
                    grid = WallpaperRenderer.freeform(gradient, value).asImageBitmap()
                }
            }
        }
    }
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    val fallback = remember(colors.wallpaperTop, colors.wallpaperBottom) {
        Brush.verticalGradient(listOf(colors.wallpaperTop, colors.wallpaperBottom))
    }
    return onSizeChanged { layoutSize = it }.drawBehind {
        val layers = flowing
        val frame = grid
        if (layers != null && frame != null && layers.size == layoutSize) {
            val pattern = layers.pattern
            if (pattern != null && layers.inverted) {
                // Чёрный фон, а градиент — только внутри маски узора
                drawRect(Color.Black)
                drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint())
                drawImage(pattern, topLeft = Offset.Zero)
                drawImage(frame, dstOffset = IntOffset.Zero, dstSize = layoutSize, blendMode = BlendMode.SrcIn)
                drawContext.canvas.restore()
            } else {
                drawImage(frame, dstOffset = IntOffset.Zero, dstSize = layoutSize)
                if (pattern != null) drawImage(pattern, topLeft = Offset.Zero, blendMode = BlendMode.Softlight)
            }
        } else if (image != null && image.width == layoutSize.width && image.height == layoutSize.height) {
            drawImage(image, dstOffset = IntOffset.Zero)
            if (dimming > 0f) drawRect(Color.Black.copy(alpha = dimming))
        } else {
            drawRect(fallback)
        }
    }
}

/** Слои перетекающего градиента под размер [size]; [pattern] `null` — узора нет (или не разобрался). */
private class FlowingLayers(val pattern: ImageBitmap?, val inverted: Boolean, val size: IntSize)

/** Цвета градиента, который умеет перетекать; `null` — у обоев другая заливка или это фото. */
private fun Wallpaper.freeformColors(): List<Int>? = when (this) {
    is Wallpaper.Fill -> (fill as? WallpaperFill.Freeform)?.colors
    is Wallpaper.Pattern -> (fill as? WallpaperFill.Freeform)?.colors
    is Wallpaper.Image -> null
}
