package io.github.iufb.reach.profile

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
    profile.isBot -> stringResource(R.string.status_bot)
    profile.isUser -> userStatusText(profile.status)
    profile.memberCount > 0 -> pluralStringResource(
        if (profile.isChannel) R.plurals.subscribers else R.plurals.members,
        profile.memberCount,
        profile.memberCount,
    )
    else -> null
}

/**
 * Шапка профиля по центру (#598, вариант B из макета): крупный аватар (тап — фото во весь экран),
 * под ним имя и статус, ниже телефон и ник капсулами (тап — меню «Скопировать…»), затем «о себе».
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
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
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
        Text(
            title,
            modifier = Modifier.padding(top = 10.dp),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = colors.label,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        profileSubtitle(profile)?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!profile.isSavedMessages) ContactChips(profile, onPhone, onUsername)
        if (!profile.isSavedMessages && !profile.about.isBlank()) {
            RichTextView(profile.about, modifier = Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Телефон и ник белыми капсулами; каждая нажимается отдельно. */
@Composable
private fun ContactChips(profile: Profile, onPhone: (String) -> Unit, onUsername: (String) -> Unit) {
    val phone = profile.phoneNumber.takeIf { it.isNotBlank() }
    val username = profile.username.takeIf { it.isNotBlank() }
    if (phone == null && username == null) return
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (phone != null) Chip("+$phone", Modifier.weight(1f, fill = false)) { onPhone(phone) }
        if (username != null) Chip("@$username", Modifier.weight(1f, fill = false)) { onUsername(username) }
    }
}

@Composable
private fun Chip(text: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = ReachTheme.colors
    Text(
        text,
        modifier = modifier
            .clip(CircleShape)
            .background(colors.cell)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.accent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Кнопка ряда действий под шапкой. */
internal class ActionButton(@DrawableRes val icon: Int, @StringRes val label: Int, val onClick: () -> Unit)

/** Кнопки под шапкой — белые плитки во всю ширину, значок и подпись акцентом (#598, вариант B); нажатая проседает. */
@Composable
internal fun RoundActions(buttons: List<ActionButton>) {
    if (buttons.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        buttons.forEach { ActionTile(it, Modifier.weight(1f)) }
    }
}

@Composable
private fun ActionTile(button: ActionButton, modifier: Modifier) {
    val colors = ReachTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val animate = rememberAnimationsEnabled()
    val scale by animateFloatAsState(if (pressed && animate) PRESSED_SCALE else 1f, ReachMotion.fastSpatial(), label = "actionScale")
    Column(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(TILE_CORNER))
            .background(colors.cell)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = button.onClick)
            .padding(top = 10.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(button.icon), contentDescription = null, Modifier.size(24.dp), tint = colors.accent)
        Text(
            stringResource(button.label),
            modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = colors.accent,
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

private val AVATAR = 96.dp
private val COMPACT_AVATAR = 36.dp
private val COMPACT_MAX_WIDTH = 240.dp
private val TILE_CORNER = 14.dp
private const val PRESSED_SCALE = 0.9f

/** Ключ перехода аватара в полноэкранный просмотр (#445, #472). */
internal const val AVATAR_MEDIA = "avatar"
