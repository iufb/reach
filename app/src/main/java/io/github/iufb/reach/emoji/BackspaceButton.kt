package io.github.iufb.reach.emoji

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.R
import io.github.iufb.reach.ui.theme.ReachTheme

/**
 * Кнопка «Стереть»: тап стирает один символ; если держать — после паузы стирает подряд, как клавиша клавиатуры.
 */
@Composable
internal fun BackspaceButton(onBackspace: () -> Unit, modifier: Modifier = Modifier) {
    val colors = ReachTheme.colors
    val erase by rememberUpdatedState(onBackspace)
    val label = stringResource(R.string.emoji_backspace)
    Box(
        modifier
            .size(BACKSPACE_SIZE)
            .clip(CircleShape)
            .background(if (colors.isDark) colors.cell else colors.fill)
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick { erase(); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    erase()
                    // null — палец всё ещё держит кнопку
                    var ended = withTimeoutOrNull(BACKSPACE_REPEAT_DELAY_MS) { waitForUpOrCancellation(); true }
                    while (ended == null) {
                        erase()
                        ended = withTimeoutOrNull(BACKSPACE_REPEAT_MS) { waitForUpOrCancellation(); true }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_backspace), contentDescription = null, Modifier.size(20.dp), tint = colors.label)
    }
}

/** «Стереть» — высотой с поле поиска; повтор при удержании — как у клавиатуры. */
private val BACKSPACE_SIZE = 40.dp
private const val BACKSPACE_REPEAT_DELAY_MS = 400L
private const val BACKSPACE_REPEAT_MS = 70L
