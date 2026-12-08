package io.github.iufb.reach.gallery

import android.content.Context
import android.net.Uri
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.iufb.reach.R
import io.github.iufb.reach.chat.Message
import io.github.iufb.reach.chat.Sender
import io.github.iufb.reach.chat.SenderInfo
import io.github.iufb.reach.chat.Waveform
import io.github.iufb.reach.chat.searchHighlightColor
import io.github.iufb.reach.chat.withHighlight
import io.github.iufb.reach.chats.AudioInfo
import io.github.iufb.reach.chats.DocumentInfo
import io.github.iufb.reach.chats.MessageBody
import io.github.iufb.reach.chats.SpanKind
import io.github.iufb.reach.chats.VideoNoteInfo
import io.github.iufb.reach.chats.VoiceInfo
import io.github.iufb.reach.chats.formatDuration
import io.github.iufb.reach.files.FileState
import io.github.iufb.reach.files.TdFile
import io.github.iufb.reach.media.AudioState
import io.github.iufb.reach.ui.components.PlayPauseButton
import io.github.iufb.reach.ui.theme.ReachTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Даты в разделах профиля: «8 дек», «8 дек, 11:46», «Декабрь 2026». */
class GalleryDates(private val locale: Locale) {
    private val short = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale)
    private val withTime = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMMHHmm"), locale)
    private val month = SimpleDateFormat("LLLL yyyy", locale)

    fun short(date: Int): String = short.format(Date(date * 1000L))
    fun withTime(date: Int): String = withTime.format(Date(date * 1000L))
    fun month(date: Int): String = month.format(Date(date * 1000L)).replaceFirstChar { it.titlecase(locale) }
}

@Composable
fun rememberGalleryDates(): GalleryDates {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) { GalleryDates(locale) }
}

/** Ключ месяца сообщения — для заголовков «Ноябрь 2026». */
internal fun monthKey(date: Int): Int {
    val calendar = Calendar.getInstance().apply { timeInMillis = date * 1000L }
    return calendar.get(Calendar.YEAR) * 12 + calendar.get(Calendar.MONTH)
}

/** Заголовок месяца над плитками или карточкой строк. */
@Composable
internal fun MonthHeader(label: String, modifier: Modifier = Modifier) {
    Text(
        label,
        modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = ReachTheme.colors.secondaryLabel,
    )
}

/** Кто прислал: «Вы» для своих, иначе имя отправителя. */
@Composable
internal fun senderLabel(message: Message, senders: Map<Sender, SenderInfo>): String =
    if (message.isOutgoing) stringResource(R.string.gallery_you) else senders[message.sender]?.name.orEmpty()

/** Текст с подсветкой совпадений поиска, если ищем. */
@Composable
private fun highlighted(text: String, query: String?): AnnotatedString {
    val plain = AnnotatedString(text)
    if (query.isNullOrBlank()) return plain
    return plain.withHighlight(query.trim(), searchHighlightColor())
}

/** Строка файла: плашка цвета типа с расширением, имя, «размер · дата · кто», справа — состояние скачивания. */
@Composable
internal fun FileRow(document: DocumentInfo, state: FileState?, date: String, sender: String, highlight: String?, modifier: Modifier = Modifier) {
    val colors = ReachTheme.colors
    val context = LocalContext.current
    val downloaded = state?.isDownloaded ?: document.downloaded
    val downloading = state != null && !state.isDownloaded
    val name = document.fileName.ifBlank { stringResource(R.string.content_document) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val ext = fileExtension(document)
        Box(
            Modifier.size(ROW_ICON).clip(RoundedCornerShape(10.dp)).background(fileColor(ext)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Text(
                ext.ifBlank { "FILE" },
                modifier = Modifier.padding(bottom = 6.dp),
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(highlighted(name, highlight), style = MaterialTheme.typography.bodyLarge, color = colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val total = state?.size?.takeIf { it > 0 } ?: document.size
            val size = if (downloading && state != null) {
                stringResource(R.string.document_progress, fileSize(context, state.downloadedSize), fileSize(context, total))
            } else {
                fileSize(context, total)
            }
            Text(
                listOf(size, date, sender).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when {
            downloading && state != null -> DownloadRing(
                if (state.size > 0) state.downloadedSize.toFloat() / state.size else 0f,
                stringResource(R.string.document_cancel),
            )
            !downloaded -> Icon(
                painterResource(R.drawable.ic_download),
                contentDescription = stringResource(R.string.document_download),
                modifier = Modifier.size(28.dp).border(1.5.dp, colors.accent, CircleShape).padding(4.dp),
                tint = colors.accent,
            )
        }
    }
}

/** Кольцо прогресса скачивания с квадратиком «отменить» внутри. */
@Composable
private fun DownloadRing(progress: Float, description: String) {
    val colors = ReachTheme.colors
    Box(Modifier.size(28.dp).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 2.5.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(colors.fill, 0f, 360f, useCenter = false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke))
            drawArc(
                colors.accent, -90f, 360f * progress.coerceIn(0.02f, 1f), useCenter = false,
                topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
            )
            val square = 8.dp.toPx()
            drawRoundRect(
                colors.accent,
                topLeft = Offset((size.width - square) / 2, (size.height - square) / 2),
                size = Size(square, square),
                cornerRadius = CornerRadius(1.5.dp.toPx()),
            )
        }
    }
}

/** Ссылка из сообщения: адрес и то, что знаем о странице. */
internal class LinkEntry(val url: String, val title: String, val description: String, val domain: String, val photo: TdFile?)

/** Все ссылки сообщения — каждая своей строкой (#597); карточка превью — у той, на которую она. */
internal fun Message.linkEntries(): List<LinkEntry> {
    val text = plainText()
    val spanUrls = (content as? MessageBody.Text)?.text?.spans.orEmpty().mapNotNull { (it.kind as? SpanKind.Link)?.url }
    val preview = (content as? MessageBody.Text)?.preview
    val urls = (listOfNotNull(preview?.url) + spanUrls + URL.findAll(text).map { it.value }.toList())
        .map { if (it.startsWith("http", ignoreCase = true)) it else "https://$it" }
        .distinctBy { it.trimEnd('/').lowercase() }
    return urls.map { url ->
        val domain = domainOf(url)
        val card = preview?.takeIf { domainOf(it.url) == domain }
        LinkEntry(
            url = url,
            title = card?.title?.ifBlank { null } ?: card?.siteName?.ifBlank { null } ?: url.substringAfter("://").trimEnd('/'),
            description = card?.description?.text.orEmpty(),
            domain = domain,
            photo = card?.photo,
        )
    }
}

private fun domainOf(url: String): String =
    runCatching { Uri.parse(url).host }.getOrNull()?.removePrefix("www.")?.lowercase().orEmpty().ifBlank { url }

/** Строка ссылки: картинка превью или буква домена на цветной плашке, заголовок, описание, «домен · дата». */
@Composable
internal fun LinkRow(entry: LinkEntry, date: String, highlight: String?, modifier: Modifier = Modifier) {
    val colors = ReachTheme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(ROW_ICON).clip(RoundedCornerShape(10.dp)).background(letterColor(entry.domain)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                entry.domain.firstOrNull()?.uppercase() ?: "#",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            if (entry.photo != null) {
                AsyncImage(entry.photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(highlighted(entry.title, highlight), style = MaterialTheme.typography.bodyLarge, color = colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (entry.description.isNotBlank()) {
                Text(entry.description, style = MaterialTheme.typography.bodySmall, color = colors.label.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row {
                Text(highlighted(entry.domain, highlight), style = MaterialTheme.typography.bodySmall, color = colors.accent, maxLines = 1)
                Text(" · $date", style = MaterialTheme.typography.bodySmall, color = colors.secondaryLabel, maxLines = 1)
            }
        }
    }
}

/** Голосовое: ▶, кто прислал, волна во всю ширину с прогрессом, дата; справа длительность. */
@Composable
internal fun VoiceRow(voice: VoiceInfo, playback: AudioState?, sender: String, date: String, onToggle: () -> Unit, onSeek: (Float) -> Unit, modifier: Modifier = Modifier) {
    val colors = ReachTheme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PlayPauseButton(playback?.isPlaying == true, onToggle, size = ROW_ICON, iconSize = 22.dp, containerColor = colors.accent, iconColor = colors.onAccent)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sender, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val seconds = playback?.let { it.positionMs / 1000 } ?: voice.duration.toLong()
                Text(formatDuration(seconds), style = MaterialTheme.typography.bodySmall, color = colors.secondaryLabel)
            }
            Waveform(
                levels = voice.waveform,
                progress = playback?.progress ?: 0f,
                onSeek = if (playback != null) onSeek else null,
                modifier = Modifier.fillMaxWidth().height(20.dp),
                played = colors.accent,
                rest = colors.tertiaryLabel,
            )
            Text(date, style = MaterialTheme.typography.bodySmall, color = colors.secondaryLabel, maxLines = 1)
        }
    }
}

/** Кружок: круглое превью с ▶, кто прислал, «Кружок · дата»; тап открывает его в чате. */
@Composable
internal fun VideoNoteRow(note: VideoNoteInfo, sender: String, date: String, modifier: Modifier = Modifier) {
    val colors = ReachTheme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(ROW_ICON).clip(CircleShape).background(colors.fill), contentAlignment = Alignment.Center) {
            AsyncImage(note.poster.preview ?: note.poster.minithumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
            Icon(painterResource(R.drawable.ic_play), contentDescription = null, Modifier.size(20.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f)) {
            Text(sender, style = MaterialTheme.typography.bodyLarge, color = colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${stringResource(R.string.gallery_video_note)} · $date",
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryLabel,
                maxLines = 1,
            )
        }
        Text(formatDuration(note.duration.toLong()), style = MaterialTheme.typography.bodySmall, color = colors.secondaryLabel)
    }
}

/** Трек: обложка с ▶ (нет обложки — цветная плашка), название, «исполнитель · дата», длительность и прогресс. */
@Composable
internal fun MusicRow(audio: AudioInfo, playback: AudioState?, date: String, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val colors = ReachTheme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier
                .size(ROW_ICON)
                .clip(RoundedCornerShape(8.dp))
                .background(Brush.linearGradient(listOf(letterColor(audio.displayTitle), colors.accent))),
            contentAlignment = Alignment.Center,
        ) {
            audio.cover?.let { AsyncImage(it.preview ?: it.minithumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
            PlayPauseButton(playback?.isPlaying == true, onToggle, size = ROW_ICON, iconSize = 22.dp, containerColor = Color.Transparent, iconColor = Color.White)
        }
        Column(Modifier.weight(1f)) {
            Text(audio.displayTitle, style = MaterialTheme.typography.bodyLarge, color = colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(audio.performer, date).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (playback != null) {
                Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(3.dp).clip(CircleShape).background(colors.fill)) {
                    Box(Modifier.fillMaxWidth(playback.progress).height(3.dp).background(colors.accent))
                }
            }
        }
        val seconds = playback?.let { it.positionMs / 1000 } ?: audio.duration.toLong()
        Text(formatDuration(seconds), style = MaterialTheme.typography.bodySmall, color = colors.secondaryLabel)
    }
}

/** Расширение файла для плашки: из имени, иначе из MIME; не длиннее четырёх букв. */
internal fun fileExtension(document: DocumentInfo): String {
    val fromName = document.fileName.substringAfterLast('.', "").takeIf { it.isNotBlank() && it.length <= 5 && '/' !in it }
    val fromMime = document.mimeType.substringAfter('/', "").substringAfterLast('.').substringAfterLast('-')
    return (fromName ?: fromMime).take(4).uppercase()
}

/** Цвет плашки по типу файла. */
internal fun fileColor(ext: String): Color = when (ext.lowercase()) {
    "pdf" -> Color(0xFFE5484D)
    "zip", "rar", "7z", "tar", "gz", "xz" -> Color(0xFFF2994A)
    "doc", "docx", "odt", "rtf", "pages" -> Color(0xFF2B7CD3)
    "xls", "xlsx", "csv", "ods", "numb" -> Color(0xFF34A853)
    "ppt", "pptx", "odp", "key" -> Color(0xFFE8710A)
    "apk", "xapk" -> Color(0xFF3DDC84)
    "mp3", "ogg", "oga", "wav", "flac", "m4a", "opus" -> Color(0xFF21A0A0)
    "mp4", "mov", "mkv", "avi", "webm" -> Color(0xFF5E5CE6)
    "jpg", "jpeg", "png", "gif", "webp", "heic", "svg" -> Color(0xFF0A84FF)
    "ttf", "otf", "woff", "woff2" -> Color(0xFF8E5CF7)
    else -> Color(0xFF8E8E93)
}

/** Стабильный цвет плашки по строке (домен, название трека). */
internal fun letterColor(seed: String): Color = LETTER_COLORS[abs(seed.lowercase().hashCode()) % LETTER_COLORS.size]

private val LETTER_COLORS = listOf(
    Color(0xFF2AABEE), Color(0xFF34C759), Color(0xFFFF9500), Color(0xFFFF3B30),
    Color(0xFF5E5CE6), Color(0xFFAF52DE), Color(0xFF00B4C5), Color(0xFFFF2D55),
)

private fun fileSize(context: Context, bytes: Long): String =
    if (bytes > 0) Formatter.formatShortFileSize(context, bytes) else ""

private val URL = Regex("""(?i)\b((https?://|www\.|t\.me/)[^\s]+)""")
internal val ROW_ICON = 44.dp
