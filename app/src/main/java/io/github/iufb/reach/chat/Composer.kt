package io.github.iufb.reach.chat

import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import coil3.compose.AsyncImage
import io.github.iufb.reach.files.ImportedImage
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.style.TextOverflow
import io.github.iufb.reach.ui.components.Avatar
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.geometry.Rect
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import android.icu.text.BreakIterator
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.R
import io.github.iufb.reach.ai.DraftEdit
import io.github.iufb.reach.ai.EditAction
import io.github.iufb.reach.ui.components.ActionSheet
import io.github.iufb.reach.ui.components.SheetAction
import io.github.iufb.reach.chats.LinkPreview
import io.github.iufb.reach.chats.RichText
import io.github.iufb.reach.chats.SpanKind
import io.github.iufb.reach.media.RecorderState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import io.github.iufb.reach.ui.components.PillHeight
import io.github.iufb.reach.ui.components.glass
import io.github.iufb.reach.ui.components.rememberAnimationsEnabled
import io.github.iufb.reach.ui.theme.ReachTheme
import io.github.iufb.reach.ui.theme.ReachMotion

/** Поле ввода; `null` в [ChatContent] — писать нельзя, поле скрыто. */
internal class ComposerState(
    /** Набранное с оформлением; оформление живёт в модели, поле его только показывает. */
    val draft: RichText,
    val error: String?,
    /** Сообщение, на которое отвечаем. */
    val replyTo: Message?,
    /** Своё сообщение, которое редактируем; плашка редактирования важнее плашки ответа. */
    val editing: Message?,
    val onDraftChange: (String) -> Unit,
    /** Оформить выделенный участок (повторно — снять). */
    val onFormat: (SpanKind, start: Int, end: Int) -> Unit,
    val onSend: () -> Unit,
    val onCancelReply: () -> Unit,
    val onCancelEdit: () -> Unit,
    /** Счётчик просьб поставить курсор в поле и открыть клавиатуру; растёт при «Ответить» и «Изменить». */
    val focusRequest: Int = 0,
    /** Участники по набранному «@…» (только в группах). */
    val mentionSuggestions: List<MentionCandidate> = emptyList(),
    val onMentionQuery: (String?) -> Unit = {},
    /** Выбор подсказки: заменить участок [start]..[end] («@запрос») упоминанием. */
    val onPickMention: (MentionCandidate, start: Int, end: Int) -> Unit = { _, _, _ -> },
    /** Превью ссылки из набранного; `null` — ссылки нет или превью убрали. */
    val linkPreview: LinkPreview? = null,
    val onDismissLinkPreview: () -> Unit = {},
    /**
     * Скрепка открывает меню вложений ([AttachSheet]); `null` — вложения недоступны. Аргумент — рамка
     * скрепки в координатах окна, читается на каждом кадре: из неё вырастает и в неё уходит шторка (#611).
     */
    val onAttach: ((anchor: () -> Rect) -> Unit)? = null,
    /** Голосовые; `null` — записывать нельзя. */
    val voice: VoiceInput? = null,
    /** Меню по долгому нажатию на «отправить»; `null` — меню нет. */
    val sendMenu: SendMenu? = null,
    /** Колокольчик «без звука по умолчанию» (каналы); `null` — не показываем. */
    val silent: Boolean? = null,
    val onToggleSilent: () -> Unit = {},
    /** Картинки, брошенные в строку ввода (#571): уходят с текстом как подписью. */
    val attachments: List<ImportedImage> = emptyList(),
    val onRemoveAttachment: (ImportedImage) -> Unit = {},
    /** Перетаскивание картинки в чат; `null` — не принимаем. */
    val drop: MediaDropState? = null,
    /** Брошенные картинки: скопировать и прикрепить, затем вызвать `done`. */
    val onAttachImages: (uris: List<android.net.Uri>, granted: Boolean, done: () -> Unit) -> Unit = { _, _, done -> done() },
    /** Правка черновика на устройстве (#566); `null` — недоступна. */
    val edit: ComposerEdit? = null,
)

/** Варианты отправки из меню кнопки «отправить». */
internal class SendMenu(
    val onSilent: () -> Unit,
    /** «Отправить позже»; `null` — недоступно. */
    val onSchedule: ((Schedule) -> Unit)? = null,
    /** Показывать «Когда будет в сети». */
    val whenOnline: Boolean = false,
)

/**
 * Стеклянный круг под кнопкой поля ввода. Стекло — подложкой позади, а не обрезкой:
 * кнопка записи рисует за своими границами (свайпы, индикатор).
 */
@Composable
private fun GlassCircle(glass: Boolean = true, content: @Composable () -> Unit) {
    // Во время записи кнопку накрывает большой круг и уводит за пальцем — пустое стекло под ним прячем
    val glassAlpha by animateFloatAsState(if (glass) 1f else 0f, tween(GLASS_FADE_MS), label = "glassCircle")
    Box(Modifier.size(PillHeight), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = glassAlpha }.glass(CircleShape))
        content()
    }
}

/** Поле — пилюля высотой с кнопки; с плашкой ответа или в несколько строк скругление остаётся тем же. */
private val FIELD_CORNER = PillHeight / 2
private val EXTRAS_CORNER = 20.dp
/** Значки внутри поля (колокольчик, эмодзи). */
private val FIELD_ICON = 36.dp
/** Значок «отправить»: рисунок занимает около половины круга, как в Telegram iOS. */
private val SEND_ICON = 24.dp
private const val SEND_SWAP_MS = 160
private const val SEND_SWAP_SCALE = 0.5f
private const val BAR_IN_MS = 180
private const val BAR_OUT_MS = 360
/** Ровнее FastOutSlowIn: сжатие пилюли видно на всём пути, а не за первые кадры. */
private val BAR_EASING = CubicBezierEasing(0.45f, 0f, 0.25f, 1f)
/** Доля хода пилюли (с конца), на которой проявляется содержимое поля. */
private const val FIELD_CONTENT_SPAN = 0.35f
/** Содержимое пилюли записи видно только на последнем отрезке её раскрытия. */
private const val BAR_CONTENT_FROM = 0.6f
private const val ATTACH_MIN_SCALE = 0.6f
private const val GLASS_FADE_MS = 150

/** Сколько последних отданных модели текстов помнит поле, см. [Composer]. */
private const val MAX_SENT_TEXTS = 64

/** «@запрос» перед курсором: участок от «@» до курсора и сам запрос. */
private data class MentionToken(val start: Int, val end: Int, val query: String)

private fun mentionToken(field: TextFieldValue): MentionToken? {
    if (!field.selection.collapsed) return null
    val cursor = field.selection.start
    val before = field.text.substring(0, cursor)
    val at = before.lastIndexOf('@')
    if (at < 0) return null
    // «@» в начале слова, после него — без пробелов
    if (at > 0 && !before[at - 1].isWhitespace()) return null
    val query = before.substring(at + 1)
    if (query.any { it.isWhitespace() }) return null
    return MentionToken(at, cursor, query)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Composer(state: ComposerState, senders: Map<Sender, SenderInfo>, emoji: EmojiPanelState) {
    val editFlight = LocalEditFlight.current
    // Поле держит своё TextFieldValue (выделение, composing-регион клавиатуры), текст сверяется с моделью
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var field by remember { mutableStateOf(TextFieldValue(state.draft.text, TextRange(state.draft.text.length))) }
    // Тексты, отданные модели из поля, но ещё не вернувшиеся обратно. Модель отстаёт от поля на кадр-другой:
    // при быстром вводе в композицию приходит уже устаревший черновик, и перезапись им стёрла бы набранное (#211).
    // Внешними считаем только тексты, которых поле не отдавало: упоминание, очистка после отправки, правка.
    val sentTexts = remember { ArrayDeque<String>() }
    LaunchedEffect(state.draft.text) {
        val text = state.draft.text
        when {
            text == field.text -> sentTexts.clear()
            text in sentTexts -> Unit
            else -> {
                sentTexts.clear()
                field = TextFieldValue(text, TextRange(text.length))
            }
        }
    }
    var linkFor by remember { mutableStateOf<TextRange?>(null) }
    val imeVisible = WindowInsets.isImeVisible
    val fieldInteraction = remember { MutableInteractionSource() }
    val fieldPressed by fieldInteraction.collectIsPressedAsState()
    // Тап по полю, пока открыта панель, возвращает клавиатуру
    LaunchedEffect(fieldPressed) { if (fieldPressed && emoji.open) emoji.switchToKeyboard() }
    BackHandler(enabled = emoji.open) { emoji.close() }
    // Панель живёт внизу экрана (ChatBottomArea), а вставляет — сюда, на место выделения / курсора
    SideEffect {
        emoji.onPick = { picked ->
            val at = field.selection
            val text = field.text.replaceRange(at.min, at.max, picked)
            field = TextFieldValue(text, TextRange(at.min + picked.length))
            sentTexts.addLast(text)
            if (sentTexts.size > MAX_SENT_TEXTS) sentTexts.removeFirst()
            state.onDraftChange(text)
        }
        emoji.onBackspace = {
            val at = field.selection
            // Без выделения — один видимый символ перед курсором: эмодзи с модификаторами и ZWJ целиком
            val start = if (!at.collapsed) at.min else if (at.min == 0) 0 else {
                val chars = BreakIterator.getCharacterInstance().apply { setText(field.text) }
                chars.preceding(at.min).coerceAtLeast(0)
            }
            if (start != at.max) {
                val text = field.text.removeRange(start, at.max)
                field = TextFieldValue(text, TextRange(start))
                sentTexts.addLast(text)
                if (sentTexts.size > MAX_SENT_TEXTS) sentTexts.removeFirst()
                state.onDraftChange(text)
            }
        }
    }
    // «Ответить» и «Изменить» ставят курсор в поле; восстановленный при открытии чата ответ — нет
    val focusRequester = remember { FocusRequester() }
    var seenFocusRequest by remember { mutableIntStateOf(state.focusRequest) }
    LaunchedEffect(state.focusRequest) {
        if (state.focusRequest == seenFocusRequest) return@LaunchedEffect
        seenFocusRequest = state.focusRequest
        if (emoji.open) emoji.switchToKeyboard()
        // Во время записи голосового поля нет — фокусировать нечего
        runCatching { focusRequester.requestFocus() }.onSuccess { keyboard?.show() }
    }
    val token = mentionToken(field)
    val mentionQuery = token?.query
    LaunchedEffect(mentionQuery) { state.onMentionQuery(mentionQuery) }
    val richColors = richTextColors()
    val transformation = remember(state.draft, richColors) { RichVisualTransformation(state.draft, richColors) }
    val canSend = state.draft.text.isNotBlank() || state.attachments.isNotEmpty()
    val drop = state.drop
    // Волна по полю из точки, куда приземлилась брошенная картинка (#571)
    val ripple = remember { Animatable(1f) }
    LaunchedEffect(drop?.landings) {
        if ((drop?.landings ?: 0) == 0) return@LaunchedEffect
        ripple.snapTo(0f)
        ripple.animateTo(1f, tween(RIPPLE_MS, easing = EaseOutCubic))
    }
    var fieldOrigin by remember { mutableStateOf(Offset.Zero) }
    val voice = state.voice?.takeIf { state.editing == null }
    // Микрофон вместо «отправить», пока поле пустое; во время записи и предпрослушивания кнопка
    // записи сама становится «отправить» (большой круг сжимается до обычной кнопки)
    val showMic = voice != null && (voice.state !is RecorderState.Idle || !canSend)
    val recordingUi = rememberRecordingUi()
    // Пилюля записи ложится поверх поля (поле прозрачнеет, но держит место): высота поля ввода,
    // а значит и отступ ленты, при переходах не меняется
    val barTarget = voice != null && (voice.state !is RecorderState.Idle || recordingUi.cancelling)
    val barReveal = remember { Animatable(0f) }
    LaunchedEffect(barTarget) {
        val target = if (barTarget) 1f else 0f
        // Animatable гоняет и пустую анимацию 0 → 0 всю её длительность. При входе поля в композицию
        // (открытие чата) она держала бы barShown: стекло уходило к однострочной пилюле записи, и
        // многострочный черновик вываливался из поля
        if (barReveal.value != target) {
            barReveal.animateTo(target, tween(if (barTarget) BAR_IN_MS else BAR_OUT_MS, easing = BAR_EASING))
        }
    }
    // Пилюля видна, пока хоть немного раскрыта; derivedStateOf — без перекомпоновки на каждом кадре
    val barOpen by remember { derivedStateOf { barReveal.value > 0f } }
    val barShown = barTarget || barOpen
    val hasAttach = state.editing == null && state.onAttach != null

    // Telegram iOS: под полем нет панели — стеклянные кнопки и поле-пилюля плавают над лентой.
    // Ответ, правка и превью ссылки — внутри поля, подсказки и оформление — стеклянной карточкой над ним.
    val selection = field.selection
    val showMentions = token != null && state.mentionSuggestions.isNotEmpty()
    val colors = ReachTheme.colors
    // Лента действий Правки (#585): открывается ✦ или пунктом меню «Отправить»
    var editStrip by remember { mutableStateOf(false) }
    var customRequest by remember { mutableStateOf(false) }
    val edit = state.edit
    val proposal = edit?.proposal
    val fieldBlank = field.text.isBlank()
    LaunchedEffect(fieldBlank, edit == null) {
        // Черновик отправили или стёрли — лента больше не нужна
        if (fieldBlank || edit == null) {
            editStrip = false
            customRequest = false
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            if (edit != null && (editStrip || proposal != null)) {
                Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).glass(RoundedCornerShape(EXTRAS_CORNER))) {
                    if (editStrip) {
                        if (customRequest) {
                            CustomRequestField(
                                onRequest = { request ->
                                    customRequest = false
                                    edit.onAction(EditAction.Custom(request))
                                    runCatching { focusRequester.requestFocus() }
                                },
                                onClose = {
                                    customRequest = false
                                    runCatching { focusRequester.requestFocus() }
                                },
                            )
                        } else {
                            EditStrip(edit.requests, selected = proposal?.action, onAction = edit.onAction, onCustom = { customRequest = true })
                        }
                    }
                    if (proposal != null) {
                        EditPreview(
                            proposal,
                            edit,
                            onCancel = {
                                edit.onCancel()
                                editStrip = false
                                customRequest = false
                            },
                            onApply = {
                                edit.onApply()
                                editStrip = false
                                customRequest = false
                            },
                        )
                    }
                }
            }
            if (showMentions || !selection.collapsed) {
                Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).glass(RoundedCornerShape(EXTRAS_CORNER))) {
                    if (showMentions && token != null) {
                        MentionSuggestions(state.mentionSuggestions) { state.onPickMention(it, token.start, token.end) }
                    }
                    if (!selection.collapsed) {
                        FormatBar(
                            onFormat = { kind -> state.onFormat(kind, selection.min, selection.max) },
                            onLink = { linkFor = selection },
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f)) {
                    // Рамка пилюли записи: тянется вправо поверх скрепки и обратно встаёт ровно на место
                    // поля (та же высота и скругление) (#384, #527). Левый край не двигается.
                    val fieldEnd = if (hasAttach) PillHeight + 6.dp else 0.dp
                    val barFrame = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(PillHeight)
                        .padding(end = 6.dp)
                        .layout { measurable, constraints ->
                            val inset = (fieldEnd.toPx() * (1f - barReveal.value)).roundToInt()
                            val width = (constraints.maxWidth - inset).coerceAtLeast(0)
                            val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                            layout(constraints.maxWidth, placeable.height) { placeable.place(0, 0) }
                        }
                    // Стекло пилюли — под полем: содержимое поля проявляется поверх него, а не из-под
                    if (barShown && voice != null) Box(barFrame.glass(RoundedCornerShape(percent = 50)))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        Column(
                            Modifier
                                .weight(1f)
                                .padding(end = 6.dp)
                                // Пока видна пилюля записи, стекло — только у неё: два слоя дали бы плотнее
                                .then(if (barShown) Modifier else Modifier.glass(RoundedCornerShape(FIELD_CORNER)))
                                // Начало и отмена правки — высота пружиной, стекло растёт вместе с ней (#590)
                                .editResize(state.editing?.id)
                                .onGloballyPositioned {
                                    fieldOrigin = it.positionInRoot()
                                    drop?.field = it.boundsInRoot()
                                }
                                .drawBehind {
                                    val t = ripple.value
                                    if (t >= 1f || drop == null) return@drawBehind
                                    drawCircle(
                                        colors.accent.copy(alpha = RIPPLE_ALPHA * (1f - t)),
                                        radius = RIPPLE_START.toPx() + size.width * t,
                                        center = Offset(drop.landingX - fieldOrigin.x, size.height - PillHeight.toPx() / 2),
                                    )
                                },
                        ) {
                            when {
                                state.editing != null -> EditBar(state.editing, state.onCancelEdit)
                                state.replyTo != null -> ReplyBar(state.replyTo, senders, state.onCancelReply)
                            }
                            state.linkPreview?.let { ComposerLinkPreview(it, state.onDismissLinkPreview) }
                            Row(
                                // Содержимое поля проявляется на последней трети сжатия пилюли — уже поверх неё (#384)
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = PillHeight)
                                    .graphicsLayer { alpha = (1f - barReveal.value / FIELD_CONTENT_SPAN).coerceIn(0f, 1f) },
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                val pending = drop?.pending ?: 0
                                val hasThumbs = state.attachments.isNotEmpty() || pending > 0
                                if (hasThumbs && drop != null) {
                                    AttachedThumbs(state.attachments, pending, drop, state.onRemoveAttachment)
                                }
                                BasicTextField(
                                    value = field,
                                    onValueChange = {
                                        if (it.text != field.text) {
                                            // Свой ввод: открытый предпросмотр устарел, ↶ больше не нужна (#585)
                                            if (edit != null && (edit.proposal != null || edit.undo != null)) edit.onTyped()
                                            sentTexts.addLast(it.text)
                                            if (sentTexts.size > MAX_SENT_TEXTS) sentTexts.removeFirst()
                                            state.onDraftChange(it.text)
                                        }
                                        field = it
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusRequester(focusRequester)
                                        .padding(start = if (hasThumbs) 8.dp else 16.dp, end = 4.dp, top = FIELD_TEXT_PADDING, bottom = FIELD_TEXT_PADDING)
                                        .onPlaced { editFlight?.field = it },
                                    // Пока текст летит из пузыря (#496), свой текст поля спрятан
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        color = if (editFlight?.hidesField == true) Color.Transparent else colors.label,
                                    ),
                                    cursorBrush = SolidColor(colors.accent),
                                    maxLines = FIELD_MAX_LINES,
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                    visualTransformation = transformation,
                                    interactionSource = fieldInteraction,
                                    decorationBox = { inner ->
                                        Box {
                                            if (field.text.isEmpty()) {
                                                Text(
                                                    stringResource(
                                                        when {
                                                            drop?.over == true -> R.string.chat_drop_release
                                                            hasThumbs -> R.string.chat_input_caption
                                                            else -> R.string.chat_input_placeholder
                                                        },
                                                    ),
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    color = colors.tertiaryLabel,
                                                )
                                            }
                                            inner()
                                        }
                                    },
                                )
                                Row(Modifier.padding(end = 4.dp, bottom = (PillHeight - FIELD_ICON) / 2)) {
                                    // ✦ Правки (E1, #582, #585): есть что править — по настройке, обычно после паузы в
                                    // наборе; после «Заменить» на её месте ↶, пока в поле текст Правки
                                    val undo = edit?.undo?.takeIf { it.applied == field.text }
                                    val mode = edit?.buttonMode
                                    val editable = mode != null && DraftEdit.editable(field.text, mode.minLetters)
                                    var showEdit by remember { mutableStateOf(false) }
                                    LaunchedEffect(editable, field.text) {
                                        if (!editable) {
                                            showEdit = false
                                        } else if (!showEdit) {
                                            if (mode?.waitForPause == true) delay(EDIT_BUTTON_DELAY_MS)
                                            showEdit = true
                                        }
                                    }
                                    AnimatedVisibility(
                                        visible = undo != null || showEdit || editStrip,
                                        enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
                                        exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start),
                                    ) {
                                        if (undo != null && edit != null) {
                                            UndoEditButton(edit.onUndo)
                                        } else {
                                            EditButton(active = editStrip) {
                                                editStrip = !editStrip
                                                customRequest = false
                                                if (!editStrip) edit?.onCancel()
                                            }
                                        }
                                    }
                                    state.silent?.let { silent -> SilentToggle(silent, state.onToggleSilent) }
                                    EmojiToggle(emoji.open, stickers = emoji.tab == PanelTab.Stickers) {
                                        if (emoji.open) {
                                            emoji.switchToKeyboard()
                                            runCatching { focusRequester.requestFocus() }
                                            keyboard?.show()
                                        } else {
                                            emoji.show(keyboardVisible = imeVisible)
                                            keyboard?.hide()
                                        }
                                    }
                                }
                            }
                            state.error?.let {
                                Text(
                                    stringResource(R.string.chat_send_error, it),
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.destructive,
                                )
                            }
                        }
                        if (hasAttach && state.onAttach != null) {
                            // Скрепка справа от поля, перед микрофоном (#527). Пилюля записи наезжает
                            // на неё слева направо: скрепка гаснет и сжимается под ней
                            Box(
                                Modifier
                                    .padding(end = 6.dp)
                                    .graphicsLayer {
                                        val k = 1f - barReveal.value
                                        alpha = k
                                        scaleX = ATTACH_MIN_SCALE + (1f - ATTACH_MIN_SCALE) * k
                                        scaleY = scaleX
                                    },
                            ) {
                                GlassCircle {
                                    AttachButton { anchor ->
                                        // Клавиатура и панель эмодзи уходят вместе с появлением шторки и сами не возвращаются
                                        emoji.close()
                                        focusManager.clearFocus()
                                        keyboard?.hide()
                                        state.onAttach?.invoke(anchor)
                                    }
                                }
                            }
                        }
                    }
                    if (barShown && voice != null) {
                        // Содержимое пилюли и блок касаний — поверх поля; гаснет в начале сжатия
                        RecordingBar(
                            voice,
                            recordingUi,
                            barFrame,
                            drawGlass = false,
                            contentAlpha = { ((barReveal.value - BAR_CONTENT_FROM) / (1f - BAR_CONTENT_FROM)).coerceIn(0f, 1f) },
                        )
                    }
                }
                // Микрофон ↔ «отправить»: старая кнопка сжимается и гаснет, новая вырастает (#373)
                AnimatedContent(
                    targetState = showMic,
                    transitionSpec = {
                        val enter = scaleIn(tween(SEND_SWAP_MS), initialScale = SEND_SWAP_SCALE) + fadeIn(tween(SEND_SWAP_MS))
                        val exit = scaleOut(tween(SEND_SWAP_MS), targetScale = SEND_SWAP_SCALE) + fadeOut(tween(SEND_SWAP_MS))
                        // Большой круг записи, замок и подсказка рисуются за границами кнопки — не обрезать
                        (enter togetherWith exit).using(SizeTransform(clip = false))
                    },
                    contentAlignment = Alignment.Center,
                    label = "sendSwap",
                ) { mic ->
                    if (mic && voice != null) {
                        GlassCircle(glass = voice.state !is RecorderState.Recording) { MicButton(voice, recordingUi) }
                    } else {
                        SendButton(
                            enabled = canSend,
                            onClick = state.onSend,
                            // Меню — только для набранного текста, не для правки
                            menu = state.sendMenu?.takeIf { state.editing == null && canSend },
                            onEditFix = edit?.let { e ->
                                {
                                    editStrip = true
                                    e.onAction(EditAction.Fix)
                                }
                            },
                            onRewrite = edit?.let { { editStrip = true } },
                            // Уходящая кнопка (текст стёрли) гаснет синей, а не серой «выключенной»
                            keepAccent = transition.targetState == EnterExitState.PostExit,
                        )
                    }
                }
            }
        }
    }
    linkFor?.let { range ->
        LinkDialog(
            onConfirm = { url ->
                state.onFormat(SpanKind.Link(url), range.min, range.max)
                linkFor = null
            },
            onDismiss = { linkFor = null },
        )
    }
}

/** Нажатие «Отправить»: на сколько уменьшается кнопка и на сколько процентов спрямляются углы (50 % — круг). */
private const val SEND_PRESS_SHRINK = 0.1f
private const val SEND_PRESS_CORNER = 22f

/**
 * «Живая» кнопка «Отправить» (#528) — те же фигуры, что у большого круга записи ([LivelyCircle]), но слабее:
 * доля «печенья» (у записи от 0,55), прибавка облака к радиусу и его дыхание (у записи 0,06 + 0,06),
 * прозрачность облака (у записи 0,24); вращение и дыхание — как у записи. Облако выходит за кнопку
 * не больше чем на 4 dp — меньше зазора до скрепки.
 */
private const val SEND_COOKIE = 0.45f
private const val SEND_CLOUD_BASE = 0.08f
private const val SEND_CLOUD_BREATH = 0.08f
private const val SEND_CLOUD_ALPHA = 0.2f
private const val SEND_LIVE_IN_MS = 450

/** Отступ текста в поле: строка bodyLarge плюс два отступа — ровно [PillHeight]. */
private val FIELD_TEXT_PADDING = 11.dp

/** «Отправить»: тап — отправка, долгое нажатие — меню вариантов ([SendMenu]). */
@Composable
private fun SendButton(
    enabled: Boolean,
    onClick: () -> Unit,
    menu: SendMenu?,
    keepAccent: Boolean = false,
    /** Правка из меню «Отправить» (E3, #566); `null` — недоступна. */
    onEditFix: (() -> Unit)? = null,
    onRewrite: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val description = stringResource(R.string.chat_send)
    val optionsLabel = stringResource(R.string.send_options)
    val colors = ReachTheme.colors
    // Expressive (ADR-0016): под пальцем круг сжимается в скруглённый квадрат и пружинит обратно
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && enabled) 1f else 0f, ReachMotion.fastSpatial(), label = "sendPress")
    // Пока кнопка активна, она чуть «живёт», как большой круг записи, только намного слабее (#528):
    // лёгкое «печенье» вращается, вокруг дышит бледное облако. Разгоняется при появлении и гаснет,
    // когда кнопка выключается (текст стёрли). Всё читается только при отрисовке — без перекомпоновки
    val lively = if (rememberAnimationsEnabled()) rememberLivelyCircle(SPIN_MS, BREATH_MS) else null
    val live = remember { Animatable(0f) }
    val liveTarget = enabled && lively != null
    LaunchedEffect(liveTarget) {
        live.animateTo(if (liveTarget) 1f else 0f, tween(if (liveTarget) SEND_LIVE_IN_MS else SEND_SWAP_MS))
    }
    val fill = if (enabled || keepAccent) colors.accent else colors.fill
    Box(
        Modifier.drawBehind {
            val k = live.value
            if (lively == null || k <= 0f) return@drawBehind
            // Облако — за кнопкой и почти не выходит за неё; касания не ловит
            val grow = (1f + (SEND_CLOUD_BASE + SEND_CLOUD_BREATH * lively.breath) * k) * (1f - SEND_PRESS_SHRINK * press)
            lively.drawCloud(this, colors.accent.copy(alpha = SEND_CLOUD_ALPHA * k), grow, SEND_COOKIE * k, lively.angle)
        },
    ) {
        Box(
            modifier = Modifier
                .size(PillHeight)
                .graphicsLayer {
                    val k = 1f - SEND_PRESS_SHRINK * press
                    scaleX = k
                    scaleY = k
                    shape = RoundedCornerShape(percent = (50f - SEND_PRESS_CORNER * press).roundToInt().coerceIn(0, 50))
                    clip = true
                }
                .drawBehind {
                    val wobble = SEND_COOKIE * live.value
                    // Под пальцем — прежний скруглённый квадрат: форму даёт обрезка слоя
                    if (lively != null && wobble > 0f && press == 0f) {
                        lively.drawBody(this, fill, 1f, wobble, lively.angle)
                    } else {
                        drawRect(fill)
                    }
                }
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onLongClickLabel = if (menu != null) optionsLabel else null,
                    onClick = onClick,
                    onLongClick = menu?.let {
                        {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            open = true
                        }
                    },
                )
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_send),
                contentDescription = null,
                modifier = Modifier.size(SEND_ICON),
                tint = if (enabled || keepAccent) colors.onAccent else colors.tertiaryLabel,
            )
        }
    }
    if (menu != null && open) {
        // Как в Telegram iOS: долгий тап по «Отправить» — лист вариантов отправки
        ActionSheet(
            actions = buildList {
                onEditFix?.let { add(SheetAction(stringResource(R.string.ai_edit_fix), onClick = it)) }
                onRewrite?.let { add(SheetAction(stringResource(R.string.ai_edit_rewrite), onClick = it)) }
                add(SheetAction(stringResource(R.string.send_silent), onClick = menu.onSilent))
                menu.onSchedule?.let { schedule ->
                    add(SheetAction(stringResource(R.string.send_scheduled)) { picking = true })
                    if (menu.whenOnline) add(SheetAction(stringResource(R.string.send_when_online)) { schedule(Schedule.WhenOnline) })
                }
            },
            onDismiss = { open = false },
        )
    }
    val schedule = menu?.onSchedule
    if (picking && schedule != null) {
        ScheduleDialog(
            initial = null,
            onPick = { date ->
                picking = false
                schedule(Schedule.At(date))
            },
            onDismiss = { picking = false },
        )
    }
}

/** Значок внутри поля: эмодзи, клавиатура, колокольчик. */
@Composable
private fun FieldIcon(icon: Int, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(FIELD_ICON)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(24.dp), tint = ReachTheme.colors.secondaryLabel)
    }
}

/**
 * Смайлик (или стикер, если в прошлый раз открывали стикеры) открывает панель, клавиатура — возвращает её.
 */
@Composable
private fun EmojiToggle(open: Boolean, stickers: Boolean, onClick: () -> Unit) {
    FieldIcon(
        when {
            open -> R.drawable.ic_keyboard
            stickers -> R.drawable.ic_sticker
            else -> R.drawable.ic_emoji
        },
        stringResource(
            when {
                open -> R.string.emoji_keyboard
                stickers -> R.string.stickers_open
                else -> R.string.emoji_open
            },
        ),
        onClick,
    )
}

/** Колокольчик: перечёркнут — сообщения уходят без звука. */
@Composable
private fun SilentToggle(silent: Boolean, onToggle: () -> Unit) {
    FieldIcon(
        if (silent) R.drawable.ic_muted else R.drawable.ic_unmute,
        stringResource(if (silent) R.string.send_silent_on else R.string.send_silent_off),
        onToggle,
    )
}

/** Список участников над полем; не выше нескольких строк, дальше прокрутка. */
@Composable
private fun MentionSuggestions(candidates: List<MentionCandidate>, onPick: (MentionCandidate) -> Unit) {
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
        items(candidates, key = { it.userId }) { candidate ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onPick(candidate) }.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(candidate.name, candidate.photo, candidate.accentColorId, size = 32.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    candidate.name,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (candidate.username.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "@${candidate.username}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ReachTheme.colors.secondaryLabel,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Скрепка: открывает меню вложений и отдаёт свою рамку в окне, за которой следит шторка. */
@Composable
private fun AttachButton(onClick: (anchor: () -> Rect) -> Unit) {
    val description = stringResource(R.string.attach)
    val bounds = remember { mutableStateOf(Rect.Zero) }
    Box(
        Modifier
            .size(PillHeight)
            .onGloballyPositioned { bounds.value = it.boundsInWindow() }
            .clip(CircleShape)
            .clickable(role = Role.Button) { onClick { bounds.value } }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_attach), contentDescription = null, Modifier.size(24.dp), tint = ReachTheme.colors.label)
    }
}

/** Кнопки оформления над полем, пока в нём выделен текст. */
@Composable
private fun FormatBar(onFormat: (SpanKind) -> Unit, onLink: () -> Unit) {
    // Семь кнопок делят ширину поровну — ни одна не уходит за край (#196)
    Row(Modifier.fillMaxWidth().height(PillHeight).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        FormatButton("B", R.string.format_bold, fontWeight = FontWeight.Bold) { onFormat(SpanKind.Bold) }
        FormatButton("I", R.string.format_italic, fontStyle = FontStyle.Italic) { onFormat(SpanKind.Italic) }
        FormatButton("U", R.string.format_underline, decoration = TextDecoration.Underline) { onFormat(SpanKind.Underline) }
        FormatButton("S", R.string.format_strikethrough, decoration = TextDecoration.LineThrough) {
            onFormat(SpanKind.Strikethrough)
        }
        FormatButton("</>", R.string.format_code, fontFamily = FontFamily.Monospace) { onFormat(SpanKind.Code) }
        FormatButton("▒", R.string.format_spoiler) { onFormat(SpanKind.Spoiler) }
        val linkDescription = stringResource(R.string.format_link)
        Box(
            Modifier.weight(1f).fillMaxHeight().clip(CircleShape).clickable(role = Role.Button, onClick = onLink)
                .semantics { contentDescription = linkDescription },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_link), contentDescription = null, Modifier.size(22.dp), tint = ReachTheme.colors.label)
        }
    }
}

@Composable
private fun RowScope.FormatButton(
    label: String,
    @StringRes description: Int,
    fontWeight: FontWeight? = null,
    fontStyle: FontStyle? = null,
    decoration: TextDecoration? = null,
    fontFamily: FontFamily? = null,
    onClick: () -> Unit,
) {
    val descriptionText = stringResource(description)
    Box(
        Modifier.weight(1f).fillMaxHeight().clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = descriptionText },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontWeight = fontWeight,
            fontStyle = fontStyle,
            textDecoration = decoration,
            fontFamily = fontFamily,
            style = MaterialTheme.typography.titleMedium,
            color = ReachTheme.colors.label,
        )
    }
}

@Composable
private fun LinkDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var url by remember { mutableStateOf("") }
    val valid = url.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.format_link_title)) },
        text = {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                placeholder = { Text(stringResource(R.string.format_link_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                val trimmed = url.trim()
                onConfirm(if ("://" in trimmed || trimmed.startsWith("mailto:") || trimmed.startsWith("tel:")) trimmed else "https://$trimmed")
            }) { Text(stringResource(R.string.format_link_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Показывает оформление модели прямо в поле. Текст не меняется, поэтому смещения тождественные.
 * Если текст поля уже ушёл вперёд модели (модель ещё не обновилась), рисуем без оформления.
 */
private class RichVisualTransformation(private val rich: RichText, private val colors: RichTextColors) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val styled = if (text.text == rich.text) rich.toAnnotatedString(colors, clickableLinks = false, spoilers = Spoilers.Marked) else text
        return TransformedText(styled, OffsetMapping.Identity)
    }

    override fun equals(other: Any?): Boolean =
        other is RichVisualTransformation && other.rich == rich && other.colors == colors

    override fun hashCode(): Int = rich.hashCode() * 31 + colors.hashCode()
}

/**
 * Миниатюры брошенных картинок в начале строки ввода (#571); тап — убрать. Под картинки, которые
 * ещё копируются, держится ячейка — в последнюю приземляется летящая копия ([MediaDropFlight]).
 */
@Composable
private fun AttachedThumbs(
    images: List<ImportedImage>,
    pending: Int,
    drop: MediaDropState,
    onRemove: (ImportedImage) -> Unit,
) {
    val colors = ReachTheme.colors
    val shape = RoundedCornerShape(THUMB_CORNER)
    val removeLabel = stringResource(R.string.chat_attachment_remove)
    Row(
        Modifier.padding(start = 10.dp, bottom = (PillHeight - THUMB_HEIGHT) / 2),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        images.forEachIndexed { i, image ->
            val last = pending == 0 && i == images.lastIndex
            // Появляется с лёгкой пружиной, когда на её место приземлилась копия
            val pop = remember(image) { Animatable(if (drop.flight != null) THUMB_POP_FROM else 1f) }
            val landed = drop.flight == null
            LaunchedEffect(image, landed) { if (landed) pop.animateTo(1f, ReachMotion.fastSpatial()) }
            AsyncImage(
                model = java.io.File(image.path),
                contentDescription = removeLabel,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(THUMB_WIDTH, THUMB_HEIGHT)
                    .then(if (last) Modifier.onGloballyPositioned { drop.slot = it.boundsInRoot() } else Modifier)
                    .graphicsLayer {
                        // Пока копия летит в эту ячейку, сама миниатюра не видна
                        alpha = if (last && !landed) 0f else 1f
                        scaleX = pop.value
                        scaleY = pop.value
                    }
                    .clip(shape)
                    .clickable(role = Role.Button) { onRemove(image) },
            )
        }
        repeat(pending) { i ->
            Box(
                Modifier
                    .size(THUMB_WIDTH, THUMB_HEIGHT)
                    .then(if (i == pending - 1) Modifier.onGloballyPositioned { drop.slot = it.boundsInRoot() } else Modifier)
                    .graphicsLayer { alpha = if (drop.flight == null) 1f else 0f }
                    .clip(shape)
                    .background(colors.accent.copy(alpha = PENDING_ALPHA)),
            )
        }
    }
}

private const val RIPPLE_MS = 600
private const val RIPPLE_ALPHA = 0.3f
private val RIPPLE_START = 10.dp
private const val THUMB_POP_FROM = 0.7f
private const val PENDING_ALPHA = 0.18f
/** Пауза в наборе, после которой появляется ✦ (#582): пока печатают, иконки в поле не двигаются. */
private const val EDIT_BUTTON_DELAY_MS = 700L

/** Сколько строк поле ввода показывает без прокрутки; столько же летит при правке (#590). */
internal const val FIELD_MAX_LINES = 6
