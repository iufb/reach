package io.github.iufb.reach.wallpaper

import android.util.Log
import io.github.iufb.reach.BuildConfig
import io.github.iufb.reach.core.td.TdClient
import io.github.iufb.reach.di.ApplicationScope
import io.github.iufb.reach.files.toTdFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import javax.inject.Inject
import javax.inject.Singleton

/** Что рисовать: обои чата, иначе выбранные в аккаунте, иначе встроенные Telegram; `null` — запасной градиент. */
fun effectiveWallpaper(dark: Boolean, chat: ChatWallpaper?, defaults: DefaultWallpapers, builtIn: DefaultWallpapers): Wallpaper? =
    chat?.wallpaper ?: defaults.forTheme(dark) ?: builtIn.forTheme(dark)

/** Выбранные обои для светлой и тёмной темы; `null` — не выбраны или ещё не пришли (рисуем запасной градиент). */
data class DefaultWallpapers(val light: Wallpaper? = null, val dark: Wallpaper? = null) {
    fun forTheme(dark: Boolean): Wallpaper? = if (dark) this.dark else light
}

/**
 * Обои аккаунта (эпик #539). Выбранные обои TDLib не отдаёт запросом, а присылает `updateDefaultBackground`
 * при старте и при каждой смене — поэтому подписка с запуска приложения ([start] из ReachApp), иначе
 * первое обновление пролетит мимо. Каталог — по запросу. Обои конкретного чата живут в модели чата.
 */
@Singleton
class WallpaperRepository @Inject constructor(
    private val td: TdClient,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _defaults = MutableStateFlow(DefaultWallpapers())
    val defaults: StateFlow<DefaultWallpapers> = _defaults.asStateFlow()

    /**
     * Встроенные обои Telegram — их показывают клиенты, когда в аккаунте ничего не выбрано (TDLib тогда
     * присылает `null`): узор по умолчанию поверх градиента из 4 цветов; в тёмной теме — тот же узор,
     * инвертированный. Пока узор не найден (или его нет, как на тестовом DC) — светлая без узора, тёмная
     * — запасной градиент темы.
     */
    private val _builtIn = MutableStateFlow(DefaultWallpapers(light = BUILT_IN_FILL))
    val builtIn: StateFlow<DefaultWallpapers> = _builtIn.asStateFlow()

    fun start() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            td.updates.filterIsInstance<TdApi.UpdateAuthorizationState>().collect {
                if (it.authorizationState is TdApi.AuthorizationStateReady) resolveBuiltIn()
            }
        }
        scope.launch { resolveBuiltIn() }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            td.updates.filterIsInstance<TdApi.UpdateDefaultBackground>().collect { update ->
                val wallpaper = update.background?.toWallpaper()
                _defaults.value = if (update.forDarkTheme) _defaults.value.copy(dark = wallpaper) else _defaults.value.copy(light = wallpaper)
                if (BuildConfig.DEBUG) {
                    Log.i(TAG, "default ${if (update.forDarkTheme) "dark" else "light"}: $wallpaper")
                    logCatalog(update.forDarkTheme)
                }
            }
        }
    }

    /** Обои каталога для темы: установленные в аккаунте и стандартные Telegram, без тех, что не рисуем. */
    suspend fun catalog(dark: Boolean): List<Wallpaper> =
        td.send(TdApi.GetInstalledBackgrounds(dark)).backgrounds.mapNotNull { it.toWallpaper() }

    /**
     * Ставит обои каталога для темы ([dark] — для тёмной), как в Telegram iOS (#543). Тип передаём явно,
     * с теми же цветами и узором, что в каталоге: иначе TDLib взял бы тип обоев «по умолчанию».
     * Выбор приходит обратно `updateDefaultBackground` — открытые чаты перерисуются сами.
     */
    suspend fun setDefault(wallpaper: Wallpaper, dark: Boolean) {
        td.send(TdApi.SetDefaultBackground(TdApi.InputBackgroundRemote(wallpaper.id), wallpaper.toBackgroundType(), dark))
    }

    /** Своё фото ([path] — JPEG в кэше) как обои темы; TDLib загружает его в аккаунт (#544). Параллакса нет. */
    suspend fun setPhoto(path: String, blurred: Boolean, dark: Boolean) {
        td.send(
            TdApi.SetDefaultBackground(
                TdApi.InputBackgroundLocal(TdApi.InputFileLocal(path)),
                TdApi.BackgroundTypeWallpaper(blurred, false),
                dark,
            ),
        )
    }

    /** Сброс выбора для темы: снова встроенные обои Telegram ([builtIn]). */
    suspend fun reset(dark: Boolean) {
        td.send(TdApi.DeleteDefaultBackground(dark))
    }

    private suspend fun resolveBuiltIn() {
        val background = runCatching { td.send(TdApi.SearchBackground(BUILT_IN_PATTERN)) }.getOrNull() ?: return
        val file = background.document?.document?.toTdFile() ?: return
        val fill = WallpaperFill.Freeform(BUILT_IN_COLORS)
        _builtIn.value = DefaultWallpapers(
            light = Wallpaper.Pattern(background.id, BUILT_IN_PATTERN, false, fill, file, BUILT_IN_INTENSITY, inverted = false),
            dark = Wallpaper.Pattern(background.id, BUILT_IN_PATTERN, true, fill, file, BUILT_IN_INTENSITY, inverted = true),
        )
        if (BuildConfig.DEBUG) Log.i(TAG, "built-in pattern found")
    }

    private fun logCatalog(dark: Boolean) {
        scope.launch {
            runCatching { catalog(dark) }
                .onSuccess { Log.i(TAG, "catalog ${if (dark) "dark" else "light"}: ${it.size}") }
                .onFailure { Log.w(TAG, "catalog failed", it) }
        }
    }

    private fun Wallpaper.toBackgroundType(): TdApi.BackgroundType = when (this) {
        is Wallpaper.Fill -> TdApi.BackgroundTypeFill(fill.toBackgroundFill())
        is Wallpaper.Pattern -> TdApi.BackgroundTypePattern(fill.toBackgroundFill(), intensity, inverted, false)
        is Wallpaper.Image -> TdApi.BackgroundTypeWallpaper(blurred, false)
    }

    private fun WallpaperFill.toBackgroundFill(): TdApi.BackgroundFill = when (this) {
        is WallpaperFill.Solid -> TdApi.BackgroundFillSolid(color)
        is WallpaperFill.Gradient -> TdApi.BackgroundFillGradient(top, bottom, angle)
        is WallpaperFill.Freeform -> TdApi.BackgroundFillFreeformGradient(colors.toIntArray())
    }

    private companion object {
        const val TAG = "Wallpaper"
        /** Имя узора Telegram по умолчанию (`t.me/bg/…`). */
        const val BUILT_IN_PATTERN = "fqv01SQemVIBAAAApND8LDRUhRU"
        const val BUILT_IN_INTENSITY = 50
        /** Цвета обоев Telegram по умолчанию (первые в каталоге). */
        val BUILT_IN_COLORS = listOf(0xDBDDBB, 0x6BA587, 0xD5D88D, 0x88B884)
        val BUILT_IN_FILL = Wallpaper.Fill(0, "", false, WallpaperFill.Freeform(BUILT_IN_COLORS))
    }
}
