package io.github.iufb.reach.chat

import androidx.compose.ui.text.style.TextOverflow
import io.github.iufb.reach.ai.normalizeRequest
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import io.github.iufb.reach.ai.EditButtonMode
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iufb.reach.R
import io.github.iufb.reach.ai.EditAction
import io.github.iufb.reach.ai.ModelSheet
import io.github.iufb.reach.ai.RetellSheet
import io.github.iufb.reach.ai.RetellState
import io.github.iufb.reach.ai.Transcript
import io.github.iufb.reach.ai.wordDiff
import io.github.iufb.reach.ui.theme.ReachTheme

/** Плашка «✦ Пересказать N непрочитанных» под шапкой (A1, #564). */
@Composable
internal fun RetellPill(unread: Int, onClick: () -> Unit, onDismiss: () -> Unit) {
    val colors = ReachTheme.colors
    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(colors.accent)
                .height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.clickable(onClick = onClick).padding(start = 12.dp, end = 4.dp).height(40.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(painterResource(R.drawable.ic_sparkle), contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.ai_retell_offer, unread),
                    color = colors.onAccent,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Box(
                Modifier.size(40.dp).clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.ai_close),
                    tint = colors.onAccent.copy(alpha = 0.8f),
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/** Шторки поверх чата: Пересказ и скачивание модели. */
@Composable
internal fun ChatAiSheets(ai: ChatAi, retell: RetellState?, modelNeed: ModelNeed?, onJump: (Long) -> Unit) {
    if (retell != null) {
        RetellSheet(
            state = retell,
            onDismiss = ai.retellController::close,
            onRetry = { ai.retellController.start(retell.chatId, retell.language) },
            onLanguage = { ai.retellController.start(retell.chatId, it) },
            onJump = onJump,
            onMarkRead = ai::markAllRead,
        )
    }
    if (modelNeed != null) {
        val status by ai.status(modelNeed).collectAsStateWithLifecycle()
        ModelSheet(
            title = if (modelNeed == ModelNeed.Speech) R.string.ai_model_sheet_speech else R.string.ai_model_sheet_title,
            status = status,
            onDownload = { ai.download(modelNeed) },
            onDismiss = ai::closeModelSheet,
        )
    }
}

/** Правка в поле ввода (#566, #585): ✦, лента действий, предпросмотр и ↶. */
internal class ComposerEdit(
    val proposal: EditProposal?,
    val onAction: (EditAction) -> Unit,
    val onApply: () -> Unit,
    val onCancel: () -> Unit,
    /** ↻ и «Повторить»: новый вариант того же действия. */
    val onAnother: () -> Unit,
    /** Пользователь сам изменил текст поля. */
    val onTyped: () -> Unit,
    /** Свои запросы (#581) — в ленте после готовых действий. */
    val requests: List<String> = emptyList(),
    val buttonMode: EditButtonMode = EditButtonMode.Short,
    val undo: EditUndo? = null,
    val onUndo: () -> Unit = {},
)

/** Название действия: в ленте и в шапке предпросмотра; свой запрос — его текстом. */
@Composable
internal fun EditAction.title(): String = when (this) {
    EditAction.Fix -> stringResource(R.string.ai_edit_fix)
    EditAction.Friendlier -> stringResource(R.string.ai_edit_friendlier)
    EditAction.Formal -> stringResource(R.string.ai_edit_formal)
    EditAction.Shorter -> stringResource(R.string.ai_edit_shorter)
    is EditAction.Custom -> request
}

/**
 * Лента действий Правки над полем (#585): готовые, свои запросы (последний применённый первым) и «＋ Свой».
 * Одно нажатие — Правка; выбранное сейчас действие подсвечено.
 */
@Composable
internal fun EditStrip(requests: List<String>, selected: EditAction?, onAction: (EditAction) -> Unit, onCustom: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        (EditAction.presets + requests.map { EditAction.Custom(it) }).forEach { action ->
            EditChip(action.title().ellipsize(CHIP_CHARS), selected = action == selected) { onAction(action) }
        }
        EditChip(stringResource(R.string.ai_edit_custom), selected = false, onClick = onCustom)
    }
}

@Composable
private fun EditChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = ReachTheme.colors
    Box(
        Modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(if (selected) colors.accent else colors.fill)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (selected) colors.onAccent else colors.label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

private fun String.ellipsize(max: Int): String = if (length <= max) this else take(max - 1).trimEnd() + "…"

/** Свой запрос (#585): однострочное поле на месте ленты, ✦ — переписать. */
@Composable
internal fun CustomRequestField(onRequest: (String) -> Unit, onClose: () -> Unit) {
    val colors = ReachTheme.colors
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val submit = {
        val request = normalizeRequest(text)
        if (request.isNotEmpty()) onRequest(request)
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.ai_edit_custom_close),
                tint = colors.secondaryLabel,
                modifier = Modifier.size(14.dp),
            )
        }
        BasicTextField(
            value = text,
            onValueChange = { text = it.replace('\n', ' ').take(EditAction.MAX_REQUEST) },
            modifier = Modifier.weight(1f).focusRequester(focus).padding(horizontal = 4.dp),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.label),
            cursorBrush = SolidColor(colors.accent),
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            decorationBox = { inner ->
                Box {
                    if (text.isEmpty()) {
                        Text(
                            stringResource(R.string.ai_edit_custom_placeholder),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.tertiaryLabel,
                        )
                    }
                    inner()
                }
            },
        )
        val enabled = text.isNotBlank()
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(if (enabled) colors.accent else colors.fill)
                .clickable(enabled = enabled, onClick = submit),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_sparkle),
                contentDescription = stringResource(R.string.ai_edit_custom_send),
                tint = if (enabled) colors.onAccent else colors.tertiaryLabel,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** Серая ✦ в поле ввода, как кнопка эмодзи (E1); у открытой ленты — синяя. */
@Composable
internal fun EditButton(active: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(
            painterResource(R.drawable.ic_sparkle),
            contentDescription = stringResource(R.string.ai_edit_title),
            tint = if (active) ReachTheme.colors.accent else ReachTheme.colors.secondaryLabel,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** ↶ на месте ✦ после «Заменить» (#585): вернуть черновик до Правки. */
@Composable
internal fun UndoEditButton(onClick: () -> Unit) {
    Box(Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(
            painterResource(R.drawable.ic_undo),
            contentDescription = stringResource(R.string.ai_edit_undo),
            tint = ReachTheme.colors.accent,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Длинный свой запрос в чипе обрезаем: полный текст — в шапке предпросмотра. */
private const val CHIP_CHARS = 24

/**
 * Предпросмотр Правки над полем ввода (C2): пока модель думает — пульсирующий черновик, потом результат
 * с подсвеченными изменениями, ↻ «Ещё вариант» (#585) и «Отмена» / «Заменить».
 */
@Composable
internal fun EditPreview(proposal: EditProposal, edit: ComposerEdit, onCancel: () -> Unit, onApply: () -> Unit) {
    val colors = ReachTheme.colors
    val pulse = rememberInfiniteTransition(label = "edit")
    val alpha by pulse.animateFloat(0.35f, 0.8f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "alpha")
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(R.drawable.ic_sparkle), contentDescription = null, tint = colors.accent, modifier = Modifier.size(14.dp))
            Text(
                proposal.action.title(),
                modifier = Modifier.weight(1f, fill = false),
                color = colors.accent,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // «Ещё вариант» того же действия (#585)
            if (!proposal.running && !proposal.failed) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).clickable(onClick = edit.onAnother),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_rotate),
                        contentDescription = stringResource(R.string.ai_edit_again),
                        tint = colors.accent,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        val textStyle = MaterialTheme.typography.bodyLarge
        when {
            proposal.failed -> Text(
                stringResource(R.string.ai_failed),
                modifier = Modifier.padding(top = 6.dp),
                style = textStyle,
                color = colors.secondaryLabel,
            )
            proposal.text.isEmpty() -> Text(
                proposal.original,
                modifier = Modifier.padding(top = 6.dp).alpha(alpha),
                style = textStyle,
                color = colors.label,
            )
            else -> {
                val highlight = colors.positive.copy(alpha = 0.22f)
                val parts = remember(proposal.original, proposal.text) { wordDiff(proposal.original, proposal.text) }
                Text(
                    buildAnnotatedString {
                        parts.forEach { part ->
                            if (part.changed) withStyle(SpanStyle(background = highlight)) { append(part.text) } else append(part.text)
                        }
                    },
                    modifier = Modifier.padding(top = 6.dp).then(if (proposal.running) Modifier.alpha(0.85f) else Modifier),
                    style = textStyle,
                    color = colors.label,
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PreviewButton(stringResource(R.string.ai_cancel), primary = false, onClick = onCancel, modifier = Modifier.weight(1f))
            if (proposal.failed) {
                PreviewButton(stringResource(R.string.ai_retry), primary = true, onClick = edit.onAnother, modifier = Modifier.weight(1f))
            } else {
                PreviewButton(
                    stringResource(R.string.ai_edit_apply),
                    primary = true,
                    enabled = !proposal.running && proposal.text.isNotBlank(),
                    onClick = onApply,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PreviewButton(text: String, primary: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = ReachTheme.colors
    Box(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (primary) colors.accent.copy(alpha = if (enabled) 1f else 0.4f) else colors.fill)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (primary) colors.onAccent else colors.label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

/**
 * Кнопка Расшифровки на голосовом или кружке (F1, #568): «→А» — расшифровать, крутилка — идёт, стрелка —
 * свернуть готовый текст.
 */
@Composable
internal fun TranscribeButton(transcript: Transcript?, onClick: () -> Unit, tint: Color, background: Color) {
    Box(
        Modifier
            .size(width = 30.dp, height = 24.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when {
            transcript?.running == true -> CircularProgressIndicator(Modifier.size(12.dp), color = tint, strokeWidth = 1.5.dp)
            transcript != null && !transcript.failed && transcript.expanded -> Icon(
                painterResource(R.drawable.ic_chevron_down),
                contentDescription = stringResource(R.string.ai_transcribe_hide),
                tint = tint,
                modifier = Modifier.size(12.dp).rotate(180f),
            )
            else -> Text(
                stringResource(R.string.ai_transcribe_short),
                color = tint,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Текст Расшифровки под волной или под кружком. */
@Composable
internal fun TranscriptText(transcript: Transcript, color: Color, secondary: Color, modifier: Modifier = Modifier) {
    when {
        transcript.failed && transcript.text.isEmpty() -> Text(
            stringResource(R.string.ai_transcribe_failed),
            modifier = modifier,
            style = MaterialTheme.typography.bodyMedium,
            fontStyle = FontStyle.Italic,
            color = secondary,
        )
        transcript.text.isEmpty() -> Text(
            stringResource(R.string.ai_transcribe_running),
            modifier = modifier,
            style = MaterialTheme.typography.bodyMedium,
            fontStyle = FontStyle.Italic,
            color = secondary,
        )
        else -> Text(
            transcript.text + if (transcript.running) " …" else "",
            modifier = modifier,
            style = MaterialTheme.typography.bodyLarge,
            color = color,
        )
    }
}

/** Расшифровка кружка: свой пузырь под кружком, по стороне сообщения. */
@Composable
internal fun TranscriptBubble(transcript: Transcript, outgoing: Boolean) {
    val colors = ReachTheme.colors
    Box(
        Modifier
            .padding(top = 4.dp)
            .widthIn(max = 260.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (outgoing) colors.bubbleOutgoing else colors.bubbleIncoming)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        TranscriptText(
            transcript,
            color = colors.label,
            secondary = if (outgoing) colors.bubbleOutgoingMeta else colors.bubbleIncomingMeta,
        )
    }
}
