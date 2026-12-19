package io.github.iufb.reach.users

import io.github.iufb.reach.core.td.TdClient
import io.github.iufb.reach.di.ApplicationScope
import io.github.iufb.reach.files.TdFile
import io.github.iufb.reach.files.toTdFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import javax.inject.Inject
import javax.inject.Singleton

data class User(
    val id: Long,
    val firstName: String,
    val lastName: String,
    val photo: TdFile?,
    val accentColorId: Int,
    /** Основной активный username без «@»; пусто — нет. */
    val username: String = "",
    /** Телефон, если пользователь его показывает; без «+». */
    val phoneNumber: String = "",
    val status: UserStatus = UserStatus.Unknown,
    /** В контактах текущего пользователя. */
    val isContact: Boolean = false,
    /** Бот или служебный аккаунт Telegram: «в сети» у них всегда, точку не показываем. */
    val isBotOrService: Boolean = false,
    /** Бот: под именем «бот», а не статус в сети. */
    val isBot: Boolean = false,
) {
    /** Пустое имя у удалённых аккаунтов. */
    val fullName: String get() = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ")
}

/**
 * Пользователи из `UpdateUser`. TDLib присылает пользователя раньше, чем кто-то на него сошлётся,
 * поэтому достаточно копить апдейты (PRODUCT.md §7).
 */
@Singleton
class UsersRepository @Inject constructor(td: TdClient, @ApplicationScope scope: CoroutineScope) {

    private val _users = MutableStateFlow<Map<Long, User>>(emptyMap())
    val users: StateFlow<Map<Long, User>> = _users.asStateFlow()

    /**
     * Кто сейчас «в сети». Статус гаснет по `expires`, даже если `UpdateUserStatus` не пришёл:
     * поток сам пересчитывается к ближайшему истечению. Меняется, только когда меняется набор.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val online: Flow<Set<Long>> = _users.transformLatest { all ->
        while (true) {
            val now = System.currentTimeMillis() / 1000
            val expiries = all.values.mapNotNull { user ->
                if (user.isBotOrService) return@mapNotNull null
                (user.status as? UserStatus.Online)?.expires?.toLong()?.takeIf { it > now }?.let { user.id to it }
            }
            emit(expiries.mapTo(HashSet()) { it.first })
            val next = expiries.minOfOrNull { it.second } ?: break
            delay((next - now) * 1000 + EXPIRY_SLACK_MS)
        }
    }.distinctUntilChanged()

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            td.updates.collect { update ->
                when (update) {
                    is TdApi.UpdateUser -> _users.update { it + (update.user.id to update.user.toModel()) }
                    is TdApi.UpdateUserStatus -> _users.update { users ->
                        val user = users[update.userId] ?: return@update users
                        users + (user.id to user.copy(status = update.status.toModel()))
                    }
                    is TdApi.UpdateAuthorizationState ->
                        if (update.authorizationState is TdApi.AuthorizationStateClosed) _users.value = emptyMap()
                }
            }
        }
    }
}

private fun TdApi.User.toModel() = User(
    id = id,
    firstName = firstName,
    lastName = lastName,
    photo = profilePhoto?.small?.toTdFile(),
    accentColorId = accentColorId,
    username = usernames?.activeUsernames?.firstOrNull().orEmpty(),
    phoneNumber = phoneNumber,
    status = status.toModel(),
    isContact = isContact,
    isBotOrService = type is TdApi.UserTypeBot || isSupport || id == SERVICE_NOTIFICATIONS_ID,
    isBot = type is TdApi.UserTypeBot,
)

/** «Telegram» — служебные уведомления (коды входа и т. п.). */
private const val SERVICE_NOTIFICATIONS_ID = 777000L

/** Запас после `expires`: статус гаснет, когда сервер его уже точно не продлил. */
private const val EXPIRY_SLACK_MS = 500L
