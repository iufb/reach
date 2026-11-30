package io.github.iufb.reach.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.iufb.reach.files.TdFile
import io.github.iufb.reach.ui.theme.ReachMotion
import androidx.compose.foundation.Canvas
import androidx.graphics.shapes.Morph
import io.github.iufb.reach.ui.shapes.ReachShapes
import io.github.iufb.reach.ui.shapes.ShapePath
import io.github.iufb.reach.ui.shapes.drawShapePath
import kotlin.math.abs

/**
 * Круглая аватарка. Пока фото нет или оно грузится — инициалы на встроенном цвете Telegram.
 */
@Composable
fun Avatar(title: String, photo: TdFile?, accentColorId: Int, modifier: Modifier = Modifier, size: Dp = 52.dp) {
    var loaded by remember(photo) { mutableStateOf(false) }
    Box(modifier.size(size).clip(CircleShape), contentAlignment = Alignment.Center) {
        if (!loaded) {
            Box(
                Modifier.size(size).background(placeholderColor(accentColorId)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    initials(title),
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (size.value * 0.36f).sp,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
        if (photo != null) {
            AsyncImage(
                model = photo,
                contentDescription = null,
                modifier = Modifier.size(size),
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
            )
        }
    }
}

/** Первые буквы двух первых слов: «Анна Петрова» → «АП», «Новости» → «Н». */
internal fun initials(title: String): String =
    title.split(' ', '\n')
        .filter { it.isNotBlank() }
        .take(2)
        .mapNotNull { word -> word.firstOrNull { it.isLetterOrDigit() } }
        .joinToString("")
        .uppercase()

/** Встроенные цвета Telegram для `accentColorId` 0..6: красный, оранжевый, фиолетовый, зелёный, бирюзовый, синий, розовый. */
private val PLACEHOLDER_COLORS = listOf(
    Color(0xFFE17076),
    Color(0xFFFAA774),
    Color(0xFFA695E7),
    Color(0xFF7BC862),
    Color(0xFF6EC9CB),
    Color(0xFF65AADD),
    Color(0xFFEE7AAE),
)

private fun placeholderColor(accentColorId: Int): Color =
    PLACEHOLDER_COLORS[Math.floorMod(accentColorId, PLACEHOLDER_COLORS.size)]

@Preview
@Composable
private fun AvatarPreview() {
    Avatar(title = "Анна Петрова", photo = null, accentColorId = 2)
}

/**
 * Аватар [content] размера [size] с зелёной точкой «в сети» внизу справа, как в Telegram iOS: точка
 * лежит на краю круга, обведена цветом фона [ring].
 *
 * Появляется и гаснет морфингом Expressive (ADR-0016): вырастает из soft burst с поворотом и пружиной
 * перетекает в круг (defaultSpatial), гаснет обратно с уменьшением и прозрачностью. Обводка морфится той же фигурой.
 * В покое — ровные круги, как раньше. Уже «в сети» при первом показе (прокрутка списка) — без анимации.
 */
@Composable
fun OnlineAvatar(online: Boolean, size: Dp, ring: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // defaultSpatial, а не fast: на точке ~16 dp быстрая пружина проходит за пару кадров, и морфинг не виден
    val shown by animateFloatAsState(if (online) 1f else 0f, ReachMotion.defaultSpatial(), label = "online")
    Box(modifier.size(size)) {
        content()
        if (shown > 0f) {
            val ringPath = remember { ShapePath() }
            val dotPath = remember { ShapePath() }
            Canvas(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = size * ONLINE_DOT_INSET, y = size * ONLINE_DOT_INSET)
                    .size(size * ONLINE_DOT_FRACTION)
                    .graphicsLayer { alpha = shown.coerceIn(0f, 1f) },
            ) {
                val s = shown
                val inner = 1f - 2 * ONLINE_RING_FRACTION
                if (abs(s - 1f) < REST_EPSILON) {
                    drawCircle(ring)
                    drawCircle(OnlineGreen, radius = this.size.minDimension / 2f * inner)
                    return@Canvas
                }
                val t = s.coerceIn(0f, 1f)
                val rotation = (1f - s) * ONLINE_APPEAR_ROTATION
                drawShapePath(ringPath.of(OnlineDotMorph, t), ring, s, rotation)
                drawShapePath(dotPath.of(OnlineDotMorph, t), OnlineGreen, s * inner, rotation)
            }
        }
    }
}

/** Soft burst → круг; один на всё приложение (построение Morph не бесплатное, а точек в списке много). */
private val OnlineDotMorph by lazy { Morph(ReachShapes.softBurst, ReachShapes.circle) }
/** Поворот точки в начале появления (и в конце исчезновения), градусы. */
private const val ONLINE_APPEAR_ROTATION = 90f
/** Ближе к 1 — точка в покое, рисуется ровными кругами. */
private const val REST_EPSILON = 0.001f

/** Зелёный «в сети» — системный зелёный iOS, одинаковый в светлой и тёмной теме. */
val OnlineGreen = Color(0xFF34C759)
// Замер по Mobbin (Telegram iOS, аватар 60 pt): точка с обводкой ~16 pt, обводка ~2,5 pt, сдвиг внутрь круга
private const val ONLINE_DOT_FRACTION = 0.27f
private const val ONLINE_RING_FRACTION = 0.16f
private const val ONLINE_DOT_INSET = -0.02f
