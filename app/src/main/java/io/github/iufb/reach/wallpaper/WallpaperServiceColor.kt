package io.github.iufb.reach.wallpaper

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.iufb.reach.files.FilesRepository
import io.github.iufb.reach.ui.theme.ReachTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface WallpaperTintEntryPoint {
    fun wallpapers(): WallpaperRepository
    fun files(): FilesRepository
}

/**
 * Подложка плашек на обоях чата (#542) — та же цепочка обоев, что у [chatWallpaper]: обои чата, выбранные
 * в аккаунте, встроенные Telegram, иначе запасной градиент темы. У картинки средний цвет — по уменьшенной
 * превьюшке (или самому файлу), пока она грузится — по запасному градиенту.
 */
@Composable
fun rememberWallpaperServiceColor(chat: ChatWallpaper?): Color {
    val context = LocalContext.current.applicationContext
    val entry = remember(context) { EntryPointAccessors.fromApplication(context, WallpaperTintEntryPoint::class.java) }
    val repository = remember(entry) { entry.wallpapers() }
    val files = remember(entry) { entry.files() }
    val defaults by repository.defaults.collectAsState()
    val builtIn by repository.builtIn.collectAsState()
    val colors = ReachTheme.colors
    val wallpaper = effectiveWallpaper(colors.isDark, chat, defaults, builtIn)
    // Затемнение своих обоев чата в тёмной теме — как в chatWallpaper
    val dimming = if (colors.isDark && chat != null && wallpaper is Wallpaper.Image) chat.darkDimming / 100f else 0f
    val fallback = remember(colors.wallpaperTop, colors.wallpaperBottom) {
        averageRgb(intArrayOf(colors.wallpaperTop.toArgb(), colors.wallpaperBottom.toArgb()))
    }
    val average by produceState<Int?>(wallpaper?.averageColor(), wallpaper) {
        value = wallpaper?.averageColor()
        if (wallpaper is Wallpaper.Image) value = imageAverage(files, wallpaper)
    }
    val base = average?.let { dimRgb(it, dimming) } ?: fallback
    return remember(base, colors.isDark) { Color(serviceBubbleColor(base, colors.isDark)) }
}

/** Средний цвет картинки обоев по копии [SAMPLE_SIDE]×[SAMPLE_SIDE]; `null` — файл не скачался или не раскодировался. */
private suspend fun imageAverage(files: FilesRepository, image: Wallpaper.Image): Int? {
    val file = image.thumbnail ?: image.file
    val path = runCatching { files.awaitDownloaded(file.id, FilesRepository.PRIORITY_AVATAR) }.getOrNull() ?: return null
    return withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= SAMPLE_SIDE && bounds.outHeight / (sample * 2) >= SAMPLE_SIDE) sample *= 2
        val source = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return@withContext null
        val small = Bitmap.createScaledBitmap(source, SAMPLE_SIDE, SAMPLE_SIDE, true)
        val pixels = IntArray(SAMPLE_SIDE * SAMPLE_SIDE)
        small.getPixels(pixels, 0, SAMPLE_SIDE, 0, 0, SAMPLE_SIDE, SAMPLE_SIDE)
        if (small !== source) small.recycle()
        source.recycle()
        averageRgb(pixels)
    }
}

private const val SAMPLE_SIDE = 16
