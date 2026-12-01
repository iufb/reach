package io.github.iufb.reach.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Stable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.animation.core.animate
import androidx.compose.runtime.rememberUpdatedState
import io.github.iufb.reach.ui.theme.ReachMotion
import kotlin.math.abs
import kotlin.math.sign
import androidx.compose.foundation.background
import io.github.iufb.reach.ui.theme.ReachTheme
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.Job
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.R
import io.github.iufb.reach.chats.bodySummary
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Имя автора для плашки ответа; пустое имя — удалённый аккаунт. */
@Composable
private fun authorName(author: MessageAuthor?, senders: Map<Sender, SenderInfo>): String = when (author) {
    is MessageAuthor.Known -> senders[author.sender]?.name.orEmpty().ifBlank { stringResource(R.string.chat_deleted_account) }
    is MessageAuthor.Hidden -> author.name
    null -> ""
}

/**
 * Блок «ответ на…» в пузыре. [original] — исходное сообщение этого чата, если оно найдено;
 * [resolved] `false` — ещё ищем, `true` и `original == null` — исходное удалено.
 */
@Composable
internal fun ReplyBlock(
    reply: ReplyTo,
    original: Message?,
    resolved: Boolean,
    senders: Map<Sender, SenderInfo>,
    onClick: () -> Unit,
) {
    val author = original?.let { MessageAuthor.Known(it.sender) } ?: reply.origin
    val text = when {
        reply.quote != null -> reply.quote.text
        original != null -> bodySummary(original.content)
        reply.content != null -> bodySummary(reply.content)
        resolved -> stringResource(R.string.reply_unavailable)
        else -> ""
    }
    QuoteStrip(authorName(author, senders), text, Modifier.padding(bottom = 4.dp).clickable(onClick = onClick))
}

/** Плашка в поле ввода: на что отвечаем, с кнопкой отмены. */
@Composable
internal fun ReplyBar(message: Message, senders: Map<Sender, SenderInfo>, onCancel: () -> Unit) {
    ComposerContextBar(
        title = stringResource(R.string.reply_to, authorName(MessageAuthor.Known(message.sender), senders)),
        text = bodySummary(message.content),
        cancelDescription = stringResource(R.string.reply_cancel),
        onCancel = onCancel,
    )
}

/** Плашка в поле ввода в режиме редактирования. */
@Composable
internal fun EditBar(message: Message, onCancel: () -> Unit) {
    ComposerContextBar(
        title = stringResource(R.string.edit_title),
        text = bodySummary(message.content),
        cancelDescription = stringResource(R.string.edit_cancel),
        onCancel = onCancel,
    )
}

/**
 * Telegram iOS: ответ, правка и превью ссылки — цитатой в верхней части поля ввода,
 * крестик справа.
 */
@Composable
internal fun ComposerContextBar(
    title: String,
    text: String,
    cancelDescription: String,
    onCancel: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuoteStrip(title, text, Modifier.weight(1f))
        Box(
            Modifier
                .size(CANCEL_SIZE)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onCancel)
                .semantics { contentDescription = cancelDescription },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = null, Modifier.size(18.dp), tint = ReachTheme.colors.secondaryLabel)
        }
    }
}

private val CANCEL_SIZE = 40.dp

/** Полоска слева, имя автора и строка текста — общий вид цитаты. */
@Composable
private fun QuoteStrip(name: String, text: String, modifier: Modifier = Modifier) {
    val accent = bubbleStyle().accent
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(accent.copy(alpha = 0.1f))
            .height(IntrinsicSize.Min),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(accent))
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            if (name.isNotEmpty()) {
                Text(
                    name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text.replace('\n', ' '),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
/**
 * Сдвиг пузыря жестом [swipeActions]. Отдельный объект, чтобы сдвиг читали и другие слои: контур
 * на исходном месте ([swipeGhost], #496). Всё читается только в отрисовке, без рекомпозиций.
 */
@Stable
internal class MessageSwipe {
    internal val drag = mutableFloatStateOf(0f)
    internal val release = mutableFloatStateOf(0f)
    internal val kick = Animatable(0f)
    internal var threshold = 1f
    internal var dragging = false
    /** −1 — за порогом ответа, 1 — за порогом правки, 0 — ни там ни там. */
    internal var armed = 0
    /** Ответ canEdit для текущего жеста; `null` — ещё не пришёл. */
    internal var editAllowed: Boolean? = null
    internal var settle: Job? = null

    /** Текущий сдвиг пузыря в px. */
    val offset: Float get() = rubber(drag.floatValue) + kick.value + release.floatValue

    /** 0…1 — насколько пузырь сдвинут относительно порога. */
    val progress: Float get() = (abs(offset) / threshold).coerceIn(0f, 1f)

    internal fun rubber(value: Float): Float {
        val over = abs(value) - threshold
        return if (over <= 0f) value else sign(value) * (threshold + over * RUBBER)
    }

    internal fun unrubber(value: Float): Float {
        val over = abs(value) - threshold
        return if (over <= 0f) value else sign(value) * (threshold + over / RUBBER)
    }
}

@Composable
internal fun rememberMessageSwipe(): MessageSwipe = remember { MessageSwipe() }

/**
 * Свайп сообщения: влево — ответ ([onReply]), вправо — правка ([onEdit]); `null` выключает направление (#494).
 *
 * Права на правку знает только сервер: [canEdit] спрашивается в начале каждого жеста (локальный запрос
 * TDLib, ответ за кадр-два). Если править нельзя, вправо пузырь не идёт.
 *
 * На пороге — вибрация и «щелчок» пузыря вперёд ([ReachMotion.fastSpatial]), дальше резина; назад за порог —
 * обратный щелчок без вибрации, действие отменено. Действие — при отпускании за порогом.
 *
 * Палец (`drag`) и возврат после отпускания (`release`) — разные состояния: дельта, пришедшая после
 * отпускания, игнорируется и не может перебить возврат на место (#424).
 */
@Composable
internal fun Modifier.swipeActions(
    swipe: MessageSwipe,
    onReply: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    canEdit: suspend () -> Boolean,
): Modifier {
    if (onReply == null && onEdit == null) return this
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    swipe.threshold = with(density) { SWIPE_THRESHOLD.toPx() }
    val kickPx = with(density) { SWIPE_KICK.toPx() }
    val reply by rememberUpdatedState(onReply)
    val edit by rememberUpdatedState(onEdit)
    val checkEdit by rememberUpdatedState(canEdit)

    fun arm(side: Int) {
        if (side == swipe.armed) return
        if (side != 0) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        swipe.armed = side
        scope.launch { swipe.kick.animateTo(side * kickPx, ReachMotion.fastSpatial()) }
    }
    fun move(value: Float) {
        val max = if (edit != null && swipe.editAllowed != false) swipe.threshold * MAX_PULL else 0f
        val min = if (reply != null) -swipe.threshold * MAX_PULL else 0f
        swipe.drag.floatValue = value.coerceIn(min, max)
        arm(
            when {
                swipe.drag.floatValue <= -swipe.threshold -> -1
                swipe.drag.floatValue >= swipe.threshold -> 1
                else -> 0
            },
        )
    }

    return this
        .draggable(
            orientation = Orientation.Horizontal,
            state = rememberDraggableState { delta ->
                if (swipe.dragging) move(swipe.drag.floatValue + delta)
            },
            onDragStarted = {
                swipe.settle?.cancel()
                swipe.dragging = true
                // Подхватываем пузырь с того места, куда он успел вернуться
                swipe.drag.floatValue = swipe.unrubber(swipe.release.floatValue)
                swipe.release.floatValue = 0f
                swipe.editAllowed = null
                if (edit != null) {
                    scope.launch {
                        val allowed = runCatching { checkEdit() }.getOrDefault(false)
                        swipe.editAllowed = allowed
                        if (!allowed && swipe.dragging) move(swipe.drag.floatValue)
                    }
                }
            },
            onDragStopped = {
                swipe.dragging = false
                when (swipe.armed) {
                    -1 -> reply?.invoke()
                    1 -> if (swipe.editAllowed == true) edit?.invoke()
                }
                swipe.armed = 0
                swipe.release.floatValue = swipe.rubber(swipe.drag.floatValue)
                swipe.drag.floatValue = 0f
                // В своём скоупе: возврат доигрывает, даже если жест или узел draggable перезапустились
                swipe.settle?.cancel()
                swipe.settle = scope.launch {
                    launch { swipe.kick.animateTo(0f, ReachMotion.fastSpatial()) }
                    animate(swipe.release.floatValue, 0f, animationSpec = ReachMotion.defaultSpatial()) { value, _ ->
                        swipe.release.floatValue = value
                    }
                }
            },
        )
        .offset { IntOffset(swipe.offset.roundToInt(), 0) }
}

/**
 * Пунктирный контур пузыря на его исходном месте, пока пузырь сдвинут свайпом (#496). Ставится на узел
 * размером с пузырь внутри сдвигаемого ряда: рисует со смещением назад на [MessageSwipe.offset].
 */
internal fun Modifier.swipeGhost(swipe: MessageSwipe, shape: Shape, color: Color): Modifier = drawBehind {
    val alpha = swipe.progress * GHOST_ALPHA
    if (alpha <= 0f) return@drawBehind
    val stroke = GHOST_STROKE.toPx()
    val outline = shape.createOutline(size, layoutDirection, this)
    translate(left = -swipe.offset) {
        drawOutline(
            outline,
            color.copy(alpha = color.alpha * alpha),
            style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(stroke * 3f, stroke * 2.5f))),
        )
    }
}

private val SWIPE_THRESHOLD = 64.dp
/** На сколько пузырь «щёлкает» вперёд на пороге. */
private val SWIPE_KICK = 8.dp
/** Палец дальше порога двигает пузырь с этим коэффициентом. */
private const val RUBBER = 0.35f
/** Сколько порогов палец может пройти (пузырь — порог плюс резина). */
private const val MAX_PULL = 3f
private const val GHOST_ALPHA = 0.7f
private val GHOST_STROKE = 1.5.dp
