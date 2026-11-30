package io.github.iufb.reach.ui.theme

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring

/**
 * Пружины приложения (ADR-0016): движение берётся из Material 3 Expressive, вид остаётся iOS.
 * Новые анимации берут пружину отсюда, а не подбирают `spring(...)` на месте.
 *
 * - **spatial** — положение, размер, масштаб. Может перелетать цель и возвращаться.
 * - **effects** — цвет, прозрачность и всё, что не должно перелетать (например, размер блока с текстом).
 *
 * Каждая в трёх скоростях: fast — мелкие элементы и отклик на нажатие, default — обычные переходы,
 * slow — крупные элементы на полэкрана и больше.
 *
 * Значения — схема `MotionScheme.expressive()` из androidx material3 (`tokens/ExpressiveMotionTokens.kt`):
 * spatial fast 0,6/800, default 0,8/380, slow 0,8/200; effects (как в стандартной схеме) 1,0/3800, 1600, 800.
 * Своих чисел в обход токенов нет; если пружина не подходит, сначала обсуждаем токен.
 *
 * Объект, а не CompositionLocal: пружины не зависят от темы и нужны в корутинах (`Animatable.animateTo`).
 */
object ReachMotion {
    fun <T> fastSpatial(): SpringSpec<T> = spring(dampingRatio = 0.6f, stiffness = 800f)
    fun <T> defaultSpatial(): SpringSpec<T> = spring(dampingRatio = 0.8f, stiffness = 380f)
    fun <T> slowSpatial(): SpringSpec<T> = spring(dampingRatio = 0.8f, stiffness = 200f)

    fun <T> fastEffects(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 3800f)
    fun <T> defaultEffects(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 1600f)
    fun <T> slowEffects(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 800f)
}
