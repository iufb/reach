package io.github.iufb.reach.gallery

import android.content.Intent
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iufb.reach.R
import io.github.iufb.reach.chat.DeleteRequest
import io.github.iufb.reach.chat.Message
import io.github.iufb.reach.chat.OpenFile
import io.github.iufb.reach.chat.Sender
import io.github.iufb.reach.chat.SenderInfo
import io.github.iufb.reach.chat.toModel
import io.github.iufb.reach.chats.ChatsRepository
import io.github.iufb.reach.chats.DocumentInfo
import io.github.iufb.reach.chats.MessageBody
import io.github.iufb.reach.core.td.TdClient
import io.github.iufb.reach.files.DocumentDownloads
import io.github.iufb.reach.files.FileState
import io.github.iufb.reach.files.FilesRepository
import io.github.iufb.reach.media.AudioPlayer
import io.github.iufb.reach.media.AudioState
import io.github.iufb.reach.media.AudioTrack
import io.github.iufb.reach.media.ExportedMedia
import io.github.iufb.reach.media.MediaExport
import io.github.iufb.reach.navigation.ProfileRoute
import io.github.iufb.reach.users.UsersRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import javax.inject.Inject

/** Разделы профиля (GLOSSARY: «Раздел профиля») и их фильтры `searchChatMessages`. */
enum class GalleryTab(@StringRes val label: Int, @DrawableRes val icon: Int) {
    Media(R.string.gallery_media, R.drawable.ic_photo),
    Files(R.string.gallery_files, R.drawable.ic_document),
    Links(R.string.gallery_links, R.drawable.ic_link),
    Voice(R.string.gallery_voice, R.drawable.ic_mic),
    Music(R.string.gallery_music, R.drawable.ic_music),
    Gifs(R.string.gallery_gifs, R.drawable.ic_gif),
    ;

    /** Плитки сетки, а не строки списка. */
    val isGrid: Boolean get() = this == Media || this == Gifs

    /** В разделе есть поиск (#597). */
    val isSearchable: Boolean get() = this == Files || this == Links

    fun filter(): TdApi.SearchMessagesFilter = when (this) {
        Media -> TdApi.SearchMessagesFilterPhotoAndVideo()
        Files -> TdApi.SearchMessagesFilterDocument()
        Links -> TdApi.SearchMessagesFilterUrl()
        // Голосовые вместе с кружками (#597)
        Voice -> TdApi.SearchMessagesFilterVoiceAndVideoNote()
        Music -> TdApi.SearchMessagesFilterAudio()
        Gifs -> TdApi.SearchMessagesFilterAnimation()
    }
}

/** Загруженная часть раздела, от новых к старым. */
data class TabPage(
    val messages: List<Message> = emptyList(),
    val loading: Boolean = false,
    val reachedEnd: Boolean = false,
)

/** Поиск внутри раздела: пустой [query] — показываем весь раздел. */
data class GallerySearch(val tab: GalleryTab, val query: String, val page: TabPage = TabPage())

/** Меню по долгому тапу на элементе раздела: что можно с ним сделать. */
data class ItemMenu(val message: Message, val canDeleteForAll: Boolean, val canDeleteForSelf: Boolean) {
    val canDelete: Boolean get() = canDeleteForAll || canDeleteForSelf
}

/**
 * Материалы чата в профиле, как в Telegram iOS: сообщения по разделам через `searchChatMessages`
 * с фильтром, постранично. Счётчики — `getChatMessageCount`; пустые разделы не показываются.
 * Чат — из [ProfileRoute]: у пользователя без чата это личный чат с ним (id совпадают).
 * Ещё здесь поиск по файлам и ссылкам, меню по долгому тапу, удаление и «Поделиться» (#597).
 */
@HiltViewModel
class GalleryViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val td: TdClient,
    files: FilesRepository,
    private val audioPlayer: AudioPlayer,
    private val export: MediaExport,
    users: UsersRepository,
    chats: ChatsRepository,
) : ViewModel() {

    val chatId: Long = savedStateHandle.toRoute<ProfileRoute>().let { if (it.chatId != 0L) it.chatId else it.userId }

    private val _counts = MutableStateFlow<Map<GalleryTab, Int>?>(null)
    /** Сколько сообщений каждого типа; `null` — ещё считаем. */
    val counts: StateFlow<Map<GalleryTab, Int>?> = _counts.asStateFlow()

    private val _pages = MutableStateFlow<Map<GalleryTab, TabPage>>(emptyMap())
    val pages: StateFlow<Map<GalleryTab, TabPage>> = _pages.asStateFlow()

    private val documents = DocumentDownloads(files, viewModelScope)
    val downloads: StateFlow<Map<Int, FileState>> = documents.states
    val openFile: SharedFlow<OpenFile> = documents.open

    val audio: StateFlow<AudioState> = audioPlayer.state
        .map { if (it.track?.chatId == chatId) it else AudioState() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AudioState())

    /** Кто прислал: имя в строках файлов, голосовых и музыки. */
    val senders: StateFlow<Map<Sender, SenderInfo>> = combine(users.users, chats.chats) { userMap, chatMap ->
        buildMap {
            userMap.values.forEach { put(Sender.User(it.id), SenderInfo(it.fullName, it.photo, it.accentColorId)) }
            chatMap.values.forEach { put(Sender.Chat(it.id), SenderInfo(it.title, it.photo, it.accentColorId)) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    private val _search = MutableStateFlow<GallerySearch?>(null)
    /** Открытый поиск по разделу; `null` — поля поиска нет. */
    val search: StateFlow<GallerySearch?> = _search.asStateFlow()
    private var searchJob: Job? = null

    private val _menu = MutableStateFlow<ItemMenu?>(null)
    val menu: StateFlow<ItemMenu?> = _menu.asStateFlow()

    private val _deleting = MutableStateFlow<DeleteRequest?>(null)
    /** Ждёт подтверждения удаления. */
    val deleting: StateFlow<DeleteRequest?> = _deleting.asStateFlow()

    private val _share = MutableSharedFlow<Intent>(extraBufferCapacity = 1)
    /** Системный «Поделиться», который надо показать. */
    val share: SharedFlow<Intent> = _share.asSharedFlow()

    init {
        viewModelScope.launch {
            _counts.value = GalleryTab.entries.associateWith { tab ->
                runCatching { td.send(TdApi.GetChatMessageCount(chatId, null, tab.filter(), false)).count }
                    .onFailure { Log.w(TAG, "count $tab failed", it) }
                    .getOrDefault(0)
            }
        }
        // Удалили здесь или в другом клиенте — убираем из разделов
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            td.updates.collect { update ->
                if (update is TdApi.UpdateDeleteMessages && update.chatId == chatId && update.isPermanent) {
                    removeLocally(update.messageIds.toSet())
                }
            }
        }
    }

    /** Следующая страница раздела; повторные вызовы во время загрузки игнорируются. */
    fun loadMore(tab: GalleryTab) {
        val page = _pages.value[tab] ?: TabPage()
        if (page.loading || page.reachedEnd) return
        _pages.update { it + (tab to page.copy(loading = true)) }
        viewModelScope.launch {
            val from = page.messages.lastOrNull()?.id ?: 0L
            runCatching {
                td.send(TdApi.SearchChatMessages(chatId, null, "", null, from, 0, PAGE_SIZE, tab.filter()))
            }.onSuccess { found ->
                val loaded = found.messages.map { it.toModel() }.filter { new -> page.messages.none { it.id == new.id } }
                _pages.update {
                    it + (tab to TabPage(page.messages + loaded, loading = false, reachedEnd = found.nextFromMessageId == 0L || loaded.isEmpty()))
                }
            }.onFailure {
                Log.w(TAG, "search $tab failed", it)
                _pages.update { it + (tab to page.copy(loading = false, reachedEnd = true)) }
            }
        }
    }

    fun onDocumentClick(document: DocumentInfo) = documents.onClick(document)

    /** Голосовое или трек из раздела: играть его и дальше по списку (от новых к старым, как в списке). */
    fun onAudioToggle(tab: GalleryTab, message: Message) {
        val source = _search.value?.takeIf { it.tab == tab && it.query.isNotBlank() }?.page ?: _pages.value[tab]
        val tracks = source?.messages.orEmpty().mapNotNull { it.track() }
        val index = tracks.indexOfFirst { it.messageId == message.id }.takeIf { it >= 0 } ?: return
        audioPlayer.toggleIn(tracks, index)
    }

    fun onAudioSeek(fraction: Float) = audioPlayer.seekTo(fraction)

    /** Открыть поле поиска в разделе или сменить запрос; ищет с задержкой, пока печатают. */
    fun setQuery(tab: GalleryTab, query: String) {
        searchJob?.cancel()
        val trimmed = query.trim()
        _search.value = GallerySearch(tab, query, TabPage(loading = trimmed.isNotEmpty()))
        if (trimmed.isEmpty()) return
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            runCatching {
                td.send(TdApi.SearchChatMessages(chatId, null, trimmed, null, 0, 0, PAGE_SIZE, tab.filter()))
            }.onSuccess { found ->
                // Сервер ищет по началу слов: «test» не находит «InterTest.ttf». Добавляем совпадения
                // по подстроке среди уже загруженного в разделе
                val local = _pages.value[tab]?.messages.orEmpty().filter { it.matches(trimmed) }
                val messages = (found.messages.map { it.toModel() } + local).distinctBy { it.id }.sortedByDescending { it.id }
                val page = TabPage(messages, loading = false, reachedEnd = true)
                _search.update { current -> if (current?.query == query && current.tab == tab) current.copy(page = page) else current }
            }.onFailure {
                if (it is CancellationException) throw it
                Log.w(TAG, "search in $tab failed", it)
                _search.update { current -> current?.copy(page = TabPage(reachedEnd = true)) }
            }
        }
    }

    fun closeSearch() {
        searchJob?.cancel()
        _search.value = null
    }

    /** Долгий тап: сначала узнаём права на удаление, потом показываем меню. */
    fun openMenu(message: Message) {
        viewModelScope.launch {
            val properties = properties(message.id)
            _menu.value = ItemMenu(
                message,
                canDeleteForAll = properties?.canBeDeletedForAllUsers == true,
                canDeleteForSelf = properties?.canBeDeletedOnlyForSelf == true,
            )
        }
    }

    fun closeMenu() {
        _menu.value = null
    }

    /** «Удалить» одного или выбранных: удалить можно, только если можно каждое. */
    fun requestDelete(ids: List<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val all = ids.map { properties(it) }
            val forAll = all.all { it?.canBeDeletedForAllUsers == true }
            val forSelf = all.all { it?.canBeDeletedOnlyForSelf == true }
            if (forAll || forSelf) _deleting.value = DeleteRequest(ids, forAll, forSelf)
        }
    }

    fun cancelDelete() {
        _deleting.value = null
    }

    fun confirmDelete(revoke: Boolean) {
        val request = _deleting.value ?: return
        _deleting.value = null
        viewModelScope.launch {
            runCatching { td.send(TdApi.DeleteMessages(chatId, request.messageIds.toLongArray(), revoke)) }
                .onSuccess { removeLocally(request.messageIds.toSet()) }
                .onFailure { Log.e(TAG, "deleteMessages failed", it) }
        }
    }

    /** «Поделиться»: файл — докачать и отдать, текст или ссылку — текстом. */
    fun share(message: Message) {
        viewModelScope.launch {
            val intent = when (val body = message.content) {
                is MessageBody.Photo -> (body.photo.full ?: body.photo.preview)?.let { export.shareIntent(ExportedMedia(it, isVideo = false)) }
                is MessageBody.Video -> export.shareIntent(ExportedMedia(body.video.file, isVideo = true))
                is MessageBody.Animation -> export.shareIntent(ExportedMedia(body.animation.file, isVideo = true))
                is MessageBody.Document -> export.shareFile(body.document.file, body.document.mimeType)
                is MessageBody.Audio -> export.shareFile(body.audio.file, "audio/*")
                is MessageBody.Voice -> export.shareFile(body.voice.file, "audio/ogg")
                is MessageBody.VideoNote -> export.shareFile(body.note.file, "video/mp4")
                else -> message.plainText().takeIf { it.isNotBlank() }?.let { text ->
                    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            intent?.let(_share::tryEmit)
        }
    }

    private suspend fun properties(messageId: Long): TdApi.MessageProperties? =
        runCatching { td.send(TdApi.GetMessageProperties(chatId, messageId)) }
            .onFailure { Log.w(TAG, "getMessageProperties failed", it) }
            .getOrNull()

    /** Убрать удалённые из разделов и поиска, уменьшить счётчики. */
    private fun removeLocally(ids: Set<Long>) {
        val removed = mutableMapOf<GalleryTab, Int>()
        _pages.update { pages ->
            pages.mapValues { (tab, page) ->
                val left = page.messages.filterNot { it.id in ids }
                removed[tab] = page.messages.size - left.size
                page.copy(messages = left)
            }
        }
        _counts.update { counts -> counts?.mapValues { (tab, count) -> (count - (removed[tab] ?: 0)).coerceAtLeast(0) } }
        _search.update { s -> s?.copy(page = s.page.copy(messages = s.page.messages.filterNot { it.id in ids })) }
        if (_menu.value?.message?.id in ids) _menu.value = null
    }

    private fun Message.track(): AudioTrack? = when (val body = content) {
        is MessageBody.Voice -> AudioTrack(chatId, id, body.voice.file, isVoice = true, duration = body.voice.duration)
        is MessageBody.Audio -> body.audio.let {
            AudioTrack(chatId, id, it.file, isVoice = false, it.displayTitle, it.performer, it.duration, it.cover)
        }
        else -> null
    }

    private companion object {
        const val TAG = "Gallery"
        const val PAGE_SIZE = 50
        const val SEARCH_DEBOUNCE_MS = 300L
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** Текст сообщения или подпись к медиа — для ссылок и «Поделиться». */
internal fun Message.plainText(): String = when (val body = content) {
    is MessageBody.Text -> body.text.text
    is MessageBody.Photo -> body.caption.text
    is MessageBody.Video -> body.caption.text
    is MessageBody.Animation -> body.caption.text
    is MessageBody.Voice -> body.caption.text
    is MessageBody.Audio -> body.caption.text
    is MessageBody.Document -> body.caption.text
    else -> ""
}

/** Совпадает ли сообщение с запросом по подстроке: текст, подпись, имя файла, ссылка превью. */
private fun Message.matches(query: String): Boolean {
    val name = (content as? MessageBody.Document)?.document?.fileName.orEmpty()
    val preview = (content as? MessageBody.Text)?.preview
    return listOf(plainText(), name, preview?.title.orEmpty(), preview?.url.orEmpty())
        .any { it.contains(query, ignoreCase = true) }
}
