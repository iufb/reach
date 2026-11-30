package io.github.iufb.reach.chat

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Где на экране миниатюры медиа (#445): просмотр вылетает из миниатюры и при закрытии возвращается в неё,
 * как в Telegram iOS. Миниатюры отмечаются [mediaThumb], просмотр читает их границы по ключу [ViewerItem.transitionKey].
 * Пока медиа открыто, его миниатюра скрыта ([hidden]) — на экране нет двойника.
 *
 * Окно активности и окно просмотра оба во весь экран, поэтому `boundsInWindow` у них в одних координатах.
 */
internal object MediaTransitions {
    /** Границы и скругление видимых миниатюр, px. */
    val bounds = mutableStateMapOf<String, ThumbBounds>()

    /** Ключ медиа, которое сейчас в просмотре: его миниатюра не рисуется. */
    var hidden by mutableStateOf<String?>(null)
}

/**
 * [clip] — видимая часть экрана, где лежит миниатюра (лента чата между шапкой и полем ввода), px окна.
 * Полёт обрезается ею, чтобы медиа не рисовалось поверх шапки там, где миниатюра под ней. `null` — весь экран.
 */
internal data class ThumbBounds(val rect: Rect, val corner: Float, val clip: Rect? = null)

/**
 * Видимая область для миниатюр этого экрана (см. [ThumbBounds.clip]); задаёт экран, у которого шапка или
 * поле ввода лежат поверх ленты. Лямбда: область читается в момент замера миниатюры.
 */
internal val LocalMediaViewport = staticCompositionLocalOf<() -> Rect?> { { null } }

/** Ключ медиа для перехода: файл не меняется, пока сообщение на экране. */
internal val ViewerItem.transitionKey: String
    get() = source ?: when (this) {
        is ViewerItem.Photo -> photoTransitionKey(photo)
        is ViewerItem.Video -> "v:" + video.file.uniqueId
        is ViewerItem.Animation -> "v:" + animation.file.uniqueId
    }

/**
 * Ключ миниатюры медиа сообщения (#472): [place] — экран («chat», «gallery»), чтобы чат и медиа профиля
 * не делили ключи, пока оба на экране во время перехода.
 */
internal fun messageMediaKey(place: String, messageId: Long): String = "$place:$messageId"

internal fun photoTransitionKey(photo: io.github.iufb.reach.chats.PhotoInfo): String =
    "p:" + (photo.full?.uniqueId ?: photo.preview?.uniqueId ?: photo.hashCode().toString())

/**
 * Миниатюра медиа с ключом [key]: запоминает свои границы для перехода в просмотр и прячется, пока это
 * медиа открыто. [corner] — скругление миниатюры, к нему возвращается угол при закрытии.
 */
internal fun Modifier.mediaThumb(key: String, corner: Dp = 0.dp): Modifier = composed {
    val cornerPx = with(LocalDensity.current) { corner.toPx() }
    val viewport = LocalMediaViewport.current
    DisposableEffect(key) {
        onDispose { MediaTransitions.bounds.remove(key) }
    }
    this
        .onGloballyPositioned {
            // Полный прямоугольник, не обрезанный краем списка: иначе пропорции при полёте искажаются
            MediaTransitions.bounds[key] = ThumbBounds(Rect(it.positionInWindow(), it.size.toSize()), cornerPx, viewport())
        }
        .graphicsLayer { alpha = if (MediaTransitions.hidden == key) 0f else 1f }
}
