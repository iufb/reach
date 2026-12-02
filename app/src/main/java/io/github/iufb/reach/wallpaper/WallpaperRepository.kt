package io.github.iufb.reach.wallpaper

import android.util.Log
import io.github.iufb.reach.BuildConfig
import io.github.iufb.reach.core.td.TdClient
import io.github.iufb.reach.di.ApplicationScope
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

    fun start() {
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

    private fun logCatalog(dark: Boolean) {
        scope.launch {
            runCatching { catalog(dark) }
                .onSuccess { Log.i(TAG, "catalog ${if (dark) "dark" else "light"}: ${it.size}") }
                .onFailure { Log.w(TAG, "catalog failed", it) }
        }
    }

    private companion object {
        const val TAG = "Wallpaper"
    }
}
