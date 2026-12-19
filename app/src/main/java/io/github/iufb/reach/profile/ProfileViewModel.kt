package io.github.iufb.reach.profile

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iufb.reach.chats.ChatKind
import io.github.iufb.reach.chats.ChatsRepository
import io.github.iufb.reach.chats.GroupRef
import io.github.iufb.reach.chats.GroupsRepository
import io.github.iufb.reach.chats.MemberStatus
import io.github.iufb.reach.contacts.ContactsRepository
import io.github.iufb.reach.chats.canChangeInfo
import io.github.iufb.reach.chats.PhotoInfo
import io.github.iufb.reach.chats.RichText
import io.github.iufb.reach.chats.toInfo
import io.github.iufb.reach.chats.toRichText
import io.github.iufb.reach.core.td.TdClient
import io.github.iufb.reach.errors.UserErrors
import io.github.iufb.reach.files.TdFile
import io.github.iufb.reach.navigation.ProfileRoute
import io.github.iufb.reach.users.UsersRepository
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import io.github.iufb.reach.chats.MUTE_FOREVER
import io.github.iufb.reach.users.UserStatus
import org.drinkless.tdlib.TdApi
import javax.inject.Inject

/** То, что показывает профиль; пустые поля не показываются. */
data class Profile(
    val title: String,
    val photo: TdFile?,
    val accentColorId: Int,
    /** Большое фото для полноэкранного просмотра. */
    val fullPhoto: PhotoInfo? = null,
    val username: String = "",
    val phoneNumber: String = "",
    /** О себе (пользователь) или описание (группа, канал). */
    val about: RichText = RichText.Empty,
    /** Участники группы или подписчики канала; 0 — неизвестно или не группа. */
    val memberCount: Int = 0,
    val isChannel: Boolean = false,
    val isUser: Boolean = false,
    /** «Избранное»: шапка с закладкой вместо своего профиля, без контактов и номера. */
    val isSavedMessages: Boolean = false,
    /** «в сети» / «был(а)…» под именем; только у пользователя. */
    val status: UserStatus = UserStatus.Unknown,
    /** Бот: под именем «бот». */
    val isBot: Boolean = false,
    /** Показать «Написать»: профиль пользователя открыт не из его чата. */
    val canWrite: Boolean = false,
    /** Уведомления чата выключены; `null` — профиль открыт не из чата, переключателя нет. */
    val isMuted: Boolean? = null,
    /** Автоудаление, секунды; `null` — профиль открыт не из чата. */
    val autoDeleteTime: Int? = null,
    /** Можно менять автоудаление (личка или право менять настройки группы). */
    val canChangeAutoDelete: Boolean = false,
    /** Пользователь в контактах; `null` — не пользователь или это ты сам. */
    val isContact: Boolean? = null,
    val firstName: String = "",
    val lastName: String = "",
    /** Пользователь в чёрном списке; `null` — не пользователь или это ты сам. */
    val isBlocked: Boolean? = null,
    /** Можно позвонить (`userFullInfo.canBeCalled`, не ты сам) — #409. */
    val canCall: Boolean = false,
    /** Можно видеозвонок (`userFullInfo.supportsVideoCalls`) — #411. */
    val canVideoCall: Boolean = false,
    /** Группа или канал: есть экран участников. */
    val canOpenMembers: Boolean = false,
    /** Состоишь в группе / канале: можно выйти. */
    val isMember: Boolean = false,
    /** Владелец: можно удалить чат целиком. */
    val isOwner: Boolean = false,
    /** Группа, где можно менять общие разрешения участников. */
    val canEditPermissions: Boolean = false,
    /** Владелец или админ с правом приглашать: экран ссылок. */
    val canManageInvites: Boolean = false,
    /** Группа или канал, где можно менять название, описание и фото: в шапке «Изменить». */
    val canEditChat: Boolean = false,
    /** Статистика доступна (`supergroupFullInfo.can_get_statistics`). */
    val canGetStatistics: Boolean = false,
)

/** Полная информация, которую TDLib отдаёт отдельным запросом. */
private data class FullInfo(
    val photo: PhotoInfo? = null,
    val about: RichText = RichText.Empty,
    val memberCount: Int = 0,
    val username: String = "",
    val isBlocked: Boolean = false,
    val canBeCalled: Boolean = false,
    val supportsVideoCalls: Boolean = false,
    val canGetMembers: Boolean = false,
    val canGetStatistics: Boolean = false,
)

/**
 * Профиль пользователя ([ProfileRoute.userId]) или чата ([ProfileRoute.chatId]); личный чат
 * показывает профиль собеседника. Имя и фото — из репозиториев, остальное — `get*FullInfo`,
 * обновляется по апдейтам.
 */
@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val userErrors: UserErrors,
    savedStateHandle: SavedStateHandle,
    private val td: TdClient,
    private val chats: ChatsRepository,
    users: UsersRepository,
    groups: GroupsRepository,
    private val contacts: ContactsRepository,
) : ViewModel() {

    private val myId = MutableStateFlow(0L)

    private val route = savedStateHandle.toRoute<ProfileRoute>()

    /** Чат профиля; у пользователя без открытого чата — личный (его id совпадает с id пользователя). */
    val chatId: Long = route.chatId.takeIf { it != 0L } ?: route.userId
    private val routeChat = chats.chats.value[route.chatId]
    /** Пользователь: из маршрута или собеседник личного чата. */
    /** Пользователь профиля (или собеседник личного чата); `null` — группа или канал. */
    val userId: Long? = route.userId.takeIf { it != 0L } ?: routeChat?.userId
    private val group: GroupRef? = routeChat?.group

    private val full = MutableStateFlow(FullInfo())

    val profile: StateFlow<Profile?> = combine(chats.chats, users.users, full, groups.statuses, myId) { chatMap, userMap, info, statuses, me ->
        val user = userId?.let(userMap::get)
        val chat = chatMap[route.chatId]
        val canChangeInfo = chat != null && chat.canChangeInfo(chat.group?.let(statuses::get))
        when {
            user != null && chat?.isSavedMessages == true -> Profile(
                title = user.fullName,
                photo = null,
                accentColorId = user.accentColorId,
                isUser = true,
                isSavedMessages = true,
            )
            user != null -> Profile(
                title = user.fullName,
                photo = user.photo,
                accentColorId = user.accentColorId,
                fullPhoto = info.photo,
                username = user.username,
                phoneNumber = user.phoneNumber,
                status = user.status,
                isBot = user.isBot,
                about = info.about,
                canWrite = route.userId != 0L,
                isUser = true,
                // У «Избранного» уведомлений нет: тумблер не показываем (#216)
                isMuted = chat?.takeUnless { it.isSavedMessages }?.isMuted,
                autoDeleteTime = chat?.takeUnless { it.isSavedMessages }?.autoDeleteTime,
                canChangeAutoDelete = canChangeInfo,
                isContact = user.isContact.takeIf { me != 0L && user.id != me },
                firstName = user.firstName,
                lastName = user.lastName,
                isBlocked = info.isBlocked.takeIf { me != 0L && user.id != me },
                canCall = info.canBeCalled && me != 0L && user.id != me,
                canVideoCall = info.canBeCalled && info.supportsVideoCalls && me != 0L && user.id != me,
            )
            chat != null -> Profile(
                title = chat.title,
                photo = chat.photo,
                accentColorId = chat.accentColorId,
                fullPhoto = info.photo,
                username = info.username,
                about = info.about,
                memberCount = info.memberCount,
                isChannel = chat.kind == ChatKind.Channel,
                isMuted = chat.takeUnless { it.isSavedMessages }?.isMuted,
                autoDeleteTime = chat.autoDeleteTime,
                canChangeAutoDelete = canChangeInfo,
                canOpenMembers = info.canGetMembers,
                canEditChat = chat.group != null && canChangeInfo,
                isMember = chat.group?.let(statuses::get).let { it != null && it != MemberStatus.Left && !(it is MemberStatus.Creator && !it.isMember) },
                isOwner = chat.group?.let(statuses::get) is MemberStatus.Creator,
                canGetStatistics = info.canGetStatistics && chat.kind == ChatKind.Channel,
                canManageInvites = chat.group?.let(statuses::get).let {
                    it is MemberStatus.Creator || (it is MemberStatus.Administrator && it.canInviteUsers)
                },
                canEditPermissions = chat.kind == ChatKind.Group && chat.group?.let(statuses::get).let {
                    it is MemberStatus.Creator || (it is MemberStatus.Administrator && it.canRestrictMembers)
                },
            )
            else -> null
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    private val _openChat = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    /** «Написать» — открыть личный чат. */
    val openChat: SharedFlow<Long> = _openChat.asSharedFlow()

    init {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            td.updates.collect { update ->
                val changed = when (update) {
                    is TdApi.UpdateUserFullInfo -> update.userId == userId
                    is TdApi.UpdateSupergroupFullInfo -> (group as? GroupRef.Super)?.id == update.supergroupId
                    is TdApi.UpdateSupergroup -> (group as? GroupRef.Super)?.id == update.supergroup.id
                    is TdApi.UpdateBasicGroupFullInfo -> (group as? GroupRef.Basic)?.id == update.basicGroupId
                    else -> false
                }
                if (changed) load()
            }
        }
        viewModelScope.launch { load() }
        viewModelScope.launch {
            (runCatching { td.send(TdApi.GetOption("my_id")) }.getOrNull() as? TdApi.OptionValueInteger)?.let { myId.value = it.value }
        }
    }

    /** Добавить в контакты или переименовать контакт. */
    fun saveContact(firstName: String, lastName: String) {
        val id = userId ?: return
        viewModelScope.launch {
            runCatching { contacts.save(id, firstName, lastName) }.onFailure { _error.emit(userErrors.message(it)) }
        }
    }

    fun setBlocked(blocked: Boolean) {
        val id = userId ?: return
        viewModelScope.launch {
            runCatching {
                td.send(TdApi.SetMessageSenderBlockList(TdApi.MessageSenderUser(id), if (blocked) TdApi.BlockListMain() else null))
            }.onSuccess { load() }.onFailure { _error.emit(userErrors.message(it)) }
        }
    }

    private val _left = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Вышли из группы или удалили её — закрыть профиль и чат. */
    val left: SharedFlow<Unit> = _left.asSharedFlow()

    fun leave() = leaveOrDelete(delete = false)

    fun deleteChat() = leaveOrDelete(delete = true)

    private fun leaveOrDelete(delete: Boolean) {
        if (route.chatId == 0L) return
        viewModelScope.launch {
            runCatching { td.send(if (delete) TdApi.DeleteChat(route.chatId) else TdApi.LeaveChat(route.chatId)) }
                .onSuccess { _left.emit(Unit) }
                .onFailure { _error.emit(userErrors.message(it)) }
        }
    }

    fun removeContact() {
        val id = userId ?: return
        viewModelScope.launch {
            runCatching { contacts.remove(id) }.onFailure { _error.emit(userErrors.message(it)) }
        }
    }

    private suspend fun load() {
        runCatching {
            full.value = when {
                userId != null -> {
                    val info = td.send(TdApi.GetUserFullInfo(userId))
                    FullInfo(
                        photo = (info.photo ?: info.publicPhoto)?.toInfo(),
                        about = info.bio.toRichText(),
                        isBlocked = info.blockList is TdApi.BlockListMain,
                        canBeCalled = info.canBeCalled,
                        supportsVideoCalls = info.supportsVideoCalls,
                    )
                }
                group is GroupRef.Super -> {
                    val info = td.send(TdApi.GetSupergroupFullInfo(group.id))
                    val supergroup = td.send(TdApi.GetSupergroup(group.id))
                    FullInfo(
                        photo = info.photo?.toInfo(),
                        about = RichText(info.description),
                        memberCount = info.memberCount.takeIf { it > 0 } ?: supergroup.memberCount,
                        username = supergroup.usernames?.activeUsernames?.firstOrNull().orEmpty(),
                        canGetMembers = info.canGetMembers,
                        canGetStatistics = info.canGetStatistics,
                    )
                }
                group is GroupRef.Basic -> {
                    val info = td.send(TdApi.GetBasicGroupFullInfo(group.id))
                    FullInfo(
                        photo = info.photo?.toInfo(),
                        about = RichText(info.description),
                        memberCount = info.members.size,
                        canGetMembers = true,
                    )
                }
                else -> FullInfo()
            }
        }.onFailure { Log.w(TAG, "load full info failed", it) }
    }

    /** Переключатель «Уведомления»: выключить навсегда или включить. */
    fun setNotificationsEnabled(enabled: Boolean) {
        if (route.chatId == 0L) return
        viewModelScope.launch {
            runCatching { chats.setMuteFor(route.chatId, if (enabled) 0 else MUTE_FOREVER) }
                .onFailure { Log.w(TAG, "setMuteFor failed", it) }
        }
    }

    /** Таймер автоудаления новых сообщений; 0 — выключить. */
    fun setAutoDelete(seconds: Int) {
        if (route.chatId == 0L) return
        viewModelScope.launch {
            runCatching { td.send(TdApi.SetChatMessageAutoDeleteTime(route.chatId, seconds)) }
                .onFailure {
                    Log.w(TAG, "setChatMessageAutoDeleteTime failed", it)
                    _error.emit(userErrors.message(it))
                }
        }
    }

    private val _error = MutableSharedFlow<String>(extraBufferCapacity = 1)
    /** Ошибка действия в профиле — показать снэкбаром. */
    val error: SharedFlow<String> = _error.asSharedFlow()

    fun write() {
        val id = userId ?: return
        viewModelScope.launch {
            runCatching { td.send(TdApi.CreatePrivateChat(id, false)) }
                .onSuccess { _openChat.emit(it.id) }
                .onFailure { Log.w(TAG, "createPrivateChat failed", it) }
        }
    }

    private companion object {
        const val TAG = "ProfileViewModel"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
