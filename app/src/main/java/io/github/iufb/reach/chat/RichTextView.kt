package io.github.iufb.reach.chat

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.ui.components.rememberAnimationsEnabled
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import io.github.iufb.reach.media.CustomEmojiView
import io.github.iufb.reach.chats.RichText
import io.github.iufb.reach.chats.SpanKind
import io.github.iufb.reach.chats.withoutRedundantVs16
import io.github.iufb.reach.ui.theme.LocalMonospace
import io.github.iufb.reach.ui.theme.ReachTheme

/** Текст сообщения с форматированием; ссылки открываются по тапу (LocalUriHandler). */
@Composable
internal fun RichTextView(
    text: RichText,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    /** Раскладка текста — по ней пузырь ставит время (#591). */
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    /** Сторона кастомного эмодзи в em шрифта. */
    customEmojiEm: Float = CUSTOM_EMOJI_EM,
) {
    val colors = richTextColors()
    val mentions = LocalMentionHandler.current
    // Тап по любому спойлеру раскрывает все спойлеры текста: волной от пальца (#526)
    val hasSpoilers = remember(text) { text.spans.any { it.kind == SpanKind.Spoiler } }
    var revealed by remember(text) { mutableStateOf(false) }
    val reveal = remember(text) { Animatable(0f) }
    var tapAt by remember(text) { mutableStateOf<Offset?>(null) }
    val animate = rememberAnimationsEnabled()
    val scope = rememberCoroutineScope()
    val hide = hasSpoilers && !revealed
    val spoilers = if (hide) {
        Spoilers.Hidden(onReveal = {
            revealed = true
            if (animate) scope.launch { reveal.animateTo(1f, tween(REVEAL_MS, easing = FastOutSlowInEasing)) }
            else scope.launch { reveal.snapTo(1f) }
        })
    } else {
        Spoilers.Plain
    }
    // Пыль видна, пока текст скрыт и пока идёт волна раскрытия
    val dust = hasSpoilers && (!revealed || reveal.value < 1f)
    // Поиск по чату (#589): вхождения запроса — жёлтой подложкой, как в Telegram iOS
    val highlight = LocalSearchHighlight.current
    val highlightColor = if (ReachTheme.colors.isDark) SEARCH_HIGHLIGHT_DARK else SEARCH_HIGHLIGHT
    val annotated = remember(text, colors, mentions, hide, highlight, highlightColor) {
        val base = text.toAnnotatedString(colors, mentions = mentions, spoilers = spoilers, inlineEmoji = true)
        if (highlight == null) base else base.withHighlight(highlight, highlightColor)
    }
    val inlineContent = remember(text, customEmojiEm) { customEmojiContent(text, customEmojiEm) }
    val uriHandler = LocalUriHandler.current
    val safeHandler = remember(uriHandler) { SafeUriHandler(uriHandler) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    CompositionLocalProvider(LocalUriHandler provides safeHandler) {
        Text(
            annotated,
            modifier = modifier.then(
                if (dust) Modifier.spoilerDust(text, layout, revealing = revealed, reveal = reveal, tapAt = { tapAt }, onTap = { tapAt = it }) else Modifier,
            ),
            style = style,
            inlineContent = inlineContent,
            onTextLayout = {
                layout = it
                onTextLayout?.invoke(it)
            },
        )
    }
}

/** [text] с подложкой [color] под каждым вхождением [query] без учёта регистра. */
internal fun AnnotatedString.withHighlight(query: String, color: Color): AnnotatedString {
    if (query.isEmpty()) return this
    val builder = AnnotatedString.Builder(this)
    var from = 0
    while (true) {
        val at = text.indexOf(query, from, ignoreCase = true)
        if (at < 0) break
        builder.addStyle(SpanStyle(background = color), at, at + query.length)
        from = at + query.length
    }
    return builder.toAnnotatedString()
}

/** Цвет подсветки совпадений поиска (#589) — и в профиле (#597). */
@Composable
internal fun searchHighlightColor(): Color = if (ReachTheme.colors.isDark) SEARCH_HIGHLIGHT_DARK else SEARCH_HIGHLIGHT

private val SEARCH_HIGHLIGHT = Color(0xFFFFE066)
private val SEARCH_HIGHLIGHT_DARK = Color(0x99B8860B)

/** Вставки для кастомных эмодзи текста: квадрат чуть больше строки, по центру строки. */
private fun customEmojiContent(text: RichText, em: Float): Map<String, InlineTextContent> =
    text.spans.mapNotNull { (it.kind as? SpanKind.CustomEmoji)?.id }.distinct().associate { id ->
        customEmojiKey(id) to InlineTextContent(
            Placeholder(em.em, em.em, PlaceholderVerticalAlign.TextCenter),
        ) { fallback -> CustomEmojiView(id, fallback, Modifier.fillMaxSize()) }
    }

private fun customEmojiKey(id: Long) = "custom_emoji:$id"

private const val CUSTOM_EMOJI_EM = 1.2f

/**
 * Кастомный эмодзи в крупном эмодзи-сообщении: размер глифа Noto (≈1.07 em на устройстве), чтобы
 * обычные и кастомные эмодзи одного количества были одного размера (#294).
 */
internal const val BIG_CUSTOM_EMOJI_EM = 1.07f

/**
 * Пыль поверх скрытых участков; текст под ними прозрачный (см. [Spoilers.Hidden]). Участки строк
 * считаются один раз на раскладку, за кадр — только частицы ([SpoilerDust]).
 *
 * [revealing] — идёт раскрытие: текст уже видимый, а невидимым его держит обрезка — всё, что за
 * фронтом волны (круг от точки тапа [tapAt], радиус по [reveal]), рисуется, остальное нет.
 */
@Composable
private fun Modifier.spoilerDust(
    text: RichText,
    layout: TextLayoutResult?,
    revealing: Boolean,
    reveal: Animatable<Float, *>,
    tapAt: () -> Offset?,
    onTap: (Offset) -> Unit,
): Modifier {
    val time = rememberSpoilerTime()
    val color = MaterialTheme.colorScheme.onSurface
    val density = LocalDensity.current
    val dust = remember(text, layout, density) {
        val l = layout ?: return@remember null
        SpoilerDust(spoilerRects(text, l), density, salt = text.hashCode())
    } ?: return this
    val band = with(density) { REVEAL_BAND.toPx() }
    return pointerInput(text) {
        // Только запоминаем, где коснулись: тап обрабатывает ссылка спойлера
        awaitEachGesture {
            onTap(awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position)
        }
    }.drawWithContent {
        if (!revealing) {
            drawContent()
            dust.draw(this, time.value, color)
            return@drawWithContent
        }
        val origin = tapAt() ?: Offset(size.width / 2, size.height / 2)
        val far = dust.rects.maxOfOrNull { r ->
            maxOf((r.topLeft - origin).getDistance(), (r.bottomRight - origin).getDistance(),
                (r.topRight - origin).getDistance(), (r.bottomLeft - origin).getDistance())
        } ?: 0f
        val radius = reveal.value * (far + band)
        // Скрытым остаётся то, что в участках спойлеров и ещё не за фронтом
        val hidden = Path().apply {
            op(
                Path().apply { dust.rects.forEach { addRect(it) } },
                Path().apply { addOval(Rect(origin, radius)) },
                PathOperation.Difference,
            )
        }
        clipPath(hidden, ClipOp.Difference) { this@drawWithContent.drawContent() }
        dust.draw(this, time.value, color, Reveal(origin, radius, band))
    }
}

/** Прямоугольники строк под спойлерами: участок на нескольких строках — по прямоугольнику на строку. */
private fun spoilerRects(text: RichText, layout: TextLayoutResult): List<Rect> {
    val length = layout.layoutInput.text.length
    val rects = ArrayList<Rect>()
    for (span in text.spans) {
        if (span.kind != SpanKind.Spoiler) continue
        val end = span.end.coerceAtMost(length)
        val start = span.start.coerceAtMost(end)
        if (start >= end) continue
        for (line in layout.getLineForOffset(start)..layout.getLineForOffset(end - 1)) {
            val from = maxOf(start, layout.getLineStart(line))
            val to = minOf(end, layout.getLineEnd(line, visibleEnd = true))
            if (from >= to) continue
            val first = layout.getBoundingBox(from)
            val last = layout.getBoundingBox(to - 1)
            rects += Rect(
                left = minOf(first.left, last.left),
                top = layout.getLineTop(line),
                right = maxOf(first.right, last.right),
                bottom = layout.getLineBottom(line),
            )
        }
    }
    return rects
}

private const val REVEAL_MS = 650
/** Ширина полосы за фронтом волны, на которой пыль догорает. */
private val REVEAL_BAND = 24.dp

/** Как рисовать спойлеры. */
internal sealed interface Spoilers {
    /** Обычным текстом: раскрытые в сообщении. */
    data object Plain : Spoilers

    /** Подсветкой фона: поле ввода, где автор видит, что спрятал. */
    data object Marked : Spoilers

    /** Скрыты: прозрачный текст, по тапу — [onReveal]. */
    class Hidden(val onReveal: () -> Unit) : Spoilers
}

/** Что делать по тапу на упоминание; задаёт экран чата. */
internal interface MentionHandler {
    fun openUsername(username: String)
    fun openUser(userId: Long)
    /** Тап по хэштегу: поиск по нему (#221). */
    fun openHashtag(tag: String) {}
}

/** `null` — упоминания только выделены цветом. */
internal val LocalMentionHandler = staticCompositionLocalOf<MentionHandler?> { null }

/** Ссылка, которую нечем открыть (кривой адрес, нет приложения), не должна ронять экран. */
private class SafeUriHandler(private val delegate: UriHandler) : UriHandler {
    override fun openUri(uri: String) {
        runCatching { delegate.openUri(uri) }.onFailure { Log.w("RichTextView", "can't open link", it) }
    }
}

/** [code] — шрифт кода: моноширинный, со своим emoji-шрифтом в fallback, если он выбран. */
internal data class RichTextColors(
    val link: Color,
    val codeBackground: Color,
    val quote: Color,
    val spoiler: Color,
    val code: FontFamily = FontFamily.Monospace,
)

@Composable
internal fun richTextColors() = RichTextColors(
    link = MaterialTheme.colorScheme.primary,
    codeBackground = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
    quote = MaterialTheme.colorScheme.primary,
    spoiler = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
    code = LocalMonospace.current,
)

/**
 * Entities → AnnotatedString. Блоки (код, цитата) оформляются абзацем; абзацы в Compose
 * не могут пересекаться частично, поэтому блок, задевающий уже оформленный, остаётся без абзаца.
 */
internal fun RichText.toAnnotatedString(
    colors: RichTextColors,
    clickableLinks: Boolean = true,
    mentions: MentionHandler? = null,
    spoilers: Spoilers = Spoilers.Plain,
    inlineEmoji: Boolean = false,
): AnnotatedString = buildAnnotatedString {
    val hidden = if (spoilers is Spoilers.Hidden) spans.filter { it.kind == SpanKind.Spoiler } else emptyList()
    // Ссылка внутри скрытого не должна открываться случайным тапом
    fun isHidden(start: Int, end: Int) = hidden.any { it.start < end && start < it.end }
    // Эмодзи — выбранным шрифтом, без лишних VS16 от iOS; длина та же, смещения участков не сдвигаются
    val text = text.withoutRedundantVs16()
    // Кастомные эмодзи — вставки поверх своего запасного символа: длина текста и смещения те же
    var pos = 0
    if (inlineEmoji) {
        for (span in spans.sortedBy { it.start }) {
            val kind = span.kind as? SpanKind.CustomEmoji ?: continue
            if (span.start < pos || isHidden(span.start, span.end)) continue
            append(text, pos, span.start)
            appendInlineContent(customEmojiKey(kind.id), text.substring(span.start, span.end))
            pos = span.end
        }
    }
    append(text, pos, text.length)
    val paragraphs = mutableListOf<IntRange>()
    fun paragraph(start: Int, end: Int, style: ParagraphStyle) {
        val range = start until end
        val overlaps = paragraphs.any { it.first < end && start <= it.last }
        if (overlaps) return
        paragraphs += range
        addStyle(style, start, end)
    }
    for (span in spans) {
        val (start, end) = span.start to span.end
        when (val kind = span.kind) {
            SpanKind.Bold -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, end)
            SpanKind.Italic -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, end)
            SpanKind.Underline -> addStyle(SpanStyle(textDecoration = TextDecoration.Underline), start, end)
            SpanKind.Strikethrough -> addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), start, end)
            SpanKind.Spoiler -> when (spoilers) {
                Spoilers.Plain -> Unit
                Spoilers.Marked -> addStyle(SpanStyle(background = colors.spoiler), start, end)
                // Стиль добавляется последним (ниже), чтобы прозрачность перекрыла цвета ссылок и цитат
                is Spoilers.Hidden -> Unit
            }
            SpanKind.Code -> addStyle(SpanStyle(fontFamily = colors.code, background = colors.codeBackground), start, end)
            is SpanKind.Pre -> {
                addStyle(SpanStyle(fontFamily = colors.code, background = colors.codeBackground), start, end)
                paragraph(start, end, ParagraphStyle())
            }
            SpanKind.Quote -> {
                addStyle(SpanStyle(fontStyle = FontStyle.Italic, color = colors.quote), start, end)
                paragraph(start, end, ParagraphStyle(textIndent = TextIndent(firstLine = QUOTE_INDENT, restLine = QUOTE_INDENT)))
            }
            is SpanKind.Link -> {
                val style = SpanStyle(color = colors.link, textDecoration = TextDecoration.Underline)
                // В поле ввода ссылка только выглядит ссылкой: тап ставит курсор, а не открывает её
                if (clickableLinks && !isHidden(start, end)) {
                    addLink(LinkAnnotation.Url(kind.url, TextLinkStyles(style)), start, end)
                } else {
                    addStyle(style, start, end)
                }
            }
            is SpanKind.Mention, is SpanKind.MentionUser -> {
                val style = SpanStyle(color = colors.link)
                val open: (() -> Unit)? = mentions?.let { handler ->
                    when (kind) {
                        is SpanKind.Mention -> ({ handler.openUsername(kind.username) })
                        is SpanKind.MentionUser -> ({ handler.openUser(kind.userId) })
                        else -> null
                    }
                }
                if (clickableLinks && open != null && !isHidden(start, end)) {
                    addLink(LinkAnnotation.Clickable("mention", TextLinkStyles(style)) { open() }, start, end)
                } else {
                    addStyle(style, start, end)
                }
            }
            // По тапу пока ничего: поиск по хэштегу — вместе с поиском (v0.3)
            is SpanKind.Hashtag -> {
                val style = SpanStyle(color = colors.link)
                val handler = mentions
                if (clickableLinks && handler != null && !isHidden(start, end)) {
                    addLink(LinkAnnotation.Clickable("hashtag", TextLinkStyles(style)) { handler.openHashtag(kind.tag) }, start, end)
                } else {
                    addStyle(style, start, end)
                }
            }
            is SpanKind.CustomEmoji -> Unit
        }
    }
    if (spoilers is Spoilers.Hidden) {
        // Только пыль, без подложки — как в Telegram iOS (#526)
        val invisible = SpanStyle(color = Color.Transparent)
        for (span in hidden) {
            addLink(
                LinkAnnotation.Clickable(SPOILER_TAG, TextLinkStyles(invisible)) { spoilers.onReveal() },
                span.start,
                span.end,
            )
        }
    }
}

private const val SPOILER_TAG = "spoiler"

private val QUOTE_INDENT = 12.sp
