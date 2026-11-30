package io.github.iufb.reach.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/**
 * Флаги заметных Expressive-деталей (ADR-0016), которые включаются только после решения владельца.
 * Хранятся локально. Фигуры иконок переключаются в настройках (и в каталоге компонентов в debug).
 */
object ExpressiveFlags {
    /** Плашки иконок в настройках — фигуры Expressive вместо скруглённых квадратов (#468). */
    var settingsShapes by mutableStateOf(false)
        private set

    fun init(context: Context) {
        settingsShapes = prefs(context).getBoolean(KEY_SETTINGS_SHAPES, false)
    }

    fun setSettingsShapes(context: Context, on: Boolean) {
        settingsShapes = on
        prefs(context).edit { putBoolean(KEY_SETTINGS_SHAPES, on) }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private const val PREFS = "expressive"
    private const val KEY_SETTINGS_SHAPES = "settings_shapes"
}
