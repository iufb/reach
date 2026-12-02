package io.github.iufb.reach.wallpaper

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import io.github.iufb.reach.files.FilesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Рисует [Wallpaper] в картинку под размер экрана (эпик #539). Обои статичны, поэтому дорогое —
 * узор (ADR-0017), 4-цветный градиент, раскодирование фото — делается один раз в фоне, а каждый
 * кадр ленты рисует только готовую картинку. Последние картинки держатся в памяти.
 * Размытие фото — тут же: картинка ужимается в [BLUR_FACTOR] раз и растягивается обратно со сглаживанием.
 */
@Singleton
class WallpaperRenderer @Inject constructor(private val files: FilesRepository) {

    private val cache = LruCache<String, Bitmap>(CACHE_SIZE)

    fun cached(wallpaper: Wallpaper, width: Int, height: Int): Bitmap? = cache.get(key(wallpaper, width, height))

    /** Картинка обоев; `null` — не получилось (файл не скачался, узор не разобрался). */
    suspend fun render(wallpaper: Wallpaper, width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0) return null
        val key = key(wallpaper, width, height)
        cache.get(key)?.let { return it }
        val bitmap = when (wallpaper) {
            is Wallpaper.Fill -> withContext(Dispatchers.Default) { fill(wallpaper.fill, width, height) }
            is Wallpaper.Pattern -> {
                val path = runCatching { files.awaitDownloaded(wallpaper.pattern.id, FilesRepository.PRIORITY_AVATAR) }.getOrNull()
                withContext(Dispatchers.Default) {
                    val pattern = path?.let { Tgv.parse(File(it).readBytes()) }
                    pattern(wallpaper, pattern, width, height)
                }
            }
            is Wallpaper.Image -> {
                val path = runCatching { files.awaitDownloaded(wallpaper.file.id, FilesRepository.PRIORITY_AVATAR) }.getOrNull() ?: return null
                withContext(Dispatchers.IO) { image(path, width, height) }?.let { if (wallpaper.blurred) blur(it) else it }
            }
        } ?: return null
        cache.put(key, bitmap)
        return bitmap
    }

    /**
     * Только узор, без заливки — для обоев, чей градиент перетекает при отправке (#545): заливка
     * рисуется каждый кадр отдельно, а узор растеризуется один раз. Обычный узор — чёрные контуры
     * с непрозрачностью [Wallpaper.Pattern.intensity], кладутся поверх заливки режимом SOFT_LIGHT;
     * инвертированный — белая маска с той же непрозрачностью: чёрный фон, а заливка — только внутри
     * маски (SRC_IN в отдельном слое). `null` — узор не скачался или не разобрался.
     */
    suspend fun patternLayer(wallpaper: Wallpaper.Pattern, width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0) return null
        val key = "layer:" + key(wallpaper, width, height)
        cache.get(key)?.let { return it }
        val path = runCatching { files.awaitDownloaded(wallpaper.pattern.id, FilesRepository.PRIORITY_AVATAR) }.getOrNull() ?: return null
        val bitmap = withContext(Dispatchers.Default) {
            val pattern = Tgv.parse(File(path).readBytes()) ?: return@withContext null
            val layer = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (wallpaper.inverted) Color.WHITE else Color.BLACK
                alpha = intensityAlpha(wallpaper)
            }
            Canvas(layer).drawPath(patternPath(pattern, width, height), paint)
            layer
        } ?: return null
        cache.put(key, bitmap)
        return bitmap
    }

    private fun key(w: Wallpaper, width: Int, height: Int) = "${w.hashCode()}:$width:$height"

    private fun fill(fill: WallpaperFill, width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        drawFill(Canvas(bitmap), fill, width, height)
        return bitmap
    }

    private fun drawFill(canvas: Canvas, fill: WallpaperFill, width: Int, height: Int) {
        when (fill) {
            is WallpaperFill.Solid -> canvas.drawColor(opaque(fill.color))
            is WallpaperFill.Gradient -> {
                // Угол TDLib: 0 — сверху вниз, по часовой стрелке
                val rad = Math.toRadians(fill.angle.toDouble())
                val cx = width / 2f
                val cy = height / 2f
                val half = sqrt((width * width + height * height).toFloat()) / 2
                val dx = (sin(rad) * half).toFloat()
                val dy = (cos(rad) * half).toFloat()
                val paint = Paint().apply {
                    shader = LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, opaque(fill.top), opaque(fill.bottom), Shader.TileMode.CLAMP)
                }
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            }
            is WallpaperFill.Freeform -> {
                val small = freeform(fill.colors, phase = 0)
                canvas.drawBitmap(small, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
            }
        }
    }

    /**
     * Узор поверх заливки. Обычный — тёмные контуры мягким светом поверх заливки ([Wallpaper.Pattern.intensity]
     * — их непрозрачность). Инвертированный (тёмная тема) — чёрный фон, а заливка видна только сквозь контуры.
     * Узор растягивается, чтобы закрыть весь экран, с сохранением пропорций. Без узора — просто заливка.
     */
    private fun pattern(w: Wallpaper.Pattern, pattern: TgvPattern?, width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (pattern == null) {
            drawFill(canvas, w.fill, width, height)
            return bitmap
        }
        val path = patternPath(pattern, width, height)
        val alpha = intensityAlpha(w)
        if (!w.inverted) {
            drawFill(canvas, w.fill, width, height)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                this.alpha = alpha
                blendMode = BlendMode.SOFT_LIGHT
            }
            canvas.drawPath(path, paint)
        } else {
            canvas.drawColor(Color.BLACK)
            // Контуры — маска, сквозь которую видна заливка
            val layer = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val mask = Canvas(layer)
            mask.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            val fillBitmap = fill(w.fill, width, height)
            mask.drawBitmap(fillBitmap, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) })
            fillBitmap.recycle()
            canvas.drawBitmap(layer, 0f, 0f, Paint().apply { this.alpha = alpha })
            layer.recycle()
        }
        return bitmap
    }

    /** Контуры узора, растянутые на весь экран с сохранением пропорций (как ContentScale.Crop). */
    private fun patternPath(pattern: TgvPattern, width: Int, height: Int): Path {
        val scale = max(width / pattern.width, height / pattern.height)
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate((width - pattern.width * scale) / 2, (height - pattern.height * scale) / 2)
        }
        val path = Path()
        pattern.shapes.forEach { path.addOps(it) }
        path.transform(matrix)
        return path
    }

    private fun intensityAlpha(w: Wallpaper.Pattern): Int = (w.intensity * 255 / 100).coerceIn(0, 255)

    /** Фото, раскодированное не крупнее нужного и обрезанное по экрану (как ContentScale.Crop). */
    private fun image(path: String, width: Int, height: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= width && bounds.outHeight / (sample * 2) >= height) sample *= 2
        val source = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = max(width.toFloat() / source.width, height.toFloat() / source.height)
        val w = width / scale
        val h = height / scale
        val left = (source.width - w) / 2
        val top = (source.height - h) / 2
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(
            source,
            Rect(left.toInt(), top.toInt(), (left + w).toInt(), (top + h).toInt()),
            RectF(0f, 0f, width.toFloat(), height.toFloat()),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        source.recycle()
        return out
    }

    private fun blur(source: Bitmap): Bitmap {
        val small = Bitmap.createScaledBitmap(source, (source.width / BLUR_FACTOR).coerceAtLeast(1), (source.height / BLUR_FACTOR).coerceAtLeast(1), true)
        val out = Bitmap.createScaledBitmap(small, source.width, source.height, true)
        small.recycle()
        source.recycle()
        return out
    }

    private fun Path.addOps(ops: List<PathOp>) {
        for (op in ops) when (op) {
            is PathOp.Move -> moveTo(op.x, op.y)
            is PathOp.Line -> lineTo(op.x, op.y)
            is PathOp.Cubic -> cubicTo(op.x1, op.y1, op.x2, op.y2, op.x, op.y)
            is PathOp.Quad -> quadTo(op.x1, op.y1, op.x, op.y)
            PathOp.Close -> close()
        }
    }

    companion object {
        private const val CACHE_SIZE = 3
        private const val BLUR_FACTOR = 24

        /** Цвет TDLib (`0xRRGGBB`) с полной непрозрачностью. */
        fun opaque(color: Int): Int = color or 0xFF000000.toInt()

        /**
         * Градиент из 3–4 цветов, как у Telegram: каждый цвет «живёт» в своей точке, а цвет пикселя —
         * смесь всех с весом, быстро убывающим с расстоянием. Считается в маленькой картинке
         * [FREEFORM_W]×[FREEFORM_H] и растягивается со сглаживанием. [phase] 0..7 — сдвиг точек по кругу
         * (для анимации при отправке, #545).
         */
        fun freeform(colors: List<Int>, phase: Int): Bitmap = freeform(colors, phase.toFloat())

        /**
         * То же с дробной фазой — кадр перетекания (#545): между фазами k и k+1 каждая точка цвета идёт
         * по прямой от своего положения к следующему. Фаза любая, берётся по кругу из восьми положений.
         */
        fun freeform(colors: List<Int>, phase: Float): Bitmap {
            val n = colors.size.coerceIn(1, 4)
            val pixels = IntArray(FREEFORM_W * FREEFORM_H)
            val px = FloatArray(n)
            val py = FloatArray(n)
            val count = FREEFORM_POINTS.size
            val base = floor(phase)
            val t = phase - base
            val k = Math.floorMod(base.toInt(), count)
            for (i in 0 until n) {
                val from = FREEFORM_POINTS[(k + i * 2) % count]
                val to = FREEFORM_POINTS[(k + 1 + i * 2) % count]
                px[i] = from.first + (to.first - from.first) * t
                py[i] = from.second + (to.second - from.second) * t
            }
            val r = IntArray(n) { (colors[it] shr 16) and 0xFF }
            val g = IntArray(n) { (colors[it] shr 8) and 0xFF }
            val b = IntArray(n) { colors[it] and 0xFF }
            for (y in 0 until FREEFORM_H) {
                val v = y / (FREEFORM_H - 1f)
                for (x in 0 until FREEFORM_W) {
                    val u = x / (FREEFORM_W - 1f)
                    var sum = 0f
                    var sr = 0f
                    var sg = 0f
                    var sb = 0f
                    for (i in 0 until n) {
                        val du = u - px[i]
                        val dv = v - py[i]
                        var d = (0.9f - sqrt(du * du + dv * dv)).coerceAtLeast(0f)
                        d *= d
                        d *= d
                        sum += d
                        sr += d * r[i]
                        sg += d * g[i]
                        sb += d * b[i]
                    }
                    if (sum <= 0f) sum = 1f
                    pixels[y * FREEFORM_W + x] = Color.rgb((sr / sum).toInt(), (sg / sum).toInt(), (sb / sum).toInt())
                }
            }
            return Bitmap.createBitmap(pixels, FREEFORM_W, FREEFORM_H, Bitmap.Config.ARGB_8888)
        }

        private const val FREEFORM_W = 60
        private const val FREEFORM_H = 80

        /** Восемь положений точек цвета (доли ширины и высоты); цвета стоят через одно. */
        private val FREEFORM_POINTS = listOf(
            0.80f to 0.10f, 0.60f to 0.20f, 0.35f to 0.25f, 0.25f to 0.60f,
            0.20f to 0.90f, 0.40f to 0.80f, 0.65f to 0.75f, 0.75f to 0.40f,
        )
    }
}
