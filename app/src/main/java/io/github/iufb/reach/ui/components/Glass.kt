package io.github.iufb.reach.ui.components

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.iufb.reach.ui.DevicePerformance
import io.github.iufb.reach.ui.PerfFlags
import io.github.iufb.reach.ui.theme.ReachTheme

/**
 * Размытие под шапкой, tab bar и плавающими пилюлями, как в Telegram iOS.
 *
 * Экран оборачивает содержимое в [GlassScope] и помечает прокручиваемую часть [glassSource];
 * всё, что рисуется поверх с [glass], размывает то, что под ним. Без [GlassScope]
 * (превью, экраны без размытия) [glass] — просто полупрозрачная подложка.
 */
private val LocalGlass = staticCompositionLocalOf<HazeState?> { null }

/** Есть ли над этим местом [GlassScope] (состояние размытия само по себе `null` у плотного стекла). */
private val LocalInGlassScope = staticCompositionLocalOf { false }

/**
 * [liveBlur] = false — стекло без живого размытия, плотной подложкой цвета панели (как iOS
 * с «Уменьшением прозрачности»). Живое размытие пересчитывается каждый кадр, пока под стеклом
 * что-то меняется, и на средних устройствах удваивает цену кадра (#304).
 */
@Composable
fun GlassScope(
    liveBlur: Boolean = true,
    /**
     * Внутри другого [GlassScope] не заводить своё, а делить родительское: так экраны вкладок в общем
     * хосте (#395) размываются под одним таббаром. Без родителя — как обычно, своё.
     */
    shareParent: Boolean = false,
    content: @Composable () -> Unit,
) {
    if (shareParent && LocalInGlassScope.current) {
        content()
        return
    }
    // Замеры #304 (только debug): glass=solid / glass=blur переопределяют выбор экрана
    val blur = when (PerfFlags["glass"]) {
        "solid" -> false
        "blur" -> true
        else -> liveBlur
    }
    val state = if (blur) rememberHazeState() else null
    CompositionLocalProvider(LocalGlass provides state, LocalInGlassScope provides true, content = content)
}

/**
 * Живое размытие там, где под стеклом всё время что-то движется (лента чата со стикерами,
 * анимированными эмодзи, GIF): только на мощных устройствах, как в Telegram Android.
 */
@Composable
fun rememberLiveBlurForAnimatedContent(): Boolean {
    val context = LocalContext.current.applicationContext
    return remember(context) { DevicePerformance.of(context) == DevicePerformance.High }
}

/** Содержимое, которое просвечивает сквозь стеклянные элементы. */
@Composable
fun Modifier.glassSource(): Modifier {
    val state = LocalGlass.current ?: return this
    return hazeSource(state)
}

/**
 * Стеклянная подложка формы [shape]. [elevated] — с мягкой тенью, как у плавающих пилюль;
 * у шапки и tab bar во всю ширину тени нет.
 */
@Composable
fun Modifier.glass(
    shape: Shape,
    elevated: Boolean = true,
    tint: Color = ReachTheme.colors.bar,
    /** Сколько подкраски поверх размытия; [GLASS_TINT_DENSE] — где поверх текст, а под ним любое медиа. */
    tintAlpha: Float = GLASS_TINT_ALPHA,
): Modifier {
    val colors = ReachTheme.colors
    val state = LocalGlass.current
    val base = if (elevated) shadow(GLASS_ELEVATION, shape, clip = false, ambientColor = SHADOW, spotColor = SHADOW) else this
    if (state == null) return base.clip(shape).background(tint, shape)
    val style = remember(colors, tint, tintAlpha) {
        HazeBlurStyle {
            blurRadius(GLASS_BLUR)
            backgroundColor(colors.background)
            colorEffects(listOf(HazeColorEffect.tint(tint.copy(alpha = tintAlpha))))
            fallbackColorEffect(HazeColorEffect.tint(tint))
        }
    }
    return base.clip(shape).hazeBlur(HazeInput.Sources(state), style)
}

/**
 * Фон во весь экран поверх ленты (запись кружка): сильно размытая лента с подкраской [tint], если
 * в [GlassScope] включено живое размытие; иначе — непрозрачная [fallback] (на средних и слабых
 * устройствах живое размытие под камерой стоило бы кадров превью, #304).
 */
@Composable
fun Modifier.glassBackdrop(radius: Dp, tint: Color, fallback: Brush): Modifier {
    val state = LocalGlass.current ?: return background(fallback)
    val style = remember(radius, tint) {
        HazeBlurStyle {
            blurRadius(radius)
            backgroundColor(tint.copy(alpha = 1f))
            colorEffects(listOf(HazeColorEffect.tint(tint)))
            fallbackColorEffect(HazeColorEffect.tint(tint.copy(alpha = 1f)))
        }
    }
    return background(fallback).hazeBlur(HazeInput.Sources(state), style)
}

private val GLASS_ELEVATION = 10.dp
private val GLASS_BLUR = 24.dp
private const val GLASS_TINT_ALPHA = 0.72f

/**
 * Плотная подкраска для пилюль шапки (#524): под ними проезжает лента, и над тёмным фото или
 * кружком обычная подкраска даёт серый фон, на котором серый статус не читается.
 */
const val GLASS_TINT_DENSE = 0.95f
private val SHADOW = Color.Black.copy(alpha = 0.18f)
