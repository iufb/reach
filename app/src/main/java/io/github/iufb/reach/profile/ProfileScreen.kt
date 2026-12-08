package io.github.iufb.reach.profile

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iufb.reach.R
import io.github.iufb.reach.calls.rememberStartCall
import io.github.iufb.reach.chat.DeleteDialog
import io.github.iufb.reach.chat.MediaViewer
import io.github.iufb.reach.chat.PhotoViewer
import io.github.iufb.reach.chat.ViewerItem
import io.github.iufb.reach.chat.openFile
import io.github.iufb.reach.chats.autoDeleteLabel
import io.github.iufb.reach.contacts.ContactNameDialog
import io.github.iufb.reach.gallery.GalleryActions
import io.github.iufb.reach.gallery.GalleryLoadMoreEffect
import io.github.iufb.reach.gallery.GalleryRowData
import io.github.iufb.reach.gallery.GallerySelection
import io.github.iufb.reach.gallery.GalleryTab
import io.github.iufb.reach.gallery.GalleryViewModel
import io.github.iufb.reach.gallery.TabPage
import io.github.iufb.reach.gallery.galleryItems
import io.github.iufb.reach.gallery.galleryMessageId
import io.github.iufb.reach.gallery.rememberGalleryDates
import io.github.iufb.reach.ui.components.ActionSheet
import io.github.iufb.reach.ui.components.BackPill
import io.github.iufb.reach.ui.components.CellIcon
import io.github.iufb.reach.ui.components.GlassScope
import io.github.iufb.reach.ui.components.GroupedCell
import io.github.iufb.reach.ui.components.GroupedSection
import io.github.iufb.reach.ui.components.LocalToasts
import io.github.iufb.reach.ui.components.PillTextButton
import io.github.iufb.reach.ui.components.ReachTopBar
import io.github.iufb.reach.ui.components.SearchField
import io.github.iufb.reach.ui.components.SheetAction
import io.github.iufb.reach.ui.components.TopBarHeight
import io.github.iufb.reach.ui.components.glass
import io.github.iufb.reach.ui.components.glassSource
import io.github.iufb.reach.ui.theme.CellIconColors
import io.github.iufb.reach.ui.theme.ReachTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/** Подтверждение в листе: выйти из группы, удалить её, заблокировать пользователя. */
private enum class Confirm { Leave, Delete, Block }

/** Меню «Копировать…» по тапу на телефон или ник в шапке. */
private sealed interface ContactSheet {
    data class Phone(val number: String) : ContactSheet
    data class Username(val name: String) : ContactSheet
}

/**
 * Профиль пользователя, группы или канала (эпик #597). Одна прокрутка: шапка в строку, круглые кнопки,
 * карточка разделов группы (участники, ссылки…), ниже — материалы чата по разделам. Раздел выбирается
 * переключателем, который прилипает под свёрнутой шапкой; свайп по контенту листает разделы, щипок
 * в медиа меняет число колонок. Долгий тап — меню элемента, «Выбрать» — выбор нескольких.
 */
@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    onOpenChat: (Long) -> Unit,
    onShowInChat: (chatId: Long, messageId: Long) -> Unit,
    onOpenMembers: (chatId: Long) -> Unit = {},
    onOpenPermissions: (chatId: Long) -> Unit = {},
    onOpenInviteLinks: (chatId: Long) -> Unit = {},
    onOpenStatistics: (chatId: Long) -> Unit = {},
    /** «Изменить» группы или канала (#222). */
    onEditChat: (chatId: Long) -> Unit = {},
    /** Начат звонок — открыть его экран (#409). */
    onOpenCall: () -> Unit = {},
    /** Вышли из группы или удалили её. */
    onLeft: () -> Unit = onBack,
    /** «Поиск сообщений» в «ещё» (#589): открыть чат с поиском; `null` — пункта нет. */
    onSearchInChat: ((chatId: Long) -> Unit)? = null,
    /** «Переслать» элементы раздела (#602). */
    onForward: (chatId: Long, messageIds: List<Long>) -> Unit = { _, _ -> },
    viewModel: ProfileViewModel = hiltViewModel(),
    gallery: GalleryViewModel = hiltViewModel(),
) {
    val leftCallback by rememberUpdatedState(onLeft)
    LaunchedEffect(viewModel) { viewModel.left.collect { leftCallback() } }
    val open by rememberUpdatedState(onOpenChat)
    LaunchedEffect(viewModel) { viewModel.openChat.collect { open(it) } }
    val toasts = LocalToasts.current
    LaunchedEffect(viewModel) { viewModel.error.collect { toasts.show(it) } }
    val context = LocalContext.current
    LaunchedEffect(gallery) { gallery.openFile.collect { openFile(context, it, toasts) } }
    LaunchedEffect(gallery) { gallery.share.collect { runCatching { context.startActivity(it) } } }

    val profile by viewModel.profile.collectAsStateWithLifecycle()
    // Звонок: сначала микрофон, потом экран звонка (#409)
    val startCall = rememberStartCall(onStarted = onOpenCall)
    val onCall = { viewModel.userId?.let(startCall) ?: Unit }
    // Видеозвонок: ещё и камера (#411)
    val startVideoCall = rememberStartCall(onStarted = onOpenCall, video = true)
    val onVideoCall = { viewModel.userId?.let(startVideoCall) ?: Unit }
    val counts by gallery.counts.collectAsStateWithLifecycle()
    val pages by gallery.pages.collectAsStateWithLifecycle()
    val downloads by gallery.downloads.collectAsStateWithLifecycle()
    val audio by gallery.audio.collectAsStateWithLifecycle()
    val senders by gallery.senders.collectAsStateWithLifecycle()
    val search by gallery.search.collectAsStateWithLifecycle()
    val menu by gallery.menu.collectAsStateWithLifecycle()
    val deleting by gallery.deleting.collectAsStateWithLifecycle()
    val dates = rememberGalleryDates()

    var viewingPhoto by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<Pair<List<ViewerItem>, Int>?>(null) }
    var choosingAutoDelete by remember { mutableStateOf(false) }
    var editingContact by remember { mutableStateOf(false) }
    var moreSheet by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var contactSheet by remember { mutableStateOf<ContactSheet?>(null) }
    // Выбранные элементы разделов; `null` — не выбираем (#602)
    var selection by remember { mutableStateOf<Set<Long>?>(null) }
    var columns by rememberSaveable { mutableIntStateOf(MEDIA_COLUMNS) }

    val tabs = GalleryTab.entries.filter { (counts?.get(it) ?: 0) > 0 }
    var selectedName by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = tabs.firstOrNull { it.name == selectedName } ?: tabs.firstOrNull()
    val activeSearch = search?.takeIf { it.tab == selected }
    val searching = activeSearch != null && activeSearch.query.isNotBlank()
    val page: TabPage? = when {
        selected == null -> null
        searching -> activeSearch?.page
        else -> pages[selected] ?: TabPage()
    }
    LaunchedEffect(selected) {
        if (selected != null && pages[selected]?.messages.isNullOrEmpty()) gallery.loadMore(selected)
        // Поиск живёт в своём разделе: сменили раздел — поле закрывается
        if (search != null && search?.tab != selected) gallery.closeSearch()
    }
    BackHandler(selection != null) { selection = null }
    BackHandler(selection == null && search != null) { gallery.closeSearch() }

    val colors = ReachTheme.colors
    val grid = rememberLazyGridState()
    GalleryLoadMoreEffect(grid, page) { selected?.let(gallery::loadMore) }
    val density = LocalDensity.current
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val topInsetPx = with(density) { (statusBar + TopBarHeight).roundToPx() }
    // Шапка (первый элемент сетки) ушла под бар — в баре проявляется компактный заголовок
    var headerHeight by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val collapsed by remember {
        derivedStateOf { grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > headerHeight * COLLAPSE_FRACTION }
    }
    val titleAlpha by animateFloatAsState(if (collapsed) 1f else 0f, tween(TITLE_FADE_MS), label = "title")
    // Переключатель ушёл под шапку — его копия прилипает под ней (#599)
    val pinned by remember {
        derivedStateOf {
            // Смещения элементов считаются от края отступа сетки, а не от верха экрана
            val info = grid.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == SWITCHER_KEY }
            if (item != null) item.offset.y - info.viewportStartOffset < topInsetPx else grid.firstVisibleItemIndex > SWITCHER_INDEX
        }
    }
    // Месяц первого видимого элемента — плашка под липким переключателем
    val stickyMonth by remember(page) {
        derivedStateOf {
            val ids = page?.messages?.associateBy { it.id }.orEmpty()
            val info = grid.layoutInfo
            info.visibleItemsInfo
                .firstOrNull { it.offset.y - info.viewportStartOffset + it.size.height > topInsetPx + switcherPx(density) }
                ?.let { galleryMessageId(it.key) }
                ?.let { ids[it]?.date }
        }
    }

    // Раздел запоминает, докуда его прокрутили; новый открывается с начала, если переключатель прилип
    val scope = rememberCoroutineScope()
    val scrollMemory = remember { mutableMapOf<GalleryTab, Pair<Int, Int>>() }
    val selectSection: (GalleryTab) -> Unit = { tab ->
        val current = selected
        if (current != null && tab != current) {
            val wasPinned = pinned
            if (wasPinned) scrollMemory[current] = grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset else scrollMemory.remove(current)
            selection = null
            selectedName = tab.name
            scope.launch {
                // Раздел ещё не загружен — прокручивать некуда: ждём первую страницу и кадр с ней
                withTimeoutOrNull(SECTION_LOAD_WAIT_MS) {
                    gallery.pages.first { it[tab]?.messages?.isNotEmpty() == true || it[tab]?.reachedEnd == true }
                }
                withFrameNanos { }
                val saved = scrollMemory[tab]
                when {
                    saved != null && wasPinned -> grid.scrollToItem(saved.first, saved.second)
                    // Переключатель встаёт сразу под баром — там, где был прилипший
                    wasPinned -> grid.scrollToItem(SWITCHER_INDEX)
                }
            }
        }
    }
    val uriHandler = LocalUriHandler.current
    val actions = GalleryActions(
        onOpenMedia = { items, index -> viewer = items to index },
        onDocumentClick = gallery::onDocumentClick,
        onAudioToggle = { message -> selected?.let { gallery.onAudioToggle(it, message) } },
        onAudioSeek = gallery::onAudioSeek,
        onOpenLink = { url -> openLink(context, url) { uriHandler.openUri(url) } },
        onShowInChat = { onShowInChat(gallery.chatId, it.id) },
        onLongPress = gallery::openMenu,
    )
    val selectionState = selection?.let { ids ->
        GallerySelection(ids) { message ->
            val next = if (message.id in ids) ids - message.id else ids + message.id
            selection = next.ifEmpty { null }
        }
    }
    val emptyText = if (searching) stringResource(R.string.gallery_search_empty) else null
    val searchFocus = remember { FocusRequester() }

    GlassScope {
        Box(Modifier.fillMaxSize().background(colors.groupedBackground)) {
            val current = profile
            // Пока профиль не пришёл (кадр-другой после перехода) — пустой фон, без спиннера
            if (current != null) {
                val title = if (current.isSavedMessages) stringResource(R.string.saved_messages)
                else current.title.ifBlank { stringResource(R.string.chat_deleted_account) }
                val autoDelete = current.autoDeleteTime?.takeIf { current.canChangeAutoDelete }?.let { autoDeleteLabel(it) }
                val more = moreActions(
                    current,
                    autoDelete = autoDelete,
                    onAutoDelete = { choosingAutoDelete = true },
                    onSearch = onSearchInChat?.let { search -> { search(viewModel.chatId) } },
                    onEdit = { editingContact = true },
                    onRemoveContact = viewModel::removeContact,
                    onConfirm = { confirm = it },
                    onUnblock = { viewModel.setBlocked(false) },
                )
                val rowData = GalleryRowData(senders, downloads, audio, dates, activeSearch?.query?.takeIf { searching })
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (selected?.isGrid == true) columns else MEDIA_COLUMNS),
                    state = grid,
                    modifier = Modifier
                        .fillMaxSize()
                        .glassSource()
                        .sectionSwipe(enabled = selection == null && tabs.size > 1 && selected != null) { next ->
                            val index = tabs.indexOf(selected) + if (next) 1 else -1
                            tabs.getOrNull(index)?.let(selectSection)
                        }
                        .pinchColumns(enabled = selected?.isGrid == true) { zoomIn ->
                            columns = if (zoomIn) MEDIA_COLUMNS else MEDIA_COLUMNS_DENSE
                        },
                    contentPadding = PaddingValues(
                        // Аватар по центру встаёт между кнопками бара, как в макете (вариант B)
                        top = statusBar + HEADER_TOP,
                        bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (selection != null) 88.dp else 16.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(io.github.iufb.reach.gallery.MEDIA_GAP),
                ) {
                    full("header") {
                        ProfileHeader(
                            current,
                            title,
                            onPhoto = { viewingPhoto = true },
                            onPhone = { contactSheet = ContactSheet.Phone(it) },
                            onUsername = { contactSheet = ContactSheet.Username(it) },
                            modifier = Modifier.onSizeChanged { headerHeight = it.height },
                        )
                    }
                    full("actions") {
                        RoundActions(
                            actionButtons(
                                current,
                                onWrite = viewModel::write,
                                onCall = onCall,
                                onVideoCall = onVideoCall,
                                onToggleMute = { current.isMuted?.let { viewModel.setNotificationsEnabled(it) } },
                                onMore = if (more.isNotEmpty()) ({ moreSheet = true }) else null,
                            ),
                        )
                    }
                    full("sections") {
                        Sections(
                            current,
                            onMembers = { onOpenMembers(viewModel.chatId) },
                            onInvites = { onOpenInviteLinks(viewModel.chatId) },
                            onPermissions = { onOpenPermissions(viewModel.chatId) },
                            onStatistics = { onOpenStatistics(viewModel.chatId) },
                        )
                    }
                    if (selected != null && page != null) {
                        full(SWITCHER_KEY) {
                            SectionSwitcher(
                                selected,
                                tabs,
                                counts.orEmpty(),
                                onSelect = selectSection,
                                onSearch = if (selected.isSearchable) ({ gallery.setQuery(selected, activeSearch?.query.orEmpty()) }) else null,
                            )
                        }
                        if (activeSearch != null) {
                            full("search") {
                                LaunchedEffect(Unit) { runCatching { searchFocus.requestFocus() } }
                                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    SearchField(
                                        activeSearch.query,
                                        onQueryChange = { gallery.setQuery(selected, it) },
                                        modifier = Modifier.weight(1f).focusRequester(searchFocus),
                                        placeholder = stringResource(if (selected == GalleryTab.Links) R.string.gallery_search_links else R.string.gallery_search_files),
                                    )
                                    PillTextButton(stringResource(R.string.cancel), onClick = gallery::closeSearch, modifier = Modifier.padding(start = 8.dp))
                                }
                            }
                        }
                        galleryItems(selected, page, rowData, selectionState, actions, emptyText)
                    }
                }
                // Липкий переключатель и месяц под свёрнутой шапкой
                if (pinned && selected != null) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .offset { IntOffset(0, topInsetPx) }
                            .background(colors.groupedBackground),
                    ) {
                        SectionSwitcher(
                            selected,
                            tabs,
                            counts.orEmpty(),
                            onSelect = selectSection,
                            onSearch = if (selected.isSearchable) ({ gallery.setQuery(selected, activeSearch?.query.orEmpty()) }) else null,
                        )
                        HorizontalDivider(thickness = 0.5.dp, color = colors.separator)
                    }
                    stickyMonth?.let { date ->
                        Text(
                            dates.month(date),
                            modifier = Modifier
                                .offset { IntOffset(0, topInsetPx + switcherPx(density)) }
                                .padding(start = 12.dp, top = 8.dp)
                                .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                }
                selection?.let { ids ->
                    SelectionBar(
                        count = ids.size,
                        onForward = {
                            onForward(gallery.chatId, ids.toList())
                            selection = null
                        },
                        onDelete = { gallery.requestDelete(ids.toList()) },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
                if (moreSheet) ActionSheet(actions = more, onDismiss = { moreSheet = false })
                confirm?.let { kind -> ConfirmSheet(kind, current, viewModel) { confirm = null } }
                contactSheet?.let { sheet -> ContactActions(sheet, isUser = current.isUser) { contactSheet = null } }
                menu?.let { item ->
                    ActionSheet(
                        actions = buildList {
                            add(SheetAction(stringResource(R.string.gallery_show_in_chat)) { onShowInChat(gallery.chatId, item.message.id) })
                            add(SheetAction(stringResource(R.string.message_action_forward)) { onForward(gallery.chatId, listOf(item.message.id)) })
                            add(SheetAction(stringResource(R.string.gallery_share)) { gallery.share(item.message) })
                            if (item.canDelete) {
                                add(SheetAction(stringResource(R.string.message_action_delete), destructive = true) { gallery.requestDelete(listOf(item.message.id)) })
                            }
                            add(SheetAction(stringResource(R.string.gallery_select)) { selection = setOf(item.message.id) })
                        },
                        onDismiss = gallery::closeMenu,
                    )
                }
                deleting?.let { request ->
                    DeleteDialog(
                        request,
                        onConfirm = { revoke ->
                            gallery.confirmDelete(revoke)
                            selection = null
                        },
                        onDismiss = gallery::cancelDelete,
                    )
                }
                if (viewingPhoto) current.fullPhoto?.let { PhotoViewer(listOf(it), 0, source = AVATAR_MEDIA) { viewingPhoto = false } }
                viewer?.let { (items, index) -> MediaViewer(items, index) { viewer = null } }
                if (editingContact) {
                    ContactNameDialog(
                        title = stringResource(if (current.isContact == true) R.string.contact_edit else R.string.contact_add),
                        initialFirst = current.firstName,
                        initialLast = current.lastName,
                        onSave = { first, last ->
                            editingContact = false
                            viewModel.saveContact(first, last)
                        },
                        onDismiss = { editingContact = false },
                    )
                }
                if (choosingAutoDelete) {
                    AutoDeleteSheet(current.autoDeleteTime ?: 0, onPick = viewModel::setAutoDelete) { choosingAutoDelete = false }
                }
            }
            val currentSelection = selection
            if (currentSelection != null) {
                ReachTopBar(
                    title = pluralStringResource(R.plurals.gallery_selected, currentSelection.size, currentSelection.size),
                    navigation = { PillTextButton(stringResource(R.string.cancel), onClick = { selection = null }) },
                    background = colors.groupedBackground,
                )
            } else {
                ReachTopBar(
                    title = null,
                    navigation = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BackPill(onBack)
                            current?.let { p ->
                                val title = if (p.isSavedMessages) stringResource(R.string.saved_messages) else p.title
                                CompactTitle(p, title, alpha = { titleAlpha }, modifier = Modifier.padding(start = 10.dp))
                            }
                        }
                    },
                    actions = {
                        when {
                            current?.isContact == true -> PillTextButton(stringResource(R.string.profile_edit), onClick = { editingContact = true })
                            current?.canEditChat == true -> PillTextButton(stringResource(R.string.profile_edit), onClick = { onEditChat(viewModel.chatId) })
                        }
                    },
                    background = colors.groupedBackground,
                    scrimAlpha = { titleAlpha },
                )
            }
        }
    }
}

/** Элемент сетки во всю ширину. */
private fun LazyGridScope.full(key: String, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

private fun switcherPx(density: androidx.compose.ui.unit.Density): Int = with(density) { SWITCHER_HEIGHT.roundToPx() }

/** Внизу при выборе: «Переслать» и «Удалить» для отмеченных. */
@Composable
private fun SelectionBar(count: Int, onForward: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .navigationBarsPadding()
            .padding(16.dp)
            .glass(RoundedCornerShape(percent = 50))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PillTextButton(stringResource(R.string.message_action_forward), onClick = onForward, enabled = count > 0)
        PillTextButton(stringResource(R.string.message_action_delete), onClick = onDelete, enabled = count > 0)
    }
}

/** Свайп влево-вправо по контенту — соседний раздел (#599). Вертикальную прокрутку не трогает. */
private fun Modifier.sectionSwipe(enabled: Boolean, onSwipe: (next: Boolean) -> Unit): Modifier = if (!enabled) this else composed {
    val callback by rememberUpdatedState(onSwipe)
    val threshold = with(LocalDensity.current) { SWIPE_THRESHOLD.toPx() }
    pointerInput(Unit) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = { if (abs(total) > threshold) callback(total < 0) },
            onHorizontalDrag = { change, dx ->
                total += dx
                change.consume()
            },
        )
    }
}

/** Щипок двумя пальцами в медиа: развести — крупнее (3 колонки), свести — мельче (5) (#600). */
private fun Modifier.pinchColumns(enabled: Boolean, onPinch: (zoomIn: Boolean) -> Unit): Modifier = if (!enabled) this else composed {
    val callback by rememberUpdatedState(onPinch)
    pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var start = 0f
            var fired = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size >= 2) {
                    val distance = (pressed[0].position - pressed[1].position).getDistance()
                    if (start == 0f) {
                        start = distance
                    } else if (!fired && distance / start > PINCH_IN) {
                        callback(true)
                        fired = true
                    } else if (!fired && distance / start < PINCH_OUT) {
                        callback(false)
                        fired = true
                    }
                    // Пока два пальца — сетка не прокручивается
                    event.changes.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }
}

/** Ссылка из раздела — во встроенном браузере (Custom Tabs); нет браузера — как получится. */
private fun openLink(context: Context, url: String, fallback: () -> Unit) {
    runCatching { CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, Uri.parse(url)) }
        .onFailure { runCatching(fallback) }
}

/** Ряд кнопок под шапкой: «сообщение», «звонок», «видео», звук, «ещё». */
@Composable
private fun actionButtons(
    profile: Profile,
    onWrite: () -> Unit,
    onCall: () -> Unit,
    onVideoCall: () -> Unit,
    onToggleMute: () -> Unit,
    onMore: (() -> Unit)?,
): List<ActionButton> = buildList {
    if (profile.canWrite) add(ActionButton(R.drawable.ic_tab_chats, R.string.profile_action_message, onWrite))
    if (profile.canCall) add(ActionButton(R.drawable.ic_call, R.string.profile_action_call, onCall))
    if (profile.canVideoCall) add(ActionButton(R.drawable.ic_videocam, R.string.profile_action_video, onVideoCall))
    profile.isMuted?.let { muted ->
        add(
            ActionButton(
                if (muted) R.drawable.ic_unmute else R.drawable.ic_muted,
                if (muted) R.string.profile_action_unmute else R.string.profile_action_mute,
                onToggleMute,
            ),
        )
    }
    onMore?.let { add(ActionButton(R.drawable.ic_more, R.string.profile_action_more, it)) }
}

/** Меню по тапу на телефон или ник: копировать, позвонить / поделиться ссылкой. */
@Composable
private fun ContactActions(sheet: ContactSheet, isUser: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val toasts = LocalToasts.current
    val copied = stringResource(R.string.profile_copied)
    val copy = { text: String ->
        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(null, text))) }
        toasts.show(copied)
    }
    val (title, actions) = when (sheet) {
        is ContactSheet.Phone -> "+${sheet.number}" to listOf(
            SheetAction(stringResource(R.string.profile_copy_phone)) { copy("+${sheet.number}") },
            SheetAction(stringResource(R.string.profile_call_phone)) {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+${sheet.number}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
        )
        is ContactSheet.Username -> {
            val link = "https://t.me/${sheet.name}"
            "@${sheet.name}" to listOf(
                SheetAction(stringResource(if (isUser) R.string.profile_copy_username else R.string.profile_copy_link)) {
                    copy(if (isUser) "@${sheet.name}" else link)
                },
                SheetAction(stringResource(R.string.gallery_share)) {
                    runCatching {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
                        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
            )
        }
    }
    ActionSheet(actions = actions, onDismiss = onDismiss, title = title)
}

/** Разделы группы или канала с цветными значками: участники, ссылки, разрешения, статистика. */
@Composable
private fun Sections(
    profile: Profile,
    onMembers: () -> Unit,
    onInvites: () -> Unit,
    onPermissions: () -> Unit,
    onStatistics: () -> Unit,
) {
    val rows = buildList {
        if (profile.canOpenMembers) {
            add(
                SectionRow(
                    if (profile.isChannel) R.string.members_subscribers else R.string.members_title,
                    R.drawable.ic_tab_contacts, CellIconColors.Orange,
                    profile.memberCount.takeIf { it > 0 }?.toString(), onMembers,
                ),
            )
        }
        if (profile.canManageInvites) add(SectionRow(R.string.invite_links_title, R.drawable.ic_link, CellIconColors.Blue, null, onInvites))
        if (profile.canEditPermissions) add(SectionRow(R.string.permissions_title, R.drawable.ic_lock, CellIconColors.Green, null, onPermissions))
        if (profile.canGetStatistics) add(SectionRow(R.string.stats_title, R.drawable.ic_poll, CellIconColors.Purple, null, onStatistics))
    }
    if (rows.isEmpty()) return
    GroupedSection(Modifier.padding(bottom = 8.dp)) {
        rows.forEachIndexed { index, row ->
            GroupedCell(
                stringResource(row.title),
                onClick = row.onClick,
                icon = { CellIcon(painterResource(row.icon), row.color) },
                value = row.value,
                chevron = true,
                divider = index < rows.lastIndex,
            )
        }
    }
}

/** Раздел в карточке разделов группы. */
private class SectionRow(@StringRes val title: Int, @DrawableRes val icon: Int, val color: Color, val value: String?, val onClick: () -> Unit)

/** Пункты листа «ещё»: поиск, автоудаление, контакт, блокировка, выход из группы и её удаление. */
@Composable
private fun moreActions(
    profile: Profile,
    autoDelete: String?,
    onAutoDelete: () -> Unit,
    onSearch: (() -> Unit)?,
    onEdit: () -> Unit,
    onRemoveContact: () -> Unit,
    onConfirm: (Confirm) -> Unit,
    onUnblock: () -> Unit,
): List<SheetAction> = buildList {
    if (onSearch != null) add(SheetAction(stringResource(R.string.profile_search_messages), onClick = onSearch))
    // Автоудаление переехало сюда из карточки (#598)
    if (autoDelete != null) add(SheetAction(stringResource(R.string.profile_auto_delete_value, autoDelete), onClick = onAutoDelete))
    if (profile.isContact == false) add(SheetAction(stringResource(R.string.contact_add), onClick = onEdit))
    if (profile.isContact == true) add(SheetAction(stringResource(R.string.contact_remove), destructive = true, onClick = onRemoveContact))
    when (profile.isBlocked) {
        true -> add(SheetAction(stringResource(R.string.unblock), onClick = onUnblock))
        false -> add(SheetAction(stringResource(R.string.block), destructive = true) { onConfirm(Confirm.Block) })
        null -> Unit
    }
    if (profile.isMember && !profile.isUser) {
        add(
            SheetAction(stringResource(if (profile.isChannel) R.string.leave_channel else R.string.leave_group), destructive = true) {
                onConfirm(Confirm.Leave)
            },
        )
        if (profile.isOwner) {
            add(
                SheetAction(stringResource(if (profile.isChannel) R.string.delete_channel else R.string.delete_group), destructive = true) {
                    onConfirm(Confirm.Delete)
                },
            )
        }
    }
}

/** Подтверждение необратимого действия листом с заголовком-вопросом. */
@Composable
private fun ConfirmSheet(kind: Confirm, profile: Profile, viewModel: ProfileViewModel, onDismiss: () -> Unit) {
    val (question, action) = when (kind) {
        Confirm.Leave -> stringResource(R.string.leave_chat_confirm, profile.title) to
            SheetAction(stringResource(R.string.leave), destructive = true) { viewModel.leave() }
        Confirm.Delete -> stringResource(R.string.delete_chat_confirm, profile.title) to
            SheetAction(stringResource(R.string.message_action_delete), destructive = true) { viewModel.deleteChat() }
        Confirm.Block -> stringResource(R.string.block_confirm, profile.title) to
            SheetAction(stringResource(R.string.block), destructive = true) { viewModel.setBlocked(true) }
    }
    ActionSheet(title = question, actions = listOf(action), onDismiss = onDismiss)
}

/** Выбор таймера автоудаления: выкл, сутки, неделя, месяц; текущий — жирным. */
@Composable
private fun AutoDeleteSheet(current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val options = buildList {
        addAll(AUTO_DELETE_OPTIONS)
        // Значение, выставленное в другом клиенте, тоже показываем
        if (current !in AUTO_DELETE_OPTIONS) add(current)
    }
    ActionSheet(
        title = stringResource(R.string.auto_delete_hint),
        actions = options.map { seconds -> SheetAction(autoDeleteLabel(seconds), bold = seconds == current) { onPick(seconds) } },
        onDismiss = onDismiss,
    )
}

private val AUTO_DELETE_OPTIONS = listOf(0, 86_400, 7 * 86_400, 31 * 86_400)
private val HEADER_TOP = 8.dp
private const val SWITCHER_KEY = "switcher"

/** Место переключателя в сетке: после шапки, кнопок и карточки разделов. */
private const val SWITCHER_INDEX = 3
private const val MEDIA_COLUMNS = 3
private const val MEDIA_COLUMNS_DENSE = 5
private const val TITLE_FADE_MS = 180
/** Какая доля шапки ушла под бар, чтобы в нём проявился компактный заголовок. */
private const val COLLAPSE_FRACTION = 0.6f
private const val SECTION_LOAD_WAIT_MS = 3_000L
private const val PINCH_IN = 1.25f
private const val PINCH_OUT = 0.8f
private val SWIPE_THRESHOLD = 72.dp
