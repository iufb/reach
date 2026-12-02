package io.github.iufb.reach.chat

import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.ui.components.rememberAnimationsEnabled
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Спойлеры (PRODUCT.md §4.3) как в Telegram iOS (#526): скрытое закрыто «пылью» — частицы рождаются,
 * плывут и гаснут; по тапу пыль разлетается волной от пальца и текст проявляется.
 *
 * Производительность: одни часы на весь экран ([ProvideSpoilerClock]) вместо анимации на каждый
 * спойлер; участки и постоянные параметры частиц считаются один раз при раскладке ([SpoilerDust]);
 * за кадр — только арифметика без аллокаций и по одному `drawPoints` на уровень яркости.
 */

/**
 * Общие часы спойлеров: секунды, идут только пока на экране есть хоть один спойлер и системные
 * анимации не выключены. Время читается в draw-фазе — кадр перерисовывает пыль без рекомпозиций.
 */
@Stable
internal class SpoilerClock {
    val seconds = mutableFloatStateOf(0f)
    var users by mutableIntStateOf(0)
}

private val LocalSpoilerClock = staticCompositionLocalOf<SpoilerClock?> { null }

/** Часы для всего, что внутри: заводится у корня приложения. */
@Composable
internal fun ProvideSpoilerClock(content: @Composable () -> Unit) {
    val clock = remember { SpoilerClock() }
    RunClock(clock)
    CompositionLocalProvider(LocalSpoilerClock provides clock, content = content)
}

@Composable
private fun RunClock(clock: SpoilerClock) {
    val animate = rememberAnimationsEnabled()
    LaunchedEffect(clock, animate) {
        if (!animate) return@LaunchedEffect
        snapshotFlow { clock.users > 0 }.collectLatest { active ->
            if (!active) return@collectLatest
            // Продолжаем с того же времени: частицы не прыгают после паузы
            val base = clock.seconds.floatValue
            val start = withFrameNanos { it }
            while (true) {
                withFrameNanos { clock.seconds.floatValue = base + (it - start) / 1e9f }
            }
        }
    }
}

/** Время спойлеров в секундах; пока вызывающий на экране, часы идут. */
@Composable
internal fun rememberSpoilerTime(): State<Float> {
    val shared = LocalSpoilerClock.current
    val clock = shared ?: remember { SpoilerClock() }.also { RunClock(it) }
    DisposableEffect(clock) {
        clock.users++
        onDispose { clock.users-- }
    }
    return clock.seconds
}

/**
 * Пыль над [rects]: сколько частиц в каждом участке (по площади) и их постоянные параметры —
 * время жизни, сдвиг фазы, зерно. Положение на каждом «круге жизни» выводится из зерна и номера
 * круга, так что частица каждый раз рождается в новом месте, а хранить ничего не нужно.
 */
internal class SpoilerDust(
    val rects: List<Rect>,
    density: Density,
    /** Своё у каждого текста: иначе у всех сообщений одинаковый узор пыли. */
    salt: Int = 0,
) {
    val count: Int
    private val rectOf: IntArray
    private val life: FloatArray
    private val offset: FloatArray
    private val seed: IntArray
    private val speedPx = with(density) { SPEED.toPx() }
    val pointPx = with(density) { POINT.toPx() }

    init {
        val step = with(density) { STEP.toPx() }
        val perRect = rects.map { r ->
            if (r.isEmpty) 0 else ((r.width * r.height) / (step * step)).toInt().coerceAtLeast(MIN_PER_RECT)
        }
        val total = perRect.sum()
        // Огромный участок (длинный текст, большое фото): та же плотность не нужна — режем пропорционально
        val scale = if (total > MAX_PARTICLES) MAX_PARTICLES.toFloat() / total else 1f
        val counts = perRect.map { (it * scale).toInt() }
        count = counts.sum()
        rectOf = IntArray(count)
        life = FloatArray(count)
        offset = FloatArray(count)
        seed = IntArray(count)
        var i = 0
        counts.forEachIndexed { r, n ->
            repeat(n) {
                val s = hash(i * 0x9E3779B1.toInt() + r * 0x85EBCA6B.toInt() + salt * 0x27D4EB2F)
                rectOf[i] = r
                life[i] = LIFE_MIN + unit(s) * LIFE_RANGE
                offset[i] = unit(s ushr 8) * life[i]
                seed[i] = s
                i++
            }
        }
    }

    /**
     * Рисует пыль на момент [time]. [reveal] — идёт раскрытие: частицы внутри круга [Reveal.radius]
     * вокруг [Reveal.origin] разлетаются наружу и гаснут, остальные плывут как обычно.
     */
    fun draw(scope: DrawScope, time: Float, color: Color, reveal: Reveal? = null) {
        if (count == 0) return
        val buffers = Buffers.points
        val sizes = Buffers.sizes
        sizes.fill(0)
        val band = reveal?.let { it.band } ?: 0f
        for (i in 0 until count) {
            val l = life[i]
            val t = time + offset[i]
            val round = floor(t / l)
            val age = (t - round * l) / l
            // Плавно рождается и плавно гаснет: парабола 0 → 1 → 0
            var alpha = 4f * age * (1f - age)
            val h = hash(seed[i] + round.toInt() * 0x27D4EB2F)
            val r = rects[rectOf[i]]
            val dir = (h ushr 24) and (DIRECTIONS - 1)
            val speed = speedPx * (0.4f + unit(h ushr 16) * 0.6f)
            val moved = speed * age * l
            var x = (r.left + unit(h) * r.width + Directions.x[dir] * moved).coerceIn(r.left, r.right)
            var y = (r.top + unit(h ushr 8) * r.height + Directions.y[dir] * moved).coerceIn(r.top, r.bottom)
            if (reveal != null) {
                val dx = x - reveal.origin.x
                val dy = y - reveal.origin.y
                val d = sqrt(dx * dx + dy * dy)
                val inside = reveal.radius - d
                if (inside > 0f) {
                    if (inside >= band) continue
                    // Волна выталкивает пыль наружу, и чем глубже за фронтом, тем прозрачнее
                    val push = inside * PUSH
                    if (d > 0.5f) {
                        x += dx / d * push
                        y += dy / d * push
                    }
                    alpha *= 1f - inside / band
                }
            }
            val level = (alpha * LEVELS).toInt().coerceAtMost(LEVELS - 1)
            if (level == 0) continue
            val buffer = buffers[level]
            val at = sizes[level]
            buffer[at] = x
            buffer[at + 1] = y
            sizes[level] = at + 2
        }
        val paint = Buffers.paint
        paint.strokeWidth = pointPx
        scope.drawIntoCanvas { canvas ->
            for (level in 1 until LEVELS) {
                if (sizes[level] == 0) continue
                paint.color = color.copy(alpha = color.alpha * MAX_ALPHA * (level + 0.5f) / LEVELS).toArgb()
                canvas.nativeCanvas.drawPoints(Buffers.points[level], 0, sizes[level], paint)
            }
        }
    }
}

/** Раскрытие: фронт волны — круг [radius] вокруг [origin]; за фронтом пыль гаснет на ширине [band]. */
internal class Reveal(val origin: Offset, val radius: Float, val band: Float)

/** Рабочие буферы точек по уровням яркости: рисование идёт только на главном потоке. */
private object Buffers {
    val points = Array(LEVELS) { FloatArray(MAX_PARTICLES * 2) }
    val sizes = IntArray(LEVELS)
    // Квадратные точки без сглаживания: на 3 px неотличимы от круглых, а круглые HWUI собирает из
    // треугольников по одной — на тысячах частиц это и был основной расход кадра (#526)
    val paint = Paint().apply {
        isAntiAlias = false
        strokeCap = Paint.Cap.SQUARE
    }
}

/** Направления дрейфа: таблица вместо cos/sin на каждую частицу каждый кадр. */
private object Directions {
    val x = FloatArray(DIRECTIONS) { cos(it * 2 * PI / DIRECTIONS).toFloat() }
    val y = FloatArray(DIRECTIONS) { sin(it * 2 * PI / DIRECTIONS).toFloat() }
}

/** Перемешивание бит (финализатор murmur3). */
private fun hash(value: Int): Int {
    var h = value
    h = h xor (h ushr 16)
    h *= -0x7a143595
    h = h xor (h ushr 13)
    h *= -0x3d4d51cb
    return h xor (h ushr 16)
}

/** 0..1 из младших 8 бит. */
private fun unit(bits: Int): Float = (bits and 0xFF) / 255f

/** Медиа под спойлером: размытие самого фото / видео. */
internal fun Modifier.spoilerBlur(hidden: Boolean): Modifier = if (hidden) blur(SPOILER_BLUR) else this

/** Слой поверх медиа под спойлером: затемнение и пыль. Касания не перехватывает. */
@Composable
internal fun MediaSpoilerCover(hidden: Boolean, modifier: Modifier = Modifier) {
    if (!hidden) return
    val time = rememberSpoilerTime()
    Box(
        modifier
            .background(Color.Black.copy(alpha = 0.25f))
            .drawWithCache {
                val dust = SpoilerDust(listOf(Rect(Offset.Zero, size)), this)
                onDrawWithContent {
                    drawContent()
                    dust.draw(this, time.value, Color.White)
                }
            },
    )
}

private val SPOILER_BLUR = 24.dp
/** Одна частица на квадрат со стороной [STEP]. */
private val STEP = 5.dp
private val POINT = 1.15.dp
/** Скорость дрейфа (максимальная). */
private val SPEED = 7.dp
private const val LIFE_MIN = 0.9f
private const val LIFE_RANGE = 1.6f
private const val MIN_PER_RECT = 8
private const val MAX_PARTICLES = 1500
private const val DIRECTIONS = 64
/** Уровни яркости; нулевой (почти погасшие) не рисуется. */
private const val LEVELS = 6
/** Насколько волна раскрытия выталкивает пыль: доля глубины за фронтом. */
private const val PUSH = 0.7f
/** Самая яркая частица — не сплошной цвет текста: пыль как в iOS, серая, а не чёрная. */
private const val MAX_ALPHA = 0.8f

/** Медиа под спойлером в ленте: первый тап раскрывает, следующие — открывают просмотр. */
internal class MediaSpoiler(private val revealed: MutableState<Boolean>, private val hasSpoiler: Boolean) {
    val hidden: Boolean get() = hasSpoiler && !revealed.value

    fun open(view: () -> Unit) {
        if (hidden) revealed.value = true else view()
    }
}

@Composable
internal fun rememberMediaSpoiler(messageId: Long, hasSpoiler: Boolean): MediaSpoiler {
    val revealed = rememberSaveable(messageId) { mutableStateOf(false) }
    return remember(revealed, hasSpoiler) { MediaSpoiler(revealed, hasSpoiler) }
}
