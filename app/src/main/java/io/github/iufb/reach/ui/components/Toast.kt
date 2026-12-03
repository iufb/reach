package io.github.iufb.reach.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.R
import io.github.iufb.reach.ui.theme.ReachTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Короткое уведомление (#574): значок, текст до двух строк и необязательное действие. */
data class ToastData(
    val text: String,
    @DrawableRes val icon: Int = R.drawable.ic_info,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

/**
 * Общие уведомления приложения: стеклянная пилюля сверху, уходит сама. Показываются по очереди —
 * следующий после того, как уехал текущий. Вызывать через [LocalToasts] из любого экрана.
 */
@Stable
class Toasts {
    private val queue = Channel<ToastData>(Channel.UNLIMITED)
    private val hide = Channel<Unit>(Channel.CONFLATED)

    /** Тост на экране; `null` — ничего не показано. */
    var current by mutableStateOf<ToastData?>(null)
        private set

    fun show(toast: ToastData) {
        queue.trySend(toast)
    }

    fun show(text: String, @DrawableRes icon: Int = R.drawable.ic_info) = show(ToastData(text, icon))

    /** Убрать текущий тост раньше срока (нажали действие). */
    fun dismiss() {
        hide.trySend(Unit)
    }

    internal suspend fun run() {
        for (toast in queue) {
            hide.tryReceive() // «убрать» от прошлого тоста к этому не относится
            current = toast
            withTimeoutOrNull(if (toast.onAction != null) ACTION_TOAST_MS else TOAST_MS) { hide.receive() }
            current = null
            delay(EXIT_MS)
        }
    }
}

/** Без [ToastHost] выше по дереву (превью) тосты просто не видны. */
val LocalToasts = staticCompositionLocalOf { Toasts() }

/** Место, где рисуются тосты: поверх всего приложения, под статус-баром. */
@Composable
fun ToastHost(toasts: Toasts, modifier: Modifier = Modifier) {
    LaunchedEffect(toasts) { toasts.run() }
    val toast = toasts.current
    // Последний тост держим, пока он уезжает
    var last by remember { mutableStateOf(toast) }
    if (toast != null) last = toast
    AnimatedVisibility(
        visible = toast != null,
        modifier = modifier.statusBarsPadding(),
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        val shown = last ?: return@AnimatedVisibility
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            Row(
                Modifier.glass(RoundedCornerShape(percent = 50)).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(painterResource(shown.icon), contentDescription = null, Modifier.size(20.dp), tint = ReachTheme.colors.accent)
                Text(
                    shown.text,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyMedium,
                    color = ReachTheme.colors.label,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val action = shown.onAction
                if (shown.actionLabel != null && action != null) {
                    Text(
                        shown.actionLabel,
                        modifier = Modifier.clickable {
                            toasts.dismiss()
                            action()
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ReachTheme.colors.accent,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private const val TOAST_MS = 2_500L
/** С действием дольше: его надо успеть нажать. */
private const val ACTION_TOAST_MS = 4_000L
/** Сколько уезжает тост, прежде чем показать следующий. */
private const val EXIT_MS = 250L
