package io.github.iufb.reach.wallpaper

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Цвет плашек поверх обоев (#542): даты, служебные сообщения, время под стикерами и кружками.
 * Как в Telegram iOS (`serviceColor(with:)`): берём средний цвет обоев, затемняем и чуть насыщаем,
 * делаем полупрозрачным; текст на плашке белый. Здесь только арифметика на Int — без android.graphics,
 * чтобы проверялось JVM-тестами.
 */

/** Средний цвет заливки, `0xRRGGBB`. */
internal fun WallpaperFill.averageColor(): Int = when (this) {
    is WallpaperFill.Solid -> color and RGB_MASK
    is WallpaperFill.Gradient -> averageRgb(intArrayOf(top, bottom))
    is WallpaperFill.Freeform -> if (colors.isEmpty()) 0 else averageRgb(colors.toIntArray())
}

/**
 * Средний цвет обоев без картинки, `0xRRGGBB`: у узора — по заливке (узор тонкий и цвет почти не меняет;
 * у инвертированного тёмного узора тон тот же, а яркость в тёмной теме всё равно ограничивает [serviceBubbleColor]).
 * Для [Wallpaper.Image] — `null`: средний цвет считается по уменьшенной картинке.
 */
internal fun Wallpaper.averageColor(): Int? = when (this) {
    is Wallpaper.Fill -> fill.averageColor()
    is Wallpaper.Pattern -> fill.averageColor()
    is Wallpaper.Image -> null
}

/** Средний цвет по каналам, альфа отбрасывается; пустой массив — чёрный. */
internal fun averageRgb(colors: IntArray): Int {
    if (colors.isEmpty()) return 0
    var r = 0L
    var g = 0L
    var b = 0L
    for (c in colors) {
        r += (c shr 16) and 0xFF
        g += (c shr 8) and 0xFF
        b += c and 0xFF
    }
    val n = colors.size
    return rgb(((r + n / 2) / n).toInt(), ((g + n / 2) / n).toInt(), ((b + n / 2) / n).toInt())
}

/** Цвет [rgb], затемнённый на [amount] (0..1) — как затемнение обоев чата в тёмной теме. */
internal fun dimRgb(rgb: Int, amount: Float): Int {
    val k = 1f - amount.coerceIn(0f, 1f)
    return rgb(
        (((rgb shr 16) and 0xFF) * k).roundToInt(),
        (((rgb shr 8) and 0xFF) * k).roundToInt(),
        ((rgb and 0xFF) * k).roundToInt(),
    )
}

/**
 * Подложка плашек на обоях со средним цветом [average] (`0xRRGGBB`), ARGB с альфой.
 * Тон обоев сохраняется, насыщенность чуть растёт (как в iOS), яркость падает. Днём непрозрачность
 * растёт со светлотой обоев, чтобы белый текст читался и на светлых; ночью плашка остаётся тёмной
 * (но не темнее почти чёрных обоев — иначе её не видно).
 */
internal fun serviceBubbleColor(average: Int, dark: Boolean): Int {
    val (h, s, v) = rgbToHsv(average)
    val saturation = if (s > 0f) min(1f, s + 0.05f + 0.1f * (1f - s)) else 0f
    val brightness: Float
    val alpha: Float
    if (dark) {
        brightness = (v * NIGHT_BRIGHTNESS).coerceIn(NIGHT_MIN_BRIGHTNESS, NIGHT_MAX_BRIGHTNESS)
        alpha = NIGHT_ALPHA
    } else {
        brightness = v * DAY_BRIGHTNESS
        alpha = (DAY_ALPHA_BASE + DAY_ALPHA_PER_LUMA * luma(average)).coerceIn(DAY_ALPHA_MIN, DAY_ALPHA_MAX)
    }
    return ((alpha * 255).roundToInt() shl 24) or hsvToRgb(h, saturation, brightness)
}

/** Светлота 0..1 по весам Rec. 601. */
internal fun luma(rgb: Int): Float =
    (0.299f * ((rgb shr 16) and 0xFF) + 0.587f * ((rgb shr 8) and 0xFF) + 0.114f * (rgb and 0xFF)) / 255f

/** Тон 0..360, насыщенность и яркость 0..1. */
internal fun rgbToHsv(rgb: Int): Triple<Float, Float, Float> {
    val r = ((rgb shr 16) and 0xFF) / 255f
    val g = ((rgb shr 8) and 0xFF) / 255f
    val b = (rgb and 0xFF) / 255f
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val delta = maxC - minC
    val hue = when {
        delta == 0f -> 0f
        maxC == r -> 60f * (((g - b) / delta) % 6f)
        maxC == g -> 60f * ((b - r) / delta + 2f)
        else -> 60f * ((r - g) / delta + 4f)
    }.let { if (it < 0f) it + 360f else it }
    val saturation = if (maxC == 0f) 0f else delta / maxC
    return Triple(hue, saturation, maxC)
}

/** Обратно к `0xRRGGBB`. */
internal fun hsvToRgb(hue: Float, saturation: Float, value: Float): Int {
    val s = saturation.coerceIn(0f, 1f)
    val v = value.coerceIn(0f, 1f)
    val h = ((hue % 360f) + 360f) % 360f
    val c = v * s
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = v - c
    val (r, g, b) = when ((h / 60f).toInt()) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return rgb(((r + m) * 255).roundToInt(), ((g + m) * 255).roundToInt(), ((b + m) * 255).roundToInt())
}

private fun rgb(r: Int, g: Int, b: Int): Int = (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

private const val RGB_MASK = 0xFFFFFF
private const val DAY_BRIGHTNESS = 0.55f
private const val DAY_ALPHA_BASE = 0.25f
private const val DAY_ALPHA_PER_LUMA = 0.35f
private const val DAY_ALPHA_MIN = 0.3f
private const val DAY_ALPHA_MAX = 0.6f
private const val NIGHT_BRIGHTNESS = 0.65f
private const val NIGHT_MIN_BRIGHTNESS = 0.2f
private const val NIGHT_MAX_BRIGHTNESS = 0.3f
private const val NIGHT_ALPHA = 0.6f
