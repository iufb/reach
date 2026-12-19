package io.github.iufb.reach.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue

/** Куда шторке доехать, когда палец отпустили. */
internal enum class SheetTarget { Close, Rest, Expanded }

/**
 * Геометрия шторки вложений под пальцем (#611), в px. Шторка стоит на высоте [rest], тянется вверх
 * до [expanded], а ниже [rest] не сжимается, а уезжает вниз на [pull]. Чистая логика без Compose-
 * анимаций: её проверяют тесты, а пружины к целям запускает [AttachSheet].
 */
internal class SheetDrag {
    var rest by mutableFloatStateOf(0f)
    var expanded by mutableFloatStateOf(0f)

    /** Текущая высота; `NaN` — ещё не тянули, высота [rest]. */
    var heightOrNaN by mutableFloatStateOf(Float.NaN)
    var pull by mutableFloatStateOf(0f)

    val height: Float get() = if (heightOrNaN.isNaN()) rest else heightOrNaN

    /** 0 — на [rest], 1 — раскрыта на [expanded]. */
    val expandFraction: Float
        get() = if (expanded <= rest) 0f else ((height - rest) / (expanded - rest)).coerceIn(0f, 1f)

    /** Шторка не в покое: сдвинута вниз или между высотами. */
    val moving: Boolean get() = pull > 0f || (height > rest && height < expanded)

    /**
     * Сдвиг пальца на [delta] (вниз — плюс). Вверх: сначала возвращаем [pull], потом растём до [expanded].
     * Вниз: сначала сжимаемся до [rest], потом уезжаем вниз. Возвращает, сколько сдвига забрала шторка.
     */
    fun dragBy(delta: Float): Float {
        var left = delta
        if (left < 0f) {
            val back = maxOf(left, -pull)
            pull += back
            left -= back
            val grow = maxOf(left, -(expanded - height).coerceAtLeast(0f))
            heightOrNaN = height - grow
            left -= grow
        } else if (left > 0f) {
            val shrink = minOf(left, (height - rest).coerceAtLeast(0f))
            heightOrNaN = height - shrink
            pull += left - shrink
            left = 0f
        }
        return delta - left
    }

    /** Цель после отпускания со скоростью [velocity] (px/с, вниз — плюс); [fling] — порог броска. */
    fun target(velocity: Float, fling: Float): SheetTarget = when {
        pull > 0f -> if (pull > rest * CLOSE_PULL || velocity > fling) SheetTarget.Close else SheetTarget.Rest
        velocity < -fling -> SheetTarget.Expanded
        velocity > fling -> if (height > rest + 1f) SheetTarget.Rest else SheetTarget.Close
        height > (rest + expanded) / 2f -> SheetTarget.Expanded
        else -> SheetTarget.Rest
    }

    private companion object {
        /** Какую долю своей высоты шторку надо стащить вниз, чтобы она закрылась без броска. */
        const val CLOSE_PULL = 0.25f
    }
}
