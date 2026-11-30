package io.github.iufb.reach.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import io.github.iufb.reach.R
import io.github.iufb.reach.ui.theme.ReachMotion

/**
 * Play / pause Material 3 Expressive (ADR-0016): под пальцем круг сжимается в скруглённый квадрат и
 * пружинит обратно (как «Отправить», #466); значок play ↔ pause сменяется масштабом с пружиной.
 * [containerColor] прозрачный — без подложки, морфинг тогда только у значка (масштаб).
 */
@Composable
fun PlayPauseButton(
    playing: Boolean,
    onClick: () -> Unit,
    size: Dp,
    iconSize: Dp,
    containerColor: Color,
    iconColor: Color,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 1f else 0f, ReachMotion.fastSpatial(), label = "playPress")
    Box(
        modifier
            .size(size)
            .graphicsLayer {
                val k = 1f - PRESS_SHRINK * press
                scaleX = k
                scaleY = k
                shape = RoundedCornerShape(CornerSize((50f - PRESS_CORNER * press).coerceIn(0f, 50f)))
                clip = true
            }
            .background(containerColor)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = playing,
            transitionSpec = {
                (scaleIn(ReachMotion.fastSpatial(), initialScale = ICON_FROM) + fadeIn(ReachMotion.fastEffects())) togetherWith
                    (scaleOut(ReachMotion.fastEffects(), targetScale = ICON_FROM) + fadeOut(ReachMotion.fastEffects()))
            },
            label = "playIcon",
        ) { isPlaying ->
            Icon(
                painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                contentDescription = stringResource(if (isPlaying) R.string.video_pause else R.string.video_play),
                modifier = Modifier.size(iconSize),
                tint = iconColor,
            )
        }
    }
}

/** Нажатие: на сколько уменьшается кнопка и на сколько процентов спрямляются углы (50 % — круг). */
private const val PRESS_SHRINK = 0.1f
private const val PRESS_CORNER = 22f
private const val ICON_FROM = 0.6f
