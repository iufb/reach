package io.github.iufb.reach.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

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
 * **Твины** — там, где пружина не годится: переходы навигации (их ведёт жест «назад», нужна длительность),
 * затухания, которые должны закончиться к известному моменту, и шаги, согласованные по времени.
 * Три длительности (fast 150, default 220, slow 300 мс) и кривая iOS для сдвига экранов. Ритмы бесконечных
 * анимаций (мерцание, вращение, волна) — не движение, а темп; их длительности остаются у места.
 * Сколько «сырых» `tween(` осталось вне этого файла, следит `MotionTokensTest` (#610).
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

    const val FAST_MS = 150
    const val DEFAULT_MS = 220
    const val SLOW_MS = 300

    /** Плавное торможение UINavigationController: экран заметно едет, а не прыгает. */
    val IosEasing: Easing = CubicBezierEasing(0.25f, 0.46f, 0.45f, 0.94f)

    fun <T> fastTween(): TweenSpec<T> = tween(FAST_MS)
    fun <T> defaultTween(): TweenSpec<T> = tween(DEFAULT_MS)
    fun <T> slowTween(): TweenSpec<T> = tween(SLOW_MS)

    /** Сдвиг экрана целиком: переходы навигации и шаги входа. */
    fun <T> iosSlide(): TweenSpec<T> = tween(SLOW_MS, easing = IosEasing)
}
