package io.github.iufb.reach.gallery

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import io.github.iufb.reach.R
import io.github.iufb.reach.chat.Message
import io.github.iufb.reach.chat.Sender
import io.github.iufb.reach.chat.SenderInfo
import io.github.iufb.reach.chat.ViewerItem
import io.github.iufb.reach.chat.mediaThumb
import io.github.iufb.reach.chat.messageMediaKey
import io.github.iufb.reach.chat.transitionKey
import io.github.iufb.reach.chats.DocumentInfo
import io.github.iufb.reach.chats.MessageBody
import io.github.iufb.reach.chats.PhotoInfo
import io.github.iufb.reach.chats.bodySummary
import io.github.iufb.reach.chats.formatDuration
import io.github.iufb.reach.files.FileState
import io.github.iufb.reach.media.AudioState
import io.github.iufb.reach.ui.components.DelayedSkeleton
import io.github.iufb.reach.ui.components.GroupedCorner
import io.github.iufb.reach.ui.components.RoundCheck
import io.github.iufb.reach.ui.components.SkeletonBox
import io.github.iufb.reach.ui.components.skeletonFraction
import io.github.iufb.reach.ui.theme.ReachTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/** Что делать с элементом раздела: открыть медиа, файл, ссылку, голосовое, показать в чате, меню. */
class GalleryActions(
    val onOpenMedia: (items: List<ViewerItem>, index: Int) -> Unit,
    val onDocumentClick: (DocumentInfo) -> Unit,
    val onAudioToggle: (Message) -> Unit,
    val onAudioSeek: (Float) -> Unit,
    val onOpenLink: (String) -> Unit,
    val onShowInChat: (Message) -> Unit,
    val onLongPress: (Message) -> Unit,
)

/** Выбор нескольких элементов (#597): тап переключает отметку. */
class GallerySelection(val ids: Set<Long>, val onToggle: (Message) -> Unit)

/** Что нужно строкам: кто прислал, скачивание, плеер, даты, подсветка поиска. */
class GalleryRowData(
    val senders: Map<Sender, SenderInfo>,
    val downloads: Map<Int, FileState>,
    val audio: AudioState,
    val dates: GalleryDates,
    /** Запрос поиска — подсветить совпадения; `null` — не ищем. */
    val highlight: String?,
)

/**
 * Содержимое раздела в сетке профиля. По месяцам: заголовок «Ноябрь 2026», под ним плитки медиа
 * (квадраты, щель 2dp) или карточка строк — файлы, ссылки (каждая ссылка своей строкой),
 * голосовые и кружки, музыка. [emptyText] — что показать, если раздел пуст (поиск без результатов).
 */
fun LazyGridScope.galleryItems(
    tab: GalleryTab,
    page: TabPage,
    data: GalleryRowData,
    selection: GallerySelection?,
    actions: GalleryActions,
    emptyText: String? = null,
) {
    val groups = page.messages.groupConsecutive()
    if (tab.isGrid) {
        val media = page.messages.mapNotNull { m -> m.viewerItem()?.let { m to it } }
        val viewerItems = media.map { it.second }
        val indexOf = media.withIndex().associate { it.value.first.id to it.index }
        groups.forEach { group ->
            monthHeader(tab, group, data)
            items(group.filter { it.id in indexOf }, key = { "media:${it.id}" }, contentType = { "media" }) { message ->
                val index = indexOf.getValue(message.id)
                MediaTile(
                    viewerItems[index],
                    selected = selection?.let { message.id in it.ids },
                    onClick = { if (selection != null) selection.onToggle(message) else actions.onOpenMedia(viewerItems, index) },
                    onLongClick = { if (selection != null) selection.onToggle(message) else actions.onLongPress(message) },
                )
            }
        }
    } else {
        groups.forEach { group ->
            monthHeader(tab, group, data)
            val rows = group.flatMap { message ->
                val links = if (tab == GalleryTab.Links) message.linkEntries() else emptyList()
                if (links.isEmpty()) listOf(RowItem(message, null, 0)) else links.mapIndexed { i, link -> RowItem(message, link, i) }
            }
            itemsIndexed(
                rows,
                key = { _, row -> "row:${row.message.id}:${row.sub}" },
                span = { _, _ -> GridItemSpan(maxLineSpan) },
                contentType = { _, _ -> "row" },
            ) { index, row ->
                val message = row.message
                RowCard(
                    first = index == 0,
                    last = index == rows.lastIndex,
                    selected = selection?.let { message.id in it.ids },
                    onClick = {
                        if (selection != null) selection.onToggle(message) else row.onClick(actions)
                    },
                    onLongClick = { if (selection != null) selection.onToggle(message) else actions.onLongPress(message) },
                ) { modifier ->
                    RowContent(row, data, actions, modifier)
                }
            }
        }
    }
    if (page.loading) {
        val empty = page.messages.isEmpty()
        if (tab.isGrid) {
            // Плитки той же сетки: пустой раздел — несколько рядов, подгрузка — один ряд
            items(if (empty) SKELETON_MEDIA_EMPTY else SKELETON_MEDIA_MORE, key = { "loading:$it" }, contentType = { "skeletonMedia" }) {
                DelayedSkeleton { SkeletonBox(Modifier.padding(bottom = MEDIA_GAP).fillMaxWidth().aspectRatio(1f), RectangleShape) }
            }
        } else {
            val count = if (empty) SKELETON_ROWS_EMPTY else SKELETON_ROWS_MORE
            items(count, key = { "loading:$it" }, span = { GridItemSpan(maxLineSpan) }, contentType = { "skeletonRow" }) { index ->
                DelayedSkeleton { SkeletonMessageRow(index, first = empty && index == 0, last = index == count - 1) }
            }
        }
    } else if (page.messages.isEmpty() && emptyText != null) {
        item(key = "empty", span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
            Text(
                emptyText,
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 16.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = ReachTheme.colors.secondaryLabel,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Сообщения подряд одного месяца. */
private fun List<Message>.groupConsecutive(): List<List<Message>> {
    val groups = mutableListOf<MutableList<Message>>()
    var key = Int.MIN_VALUE
    forEach { message ->
        val month = monthKey(message.date)
        if (month != key || groups.isEmpty()) {
            groups += mutableListOf(message)
            key = month
        } else {
            groups.last() += message
        }
    }
    return groups
}

private fun LazyGridScope.monthHeader(tab: GalleryTab, group: List<Message>, data: GalleryRowData) {
    val first = group.first()
    item(key = "month:$tab:${monthKey(first.date)}:${first.id}", span = { GridItemSpan(maxLineSpan) }, contentType = "month") {
        MonthHeader(data.dates.month(first.date))
    }
}

/** Строка карточки: сообщение и, в разделе ссылок, одна из его ссылок. */
private class RowItem(val message: Message, val link: LinkEntry?, val sub: Int) {
    fun onClick(actions: GalleryActions) {
        when (val body = message.content) {
            is MessageBody.Document -> actions.onDocumentClick(body.document)
            is MessageBody.Voice, is MessageBody.Audio -> actions.onAudioToggle(message)
            else -> if (link != null) actions.onOpenLink(link.url) else actions.onShowInChat(message)
        }
    }
}

@Composable
private fun RowContent(row: RowItem, data: GalleryRowData, actions: GalleryActions, modifier: Modifier) {
    val message = row.message
    val sender = senderLabel(message, data.senders)
    val playback = data.audio.takeIf { it.track?.messageId == message.id }
    when (val body = message.content) {
        is MessageBody.Document -> FileRow(
            body.document,
            data.downloads[body.document.file.id],
            data.dates.short(message.date),
            sender,
            data.highlight,
            modifier,
        )
        is MessageBody.Voice -> VoiceRow(
            body.voice,
            playback,
            sender,
            data.dates.withTime(message.date),
            onToggle = { actions.onAudioToggle(message) },
            onSeek = actions.onAudioSeek,
            modifier = modifier,
        )
        is MessageBody.VideoNote -> VideoNoteRow(body.note, sender, data.dates.withTime(message.date), modifier)
        is MessageBody.Audio -> MusicRow(body.audio, playback, data.dates.short(message.date), onToggle = { actions.onAudioToggle(message) }, modifier = modifier)
        else -> if (row.link != null) {
            LinkRow(row.link, data.dates.short(message.date), data.highlight, modifier)
        } else {
            Text(bodySummary(body), modifier, color = ReachTheme.colors.label, maxLines = 2)
        }
    }
}

/** Строка в карточке месяца; первая и последняя скругляют карточку, между строками — тонкий разделитель. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowCard(
    first: Boolean,
    last: Boolean,
    selected: Boolean?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    val colors = ReachTheme.colors
    val shape = RoundedCornerShape(
        topStart = if (first) GroupedCorner else 0.dp,
        topEnd = if (first) GroupedCorner else 0.dp,
        bottomStart = if (last) GroupedCorner else 0.dp,
        bottomEnd = if (last) GroupedCorner else 0.dp,
    )
    Box(
        Modifier
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(if (selected == true) colors.cellSelected else colors.cell)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected != null) {
                RoundCheck(selected)
                Spacer(Modifier.width(12.dp))
            }
            content(Modifier.weight(1f))
        }
        if (!last) {
            HorizontalDivider(
                Modifier.align(Alignment.BottomStart).padding(start = ROW_DIVIDER_INSET + if (selected != null) 36.dp else 0.dp),
                thickness = 0.5.dp,
                color = colors.separator,
            )
        }
    }
}

/** Плитка медиа: квадратный кроп; пока превью грузится — скелетон или размытая миниатюра. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaTile(item: ViewerItem, selected: Boolean?, onClick: () -> Unit, onLongClick: () -> Unit) {
    val poster: PhotoInfo = when (item) {
        is ViewerItem.Photo -> item.photo
        is ViewerItem.Video -> item.video.poster
        is ViewerItem.Animation -> item.animation.poster
    }
    Box(Modifier.padding(bottom = MEDIA_GAP)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .mediaThumb(item.transitionKey)
                .background(ReachTheme.colors.fill)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        ) {
            val painter = rememberAsyncImagePainter(poster.preview)
            val state by painter.state.collectAsState()
            if (state !is AsyncImagePainter.State.Success) {
                when {
                    poster.minithumbnail != null -> AsyncImage(poster.minithumbnail, null, Modifier.fillMaxSize().blur(8.dp), contentScale = ContentScale.Crop)
                    poster.preview != null -> SkeletonBox(Modifier.fillMaxSize(), RectangleShape)
                    else -> Icon(
                        painterResource(R.drawable.ic_photo),
                        contentDescription = null,
                        modifier = Modifier.align(Alignment.Center).size(28.dp),
                        tint = ReachTheme.colors.tertiaryLabel,
                    )
                }
            }
            Image(painter, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            when (item) {
                is ViewerItem.Video -> TileLabel(formatDuration(item.video.duration.toLong()), Modifier.align(Alignment.BottomEnd))
                is ViewerItem.Animation -> TileLabel(stringResource(R.string.gallery_gif_badge), Modifier.align(Alignment.BottomStart))
                is ViewerItem.Photo -> Unit
            }
            if (selected != null) {
                if (selected) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.3f)))
                RoundCheck(selected, Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
        }
    }
}

@Composable
private fun TileLabel(text: String, modifier: Modifier) {
    Text(
        text,
        modifier = modifier
            .padding(5.dp)
            .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp),
        color = Color.White,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
    )
}

/** Скелетон строки: та же карточка, плашка и две полоски. */
@Composable
internal fun SkeletonMessageRow(index: Int, first: Boolean, last: Boolean) {
    val shape = RoundedCornerShape(
        topStart = if (first) GroupedCorner else 0.dp,
        topEnd = if (first) GroupedCorner else 0.dp,
        bottomStart = if (last) GroupedCorner else 0.dp,
        bottomEnd = if (last) GroupedCorner else 0.dp,
    )
    Box(Modifier.padding(horizontal = 16.dp).padding(top = if (first) 8.dp else 0.dp).clip(shape).background(ReachTheme.colors.cell)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            SkeletonBox(Modifier.size(ROW_ICON), RoundedCornerShape(10.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonBox(Modifier.fillMaxWidth(skeletonFraction(index, 0.4f, 0.75f)).height(12.dp))
                SkeletonBox(Modifier.fillMaxWidth(skeletonFraction(index + 3, 0.2f, 0.35f)).height(10.dp))
            }
        }
    }
}

/** Догружает раздел, когда до конца сетки осталось меньше [LOAD_AHEAD] элементов. */
@Composable
fun GalleryLoadMoreEffect(state: LazyGridState, page: TabPage?, onLoadMore: () -> Unit) {
    if (page == null) return
    LaunchedEffect(state, page.messages.size, page.reachedEnd) {
        if (page.reachedEnd) return@LaunchedEffect
        snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - LOAD_AHEAD }
            .distinctUntilChanged().filter { it }.collect { onLoadMore() }
    }
}

/** Id сообщения по ключу элемента сетки — для липкого заголовка месяца. */
fun galleryMessageId(key: Any?): Long? {
    val text = key as? String ?: return null
    return when {
        text.startsWith("media:") -> text.removePrefix("media:").toLongOrNull()
        text.startsWith("row:") -> text.removePrefix("row:").substringBefore(':').toLongOrNull()
        else -> null
    }
}

// Ключ перехода — сообщение, а не файл: одинаковые картинки не путаются (#472)
private fun Message.viewerItem(): ViewerItem? = when (val body = content) {
    is MessageBody.Photo -> ViewerItem.Photo(body.photo, messageMediaKey("gallery", id))
    is MessageBody.Video -> ViewerItem.Video(body.video, messageMediaKey("gallery", id))
    is MessageBody.Animation -> ViewerItem.Animation(body.animation, messageMediaKey("gallery", id))
    else -> null
}

/** Щель между плитками медиа. */
val MEDIA_GAP = 2.dp
private val ROW_DIVIDER_INSET = 72.dp
private const val LOAD_AHEAD = 12
private const val SKELETON_MEDIA_EMPTY = 15
private const val SKELETON_MEDIA_MORE = 3
private const val SKELETON_ROWS_EMPTY = 6
private const val SKELETON_ROWS_MORE = 2
