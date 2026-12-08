package io.github.iufb.reach.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.compositeOver
import io.github.iufb.reach.ui.components.Avatar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.rememberLottieAnimatable
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.iufb.reach.media.rememberTgsComposition
import kotlinx.coroutines.delay

/** Чипы реакций под содержимым сообщения. [onClick] `null` — чипы не нажимаются. */
@Composable
internal fun ReactionChips(
    reactions: List<Reaction>,
    modifier: Modifier = Modifier,
    onClick: ((ReactionKey) -> Unit)? = null,
) {
    if (reactions.isEmpty()) return
    FlowRow(
        modifier = modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(CHIP_SPACING),
        verticalArrangement = Arrangement.spacedBy(CHIP_SPACING),
    ) {
        ReactionChipList(reactions, onClick)
    }
}

/** Чипы подряд, без раскладки: её задаёт родитель ([ReactionsWithMeta] или [ReactionChips]). */
@Composable
internal fun ReactionChipList(reactions: List<Reaction>, onClick: ((ReactionKey) -> Unit)?) {
    reactions.forEach { reaction -> ReactionChip(reaction, onClick) }
}

/** Отправители сообщений чата: аватарки в чипах реакций (#588). */
internal val LocalReactionSenders = compositionLocalOf<Map<Sender, SenderInfo>> { emptyMap() }

/**
 * Чип как в Telegram iOS (#588): невыбранный — подложка цветом акцента пузыря (синим во входящих,
 * цветом меты в исходящих), выбранный — залит им. Когда все поставившие известны (личка, малая
 * группа), справа их аватарки, иначе число.
 */
@Composable
private fun ReactionChip(reaction: Reaction, onClick: ((ReactionKey) -> Unit)?) {
    val style = bubbleStyle()
    val background = if (reaction.isChosen) style.accent else style.accent.copy(alpha = UNCHOSEN_ALPHA)
    val content = if (reaction.isChosen) style.onAccent else style.accent
    val avatars = reaction.showsSenders
    Row(
        modifier = Modifier
            .height(CHIP_HEIGHT)
            .clip(CircleShape)
            .background(background)
            .then(if (onClick != null) Modifier.clickable { onClick(reaction.key) } else Modifier)
            .padding(start = 6.dp, end = if (avatars) 3.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChipIcon(reaction)
        Spacer(Modifier.width(4.dp))
        if (avatars) {
            // Кольцо цветом подложки, сведённой с пузырём, — аватарки «вырезаны» друг из друга
            SenderAvatars(reaction.recentSenders, ring = background.compositeOver(style.background))
        } else {
            Text(
                formatCount(reaction.count),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = content,
            )
        }
    }
}

/** До трёх аватарок внахлёст, последняя поставившая сверху. */
@Composable
private fun SenderAvatars(senders: List<Sender>, ring: Color) {
    val known = LocalReactionSenders.current
    Box {
        senders.take(MAX_AVATARS).forEachIndexed { i, sender ->
            val info = known[sender]
            Avatar(
                info?.name.orEmpty(),
                info?.photo,
                info?.accentColorId ?: 0,
                modifier = Modifier
                    .padding(start = (AVATAR_SIZE - AVATAR_OVERLAP) * i)
                    .border(AVATAR_RING, ring, CircleShape),
                size = AVATAR_SIZE,
            )
        }
    }
}

private val CHIP_HEIGHT = 28.dp
private val CHIP_SPACING = 4.dp
private val AVATAR_SIZE = 22.dp
private val AVATAR_OVERLAP = 6.dp
private val AVATAR_RING = 1.5.dp
private const val MAX_AVATARS = 3
private const val UNCHOSEN_ALPHA = 0.14f

/** Эмодзи реакции; кастомные эмодзи и звёзды пока заглушкой (PRODUCT.md §4.5, v0.6). */
internal fun reactionSymbol(key: ReactionKey): String = when (key) {
    is ReactionKey.Emoji -> key.emoji
    is ReactionKey.Custom -> "✨"
    ReactionKey.Paid -> "⭐"
}

/** 1234 → «1,2K», как в официальном клиенте. */
internal fun formatCount(count: Int): String = when {
    count < 1_000 -> count.toString()
    count < 1_000_000 -> compact(count / 100, "K")
    else -> compact(count / 100_000, "M")
}

private fun compact(tenths: Int, suffix: String): String {
    val whole = tenths / 10
    val fraction = tenths % 10
    return if (fraction == 0 || whole >= 100) "$whole$suffix" else "$whole,$fraction$suffix"
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ReactionsEntryPoint {
    fun reactionsRepository(): ReactionsRepository
}

/** Анимации эмодзи-реакции; `null` — кастомная/платная реакция, ещё грузится или анимаций нет. */
@Composable
private fun rememberReactionAnimations(key: ReactionKey): ReactionAnimations? {
    val emoji = (key as? ReactionKey.Emoji)?.emoji ?: return null
    val context = LocalContext.current.applicationContext
    val repository = remember(context) {
        EntryPointAccessors.fromApplication(context, ReactionsEntryPoint::class.java).reactionsRepository()
    }
    val animations by produceState<ReactionAnimations?>(null, emoji) { value = repository.animations(emoji) }
    return animations
}

/**
 * Значок в чипе. Обычно — эмодзи; когда реакция только что появилась или выросла у видимого
 * сообщения (а не при открытии истории), один раз проигрывается центральная анимация.
 */
@Composable
private fun ChipIcon(reaction: Reaction) {
    var previous by remember { mutableStateOf(reaction) }
    var plays by remember { mutableIntStateOf(0) }
    LaunchedEffect(reaction.count, reaction.isChosen) {
        val before = previous
        previous = reaction
        if (reaction.count > before.count || (reaction.isChosen && !before.isChosen)) plays++
    }
    val composition = rememberTgsComposition(if (plays > 0) rememberReactionAnimations(reaction.key)?.center else null)
    var playing by remember { mutableStateOf(false) }
    Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
        if (composition != null && playing) {
            val animatable = rememberLottieAnimatable()
            LaunchedEffect(composition, plays) {
                animatable.animate(composition, iterations = 1)
                playing = false
            }
            LottieAnimation(composition, progress = { animatable.progress }, modifier = Modifier.requiredSize(32.dp))
        } else {
            Text(reactionSymbol(reaction.key), fontSize = CHIP_EMOJI_SIZE)
        }
    }
    LaunchedEffect(plays) { if (plays > 0) playing = true }
}

private val CHIP_EMOJI_SIZE = 16.sp

/** Значок в меню: анимация появления один раз, дальше — её последний кадр; без анимации — эмодзи. */
@Composable
internal fun PickerIcon(key: ReactionKey) {
    val composition = rememberTgsComposition(rememberReactionAnimations(key)?.appear)
    if (composition == null) {
        Text(reactionSymbol(key), fontSize = 22.sp)
        return
    }
    val animatable = rememberLottieAnimatable()
    LaunchedEffect(composition) { animatable.animate(composition, iterations = 1) }
    LottieAnimation(composition, progress = { animatable.progress }, modifier = Modifier.size(32.dp))
}

/**
 * Заранее загружает анимации эффекта и чипа реакции, пока она видна в меню: иначе после выбора
 * эффект ждал загрузки файла и стартовал с задержкой ~1 с (#196). Композиции кешируются по файлу.
 */
@Composable
internal fun PrefetchReactionAnimations(key: ReactionKey) {
    val animations = rememberReactionAnimations(key)
    rememberTgsComposition(animations?.effect)
    rememberTgsComposition(animations?.center)
}

/** Эффект своей реакции поверх сообщения; по окончании — [onDone]. Без анимации — сразу [onDone]. */
@Composable
internal fun ReactionEffect(key: ReactionKey, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val animations = rememberReactionAnimations(key)
    val composition = rememberTgsComposition(animations?.effect)
    val done by rememberUpdatedState(onDone)
    // Ничего не загрузилось за разумное время — не держим эффект вечно
    LaunchedEffect(key) {
        delay(EFFECT_TIMEOUT_MS)
        done()
    }
    if (composition == null) return
    val animatable = rememberLottieAnimatable()
    LaunchedEffect(composition) {
        animatable.animate(composition, iterations = 1)
        done()
    }
    LottieAnimation(composition, progress = { animatable.progress }, modifier = modifier)
}

private const val EFFECT_TIMEOUT_MS = 5000L
