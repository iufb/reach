package io.github.iufb.reach.settings

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iufb.reach.errors.UserErrors
import io.github.iufb.reach.files.MediaImporter
import io.github.iufb.reach.wallpaper.DefaultWallpapers
import io.github.iufb.reach.wallpaper.Wallpaper
import io.github.iufb.reach.wallpaper.WallpaperRenderer
import io.github.iufb.reach.wallpaper.WallpaperRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.max

/**
 * Своё фото из галереи в просмотре (#544): [path] — JPEG для загрузки, [sharp] и [blurred] — картинки
 * для экрана, [blur] — включено ли «Размытие».
 */
class PickedPhoto(val path: String, val sharp: Bitmap, val blurred: Bitmap, val blur: Boolean = false) {
    val shown: Bitmap get() = if (blur) blurred else sharp

    fun withBlur(blur: Boolean) = PickedPhoto(path, sharp, blurred, blur)
}

/** «Обои для чатов» (#543, #544): каталог темы, установка, сброс и своё фото. */
@HiltViewModel
class WallpaperViewModel @Inject constructor(
    private val repository: WallpaperRepository,
    private val renderer: WallpaperRenderer,
    private val importer: MediaImporter,
    private val userErrors: UserErrors,
) : ViewModel() {
    val defaults: StateFlow<DefaultWallpapers> = repository.defaults
    val builtIn: StateFlow<DefaultWallpapers> = repository.builtIn

    /** Каталог для темы; `null` — грузится. */
    private val _catalog = MutableStateFlow<List<Wallpaper>?>(null)
    val catalog: StateFlow<List<Wallpaper>?> = _catalog.asStateFlow()
    private var catalogDark: Boolean? = null

    /** Идёт установка, сброс или подготовка фото — кнопки не нажимаются повторно. */
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** Выбранное из галереи фото в просмотре; `null` — просмотр фото закрыт. */
    private val _photo = MutableStateFlow<PickedPhoto?>(null)
    val photo: StateFlow<PickedPhoto?> = _photo.asStateFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    /**
     * Миниатюры сетки живут, пока открыт экран: у [WallpaperRenderer] кэш на пару экранных картинок,
     * а ячейки ленивой сетки при прокрутке пересоздаются.
     */
    private val thumbnails = object : LruCache<String, Bitmap>(THUMBNAILS_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** Каталог для темы экрана; при смене темы — заново. */
    fun load(dark: Boolean) {
        if (catalogDark == dark && _catalog.value != null) return
        catalogDark = dark
        _catalog.value = null
        viewModelScope.launch { reload(dark) }
    }

    private suspend fun reload(dark: Boolean) {
        runCatching { repository.catalog(dark) }
            .onSuccess { if (catalogDark == dark) _catalog.value = it }
            .onFailure {
                if (catalogDark == dark && _catalog.value == null) _catalog.value = emptyList()
                _errors.emit(userErrors.message(it))
            }
    }

    /** Миниатюра для сетки; у фото — по превью TDLib, чтобы не качать полную картинку ради ячейки. */
    suspend fun thumbnail(wallpaper: Wallpaper, width: Int, height: Int): Bitmap? {
        val key = "${wallpaper.hashCode()}:$width:$height"
        thumbnails.get(key)?.let { return it }
        val source = if (wallpaper is Wallpaper.Image && wallpaper.thumbnail != null) wallpaper.copy(file = wallpaper.thumbnail) else wallpaper
        return renderer.render(source, width, height)?.also { thumbnails.put(key, it) }
    }

    /** Обои во весь экран для просмотра — тем же кодом, что в чате. */
    suspend fun render(wallpaper: Wallpaper, width: Int, height: Int): Bitmap? = renderer.render(wallpaper, width, height)

    /** Ставит обои каталога для темы [dark]; [onDone] — после удачной установки (закрыть просмотр). */
    fun install(wallpaper: Wallpaper, dark: Boolean, onDone: () -> Unit) = act(dark) {
        repository.setDefault(wallpaper, dark)
        onDone()
    }

    /** Сброс на встроенные обои Telegram для темы [dark]. */
    fun reset(dark: Boolean) = act(dark) { repository.reset(dark) }

    /** Фото из системного выбора: копия в JPEG для загрузки и картинки для просмотра. */
    fun pickPhoto(uri: Uri) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            runCatching {
                val image = importer.importJpeg(uri, PHOTO_MAX)
                withContext(Dispatchers.Default) {
                    val sharp = decodeSampled(image.path, PREVIEW_MAX) ?: error("can't decode ${image.path}")
                    PickedPhoto(image.path, sharp, blur(sharp))
                }
            }.onSuccess { _photo.value = it }
                .onFailure {
                    Log.w(TAG, "pick photo failed", it)
                    _errors.emit(userErrors.message(it))
                }
            _busy.value = false
        }
    }

    fun setPhotoBlur(blur: Boolean) = _photo.update { it?.withBlur(blur) }

    fun cancelPhoto() {
        _photo.value = null
    }

    /** Загружает фото в аккаунт как обои темы [dark]; просмотр закрывается после удачной установки. */
    fun installPhoto(dark: Boolean) {
        val photo = _photo.value ?: return
        act(dark) {
            repository.setPhoto(photo.path, photo.blur, dark)
            _photo.value = null
        }
    }

    /** Действие с обоями; после него каталог перечитывается — TDLib добавляет установленные обои в список. */
    private fun act(dark: Boolean, block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            runCatching { block() }
                .onSuccess { if (catalogDark == dark) reload(dark) }
                .onFailure {
                    Log.w(TAG, "wallpaper action failed", it)
                    _errors.emit(userErrors.message(it))
                }
            _busy.value = false
        }
    }

    /** Фото, уменьшенное степенью двойки так, чтобы длинная сторона была не меньше [maxSide]. */
    private fun decodeSampled(path: String, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val side = max(bounds.outWidth, bounds.outHeight)
        if (side <= 0) return null
        var sample = 1
        while (side / (sample * 2) >= maxSide) sample *= 2
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** Размытие как у обоев в чате ([WallpaperRenderer]): ужать в [BLUR_FACTOR] раз и растянуть обратно со сглаживанием. */
    private fun blur(source: Bitmap): Bitmap {
        val small = Bitmap.createScaledBitmap(source, (source.width / BLUR_FACTOR).coerceAtLeast(1), (source.height / BLUR_FACTOR).coerceAtLeast(1), true)
        val out = Bitmap.createScaledBitmap(small, source.width, source.height, true)
        small.recycle()
        return out
    }

    private companion object {
        const val TAG = "WallpaperViewModel"
        /** Длинная сторона фото для загрузки — как у обоев Telegram. */
        const val PHOTO_MAX = 2560
        /** Длинная сторона картинки для просмотра на экране. */
        const val PREVIEW_MAX = 1600
        const val BLUR_FACTOR = 24
        const val THUMBNAILS_BYTES = 32 * 1024 * 1024
    }
}
