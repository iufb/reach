package io.github.iufb.reach.auth

import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import java.util.WeakHashMap

/**
 * Пока экран на месте, окно с `FLAG_SECURE` (#500): код входа и пароль 2FA не попадают в превью
 * «Недавних», скриншоты и запись экрана. Счётчик на окно — при переходе «код → пароль» оба экрана
 * какое-то время живут вместе, и уходящий не должен снять флаг, который нужен пришедшему.
 */
@Composable
fun SecureWindow() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val count = holders.getOrDefault(window, 0)
        if (count == 0) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        holders[window] = count + 1
        onDispose {
            val left = holders.getOrDefault(window, 1) - 1
            if (left == 0) {
                holders.remove(window)
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                holders[window] = left
            }
        }
    }
}

private val holders = WeakHashMap<Window, Int>()
