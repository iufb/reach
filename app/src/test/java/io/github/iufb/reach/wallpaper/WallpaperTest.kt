package io.github.iufb.reach.wallpaper

import io.github.iufb.reach.files.TdFile
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WallpaperTest {

    private fun file(id: Int) = TdApi.File(id, 100, 100, TdApi.LocalFile(), TdApi.RemoteFile("remote$id", "unique$id", false, true, 100))

    private fun document(fileId: Int, thumbId: Int? = null) = TdApi.Document(
        "bg.tgv", "application/x-tgwallpattern", null,
        thumbId?.let { TdApi.Thumbnail(TdApi.ThumbnailFormatJpeg(), 100, 100, file(it)) },
        file(fileId),
    )

    private fun background(type: TdApi.BackgroundType, document: TdApi.Document? = null, dark: Boolean = false) =
        TdApi.Background(42, false, dark, "slug", document, type)

    @Test fun solidAndGradientFills() {
        assertEquals(
            Wallpaper.Fill(42, "slug", false, WallpaperFill.Solid(0x112233)),
            background(TdApi.BackgroundTypeFill(TdApi.BackgroundFillSolid(0x112233))).toWallpaper(),
        )
        assertEquals(
            Wallpaper.Fill(42, "slug", true, WallpaperFill.Gradient(0x111111, 0x222222, 45)),
            background(TdApi.BackgroundTypeFill(TdApi.BackgroundFillGradient(0x111111, 0x222222, 45)), dark = true).toWallpaper(),
        )
    }

    @Test fun patternWithFreeformFill() {
        val colors = intArrayOf(0xDBDDBB, 0x6BA587, 0xD5D88D, 0x88B884)
        val type = TdApi.BackgroundTypePattern(TdApi.BackgroundFillFreeformGradient(colors), 50, false, false)
        assertEquals(
            Wallpaper.Pattern(42, "slug", false, WallpaperFill.Freeform(colors.toList()), TdFile(7, "unique7"), 50, false),
            background(type, document(7)).toWallpaper(),
        )
    }

    @Test fun invertedPatternKeepsIntensityInRange() {
        val type = TdApi.BackgroundTypePattern(TdApi.BackgroundFillSolid(0), 140, true, false)
        val wallpaper = background(type, document(7), dark = true).toWallpaper() as Wallpaper.Pattern
        assertEquals(100, wallpaper.intensity)
        assertEquals(true, wallpaper.inverted)
    }

    @Test fun imageWithThumbnailAndBlur() {
        assertEquals(
            Wallpaper.Image(42, "slug", false, TdFile(8, "unique8"), TdFile(9, "unique9"), true),
            background(TdApi.BackgroundTypeWallpaper(true, false), document(8, thumbId = 9)).toWallpaper(),
        )
    }

    @Test fun unsupportedOrBrokenAreNull() {
        assertNull(background(TdApi.BackgroundTypeChatTheme("🎄")).toWallpaper())
        // Узор и картинка без файла рисовать нечем
        assertNull(background(TdApi.BackgroundTypePattern(TdApi.BackgroundFillSolid(0), 50, false, false)).toWallpaper())
        assertNull(background(TdApi.BackgroundTypeWallpaper(false, false)).toWallpaper())
    }

    @Test fun chatWallpaperKeepsDimming() {
        val chat = TdApi.ChatBackground(background(TdApi.BackgroundTypeFill(TdApi.BackgroundFillSolid(1))), 30)
        assertEquals(30, chat.toChatWallpaper()?.darkDimming)
        assertNull(TdApi.ChatBackground(background(TdApi.BackgroundTypeChatTheme("🎄")), 0).toChatWallpaper())
    }
}
