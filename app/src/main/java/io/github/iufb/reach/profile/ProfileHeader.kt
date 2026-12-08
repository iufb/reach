package io.github.iufb.reach.profile

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.R
import io.github.iufb.reach.chat.RichTextView
import io.github.iufb.reach.chat.mediaThumb
import io.github.iufb.reach.chats.SavedMessagesAvatar
import io.github.iufb.reach.presence.userStatusText
import io.github.iufb.reach.ui.components.Avatar
import io.github.iufb.reach.ui.components.rememberAnimationsEnabled
import io.github.iufb.reach.ui.theme.ReachMotion
import io.github.iufb.reach.ui.theme.ReachTheme

/** Строка под именем: статус пользователя или число участников / подписчиков. */
@Composable
internal fun profileSubtitle(profile: Profile): String? = when {
    profile.isSavedMessages -> null
    profile.isUser -> userStatusText(profile.status)
    profile.memberCount > 0 -> pluralStringResource(
        if (profile.isChannel) R.plurals.subscribers else R.plurals.members,
        profile.memberCount,
        profile.memberCount,
    )
    else -> null
}

/**
 * Шапка профиля в строку (#598, вариант 2 из макета): аватар слева (тап — фото во весь экран),
 * справа имя, статус и одной строкой акцентом телефон и ник (тап — меню «Копировать…»).
 * Под ними — «о себе» или описание группы.
 */
@Composable
internal fun ProfileHeader(
    profile: Profile,
    title: String,
    onPhoto: () -> Unit,
    onPhone: (String) -> Unit,
    onUsername: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReachTheme.colors
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (profile.isSavedMessages) {
                SavedMessagesAvatar(AVATAR)
            } else {
                Avatar(
                    profile.title,
                    profile.photo,
                    profile.accentColorId,
                    modifier = Modifier
                        // Полный аватар вылетает из круга и возвращается в него (#445)
                        .then(profile.fullPhoto?.let { Modifier.mediaThumb(AVATAR_MEDIA, corner = AVATAR / 2) } ?: Modifier)
                        .clip(CircleShape)
                        .clickable(enabled = profile.fullPhoto != null, onClick = onPhoto),
                    size = AVATAR,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.label,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                profileSubtitle(profile)?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!profile.isSavedMessages) ContactLine(profile, onPhone, onUsername)
            }
        }
        if (!profile.isSavedMessages && !profile.about.isBlank()) {
            RichTextView(profile.about, modifier = Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** «+7 775 176 03 50 · @reachpeer»: каждая часть нажимается отдельно. */
@Composable
private fun ContactLine(profile: Profile, onPhone: (String) -> Unit, onUsername: (String) -> Unit) {
    val phone = profile.phoneNumber.takeIf { it.isNotBlank() }
    val username = profile.username.takeIf { it.isNotBlank() }
    if (phone == null && username == null) return
    val colors = ReachTheme.colors
    val style = MaterialTheme.typography.bodyMedium
    Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (phone != null) {
            Text("+$phone", Modifier.clickable(role = Role.Button) { onPhone(phone) }, style = style, color = colors.accent, maxLines = 1)
        }
        if (phone != null && username != null) Text(" · ", style = style, color = colors.secondaryLabel)
        if (username != null) {
            Text(
                "@$username",
                Modifier.weight(1f, fill = false).clickable(role = Role.Button) { onUsername(username) },
                style = style,
                color = colors.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Кнопка ряда действий под шапкой. */
internal class ActionButton(@DrawableRes val icon: Int, @StringRes val label: Int, val onClick: () -> Unit)

/** Ряд круглых кнопок с подписью под каждой (#598); нажатая слегка проседает. */
@Composable
internal fun RoundActions(buttons: List<ActionButton>) {
    if (buttons.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        buttons.forEach { RoundAction(it) }
    }
}

@Composable
private fun RoundAction(button: ActionButton) {
    val colors = ReachTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val animate = rememberAnimationsEnabled()
    val scale by animateFloatAsState(if (pressed && animate) PRESSED_SCALE else 1f, ReachMotion.fastSpatial(), label = "actionScale")
    Column(
        Modifier
            .width(ACTION_WIDTH)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = button.onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(ACTION_SIZE)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .background(colors.cell, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(button.icon), contentDescription = null, Modifier.size(24.dp), tint = colors.accent)
        }
        Text(
            stringResource(button.label),
            modifier = Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = colors.label,
            maxLines = 1,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Компактный заголовок в шапке, когда профиль прокручен (#598): маленький аватар, имя и статус.
 * [alpha] — проявление по мере сворачивания большой шапки.
 */
@Composable
internal fun CompactTitle(profile: Profile, title: String, alpha: () -> Float, modifier: Modifier = Modifier) {
    val colors = ReachTheme.colors
    Row(
        modifier.graphicsLayer { this.alpha = alpha() }.widthIn(max = COMPACT_MAX_WIDTH),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (profile.isSavedMessages) {
            SavedMessagesAvatar(COMPACT_AVATAR)
        } else {
            Avatar(profile.title, profile.photo, profile.accentColorId, size = COMPACT_AVATAR)
        }
        Column(Modifier.padding(start = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            profileSubtitle(profile)?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val AVATAR = 72.dp
private val COMPACT_AVATAR = 36.dp
private val COMPACT_MAX_WIDTH = 240.dp
private val ACTION_SIZE = 48.dp
private val ACTION_WIDTH = 68.dp
private const val PRESSED_SCALE = 0.9f

/** Ключ перехода аватара в полноэкранный просмотр (#445, #472). */
internal const val AVATAR_MEDIA = "avatar"
