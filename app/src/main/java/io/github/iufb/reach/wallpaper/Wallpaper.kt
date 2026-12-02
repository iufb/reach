package io.github.iufb.reach.wallpaper

import io.github.iufb.reach.files.TdFile
import io.github.iufb.reach.files.toTdFile
import org.drinkless.tdlib.TdApi

/** Заливка обоев: цвета — ARGB без альфы из TDLib (`0xRRGGBB`), альфу добавляет отрисовка. */
sealed interface WallpaperFill {
    data class Solid(val color: Int) : WallpaperFill

    /** Градиент сверху вниз, повёрнутый на [angle] градусов (0, 45 … 315). */
    data class Gradient(val top: Int, val bottom: Int, val angle: Int) : WallpaperFill

    /** Градиент из 3–4 цветов, плавно перетекающий («freeform»). */
    data class Freeform(val colors: List<Int>) : WallpaperFill
}

/**
 * Обои (GLOSSARY.md, эпик #539) — то, что за лентой сообщений. [id] — id обоев на сервере
 * (для `InputBackgroundRemote`), [name] — их имя для ссылки `t.me/bg/…`, [isDark] — для тёмной темы.
 */
sealed interface Wallpaper {
    val id: Long
    val name: String
    val isDark: Boolean

    /** Цвет или градиент без узора. */
    data class Fill(override val id: Long, override val name: String, override val isDark: Boolean, val fill: WallpaperFill) : Wallpaper

    /**
     * Узор TGV ([pattern], ADR-0017) поверх [fill]. [intensity] 0..100 — непрозрачность узора;
     * [inverted] — тёмный вариант: узор вырезает заливку, а не рисуется поверх неё.
     */
    data class Pattern(
        override val id: Long,
        override val name: String,
        override val isDark: Boolean,
        val fill: WallpaperFill,
        val pattern: TdFile,
        val intensity: Int,
        val inverted: Boolean,
    ) : Wallpaper

    /** Картинка (из каталога или своё фото); [thumbnail] — превью для сетки, пока картинка грузится. */
    data class Image(
        override val id: Long,
        override val name: String,
        override val isDark: Boolean,
        val file: TdFile,
        val thumbnail: TdFile?,
        val blurred: Boolean,
    ) : Wallpaper
}

/** Обои конкретного чата; [darkDimming] 0..100 — насколько затемнять картинку в тёмной теме. */
data class ChatWallpaper(val wallpaper: Wallpaper, val darkDimming: Int)

/** `null` — обои, которые мы не рисуем (тема чата по эмодзи, пустой документ). */
internal fun TdApi.Background.toWallpaper(): Wallpaper? = when (val t = type) {
    is TdApi.BackgroundTypeFill -> Wallpaper.Fill(id, name, isDark, t.fill.toFill())
    is TdApi.BackgroundTypePattern -> document?.document?.let { file ->
        Wallpaper.Pattern(id, name, isDark, t.fill.toFill(), file.toTdFile(), t.intensity.coerceIn(0, 100), t.isInverted)
    }
    is TdApi.BackgroundTypeWallpaper -> document?.let { doc ->
        Wallpaper.Image(id, name, isDark, doc.document.toTdFile(), doc.thumbnail?.file?.toTdFile(), t.isBlurred)
    }
    else -> null
}

internal fun TdApi.BackgroundFill.toFill(): WallpaperFill = when (this) {
    is TdApi.BackgroundFillSolid -> WallpaperFill.Solid(color)
    is TdApi.BackgroundFillGradient -> WallpaperFill.Gradient(topColor, bottomColor, rotationAngle)
    is TdApi.BackgroundFillFreeformGradient -> WallpaperFill.Freeform(colors.toList())
    else -> WallpaperFill.Solid(0)
}

internal fun TdApi.ChatBackground.toChatWallpaper(): ChatWallpaper? =
    background.toWallpaper()?.let { ChatWallpaper(it, darkThemeDimming.coerceIn(0, 100)) }
