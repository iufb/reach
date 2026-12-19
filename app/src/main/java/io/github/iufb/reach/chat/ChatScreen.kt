package io.github.iufb.reach.chat

import android.content.res.Resources
import io.github.iufb.reach.ui.components.ToastData
import io.github.iufb.reach.ui.components.LocalToasts
import io.github.iufb.reach.ui.components.rememberAnimationsEnabled
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.key
import io.github.iufb.reach.media.RecorderState
import io.github.iufb.reach.media.VoiceRecording
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import io.github.iufb.reach.fonts.FontKind
import io.github.iufb.reach.media.VideoNoteCamera
import io.github.iufb.reach.photoedit.PhotoEditorDialog
import androidx.compose.runtime.collectAsState
import io.github.iufb.reach.files.TdFile
import io.github.iufb.reach.files.FileState
import io.github.iufb.reach.chats.DocumentInfo
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.PaddingValues
import io.github.iufb.reach.ui.format.Dates
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iufb.reach.R
import io.github.iufb.reach.calls.rememberStartCall
import io.github.iufb.reach.chats.Chat
import io.github.iufb.reach.chats.ChatAvatar
import io.github.iufb.reach.chats.chatTitle
import io.github.iufb.reach.chats.ChatKind
import io.github.iufb.reach.chats.ContentKind
import io.github.iufb.reach.chats.GroupRef
import io.github.iufb.reach.chats.MessageBody
import io.github.iufb.reach.chats.StickerInfo
import io.github.iufb.reach.stickers.StickerPanel
import io.github.iufb.reach.media.AudioState
import io.github.iufb.reach.media.AudioTrack
import io.github.iufb.reach.presence.activityText
import io.github.iufb.reach.presence.userStatusText
import io.github.iufb.reach.chats.RichText
import io.github.iufb.reach.chats.SpanKind
import io.github.iufb.reach.chats.emojiOnlyCount
import io.github.iufb.reach.chats.TextSpan
import io.github.iufb.reach.chats.contentKindText
import io.github.iufb.reach.chats.serviceText
import io.github.iufb.reach.ui.components.Avatar
import io.github.iufb.reach.ui.theme.LocalReachColors
import io.github.iufb.reach.ui.theme.ReachTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.statusBarsPadding
import io.github.iufb.reach.ui.components.BackPill
import io.github.iufb.reach.ui.components.BubbleShape
import io.github.iufb.reach.ui.components.SkeletonCrossfade
import io.github.iufb.reach.ui.components.rememberSkeletonVisible
import io.github.iufb.reach.ui.components.GlassScope
import io.github.iufb.reach.ui.components.PillHeight
import io.github.iufb.reach.ui.components.PillIconButton
import io.github.iufb.reach.ui.components.PillTextButton
import io.github.iufb.reach.ui.components.ReachTopBar
import io.github.iufb.reach.ui.components.TailWidth
import io.github.iufb.reach.ui.components.glassSource
import io.github.iufb.reach.ui.components.rememberLiveBlurForAnimatedContent
import io.github.iufb.reach.stickers.StickerSetSheet
import io.github.iufb.reach.ui.components.glass
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.geometry.Rect
import io.github.iufb.reach.wallpaper.chatWallpaper
import io.github.iufb.reach.wallpaper.rememberWallpaperServiceColor

@Composable
fun ChatScreen(
    onBack: () -> Unit,
    onForward: (fromChatId: Long, messageIds: List<Long>) -> Unit,
    onOpenChat: (Long) -> Unit,
    onOpenProfile: (chatId: Long) -> Unit,
    onOpenUserProfile: (userId: Long) -> Unit,
    onOpenScheduled: (chatId: Long) -> Unit,
    onOpenThread: (chatId: Long, threadId: Long) -> Unit = { _, _ -> },
    /** Поиск по хэштегу из сообщения. */
    onSearch: (query: String) -> Unit = {},
    /** Только что переслали из этого чата: название получателя для тоста; `null` — тоста нет. */
    forwardedTo: String? = null,
    onForwardedShown: () -> Unit = {},
    /** Настройки → Шрифт: действие «Открыть» в тосте о добавленном шрифте; `null` — без действия. */
    onOpenFontSettings: (() -> Unit)? = null,
    /** Начат звонок (трубка в шапке, «перезвонить» в истории) — открыть его экран (#412). */
    onOpenCall: () -> Unit = {},
    /** Открыть другой чат на сообщении (тап по плашке «сейчас играет», #487). */
    onOpenMessage: (chatId: Long, messageId: Long) -> Unit = { _, _ -> },
    /** «AI-лаборатория» из меню сообщения (#558); `null` — пункта нет (не debug). */
    onOpenAiLab: ((chatId: Long, messageId: Long) -> Unit)? = null,
    /** Открыть поиск по чату (#589): «Поиск сообщений» в профиле. */
    openSearch: Boolean = false,
    onSearchOpened: () -> Unit = {},
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val startCall = rememberStartCall(onStarted = onOpenCall)
    val startVideoCall = rememberStartCall(onStarted = onOpenCall, video = true)
    // Перезвонить тем же видом звонка: на видеозвонок — видео (#411)
    val callBack = { video: Boolean -> viewModel.callUserId?.let(if (video) startVideoCall else startCall) ?: Unit }
    val toasts = LocalToasts.current
    val resources = LocalContext.current.resources
    LaunchedEffect(forwardedTo) {
        if (forwardedTo != null) {
            toasts.show(resources.getString(R.string.forward_done, forwardedTo), R.drawable.ic_forward)
            onForwardedShown()
        }
    }
    val fontNotice by viewModel.fontNotice.collectAsStateWithLifecycle()
    val openFontSettings by rememberUpdatedState(onOpenFontSettings)
    LaunchedEffect(fontNotice) {
        fontNotice?.let { notice ->
            toasts.show(fontToast(resources, notice, openFontSettings))
            viewModel.dismissFontNotice(notice)
        }
    }
    val scopeInfo by viewModel.scopeInfo.collectAsStateWithLifecycle()
    val openThread by rememberUpdatedState(onOpenThread)
    LaunchedEffect(viewModel) { viewModel.openThread.collect { (chatId, threadId) -> openThread(chatId, threadId) } }
    val scoped = viewModel.scope != ChatScope.Whole
    val chat by viewModel.chat.collectAsStateWithLifecycle()
    val isBot by viewModel.isBot.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val senders by viewModel.senders.collectAsStateWithLifecycle()
    val canWrite by viewModel.canWrite.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val sendError by viewModel.sendError.collectAsStateWithLifecycle()
    val menu by viewModel.menu.collectAsStateWithLifecycle()
    val pinned by viewModel.pinned.collectAsStateWithLifecycle()
    val replyTo by viewModel.replyTo.collectAsStateWithLifecycle()
    val focusRequest by viewModel.focusRequest.collectAsStateWithLifecycle()
    val editing by viewModel.editing.collectAsStateWithLifecycle()
    val deleting by viewModel.deleting.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val selectionActions by viewModel.selectionActions.collectAsStateWithLifecycle()
    val mentionSuggestions by viewModel.mentionSuggestions.collectAsStateWithLifecycle()
    val linkPreview by viewModel.linkPreview.collectAsStateWithLifecycle()
    val header by viewModel.header.collectAsStateWithLifecycle()
    val canScheduleWhenOnline by viewModel.canScheduleWhenOnline.collectAsStateWithLifecycle()
    val openChat by rememberUpdatedState(onOpenChat)
    LaunchedEffect(viewModel) { viewModel.openChat.collect { openChat(it) } }
    val openUserProfile by rememberUpdatedState(onOpenUserProfile)
    val search by rememberUpdatedState(onSearch)
    val mentionHandler = remember(viewModel) {
        object : MentionHandler {
            override fun openUsername(username: String) = viewModel.openUsername(username)
            // Упоминание по имени — в профиль пользователя, оттуда можно написать
            override fun openUser(userId: Long) = openUserProfile(userId)
            override fun openHashtag(tag: String) = search(tag)
        }
    }
    BackHandler(enabled = selection.isNotEmpty(), onBack = viewModel::clearSelection)
    // «Назад» при открытом меню закрывает только меню, а не чат
    BackHandler(enabled = menu != null, onBack = viewModel::closeMenu)
    val searchState by viewModel.search.state.collectAsStateWithLifecycle()
    LaunchedEffect(openSearch) {
        if (openSearch) {
            viewModel.search.open()
            onSearchOpened()
        }
    }
    BackHandler(enabled = searchState.active, onBack = viewModel.search::close)
    val replied by viewModel.replied.collectAsStateWithLifecycle()
    val scrollTarget by viewModel.scrollTarget.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { viewModel.onPause() }
    }
    deleting?.let { DeleteDialog(it, viewModel::confirmDelete, viewModel::cancelDelete) }
    var viewer by remember { mutableStateOf<Pair<List<ViewerItem>, Int>?>(null) }
    val pickedPhotos by viewModel.pickedPhotos.collectAsStateWithLifecycle()
    val attached by viewModel.attached.collectAsStateWithLifecycle()
    val mediaDrop = rememberMediaDropState()
    // vivo не выдаёт права на брошенный скриншот — читаем его по доступу к галерее
    val dropNeedsAccess by viewModel.dropNeedsAccess.collectAsStateWithLifecycle()
    val dropAccessRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        viewModel.onDropAccessResult(result[photoPermissions.first()] == true)
    }
    LaunchedEffect(dropNeedsAccess) { if (dropNeedsAccess.isNotEmpty()) dropAccessRequest.launch(photoPermissions) }
    LaunchedEffect(viewModel) { viewModel.dropNotices.collect { toasts.show(it, R.drawable.ic_photo) } }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PICKED_PHOTOS)) {
        viewModel.onPhotosPicked(it)
    }
    val editingPhoto by viewModel.editingPhoto.collectAsStateWithLifecycle()
    if (pickedPhotos.isNotEmpty()) SendPhotosDialog(pickedPhotos, viewModel::sendPhotos, viewModel::editPhoto, viewModel::cancelPhotos)
    editingPhoto?.let { index ->
        pickedPhotos.getOrNull(index)?.let { photo ->
            PhotoEditorDialog(
                initial = photo.edit,
                load = { viewModel.loadPhotoForEdit(index) },
                onDone = { viewModel.applyPhotoEdit(index, it) },
                onCancel = viewModel::cancelPhotoEdit,
            )
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::sendFile)
    }
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(viewModel) { viewModel.openFile.collect { openFile(context, it, toasts) } }
    viewer?.let { (items, index) -> MediaViewer(items, index) { viewer = null } }
    val openedStickerSet by viewModel.openedStickerSet.collectAsStateWithLifecycle()
    val audio by viewModel.audio.collectAsStateWithLifecycle()
    val reactionEffect by viewModel.reactionEffect.collectAsStateWithLifecycle()
    val emojiEffects by viewModel.emojiEffects.collectAsStateWithLifecycle()
    val recorderState by viewModel.recorderState.collectAsStateWithLifecycle()
    val camera = remember { VideoNoteCamera(context.applicationContext) }
    val canSendVideoNotes by viewModel.canSendVideoNotes.collectAsStateWithLifecycle()
    val canSendStickers by viewModel.canSendStickers.collectAsStateWithLifecycle()
    var videoMode by rememberSaveable { mutableStateOf(false) }
    val recordingNote = camera.phase == VideoNoteCamera.Phase.Recording
    LaunchedEffect(recordingNote) {
        while (recordingNote) {
            viewModel.sendRecordingVideoNoteAction()
            delay(CHAT_ACTION_INTERVAL_MS)
        }
    }
    openedStickerSet?.let { setId ->
        StickerSetSheet(setId, onDismiss = viewModel::dismissStickerSet, onSend = if (canSendStickers) ({ viewModel.sendSticker(it) }) else null)
    }
    var creatingPoll by remember { mutableStateOf(false) }
    // Рамка скрепки: из неё вырастает шторка вложений (#611); `null` — шторка закрыта
    var attachAnchor by remember { mutableStateOf<(() -> Rect)?>(null) }
    val pollMaxOptions by viewModel.pollMaxOptions.collectAsStateWithLifecycle()
    if (creatingPoll) {
        CreatePollDialog(
            forceAnonymous = chat?.kind == ChatKind.Channel,
            maxOptions = pollMaxOptions,
            onCreate = {
                creatingPoll = false
                viewModel.sendPoll(it)
            },
            onDismiss = { creatingPoll = false },
        )
    }
    val pollVoters by viewModel.pollVoters.collectAsStateWithLifecycle()
    pollVoters?.let { voters ->
        PollVotersDialog(
            voters,
            onLoadMore = viewModel::loadMoreVoters,
            onOpen = { sender ->
                viewModel.closePollVoters()
                when (sender) {
                    is Sender.User -> onOpenUserProfile(sender.id)
                    is Sender.Chat -> onOpenChat(sender.id)
                }
            },
            onDismiss = viewModel::closePollVoters,
        )
    }
    // AI на устройстве (эпик #562)
    val chatAi = viewModel.ai
    val retellOffer by chatAi.visibleRetellOffer.collectAsStateWithLifecycle()
    val retellState by chatAi.retellController.state.collectAsStateWithLifecycle()
    val modelNeed by chatAi.modelNeed.collectAsStateWithLifecycle()
    val canAiEdit by chatAi.canEdit.collectAsStateWithLifecycle()
    val editProposal by chatAi.proposal.collectAsStateWithLifecycle()
    val editUndo by chatAi.undo.collectAsStateWithLifecycle()
    val editRequests by chatAi.editRequests.collectAsStateWithLifecycle()
    val editButton by chatAi.editButton.collectAsStateWithLifecycle()
    val canTranscribe by chatAi.canTranscribe.collectAsStateWithLifecycle()
    val transcripts by chatAi.transcripts.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalMentionHandler provides mentionHandler) {
        ChatContent(
            chat, state, senders, onBack,
            search = viewModel.search,
            searchState = searchState,
            canSendStickers = canSendStickers,
            onSendSticker = viewModel::sendSticker,
            header = header,
            retellOffer = retellOffer,
            onRetell = chatAi::startRetell,
            onDismissRetell = chatAi::dismissRetellOffer,
            onOpenProfile = { chat?.let { onOpenProfile(it.id) } },
            onOpenScheduled = { chat?.let { onOpenScheduled(it.id) } },
            scopeTitle = when (viewModel.scope) {
                ChatScope.Whole -> null
                is ChatScope.Thread -> stringResource(R.string.comments_title)
                is ChatScope.Topic -> scopeInfo?.title.orEmpty()
            },
            threadRoot = scopeInfo?.root.orEmpty(),
            comments = viewModel.scope is ChatScope.Thread,
            selectionBar = selectionActions?.let { actions ->
                SelectionControls(
                    actions,
                    onClose = viewModel::clearSelection,
                    onForward = { ids ->
                        viewModel.clearSelection()
                        chat?.let { onForward(it.id, ids) }
                    },
                    onDelete = viewModel::requestDeleteSelected,
                )
            },
            onLoadOlder = viewModel::loadOlder,
            onLoadNewer = viewModel::loadNewer,
            onJumpToLatest = viewModel::jumpToLatest,
            sentMessages = viewModel.sentMessages,
            onVisibleMessagesChange = viewModel::onVisibleMessagesChange,
            pinned = pinned,
            onPinnedClick = viewModel::onPinnedClick,
            // Играет сообщение этого чата — листаем к нему, иначе открываем его чат
            onNowPlayingClick = { chatId, messageId ->
                if (chatId == chat?.id && !scoped) viewModel.jumpTo(messageId) else onOpenMessage(chatId, messageId)
            },
            botStart = when {
                !isBot -> null
                chat?.isBlocked == true -> BotStart(restart = true, viewModel::startBot)
                chat != null && chat?.lastMessage == null -> BotStart(restart = false, viewModel::startBot)
                else -> null
            },
            unblock = if (chat?.isBlocked == true && chat?.userId != null) viewModel::unblock else null,
            composer = if (canWrite && chat?.isBlocked != true) {
                ComposerState(
                    draft, sendError, replyTo, editing,
                    viewModel::onDraftChange, viewModel::onFormat, viewModel::send, viewModel::cancelReply, viewModel::cancelEdit,
                    focusRequest, mentionSuggestions, viewModel::onMentionQuery, viewModel::pickMention,
                    linkPreview, viewModel::dismissLinkPreview,
                    onAttach = { anchor -> attachAnchor = anchor },
                    voice = if (videoMode && canSendVideoNotes) {
                        // Кружок: та же кнопка и полоска записи; «стоп» — предпросмотр в круге над лентой
                        VoiceInput(
                            state = when (camera.phase) {
                                VideoNoteCamera.Phase.Idle -> RecorderState.Idle
                                VideoNoteCamera.Phase.Recorded -> RecorderState.Recorded(
                                    VoiceRecording(camera.recordedPath.orEmpty(), camera.recordedDurationSec, ByteArray(0)),
                                    camera.reviewPlaying,
                                )
                                else -> RecorderState.Recording(
                                    camera.requestedAt, 0f, camera.locked,
                                )
                            },
                            onStart = {
                                viewModel.onVideoNoteRecordingStarted()
                                camera.start(viewModel::sendVideoNote)
                            },
                            onLock = camera::lock,
                            onRelease = { camera.finish(send = true) },
                            onStop = camera::stopForReview,
                            onSend = { camera.finish(send = true) },
                            onDiscard = { camera.finish(send = false) },
                            onTogglePreview = camera::toggleReviewPlayback,
                            videoMode = true,
                            onToggleMode = { videoMode = false },
                            previewProgress = { camera.reviewProgress },
                        )
                    } else {
                        VoiceInput(
                            state = recorderState,
                            onStart = viewModel::startRecording,
                            onLock = viewModel::lockRecording,
                            onRelease = viewModel::releaseRecording,
                            onStop = viewModel::stopRecordingForPreview,
                            onSend = viewModel::sendRecording,
                            onDiscard = viewModel::discardRecording,
                            onTogglePreview = viewModel::toggleRecordingPreview,
                            onToggleMode = if (canSendVideoNotes) ({ videoMode = true }) else null,
                            previewProgress = viewModel::recordingPreviewProgress,
                            level = viewModel::recordingLevel,
                        )
                    },
                    sendMenu = SendMenu(
                        onSilent = viewModel::sendSilently,
                        onSchedule = viewModel::sendScheduled,
                        whenOnline = canScheduleWhenOnline,
                    ),
                    silent = chat?.takeIf { it.kind == ChatKind.Channel }?.defaultSilent,
                    onToggleSilent = viewModel::toggleDefaultSilent,
                    attachments = attached,
                    onRemoveAttachment = viewModel::removeAttached,
                    drop = mediaDrop,
                    onAttachImages = viewModel::attachImages,
                    edit = if (canAiEdit) {
                        ComposerEdit(
                            proposal = editProposal,
                            onAction = chatAi::startEdit,
                            onApply = chatAi::applyEdit,
                            onCancel = chatAi::cancelEdit,
                            onAnother = chatAi::anotherEdit,
                            onTyped = chatAi::onDraftTyped,
                            requests = editRequests,
                            buttonMode = editButton,
                            undo = editUndo,
                            onUndo = chatAi::undoEdit,
                        )
                    } else {
                        null
                    },
                )
            } else {
                null
            },
            interactions = MessageInteractions(
                menu = menu,
                transcripts = transcripts,
                onTranscribe = if (canTranscribe) ({ message -> chatAi.transcribe(message) }) else null,
                onOpenAiLab = onOpenAiLab?.let { open ->
                    { message: Message ->
                        val current = chat
                        if (current != null) open(current.id, message.id)
                    }
                },
                onCallBack = { video -> callBack(video) },
                onOpenMenu = viewModel::openMenu,
                onDismissMenu = viewModel::closeMenu,
                onReact = viewModel::toggleReaction,
                onPin = viewModel::setPinned,
                onDoubleTap = viewModel::reactDefault,
                onReply = if (canWrite) viewModel::startReply else null,
                onEdit = viewModel::startEdit,
                canEdit = viewModel::canEdit,
                onDelete = viewModel::requestDelete,
                onForward = { message ->
                    viewModel.closeMenu()
                    chat?.let { onForward(it.id, listOf(message.id)) }
                },
                onOpenChat = onOpenChat,
                selection = selection,
                onToggleSelect = viewModel::toggleSelection,
                onStartSelection = viewModel::startSelection,
                onOpenMedia = { items, index -> viewer = items to index },
                uploadProgress = viewModel::uploadProgress,
                onCancelSending = viewModel::cancelSending,
                downloads = downloads,
                onDocumentClick = viewModel::onDocumentClick,
                onStickerClick = viewModel::onStickerClick,
                audio = audio,
                onAudioToggle = viewModel::onAudioToggle,
                onAudioSeek = viewModel::onAudioSeek,
                reactionEffect = reactionEffect,
                onReactionEffectDone = viewModel::onReactionEffectDone,
                emojiEffects = emojiEffects,
                onAnimatedEmojiClick = viewModel::onAnimatedEmojiClick,
                onEmojiEffectShown = viewModel::onEmojiEffectShown,
                onEmojiEffectDone = viewModel::onEmojiEffectDone,
                replied = replied,
                onJumpTo = viewModel::jumpTo,
                scrollTarget = scrollTarget,
                onScrolledToTarget = viewModel::onScrolledToTarget,
                onVote = viewModel::vote,
                onShowVoters = viewModel::showPollVoters,
                onRetractVote = viewModel::retractVote,
                onStopPoll = viewModel::stopPoll,
                onInstallFont = viewModel::installFont,
                onOpenComments = if (scoped) null else viewModel::openComments,
                senders = senders,
            ),
            recordingOverlay = { composerHeight -> VideoNoteCameraOverlay(camera, composerHeight) },
        )
    }
    ChatAiSheets(
        ai = chatAi,
        retell = retellState,
        modelNeed = modelNeed,
        onJump = viewModel::jumpTo,
    )
    // Поверх всего экрана чата, не отдельным окном: фон и карточка движутся одной пружиной (#611)
    attachAnchor?.let { anchor ->
        AttachSheet(
            AttachActions(
                onSendPhotos = viewModel::sendPhotosNow,
                onSystemPicker = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onFile = { filePicker.launch(arrayOf("*/*")) },
                // В личных чатах опросов нет
                onPoll = if (chat?.kind == ChatKind.Group || chat?.kind == ChatKind.Channel) ({ creatingPoll = true }) else null,
                maxPhotos = MAX_PICKED_PHOTOS,
                recentFiles = viewModel::recentSentFiles,
                onResendFile = viewModel::resendFile,
            ),
            anchor = anchor,
            onDismiss = { attachAnchor = null },
        )
    }
    }
}

private const val CHAT_ACTION_INTERVAL_MS = 5_000L

/** Отступы ленты, которые читаются в момент замера, а не при композиции (#590). */
private class LivePadding(private val top: () -> Dp, private val bottom: () -> Dp) : PaddingValues {
    override fun calculateTopPadding(): Dp = top()
    override fun calculateBottomPadding(): Dp = bottom()
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = 0.dp
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = 0.dp
}

/** Своя область перекомпозиции: состояние, прочитанное в [content], не перекомпонует вызывающего. */
@Composable
private fun Deferred(content: @Composable () -> Unit) = content()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatContent(
    chat: Chat?,
    state: ChatHistory.State,
    senders: Map<Sender, SenderInfo>,
    onBack: () -> Unit,
    header: HeaderInfo,
    onOpenProfile: () -> Unit,
    /** Значок отложенных в шапке, пока они есть. */
    onOpenScheduled: () -> Unit = {},
    /** Трубка в шапке личного чата; `null` — звонить нельзя. */
    /** Тред или топик: заголовок вместо названия чата; `null` — открыт весь чат. */
    scopeTitle: String? = null,
    /** Пост, к которому комментарии: над самым старым комментарием. */
    threadRoot: List<Message> = emptyList(),
    /** Открыты комментарии к посту: заглушки — чужие сообщения с именами, а не переписка. */
    comments: Boolean = false,
    /** Личка с заблокированным: кнопка вместо поля ввода. */
    unblock: (() -> Unit)? = null,
    /** Пустая личка с ботом или заблокированный бот: «Запустить» вместо поля ввода. */
    botStart: BotStart? = null,
    /** Режим выбора: своя шапка и панель действий вместо поля ввода; `null` — обычный чат. */
    selectionBar: SelectionControls?,
    onLoadOlder: () -> Unit,
    onLoadNewer: () -> Unit,
    onVisibleMessagesChange: (List<Long>) -> Unit,
    composer: ComposerState?,
    interactions: MessageInteractions,
    pinned: PinnedBanner? = null,
    onPinnedClick: () -> Unit = {},
    onNowPlayingClick: (chatId: Long, messageId: Long) -> Unit = { _, _ -> },
    /** Плашка «Пересказать N непрочитанных» (#564); `null` — нет. */
    retellOffer: Int? = null,
    onRetell: () -> Unit = {},
    onDismissRetell: () -> Unit = {},
    /** `false` — на вкладке «Стикеры» панели текст об ограничении. */
    canSendStickers: Boolean = true,
    /** Тап по стикеру в панели; `null` — вкладка «Стикеры» с заглушкой (превью). */
    onSendSticker: ((StickerInfo) -> Unit)? = null,
    /** Слой записи кружка: над лентой и шапкой, под полем ввода; [Dp] — высота поля. */
    recordingOverlay: @Composable (composerHeight: Dp) -> Unit = {},
    /** Кнопка «вниз», когда последние сообщения ещё не загружены: открыть историю с конца (#434). */
    onJumpToLatest: () -> Unit = {},
    /** Отправка своего сообщения: градиент обоев перетекает (#545). */
    sentMessages: Flow<Unit> = emptyFlow(),
    /** Поиск по чату (#589); `null` — недоступен (превью). */
    search: ChatSearch? = null,
    searchState: ChatSearchState = ChatSearchState(),
) {
    val colors = ReachTheme.colors
    val density = LocalDensity.current
    // Шапка и поле ввода плавают над лентой; их высоты — отступы ленты сверху и снизу
    var topHeight by remember { mutableStateOf(0.dp) }
    // Высота низа (поле ввода) — в пикселях и без чтения в композиции: лента берёт её при замере и
    // едет за полем в том же кадре, без перекомпозиции всего экрана на каждом кадре роста поля (#590)
    val bottomPx = remember { mutableIntStateOf(0) }
    // Scaffold больше нет — цвет текста по умолчанию задаём сами (иначе в тёмной теме он серый)
    val emoji = rememberEmojiPanelState()
    val activeSearch = search?.takeIf { searchState.active }
    val searching = activeSearch != null
    val composerShown = composer != null && chat != null && selectionBar == null && !searching
    val menuOverlay = remember { MessageMenuOverlayState() }
    val editFlight = rememberEditFlight().takeIf { rememberAnimationsEnabled() }
    val blurPx = with(density) { MENU_BLUR.toPx() }
    // Плашки на обоях (даты, служебные, время под стикерами) — цветом из обоев (#542)
    val serviceBubble = rememberWallpaperServiceColor(chat?.wallpaper)
    val chatColors = remember(colors, serviceBubble) { colors.copy(serviceBubble = serviceBubble) }
    // Под шапкой и полем ввода почти всегда что-то анимируется (стикеры, эмодзи, GIF): живое
    // размытие — только на мощных устройствах (#304)
    GlassScope(liveBlur = rememberLiveBlurForAnimatedContent()) {
        CompositionLocalProvider(
            LocalReachColors provides chatColors,
            LocalContentColor provides colors.label, LocalMessageMenuOverlay provides menuOverlay, LocalEditFlight provides editFlight,
        ) {
        // Картинку можно бросить в поле ввода (#571): цель — весь экран, чтобы капля тянулась за пальцем
        val drop = composer?.drop?.takeIf { composerShown }
        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (composer?.drop != null) {
                        Modifier.mediaDropTarget(composer.drop, enabled = drop != null && composer.editing == null, onDrop = composer.onAttachImages)
                    } else {
                        Modifier
                    },
                ),
        ) {
        // Лента с шапкой и полем — сверху, под ними клавиатура / панель эмодзи / полоса навигации
        // одним блоком (ChatBottomArea): при их переключении область ленты не меняет размер
        Column(
            Modifier
                .fillMaxSize()
                // Обои (#539): свои у чата, выбранные в аккаунте или встроенные Telegram; до них — градиент темы
                .chatWallpaper(chat?.wallpaper, sends = sentMessages)
                // Меню сообщения: весь чат под ним размыт, как в iOS; размытие — по ходу анимации меню
                .graphicsLayer {
                    val radius = blurPx * menuOverlay.progress.value
                    renderEffect = if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Clamp) else null
                },
        ) {
        // Где лента видна целиком: между шапкой (с закреплённым) и полем ввода — для полёта медиа (#483)
        var listBounds by remember { mutableStateOf<Rect?>(null) }
        val viewport: () -> Rect? = {
            listBounds?.let { r ->
                with(density) { Rect(r.left, r.top + topHeight.toPx(), r.right, r.bottom - bottomPx.intValue) }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f).onGloballyPositioned { listBounds = it.boundsInWindow() }) {
            // В канале под постом висит кнопка «поделиться» — нижний отступ больше, чтобы она не липла к полю ввода
            val listBottom = if (chat?.kind == ChatKind.Channel) CHANNEL_LIST_BOTTOM else LIST_BOTTOM
            val padding = remember(listBottom, density) {
                LivePadding(top = { topHeight + 4.dp }, bottom = { with(density) { bottomPx.intValue.toDp() } + listBottom })
            }
            // Пока история не открыта — пузыри-заглушки; шапка и поле ввода уже настоящие
            SkeletonCrossfade(
                loading = !state.opened || chat == null,
                modifier = Modifier.fillMaxSize(),
                skeleton = { ChatSkeleton(skeletonFeed(chat, comments), contentPadding = padding) },
            ) {
                if (chat != null) {
                    CompositionLocalProvider(
                        LocalMediaViewport provides viewport,
                        LocalSearchHighlight provides searchState.highlight.takeIf { searching },
                    ) {
                        MessageList(
                            chat, state, senders, interactions, onLoadOlder, onLoadNewer, onVisibleMessagesChange,
                            Modifier.fillMaxSize().glassSource(), padding, threadRoot, comments,
                            // Счётчик чата — не треда и не топика: в них бейдж врал бы
                            unread = if (scopeTitle == null) chat.unreadCount else 0,
                            onJumpToLatest = onJumpToLatest,
                        )
                    }
                }
            }
            // Найденное списком — поверх ленты, между шапкой поиска и его панелью (#589)
            if (activeSearch != null && searchState.asList) {
                ChatSearchResults(searchState, senders, padding, onSelect = activeSearch::select, onLoadMore = { activeSearch.loadMore() })
            }
            Column(Modifier.fillMaxWidth().onSizeChanged { topHeight = with(density) { it.height.toDp() } }) {
                when {
                    // Режим выбора — своя шапка поверх ленты
                    selectionBar != null -> SelectionTopBar(selectionBar)
                    activeSearch != null -> ChatSearchTopBar(searchState.query, activeSearch::setQuery, activeSearch::close)
                    else -> ChatTopBar(chat, header, senders, scopeTitle, onBack, onOpenProfile, onOpenScheduled)
                }
                if (pinned != null && !searching) PinnedBar(pinned, onPinnedClick)
                if (retellOffer != null && !searching) RetellPill(retellOffer, onRetell, onDismissRetell)
                NowPlayingBar(onNowPlayingClick)
            }
            Deferred { recordingOverlay(with(density) { bottomPx.intValue.toDp() }) }
            drop?.let { MediaDropBlob(it, Modifier.matchParentSize()) }
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { bottomPx.intValue = it.height },
            ) {
                when {
                    botStart != null -> Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        PillTextButton(
                            stringResource(if (botStart.restart) R.string.bot_restart else R.string.bot_start),
                            onClick = botStart.onStart,
                        )
                    }
                    unblock != null -> Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        PillTextButton(stringResource(R.string.unblock), onClick = unblock)
                    }
                    activeSearch != null -> ChatSearchBottomBar(
                        searchState,
                        onOlder = activeSearch::older,
                        onNewer = activeSearch::newer,
                        onToggleList = { activeSearch.showList(!searchState.asList) },
                    )
                    // В режиме выбора поле ввода прячется: внизу действуют над выбранным, а не пишут (#196)
                    composerShown && composer != null -> Composer(composer, senders, emoji)
                    selectionBar != null -> SelectionBottomBar(selectionBar)
                }
            }
            drop?.let { MediaDropFlight(it, Modifier.matchParentSize()) }
        }
        ChatBottomArea(
            emoji,
            panelAllowed = composerShown,
            canSendStickers = canSendStickers,
            stickerContent = { onSearchFocusChange ->
                if (onSendSticker != null) StickerPanel(onSend = onSendSticker, onSearchFocusChange = onSearchFocusChange) else StickerTabPlaceholder()
            },
        )
        }
        editFlight?.let { EditFlightOverlay(it) }
        MessageMenuOverlay(menuOverlay, interactions.menu, interactions)
        }
        }
    }
}

/** Тост о шрифте: «Шрифт добавлен: …» с «Открыть» или текст ошибки импорта. */
private fun fontToast(resources: Resources, notice: FontNotice, onOpen: (() -> Unit)?): ToastData = when (notice) {
    is FontNotice.Added -> ToastData(
        text = resources.getString(
            R.string.font_toast_added,
            notice.font.name,
            resources.getString(if (notice.font.kind == FontKind.Emoji) R.string.font_toast_kind_emoji else R.string.font_toast_kind_text),
        ),
        icon = R.drawable.ic_text,
        actionLabel = onOpen?.let { resources.getString(R.string.font_toast_open) },
        onAction = onOpen,
    )
    is FontNotice.Failed -> ToastData(resources.getString(notice.message ?: R.string.font_toast_failed), icon = R.drawable.ic_text)
}


/** Насколько размыт чат под меню сообщения. */
private val MENU_BLUR = 18.dp

/**
 * Шапка чата Telegram iOS: «назад» слева, по центру пилюля с названием и статусом («печатает…»),
 * справа аватар — тап по нему или по пилюле открывает профиль. В треде и топике — их название.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatTopBar(
    chat: Chat?,
    header: HeaderInfo,
    senders: Map<Sender, SenderInfo>,
    scopeTitle: String?,
    onBack: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenScheduled: () -> Unit,
) {
    val title = when {
        chat == null -> null
        scopeTitle != null -> scopeTitle
        else -> chatTitle(chat)
    }
    val subtitle = when {
        chat == null -> null
        scopeTitle != null -> chatTitle(chat)
        chat.isSavedMessages -> null
        else -> activityText(header.activities, withNames = chat.kind == ChatKind.Group) { sender ->
            senders[sender]?.name?.substringBefore(' ').orEmpty()
        } ?: headerSubtitle(chat, header)
    }
    ReachTopBar(
        title = title,
        subtitle = subtitle,
        titlePill = true,
        onTitleClick = if (scopeTitle == null) onOpenProfile else null,
        background = ReachTheme.colors.wallpaperTop,
        navigation = {
            // Открыта клавиатура — первое нажатие только закрывает её, как системная «назад» (#448)
            val imeVisible = WindowInsets.isImeVisible
            val keyboard = LocalSoftwareKeyboardController.current
            val focus = LocalFocusManager.current
            BackPill(onClick = {
                if (imeVisible) {
                    keyboard?.hide()
                    focus.clearFocus()
                } else {
                    onBack()
                }
            })
        },
        actions = {
            if (chat?.hasScheduledMessages == true) {
                PillIconButton(
                    painterResource(R.drawable.ic_schedule),
                    stringResource(R.string.scheduled_title),
                    onOpenScheduled,
                    tint = ReachTheme.colors.accent,
                )
                Spacer(Modifier.width(8.dp))
            }
            if (chat != null && scopeTitle == null) {
                Box(
                    Modifier
                        .size(PillHeight)
                        .clip(CircleShape)
                        .clickable(onClickLabel = stringResource(R.string.open_profile), onClick = onOpenProfile),
                ) {
                    ChatAvatar(chat, size = PillHeight)
                    if (chat.autoDeleteTime > 0) {
                        Icon(
                            painterResource(R.drawable.ic_timer),
                            contentDescription = stringResource(R.string.auto_delete_enabled),
                            modifier = Modifier.align(Alignment.BottomEnd).size(16.dp)
                                .background(ReachTheme.colors.cell, CircleShape).padding(2.dp),
                            tint = ReachTheme.colors.accent,
                        )
                    }
                }
            }
        },
    )
}

/** Что можно делать с сообщениями в ленте: меню, ответ, переход к исходному. */
internal class MessageInteractions(
    /** Открытое сейчас меню. */
    val menu: MessageMenu?,
    val onOpenMenu: (Message) -> Unit,
    val onDismissMenu: () -> Unit,
    /** Поставить или снять реакцию (меню, чип под сообщением). */
    val onReact: (Message, ReactionKey) -> Unit,
    /** Двойной тап по сообщению — реакция по умолчанию. */
    val onDoubleTap: (Message) -> Unit,
    /** Закрепить (`true`) или открепить сообщение. */
    val onPin: (Message, Boolean) -> Unit,
    /** `null` — писать нельзя, ответить тоже. */
    val onReply: ((Message) -> Unit)?,
    val onEdit: (Message) -> Unit,
    val onDelete: (MessageMenu) -> Unit,
    val onForward: (Message) -> Unit,
    /** Тап по источнику пересланного: чат или канал. */
    val onOpenChat: (Long) -> Unit,
    /** Выбранные сообщения; не пусто — режим выбора: тап отмечает, свайп и меню выключены. */
    val selection: Set<Long>,
    val onToggleSelect: (Message) -> Unit,
    val onStartSelection: (MessageMenu) -> Unit,
    /** Тап по фото или видео: полноэкранный просмотр с листанием по [items]. */
    val onOpenMedia: (items: List<ViewerItem>, index: Int) -> Unit,
    /** Прогресс загрузки своего отправляющегося файла. */
    val uploadProgress: (TdFile) -> Flow<Float>,
    val onCancelSending: (Message) -> Unit,
    /** Состояние скачиваемых документов по id файла. */
    val downloads: Map<Int, FileState>,
    val onDocumentClick: (DocumentInfo) -> Unit,
    /** Исходные сообщения ответов вне загруженного отрезка (см. [ChatHistory.replied]). */
    val replied: Map<Long, Message?>,
    val onJumpTo: (Long) -> Unit,
    val scrollTarget: Long?,
    val onScrolledToTarget: () -> Unit,
    /** Тап по стикеру: название пака. */
    val onStickerClick: (StickerInfo) -> Unit = {},
    /** «Перезвонить» в пузыре звонка (#412). */
    val onCallBack: (video: Boolean) -> Unit = {},
    /** Что играет в аудиоплеере (только этот чат). */
    val audio: AudioState = AudioState(),
    val onAudioToggle: (Message) -> Unit = {},
    val onAudioSeek: (Float) -> Unit = {},
    /** Эффект своей реакции: (сообщение, реакция). */
    val reactionEffect: Pair<Long, ReactionKey>? = null,
    val onReactionEffectDone: () -> Unit = {},
    /** Эффекты больших эмодзи по тапу (своему или собеседника). */
    val emojiEffects: List<EmojiEffect> = emptyList(),
    val onAnimatedEmojiClick: (Message) -> Unit = {},
    val onEmojiEffectShown: (EmojiEffect) -> Unit = {},
    val onEmojiEffectDone: (EmojiEffect) -> Unit = {},
    /** Голос в опросе: номера вариантов. */
    val onVote: (Message, List<Int>) -> Unit = { _, _ -> },
    val onShowVoters: (Message, io.github.iufb.reach.chats.PollOptionInfo) -> Unit = { _, _ -> },
    val onRetractVote: (Message) -> Unit = {},
    val onStopPoll: (Message) -> Unit = {},
    /** «Установить как шрифт» у документа .ttf/.otf. */
    val onInstallFont: (Message) -> Unit = {},
    /** Плашка комментариев под постом канала; `null` — уже в треде. */
    val onOpenComments: ((Message) -> Unit)? = null,
    /** Аватарки комментаторов. */
    val senders: Map<Sender, SenderInfo> = emptyMap(),
    /** Права сервера на правку (свайп вправо, #494). */
    val canEdit: suspend (Message) -> Boolean = { false },
    /** Расшифровки голосовых и кружков по id файла (#568). */
    val transcripts: Map<Int, io.github.iufb.reach.ai.Transcript> = emptyMap(),
    /** «→А» и пункт «Расшифровать»; `null` — Расшифровка недоступна. */
    val onTranscribe: ((Message) -> Unit)? = null,
    /** «AI-лаборатория» на истории до сообщения (#558, debug); `null` — пункта нет. */
    val onOpenAiLab: ((Message) -> Unit)? = null,
) {
    /** Меню, если оно открыто именно для [message]. */
    fun menuFor(message: Message): MessageMenu? = menu?.takeIf { it.message.id == message.id }

    /** Ответ свайпом: только на уже отправленные сообщения и если писать можно. */
    fun replyAction(message: Message): (() -> Unit)? {
        if (selection.isNotEmpty()) return null
        val reply = onReply ?: return null
        return if (message.sendingState == null) ({ reply(message) }) else null
    }

    /** Правка свайпом вправо: своё отправленное сообщение с текстом или подписью; права проверит [canEdit]. */
    fun editAction(message: Message): (() -> Unit)? {
        if (selection.isNotEmpty() || !message.isOutgoing || message.sendingState != null) return null
        if (message.content.editableText() == null) return null
        return { onEdit(message) }
    }
}

/** Когда никто ничего не делает: статус собеседника, участники группы, подписчики канала. */
@Composable
private fun headerSubtitle(chat: Chat, header: HeaderInfo): String = when (chat.kind) {
    ChatKind.Private, ChatKind.Secret -> if (header.isBot) {
        stringResource(R.string.status_bot)
    } else {
        header.userStatus?.let { userStatusText(it) } ?: stringResource(R.string.chat_kind_private)
    }
    ChatKind.Group -> if (header.memberCount > 0) {
        val members = pluralStringResource(R.plurals.members, header.memberCount, header.memberCount)
        if (header.onlineCount > 1) stringResource(R.string.group_online, members, header.onlineCount) else members
    } else {
        stringResource(R.string.chat_kind_group)
    }
    ChatKind.Channel -> if (header.memberCount > 0) {
        pluralStringResource(R.plurals.subscribers, header.memberCount, header.memberCount)
    } else {
        stringResource(R.string.chat_kind_channel)
    }
}

/** Элементы ленты снизу вверх: сообщения и разделитель «Непрочитанные». */
private sealed interface Item {
    val key: Any

    /**
     * Сообщение или альбом. У альбома [message] — самое старое из загруженных (к нему подпись и ответ),
     * [album] — все его сообщения от старых к новым; у обычного сообщения — только оно само.
     */
    /**
     * [tail] — последнее (нижнее) в серии от одного отправителя: у пузыря хвостик.
     * [groupStart] — первое (верхнее) в серии: над ним отступ побольше.
     */
    data class Msg(
        val message: Message,
        val showSender: Boolean,
        val album: List<Message> = listOf(message),
        val tail: Boolean = true,
        val groupStart: Boolean = true,
    ) : Item {
        // Ключ — стабильный [Message.listKey], а не id: после отправки id меняется (#295)
        override val key: Any get() = message.listKey
    }

    /** Плашка дня над сообщениями этого дня. */
    data class Day(val day: LocalDate) : Item {
        override val key: Any get() = "day-${day.toEpochDay()}"
    }

    data object UnreadDivider : Item {
        override val key: Any get() = "unread"
    }
}

/** Вид заглушек ленты: комментарии, посты канала или обычная переписка. */
private fun skeletonFeed(chat: Chat?, comments: Boolean): SkeletonFeed = when {
    comments -> SkeletonFeed.Comments
    chat?.kind == ChatKind.Channel -> SkeletonFeed.Channel
    else -> SkeletonFeed.Chat
}

private fun buildItems(state: ChatHistory.State, isGroup: Boolean, zone: ZoneId = ZoneId.systemDefault()): List<Item> = buildList {
    val messages = state.messages
    fun day(m: Message) = Dates.at(m.date.toLong(), zone).toLocalDate()
    // Одна серия: тот же отправитель и направление, тот же день, не служебное
    fun sameSeries(a: Message?, b: Message) = a != null && a.sender == b.sender && a.isOutgoing == b.isOutgoing &&
        a.content !is MessageBody.Service && b.content !is MessageBody.Service && day(a) == day(b)
    var i = 0
    while (i < messages.size) {
        // Сообщения альбома идут подряд; лента — от новых к старым
        var end = i + 1
        val albumId = messages[i].mediaAlbumId
        if (albumId != 0L) while (end < messages.size && messages[end].mediaAlbumId == albumId) end++
        val group = messages.subList(i, end)
        val message = group.last()
        val older = messages.getOrNull(end)
        val newer = messages.getOrNull(i - 1)
        // В группе имя автора — над первым сообщением серии
        val showSender = isGroup && !message.isOutgoing && !sameSeries(older, message)
        add(Item.Msg(message, showSender, group.reversed(), tail = !sameSeries(newer, group.first()), groupStart = !sameSeries(older, message)))
        if (group.any { it.id == state.firstUnreadId }) add(Item.UnreadDivider)
        // Плашка дня — над первым сообщением дня; у самого старого — только когда история загружена до начала
        if (older?.let { day(it) != day(message) } ?: state.reachedOldest) add(Item.Day(day(message)))
        i = end
    }
}

@Composable
private fun MessageList(
    chat: Chat,
    state: ChatHistory.State,
    senders: Map<Sender, SenderInfo>,
    interactions: MessageInteractions,
    onLoadOlder: () -> Unit,
    onLoadNewer: () -> Unit,
    onVisibleMessagesChange: (List<Long>) -> Unit,
    modifier: Modifier,
    contentPadding: PaddingValues,
    threadRoot: List<Message> = emptyList(),
    comments: Boolean = false,
    unread: Int = 0,
    onJumpToLatest: () -> Unit = {},
) {
    val isChannel = chat.kind == ChatKind.Channel
    val items = buildItems(state, isGroup = chat.kind == ChatKind.Group)
    val listState = rememberLazyListState()
    val byId = remember(state.messages) { state.messages.associateBy { it.id } }
    ScrollToUnreadOnce(listState, items)
    FollowNewMessages(listState, state)
    FollowPlayingMessage(listState, items, interactions.audio.track)
    // Сообщение, к которому перешли: кратко подсвечивается (#220)
    var flashId by remember { mutableStateOf<Long?>(null) }
    ScrollToTarget(listState, items, interactions.scrollTarget, interactions.onScrolledToTarget) { flashId = it }
    LaunchedEffect(flashId) {
        if (flashId == null) return@LaunchedEffect
        delay(FLASH_MS)
        flashId = null
    }
    val visibleChanged by rememberUpdatedState(onVisibleMessagesChange)
    // Ключ элемента — не id сообщения (#295), а у альбома видны все его сообщения
    val idsByKey by rememberUpdatedState(
        items.filterIsInstance<Item.Msg>().associate { it.key to it.album.map(Message::id) },
    )
    LaunchedEffect(listState) {
        // Разделитель и загрузчик в карте не значатся и отсеиваются
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.flatMap { info -> idsByKey[info.key].orEmpty() }
        }
            .distinctUntilChanged()
            .collect { visibleChanged(it) }
    }
    PagingEffects(listState, state, onLoadOlder, onLoadNewer)
    // С задержкой: в коротком чате история догружается сразу, и заглушки сверху не мигают
    val loadingOlder = rememberSkeletonVisible(!state.reachedOldest)
    // Кнопка «вниз» (#434): видна, пока лента отлистана от новых или их конец ещё не загружен
    val awayPx = with(LocalDensity.current) { SCROLL_BUTTON_AWAY.toPx() }
    val away by remember(listState) { derivedStateOf { listState.isAwayFromNewest(awayPx) } }
    val scope = rememberCoroutineScope()
    // Нажали, когда конец истории не загружен: крутим вниз, как только он придёт
    var awaitingLatest by remember { mutableStateOf(false) }
    LaunchedEffect(awaitingLatest, state.reachedNewest) {
        if (!awaitingLatest || !state.reachedNewest) return@LaunchedEffect
        awaitingLatest = false
        listState.scrollToNewest()
    }
    Box(Modifier.fillMaxSize()) {
    // reverseLayout: индекс 0 — самое новое сообщение, внизу экрана
    CompositionLocalProvider(
        LocalListTopInset provides contentPadding.calculateTopPadding(),
        LocalReactionSenders provides senders,
    ) {
    LazyColumn(
        state = listState,
        modifier = modifier,
        reverseLayout = true,
        contentPadding = contentPadding,
        // Bottom: при малом числе сообщений они у поля ввода, а не под шапкой (#213)
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Bottom),
    ) {
        items(items, key = { it.key }) { item ->
            val flashing = flashId != null && item is Item.Msg && item.album.any { it.id == flashId }
            val flash by animateColorAsState(
                if (flashing) ReachTheme.colors.accent.copy(alpha = FLASH_ALPHA) else Color.Transparent,
                animationSpec = tween(FLASH_FADE_MS),
                label = "flash",
            )
            Box(Modifier.fillMaxWidth().background(flash)) {
            when (item) {
                is Item.Msg -> when {
                    item.message.content is MessageBody.Service -> ServiceMessage(item.message.content)
                    isChannel -> ChannelPost(item.message, interactions, item.album) {
                        ForwardHeader(item.message, senders, interactions)
                        ReplyHeader(item.message, byId, senders, interactions)
                    }
                    else -> MessageBubble(
                        item.message,
                        sender = if (item.showSender) senders[item.message.sender] else null,
                        interactions = interactions,
                        album = item.album,
                        tail = item.tail,
                        groupStart = item.groupStart,
                        read = item.message.id <= chat.lastReadOutboxMessageId,
                    ) {
                        ForwardHeader(item.message, senders, interactions)
                        ReplyHeader(item.message, byId, senders, interactions)
                    }
                }
                Item.UnreadDivider -> UnreadDivider()
                is Item.Day -> DayChip(item.day)
            }
            }
        }
        // Пост, который комментируют, — над всеми комментариями
        if (state.reachedOldest && threadRoot.isNotEmpty()) {
            item(key = "thread-start") { ThreadStartDivider() }
            item(key = "thread-root") {
                val root = threadRoot.first()
                MessageBubble(root, sender = senders[root.sender], interactions = interactions, album = threadRoot) {
                    ForwardHeader(root, senders, interactions)
                }
            }
        }
        if (loadingOlder) {
            // Подгрузка старых: пузыри-заглушки над лентой
            items(LOAD_OLDER_SKELETONS, key = { "loading:$it" }, contentType = { "skeleton" }) { index ->
                SkeletonBubbleRow(index + 1, skeletonFeed(chat, comments))
            }
        }
    }
    }
    ScrollToBottomButton(
        visible = state.opened && (away || !state.reachedNewest),
        unread = unread,
        onClick = {
            if (state.reachedNewest) {
                scope.launch { listState.scrollToNewest() }
            } else {
                awaitingLatest = true
                onJumpToLatest()
            }
        },
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 8.dp)
            // Отступ читается при размещении: кнопка едет за полем ввода без перекомпозиции (#590)
            .offset { IntOffset(0, -(contentPadding.calculateBottomPadding() + 4.dp).roundToPx()) },
    )
    // Играющий кружок ушёл из ленты — плавающий круг поверх неё (#515)
    val playingNote = interactions.audio.track?.takeIf { it.isVideoNote }?.messageId
    val noteIndex = remember(items, playingNote) {
        if (playingNote == null) -1 else items.indexOfFirst { it is Item.Msg && it.album.any { m -> m.id == playingNote } }
    }
    FloatingNote(listState, noteIndex, interactions.audio, contentPadding, onOpen = interactions.onJumpTo)
    }
}

/** «Переслано от …»; тап открывает исходный чат или канал, если он известен. */
@Composable
private fun ForwardHeader(message: Message, senders: Map<Sender, SenderInfo>, interactions: MessageInteractions) {
    val author = message.forwardedFrom ?: return
    val source = ((author as? MessageAuthor.Known)?.sender as? Sender.Chat)?.id?.takeIf { Sender.Chat(it) in senders }
    val name = when (author) {
        is MessageAuthor.Known -> senders[author.sender]?.name.orEmpty().ifBlank { stringResource(R.string.chat_deleted_account) }
        is MessageAuthor.Hidden -> author.name
    }
    Text(
        stringResource(R.string.forwarded_from, name),
        modifier = Modifier
            .padding(bottom = 2.dp)
            .then(if (source != null) Modifier.clickable { interactions.onOpenChat(source) } else Modifier),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Блок ответа над текстом сообщения; тап ведёт к исходному. */
@Composable
private fun ReplyHeader(
    message: Message,
    loaded: Map<Long, Message>,
    senders: Map<Sender, SenderInfo>,
    interactions: MessageInteractions,
) {
    val reply = message.replyTo ?: return
    val inChat = !reply.isExternal
    val original = if (inChat) loaded[reply.messageId] ?: interactions.replied[reply.messageId] else null
    val resolved = !inChat || reply.messageId in loaded || reply.messageId in interactions.replied
    ReplyBlock(reply, original, resolved, senders) {
        if (inChat && original != null) interactions.onJumpTo(reply.messageId)
    }
}

/**
 * Переход к сообщению (тап по ответу, результат поиска): когда оно появилось в ленте, ставим его
 * по центру экрана и отдаём в [onArrived] — там его подсвечивают (#220).
 */
@Composable
private fun ScrollToTarget(
    listState: LazyListState,
    items: List<Item>,
    target: Long?,
    onDone: () -> Unit,
    onArrived: (Long) -> Unit,
) {
    val done by rememberUpdatedState(onDone)
    val arrived by rememberUpdatedState(onArrived)
    LaunchedEffect(target, items) {
        if (target == null) return@LaunchedEffect
        val index = items.indexOfFirst { it is Item.Msg && it.album.any { m -> m.id == target } }
        if (index < 0) return@LaunchedEffect
        listState.animateScrollToItem(index)
        // Смещения считаются от начала ленты (у reverseLayout — снизу); сдвигаем центр элемента в центр экрана
        val info = listState.layoutInfo
        info.visibleItemsInfo.firstOrNull { it.index == index }?.let { item ->
            val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2
            listState.animateScrollBy((item.offset + item.size / 2 - viewportCenter).toFloat())
        }
        arrived(target)
        done()
    }
}

/**
 * Очередь перешла к следующему голосовому или кружку (#511): если его не видно целиком, докручиваем
 * ленту так, чтобы оно встало по центру. Первый запуск — по тапу, сообщение и так на экране.
 */
@Composable
private fun FollowPlayingMessage(listState: LazyListState, items: List<Item>, track: AudioTrack?) {
    val playing = track?.takeIf { it.isMessageMedia }?.messageId
    var previous by remember { mutableStateOf(playing) }
    val currentItems by rememberUpdatedState(items)
    LaunchedEffect(playing) {
        val before = previous
        previous = playing
        if (playing == null || before == null || playing == before) return@LaunchedEffect
        val index = currentItems.indexOfFirst { it is Item.Msg && it.album.any { m -> m.id == playing } }
        if (index < 0) return@LaunchedEffect
        val info = listState.layoutInfo
        val shown = info.visibleItemsInfo.firstOrNull { it.index == index }
        if (shown != null && shown.offset >= info.viewportStartOffset && shown.offset + shown.size <= info.viewportEndOffset) {
            return@LaunchedEffect
        }
        listState.animateScrollToItem(index)
        val after = listState.layoutInfo
        after.visibleItemsInfo.firstOrNull { it.index == index }?.let { item ->
            val viewportCenter = (after.viewportStartOffset + after.viewportEndOffset) / 2
            listState.animateScrollBy((item.offset + item.size / 2 - viewportCenter).toFloat())
        }
    }
}

private const val FLASH_MS = 1200L
private const val FLASH_FADE_MS = 400
private const val FLASH_ALPHA = 0.22f

/** Открыли с непрочитанного — прокручиваем так, чтобы разделитель оказался у верхнего края. */
@Composable
private fun ScrollToUnreadOnce(listState: LazyListState, items: List<Item>) {
    var done by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(items.isNotEmpty()) {
        if (done || items.isEmpty()) return@LaunchedEffect
        done = true
        val divider = items.indexOf(Item.UnreadDivider)
        if (divider < 0) return@LaunchedEffect
        listState.scrollToItem(divider)
        // Сейчас разделитель у нижнего края; сдвигаем ленту к новым на высоту экрана
        listState.scrollBy(-listState.layoutInfo.viewportSize.height * UNREAD_TOP_FRACTION)
    }
}

private const val UNREAD_TOP_FRACTION = 0.85f

/**
 * Новое сообщение внизу: если пользователь был у конца ленты — докручиваем к нему,
 * если читает историю выше — не мешаем.
 */
@Composable
private fun FollowNewMessages(listState: LazyListState, state: ChatHistory.State) {
    val messages = state.messages
    val newestId = messages.firstOrNull()?.id
    var previousNewestId by remember { mutableStateOf(newestId) }
    var previousReachedNewest by remember { mutableStateOf(state.reachedNewest) }
    LaunchedEffect(newestId) {
        val previous = previousNewestId
        // Новые снизу при недогруженном конце — это страница loadNewer, а не живое сообщение: не крутим
        val live = previousReachedNewest
        previousNewestId = newestId
        previousReachedNewest = state.reachedNewest
        if (!live || previous == null || newestId == null || newestId <= previous) return@LaunchedEffect
        // Лента держит позицию по ключу видимого элемента, поэтому сейчас индекс сдвинут на число новых
        val added = messages.indexOfFirst { it.id <= previous }.takeIf { it >= 0 } ?: messages.size
        // Своё сообщение показываем всегда, чужое — только если пользователь был внизу
        if (messages.first().isOutgoing || listState.firstVisibleItemIndex <= added) listState.animateScrollToItem(0)
    }
}

@Composable
private fun PagingEffects(
    listState: LazyListState,
    state: ChatHistory.State,
    onLoadOlder: () -> Unit,
    onLoadNewer: () -> Unit,
    threshold: Int = 10,
) {
    val older by rememberUpdatedState(onLoadOlder)
    val newer by rememberUpdatedState(onLoadNewer)
    LaunchedEffect(listState, state.reachedOldest) {
        if (state.reachedOldest) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount to (last >= info.totalItemsCount - threshold)
        }.distinctUntilChanged().filter { it.second }.collect { older() }
    }
    LaunchedEffect(listState, state.reachedNewest) {
        if (state.reachedNewest) return@LaunchedEffect
        snapshotFlow {
            listState.layoutInfo.totalItemsCount to (listState.firstVisibleItemIndex < threshold)
        }.distinctUntilChanged().filter { it.second }.collect { newer() }
    }
}

@Composable
private fun MessageBubble(
    message: Message,
    sender: SenderInfo?,
    interactions: MessageInteractions,
    album: List<Message>,
    tail: Boolean = true,
    groupStart: Boolean = true,
    /** Исходящее прочитано собеседником: две галочки. */
    read: Boolean = false,
    reply: @Composable () -> Unit,
) {
    val colors = ReachTheme.colors
    val outgoing = message.isOutgoing
    // Стикер рисуется без пузыря: прозрачный фон, время — на плашке
    val bare = album.size <= 1 && message.content.isBare()
    val bubbleShape = BubbleShape(outgoing, tail)
    val swipe = rememberMessageSwipe()
    val flight = LocalEditFlight.current
    // Содержимое пузыря: отсюда текст улетает в поле ввода при правке свайпом (#496)
    val content = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val edit = interactions.editAction(message)?.let { action ->
        {
            val body = message.content
            if (flight != null && body is MessageBody.Text && !bare) flight.launch(body.text.text, content[0])
            action()
        }
    }
    // Эффекты реакций и эмодзи выходят за пузырь — рисуем элемент поверх соседей
    val hasEffect = interactions.reactionEffect?.first == message.id || interactions.emojiEffects.any { it.messageId == message.id }
    // Время и галочки в последней строке текста, если там есть место (как в Telegram iOS), иначе
    // сразу под текстом — раскладывает TextWithMeta (#591)
    val body = message.content
    val inlineMeta = !bare && album.size <= 1 && body is MessageBody.Text && body.preview == null &&
        body.bigEmojiCount() == 0 && message.reactions.isEmpty()
    CompositionLocalProvider(LocalBubbleStyle provides colors.bubbleStyle(outgoing)) {
    Row(
        modifier = Modifier
            .zIndex(if (hasEffect) 1f else 0f)
            .fillMaxWidth()
            .selectionHighlight(message, interactions, highlight = false)
            .swipeActions(swipe, interactions.replyAction(message), edit) { interactions.canEdit(message) }
            .padding(start = 6.dp, end = 6.dp, top = if (groupStart) SERIES_GAP else 0.dp),
        // В режиме выбора кружок слева, а исходящие остаются у правого края
        horizontalArrangement = when {
            interactions.selection.isNotEmpty() && outgoing -> Arrangement.SpaceBetween
            outgoing -> Arrangement.End
            else -> Arrangement.Start
        },
    ) {
        AnimatedVisibility(
            visible = interactions.selection.isNotEmpty(),
            modifier = Modifier.align(Alignment.CenterVertically),
            enter = expandHorizontally() + fadeIn(),
            exit = shrinkHorizontally() + fadeOut(),
        ) {
            SelectionCheck(message.id in interactions.selection)
        }
        Box(contentAlignment = Alignment.Center) {
            BubbleColumn(
                modifier = Modifier
                    // Играющий кружок увеличивается почти на всю ширину экрана (#512)
                    .widthIn(max = if (message.content is MessageBody.VideoNote) Dp.Unspecified else 320.dp)
                    // Пузырь шире текста (цитата, имя, «Переслано от») — время всё равно в правом углу:
                    // колонка по самому широкому, текст растягивается до неё. Только для текста: у медиа
                    // замер intrinsic не везде поддержан, а время и так отдельной строкой справа
                    .then(if (inlineMeta) Modifier.width(IntrinsicSize.Max) else Modifier)
                    .menuAnchor(message)
                    .then(
                        if (bare) {
                            Modifier
                        } else {
                            Modifier
                                .swipeGhost(swipe, bubbleShape, if (outgoing) colors.bubbleOutgoingMeta else colors.bubbleIncomingMeta)
                                .clip(bubbleShape)
                        },
                    )
                    .background(
                        when {
                            bare -> Color.Transparent
                            outgoing -> colors.bubbleOutgoing
                            else -> colors.bubbleIncoming
                        },
                    )
                    .messageLongPress(message, interactions)
                    // Со стороны хвостика тело пузыря отступает на TailWidth — там место под него.
                    // Без пузыря (стикер, кружок, крупные эмодзи) — отступ, при котором время с галочками
                    // встаёт на ту же вертикаль, что у пузырей: у пилюли времени свой отступ BARE_META_INSET (#446)
                    .padding(
                        start = if (bare) (if (outgoing) 0.dp else TailWidth) else if (outgoing) 10.dp else 10.dp + TailWidth,
                        end = if (bare) (if (outgoing) 10.dp + TailWidth - BARE_META_INSET else 0.dp) else if (outgoing) 10.dp + TailWidth else 10.dp,
                        top = if (bare) 2.dp else 6.dp,
                        bottom = if (bare) 2.dp else 5.dp,
                    )
                    .onPlaced { content[0] = it },
            ) {
                if (sender != null) {
                    Text(
                        sender.name.ifBlank { stringResource(R.string.chat_deleted_account) },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accent,
                    )
                }
                reply()
                val metaColor = when {
                    bare -> colors.onServiceBubble
                    outgoing -> colors.bubbleOutgoingMeta
                    else -> colors.bubbleIncomingMeta
                }
                val timeLabel = messageTimeLabel(message)
                if (inlineMeta) {
                    // Время на последней строке или сразу под текстом, без пустой строки (#591)
                    TextWithMeta(
                        text = { modifier, onTextLayout ->
                            RichTextView((body as MessageBody.Text).text, modifier, onTextLayout = onTextLayout)
                        },
                        meta = { modifier -> MessageMeta(timeLabel, message, outgoing, read, metaColor, modifier) },
                        modifier = Modifier.fillMaxWidth(),
                        gap = META_SPACING,
                    )
                } else {
                    if (album.size > 1) AlbumContent(album, interactions) else MessageContent(message, interactions)
                    if (bare) {
                        ReactionChips(message.reactions, onClick = reactionClick(message, interactions))
                        MessageMeta(
                            timeLabel, message, outgoing, read, metaColor,
                            Modifier
                                .bubbleFooter()
                                .wrapContentWidth(Alignment.End)
                                .background(colors.serviceBubble, CircleShape)
                                .padding(horizontal = BARE_META_INSET, vertical = 2.dp),
                        )
                    } else {
                        // Чипы и время одним рядом, время у правого края пузыря (#588)
                        ReactionsWithMeta(
                            chips = { ReactionChipList(message.reactions, reactionClick(message, interactions)) },
                            meta = { modifier -> MessageMeta(timeLabel, message, outgoing, read, metaColor, modifier) },
                            modifier = Modifier.bubbleFooter(),
                            metaGap = META_SPACING,
                        )
                    }
                }
            }
            // Эффект своей реакции — поверх пузыря, не меняя его размер
            interactions.reactionEffect?.takeIf { it.first == message.id }?.let { (_, key) ->
                ReactionEffect(
                    key,
                    onDone = interactions.onReactionEffectDone,
                    modifier = Modifier
                        .matchParentSize()
                        .wrapContentSize(unbounded = true)
                        .size(180.dp),
                )
            }
        }
    }
    }
}

/**
 * В режиме выбора тап по строке отмечает сообщение. Пузыри отмечаются кружком слева ([SelectionCheck]);
 * [highlight] — подсветка на всю ширину для постов канала, у которых кружку нет места.
 */
@Composable
private fun Modifier.selectionHighlight(message: Message, interactions: MessageInteractions, highlight: Boolean): Modifier {
    if (interactions.selection.isEmpty()) return this
    val selected = message.id in interactions.selection
    return this
        .then(if (highlight && selected) Modifier.background(ReachTheme.colors.accent.copy(alpha = SELECTED_ALPHA)) else Modifier)
        .clickable(remember { MutableInteractionSource() }, indication = null) { interactions.onToggleSelect(message) }
}

private const val SELECTED_ALPHA = 0.18f

/** Долгое нажатие на сообщение открывает меню действий. */
@Composable
private fun Modifier.messageLongPress(
    message: Message,
    interactions: MessageInteractions,
    /** Свой источник нажатий без ряби: элемент сам показывает нажатие (кружок сжимается). */
    pressSource: MutableInteractionSource? = null,
    onClick: () -> Unit = {},
): Modifier {
    val haptics = LocalHapticFeedback.current
    val selecting = interactions.selection.isNotEmpty()
    return combinedClickable(
        interactionSource = pressSource,
        indication = if (pressSource != null) null else LocalIndication.current,
        onClick = { if (selecting) interactions.onToggleSelect(message) else onClick() },
        onDoubleClick = if (selecting) null else ({ interactions.onDoubleTap(message) }),
        onLongClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            if (selecting) interactions.onToggleSelect(message) else interactions.onOpenMenu(message)
        },
    )
}

/** В режиме выбора чипы не нажимаются: тап отмечает сообщение. */
private fun reactionClick(message: Message, interactions: MessageInteractions): ((ReactionKey) -> Unit)? =
    if (interactions.selection.isEmpty()) ({ key -> interactions.onReact(message, key) }) else null

/** Время и статус отправки внутри пузыря. */
@Composable
private fun MessageMeta(time: String, message: Message, outgoing: Boolean, read: Boolean, color: Color, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(META_GAP), verticalAlignment = Alignment.CenterVertically) {
        Text(time, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
        if (outgoing) SendingStatus(message.sendingState, read, color)
    }
}

/** Отправляется — часы, ошибка — «!», отправлено — галочка, прочитано — две. */
@Composable
private fun SendingStatus(state: SendingState?, read: Boolean, tint: Color) {
    val (icon, description) = when {
        state == SendingState.Pending -> R.drawable.ic_schedule to R.string.chat_status_sending
        state == SendingState.Failed -> null to R.string.chat_status_failed
        read -> R.drawable.ic_check_double to R.string.message_read
        else -> R.drawable.ic_check to R.string.chat_status_sent
    }
    if (icon == null) {
        Text("!", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = ReachTheme.colors.destructive)
        return
    }
    Icon(painterResource(icon), stringResource(description), Modifier.size(STATUS_ICON), tint = tint)
}

/**
 * Пост канала как в Telegram iOS (#392): входящий пузырь по ширине содержимого (не на весь экран),
 * внизу справа подпись автора, 👁 с коротким числом просмотров и время; справа от пузыря — круглая
 * «Поделиться» (пересылка). В режиме выбора — кружок слева, как у обычных пузырей.
 */
@Composable
private fun ChannelPost(
    message: Message,
    interactions: MessageInteractions,
    album: List<Message>,
    reply: @Composable () -> Unit,
) {
    val colors = ReachTheme.colors
    val selecting = interactions.selection.isNotEmpty()
    val swipe = rememberMessageSwipe()
    CompositionLocalProvider(LocalBubbleStyle provides colors.bubbleStyle(outgoing = false)) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectionHighlight(message, interactions, highlight = false)
            .swipeActions(swipe, interactions.replyAction(message), interactions.editAction(message)) { interactions.canEdit(message) }
            .padding(start = 6.dp, end = 6.dp, top = SERIES_GAP),
        verticalAlignment = Alignment.Bottom,
    ) {
        AnimatedVisibility(
            visible = selecting,
            modifier = Modifier.align(Alignment.CenterVertically),
            enter = expandHorizontally() + fadeIn(),
            exit = shrinkHorizontally() + fadeOut(),
        ) {
            SelectionCheck(message.id in interactions.selection)
        }
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .widthIn(max = CHANNEL_POST_MAX)
                .menuAnchor(message)
                .swipeGhost(swipe, BubbleShape(outgoing = false, tail = true), colors.bubbleIncomingMeta)
                .clip(BubbleShape(outgoing = false, tail = true))
                .background(colors.bubbleIncoming)
                .messageLongPress(message, interactions)
                .padding(start = 10.dp + TailWidth, end = 10.dp, top = 6.dp, bottom = 5.dp),
        ) {
            reply()
            if (album.size > 1) AlbumContent(album, interactions) else MessageContent(message, interactions)
            ReactionChips(message.reactions, onClick = reactionClick(message, interactions))
            PostFooter(message, Modifier.align(Alignment.End).padding(top = 2.dp))
            val openComments = interactions.onOpenComments
            if (message.hasComments && openComments != null && !selecting) {
                CommentsBar(message, interactions.senders) { openComments(message) }
            }
        }
        if (!selecting) {
            Spacer(Modifier.width(6.dp))
            ShareButton { interactions.onForward(message) }
        }
    }
    }
}

/** Подвал поста: подпись автора, 👁 и короткое число просмотров, время — цветом меты пузыря. */
@Composable
private fun PostFooter(message: Message, modifier: Modifier = Modifier) {
    val meta = ReachTheme.colors.bubbleIncomingMeta
    val style = MaterialTheme.typography.labelSmall
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (message.authorSignature.isNotBlank()) {
            Text(
                message.authorSignature,
                modifier = Modifier.widthIn(max = SIGNATURE_MAX),
                style = style,
                color = meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (message.viewCount > 0) {
            Icon(
                painterResource(R.drawable.ic_views),
                contentDescription = pluralStringResource(R.plurals.views, message.viewCount, message.viewCount),
                modifier = Modifier.size(VIEWS_ICON),
                tint = meta,
            )
            Text(compactCount(message.viewCount), style = style, color = meta)
        }
        Text(messageTimeLabel(message), style = style, color = meta)
    }
}

/** Круглая «Поделиться» справа от поста, как в Telegram iOS: открывает пересылку. */
@Composable
private fun ShareButton(onClick: () -> Unit) {
    val colors = ReachTheme.colors
    Box(
        Modifier
            .size(SHARE_BUTTON)
            .clip(CircleShape)
            .background(colors.serviceBubble)
            .clickable(onClickLabel = stringResource(R.string.message_action_forward), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_share),
            contentDescription = stringResource(R.string.message_action_forward),
            modifier = Modifier.size(SHARE_ICON),
            tint = colors.onServiceBubble,
        )
    }
}

/** Число просмотров коротко, как в Telegram: 999, 1,2K, 15K, 1,5M (дробная часть — одна цифра, без «,0»). */
internal fun compactCount(n: Int): String {
    fun short(value: Double, suffix: String): String {
        val text = if (value < 10) java.text.DecimalFormat("0.#").format(Math.floor(value * 10) / 10) else value.toInt().toString()
        return text + suffix
    }
    return when {
        n < 1_000 -> n.toString()
        n < 1_000_000 -> short(n / 1_000.0, "K")
        else -> short(n / 1_000_000.0, "M")
    }
}

/** Пост не шире обычного пузыря с запасом под картинки; справа остаётся место под «Поделиться». */
private val CHANNEL_POST_MAX = 340.dp
private val SIGNATURE_MAX = 140.dp
private val VIEWS_ICON = 13.dp
private val SHARE_BUTTON = 32.dp
private val SHARE_ICON = 18.dp

/** «N комментариев» с аватарками последних комментаторов; тап открывает тред. */
@Composable
private fun CommentsBar(message: Message, senders: Map<Sender, SenderInfo>, onClick: () -> Unit) {
    androidx.compose.material3.HorizontalDivider(Modifier.padding(top = 8.dp))
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        message.recentRepliers.take(3).forEachIndexed { i, sender ->
            val info = senders[sender]
            Avatar(
                info?.name.orEmpty(),
                info?.photo,
                info?.accentColorId ?: 0,
                modifier = Modifier.offset(x = (-8 * i).dp),
                size = 24.dp,
            )
        }
        if (message.recentRepliers.isNotEmpty()) Spacer(Modifier.width(4.dp))
        Text(
            if (message.replyCount > 0) {
                pluralStringResource(R.plurals.comments, message.replyCount, message.replyCount)
            } else {
                stringResource(R.string.comments_leave)
            },
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun MessageContent(
    message: Message,
    interactions: MessageInteractions,
) {
    when (val body = message.content) {
        is MessageBody.Text -> {
            val bigEmoji = body.bigEmojiCount()
            if (bigEmoji == 1 && body.text.spans.isEmpty()) {
                // Один эмодзи текстом — того же размера и там же, что анимированный: при подмене
                // (отправка, догрузка TGS) ничего не прыгает (#372)
                LoneEmoji(body.text.text.trim(), Modifier.messageLongPress(message, interactions))
            } else if (bigEmoji > 0) {
                // Только эмодзи — крупно и без пузыря, как большие анимированные
                val size = BIG_EMOJI_SP[bigEmoji - 1]
                RichTextView(
                    body.text,
                    Modifier.messageLongPress(message, interactions),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = size, lineHeight = size * 1.3f),
                    customEmojiEm = BIG_CUSTOM_EMOJI_EM,
                )
            } else {
                RichTextView(body.text)
                body.preview?.let { LinkPreviewCard(it) }
            }
        }
        is MessageBody.Photo -> {
            val spoiler = rememberMediaSpoiler(message.id, body.hasSpoiler)
            Box(contentAlignment = Alignment.Center) {
                PhotoThumbnail(
                    body.photo,
                    Modifier
                        .padding(vertical = 2.dp)
                        .mediaThumb(messageMediaKey(CHAT_MEDIA, message.id), corner = 8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .spoilerBlur(spoiler.hidden)
                        .messageLongPress(message, interactions) {
                            spoiler.open { interactions.onOpenMedia(listOf(ViewerItem.Photo(body.photo, messageMediaKey(CHAT_MEDIA, message.id))), 0) }
                        },
                )
                MediaSpoilerCover(spoiler.hidden, Modifier.matchParentSize().padding(vertical = 2.dp).clip(RoundedCornerShape(8.dp)))
                UploadOverlay(message, body.photo.full, interactions)
            }
            if (!body.caption.isBlank()) RichTextView(body.caption)
        }
        is MessageBody.Video -> {
            val spoiler = rememberMediaSpoiler(message.id, body.hasSpoiler)
            Box(contentAlignment = Alignment.Center) {
                VideoThumbnail(
                    body.video,
                    Modifier
                        .padding(vertical = 2.dp)
                        .mediaThumb(messageMediaKey(CHAT_MEDIA, message.id), corner = 8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .spoilerBlur(spoiler.hidden)
                        .messageLongPress(message, interactions) {
                            spoiler.open { interactions.onOpenMedia(listOf(ViewerItem.Video(body.video, messageMediaKey(CHAT_MEDIA, message.id))), 0) }
                        },
                )
                MediaSpoilerCover(spoiler.hidden, Modifier.matchParentSize().padding(vertical = 2.dp).clip(RoundedCornerShape(8.dp)))
                UploadOverlay(message, body.video.file, interactions)
            }
            if (!body.caption.isBlank()) RichTextView(body.caption)
        }
        is MessageBody.Voice -> {
            VoiceNoteView(
                body.voice,
                isListened = body.isListened || message.isOutgoing,
                playback = interactions.audio.takeIf { it.track?.messageId == message.id },
                onToggle = { interactions.onAudioToggle(message) },
                onSeek = interactions.onAudioSeek,
                modifier = Modifier.messageLongPress(message, interactions),
                transcript = interactions.transcripts[body.voice.file.id],
                onTranscribe = interactions.onTranscribe?.let { transcribe -> { transcribe(message) } },
            )
            if (!body.caption.isBlank()) RichTextView(body.caption)
        }
        is MessageBody.Audio -> {
            AudioRow(
                body.audio,
                playback = interactions.audio.takeIf { it.track?.messageId == message.id },
                onToggle = { interactions.onAudioToggle(message) },
                onSeek = interactions.onAudioSeek,
                modifier = Modifier.messageLongPress(message, interactions) { interactions.onAudioToggle(message) },
            )
            if (!body.caption.isBlank()) RichTextView(body.caption)
        }
        is MessageBody.AnimatedEmoji -> {
            val (replay, onReplay) = rememberReplay()
            val effects = interactions.emojiEffects.filter { it.messageId == message.id }
            // Тап собеседника: эмодзи проигрывается заново вместе с эффектом (свой тап уже перезапустил)
            val peerEffect = effects.lastOrNull { it.fromPeer }?.key
            LaunchedEffect(peerEffect) { if (peerEffect != null) onReplay() }
            Box {
                AnimatedEmojiView(
                    body.emoji,
                    body.animation,
                    replay,
                    Modifier.messageLongPress(message, interactions) {
                        onReplay()
                        interactions.onAnimatedEmojiClick(message)
                    },
                )
                for (effect in effects) {
                    key(effect.key) {
                        EmojiEffectView(
                            effect,
                            towardsStart = message.isOutgoing,
                            onShown = interactions.onEmojiEffectShown,
                            onDone = interactions.onEmojiEffectDone,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                }
            }
        }
        is MessageBody.VideoNote -> {
            // Тап — в общую очередь с голосовыми (#511): «просмотрено» шлёт плеер при старте
            val press = remember { MutableInteractionSource() }
            val noteTranscript = interactions.transcripts[body.note.file.id]
            Column {
                VideoNoteView(
                    body.note,
                    playback = interactions.audio.takeIf { it.track?.messageId == message.id },
                    isViewed = body.isViewed || message.isOutgoing,
                    pressSource = press,
                    modifier = Modifier.messageLongPress(message, interactions, press) { interactions.onAudioToggle(message) },
                    transcript = noteTranscript,
                    onTranscribe = interactions.onTranscribe?.let { transcribe -> { transcribe(message) } },
                )
                // Кружок без пузыря: Расшифровка — своим пузырём под ним (F1)
                if (noteTranscript != null && (noteTranscript.expanded || noteTranscript.running)) {
                    TranscriptBubble(noteTranscript, message.isOutgoing)
                }
            }
        }
        is MessageBody.Sticker -> StickerView(
            body.sticker,
            Modifier.messageLongPress(message, interactions) { interactions.onStickerClick(body.sticker) },
        )
        is MessageBody.Animation -> {
            val spoiler = rememberMediaSpoiler(message.id, body.hasSpoiler)
            Box(contentAlignment = Alignment.Center) {
                AnimationThumbnail(
                    body.animation,
                    Modifier
                        .padding(vertical = 2.dp)
                        .mediaThumb(messageMediaKey(CHAT_MEDIA, message.id), corner = 8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .spoilerBlur(spoiler.hidden)
                        .messageLongPress(message, interactions) {
                            spoiler.open { interactions.onOpenMedia(listOf(ViewerItem.Animation(body.animation, messageMediaKey(CHAT_MEDIA, message.id))), 0) }
                        },
                )
                MediaSpoilerCover(spoiler.hidden, Modifier.matchParentSize().padding(vertical = 2.dp).clip(RoundedCornerShape(8.dp)))
            }
            if (!body.caption.isBlank()) RichTextView(body.caption)
        }
        is MessageBody.Document -> {
            Box(contentAlignment = Alignment.CenterStart) {
                DocumentRow(
                    body.document,
                    interactions.downloads[body.document.file.id],
                    Modifier.messageLongPress(message, interactions) { interactions.onDocumentClick(body.document) },
                )
                UploadOverlay(message, body.document.file, interactions)
            }
            if (!body.caption.isBlank()) RichTextView(body.caption)
        }
        is MessageBody.Poll -> PollView(
            body.poll,
            onVote = { ids -> if (interactions.selection.isEmpty()) interactions.onVote(message, ids) },
            onShowVoters = { option -> interactions.onShowVoters(message, option) },
            modifier = Modifier.messageLongPress(message, interactions),
        )
        is MessageBody.Call -> CallMessageView(
            body,
            isOutgoing = message.isOutgoing,
            onCallBack = { if (interactions.selection.isEmpty()) interactions.onCallBack(body.isVideo) },
            modifier = Modifier.messageLongPress(message, interactions),
        )
        is MessageBody.Unsupported -> {
            UnsupportedStub(body.kind)
            if (!body.caption.isBlank()) RichTextView(body.caption)
        }
        // Служебные рисуются отдельно, без пузыря (ServiceMessage)
        is MessageBody.Service -> Text(serviceText(body), style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * Альбом: сетка до 10 элементов. 2 — в ряд, 3 — большой сверху и два под ним, 4 — 2×2,
 * дальше — ряд из двух и ряды по три. Подпись — первая непустая.
 */
@Composable
private fun AlbumContent(album: List<Message>, interactions: MessageInteractions) {
    val media = album.mapNotNull { it.viewerItem() }
    // Альбом файлов (или музыки) — столбиком, как отдельные сообщения
    if (media.isEmpty()) {
        album.forEach { MessageContent(it, interactions) }
        return
    }
    val rows: List<List<Message>> = when (album.size) {
        2 -> listOf(album)
        3 -> listOf(album.take(1), album.drop(1))
        4 -> album.chunked(2)
        else -> listOf(album.take(2)) + album.drop(2).chunked(3)
    }
    Column(Modifier.padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                row.forEach { message ->
                    val cell = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(4.dp))
                    when (val body = message.content) {
                        is MessageBody.Photo -> Box(cell, contentAlignment = Alignment.Center) {
                            val spoiler = rememberMediaSpoiler(message.id, body.hasSpoiler)
                            PhotoThumbnail(
                                body.photo,
                                Modifier.mediaThumb(messageMediaKey(CHAT_MEDIA, message.id), corner = 4.dp).spoilerBlur(spoiler.hidden).messageLongPress(message, interactions) {
                                    spoiler.open {
                                        interactions.onOpenMedia(media, media.indexOfFirst { it.source == messageMediaKey(CHAT_MEDIA, message.id) }.coerceAtLeast(0))
                                    }
                                },
                                square = row.size > 1,
                            )
                            MediaSpoilerCover(spoiler.hidden, Modifier.matchParentSize())
                            UploadOverlay(message, body.photo.full, interactions)
                        }
                        is MessageBody.Video -> Box(cell, contentAlignment = Alignment.Center) {
                            val spoiler = rememberMediaSpoiler(message.id, body.hasSpoiler)
                            VideoThumbnail(
                                body.video,
                                Modifier.mediaThumb(messageMediaKey(CHAT_MEDIA, message.id), corner = 4.dp).spoilerBlur(spoiler.hidden).messageLongPress(message, interactions) {
                                    spoiler.open {
                                        interactions.onOpenMedia(media, media.indexOfFirst { it.source == messageMediaKey(CHAT_MEDIA, message.id) }.coerceAtLeast(0))
                                    }
                                },
                                square = row.size > 1,
                            )
                            MediaSpoilerCover(spoiler.hidden, Modifier.matchParentSize())
                            UploadOverlay(message, body.video.file, interactions)
                        }
                        else -> Box(
                            cell
                                .aspectRatio(1f)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .messageLongPress(message, interactions),
                            contentAlignment = Alignment.Center,
                        ) {
                            val kind = (body as? MessageBody.Unsupported)?.kind ?: ContentKind.Unknown
                            Text(contentKindText(kind), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
    album.firstNotNullOfOrNull { m ->
        when (val body = m.content) {
            is MessageBody.Photo -> body.caption
            is MessageBody.Video -> body.caption
            is MessageBody.Animation -> body.caption
            is MessageBody.Audio -> body.caption
            is MessageBody.Unsupported -> body.caption
            is MessageBody.Document -> body.caption
            else -> null
        }?.takeUnless { it.isBlank() }
    }?.let { RichTextView(it) }
}

/** Своё отправляющееся медиа: кольцо загрузки и ✕ — отменить отправку. */
@Composable
private fun UploadOverlay(message: Message, file: TdFile?, interactions: MessageInteractions) {
    if (message.sendingState != SendingState.Pending || file == null) return
    val progress by remember(file) { interactions.uploadProgress(file) }.collectAsState(initial = 0f)
    MediaProgress(progress, onCancel = { interactions.onCancelSending(message) })
}

/** Заглушка для того, что клиент пока не показывает: тип и пометка, а не пустой пузырь. */
@Composable
private fun UnsupportedStub(kind: ContentKind) {
    Column(
        modifier = Modifier
            .padding(vertical = 2.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(contentKindText(kind), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Text(
            stringResource(R.string.content_unsupported_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Служебная капсула на обоях: служебные сообщения, плашки дней, начало обсуждения. */
@Composable
private fun ServiceChip(text: String) {
    val colors = ReachTheme.colors
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp, horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            modifier = Modifier
                .background(colors.serviceBubble, RoundedCornerShape(percent = 50))
                .padding(horizontal = 10.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = colors.onServiceBubble,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun ServiceMessage(body: MessageBody.Service) = ServiceChip(serviceText(body))

@Composable
private fun ThreadStartDivider() = ServiceChip(stringResource(R.string.comments_start))

/** «Сегодня», «Вчера», «21 ноября», в прошлые годы — с годом. */
@Composable
private fun DayChip(day: LocalDate) {
    val today = LocalDate.now()
    ServiceChip(
        when (day) {
            today -> stringResource(R.string.date_today)
            today.minusDays(1) -> stringResource(R.string.date_yesterday)
            else -> Dates.day(day, withYear = day.year != today.year)
        },
    )
}

/** «Непрочитанные сообщения» — полоса на всю ширину, как в Telegram iOS; цветом плашек на обоях (#542). */
@Composable
private fun UnreadDivider() {
    val colors = ReachTheme.colors
    Text(
        stringResource(R.string.chat_unread_divider),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .background(colors.serviceBubble)
            .padding(vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = colors.onServiceBubble,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

/** «изменено 14:05» у отредактированных, иначе просто время. */
@Composable
private fun messageTimeLabel(message: Message): String {
    val time = Dates.time(message.date.toLong())
    return if (message.editDate > 0) "${stringResource(R.string.message_edited)} $time" else time
}

private const val MAX_PICKED_PHOTOS = 10

/** Отступ над первым сообщением серии; внутри серии — 2 dp. */
private val SERIES_GAP = 6.dp
private const val LOAD_OLDER_SKELETONS = 3
private val META_GAP = 3.dp
private val STATUS_ICON = 15.dp
/** Отступ времени от последнего слова текста. */
private val META_SPACING = 8.dp

@Preview
@Composable
private fun ChatPreview() {
    val now = (System.currentTimeMillis() / 1000).toInt()
    val chat = Chat(1, ChatKind.Group, GroupRef.Basic(1), "Семья", null, emptyMap(), 1, 2, null, 3, true)
    val messages = listOf(
        Message(3, Sender.User(2), now, false, MessageBody.Text(RichText("И вам 🙂")), "", 0),
        Message(2, Sender.User(1), now - 60, true, MessageBody.Text(RichText("Всем привет!", listOf(TextSpan(0, 4, SpanKind.Bold)))), "", 0, SendingState.Pending),
        Message(1, Sender.User(3), now - 120, false, MessageBody.Unsupported(ContentKind.Photo, RichText("Море")), "", 0),
    )
    val senders = mapOf<Sender, SenderInfo>(
        Sender.User(2) to SenderInfo("Аня", null, 1),
        Sender.User(3) to SenderInfo("Папа", null, 3),
    )
    ReachTheme {
        ChatContent(
            chat,
            ChatHistory.State(messages, reachedOldest = true, reachedNewest = true, firstUnreadId = 3, opened = true),
            senders, onBack = {}, header = HeaderInfo(), onOpenProfile = {}, selectionBar = null, onLoadOlder = {}, onLoadNewer = {}, onVisibleMessagesChange = {},
            composer = ComposerState(RichText("Как дела?"), null, null, null, {}, { _, _, _ -> }, {}, {}, {}),
            interactions = MessageInteractions(
                null, {}, {}, { _, _ -> }, {}, { _, _ -> }, {}, {}, {}, {}, {}, emptySet(), {}, {}, { _, _ -> }, { emptyFlow() }, {}, emptyMap(), {},
                emptyMap(), {}, null, {},
            ),
        )
    }
}

/** Фото и видео альбома листаются в просмотре вместе; ключ перехода — сообщение (#472). */
private fun Message.viewerItem(): ViewerItem? = when (val body = content) {
    is MessageBody.Photo -> ViewerItem.Photo(body.photo, messageMediaKey(CHAT_MEDIA, id))
    is MessageBody.Video -> ViewerItem.Video(body.video, messageMediaKey(CHAT_MEDIA, id))
    else -> null
}

/** Место для ключей миниатюр ленты чата (#472). */
private const val CHAT_MEDIA = "chat"

/** Содержимое без пузыря: стикеры и большие эмодзи. */
private fun MessageBody.isBare(): Boolean =
    this is MessageBody.Sticker || this is MessageBody.AnimatedEmoji || this is MessageBody.VideoNote || (this is MessageBody.Text && bigEmojiCount() > 0)

/** 1–3 эмодзи (обычных и кастомных) без другого текста и превью — показываем крупно; иначе 0. */
private fun MessageBody.Text.bigEmojiCount(): Int =
    if (preview != null) 0 else text.emojiOnlyCount().takeIf { it <= BIG_EMOJI_SP.size } ?: 0

/** Размер крупных эмодзи по их числу: один, два, три. Общий для обычных и кастомных. */
private val BIG_EMOJI_SP = listOf(80.sp, 64.sp, 52.sp)

/** Отступ текста времени внутри пилюли под стикером. */
private val BARE_META_INSET = 7.dp

/** Зазор между последним сообщением и полем ввода. */
private val LIST_BOTTOM = 4.dp
private val CHANNEL_LIST_BOTTOM = 14.dp
