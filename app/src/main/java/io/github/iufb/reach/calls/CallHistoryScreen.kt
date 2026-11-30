package io.github.iufb.reach.calls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iufb.reach.R
import io.github.iufb.reach.contacts.ContactPickerSheet
import io.github.iufb.reach.contacts.SkeletonUserRow
import io.github.iufb.reach.contacts.SkeletonUserRows
import io.github.iufb.reach.contacts.UserRowAvatar
import io.github.iufb.reach.navigation.MainTab
import io.github.iufb.reach.navigation.MainTabBar
import io.github.iufb.reach.ui.components.Avatar
import io.github.iufb.reach.ui.components.GlassScope
import io.github.iufb.reach.ui.components.PillTextButton
import io.github.iufb.reach.ui.components.ReachTopBar
import io.github.iufb.reach.ui.components.PillIconButton
import io.github.iufb.reach.ui.components.PillTabs
import io.github.iufb.reach.ui.components.SkeletonFadeMs
import io.github.iufb.reach.ui.components.TabBarHeight
import io.github.iufb.reach.ui.components.TopBarHeight
import io.github.iufb.reach.ui.components.glassSource
import io.github.iufb.reach.ui.components.rememberSkeletonVisible
import io.github.iufb.reach.ui.format.Dates
import io.github.iufb.reach.ui.theme.ReachTheme
import io.github.iufb.reach.users.User
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * Вкладка «Звонки» как в Telegram iOS 26 (#408): в шапке «Изменить» и «Все / Пропущенные», ниже
 * «Начать новый звонок» (выбор контакта) и «Недавние звонки».
 * Тап по строке — перезвонить, «i» — профиль. В режиме «Изменить» у строк красный минус, по нему — «Удалить».
 */
@Composable
fun CallHistoryScreen(
    onSelectTab: (MainTab) -> Unit,
    onOpenProfile: (userId: Long) -> Unit,
    onOpenCall: () -> Unit,
    viewModel: CallHistoryViewModel = hiltViewModel(),
) {
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val onlyMissed by viewModel.onlyMissed.collectAsStateWithLifecycle()
    val users by viewModel.users.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    // Строка, у которой открыта кнопка «Удалить»
    var armed by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val startCall = rememberStartCall(onStarted = onOpenCall)
    val startVideoCall = rememberStartCall(onStarted = onOpenCall, video = true)
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.errors.collect { snackbar.showSnackbar(it) } }
    val colors = ReachTheme.colors
    val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottom = navBar + TabBarHeight + 16.dp
    val skeleton = rememberSkeletonVisible(groups == null)
    val listState = rememberLazyListState()
    // Подгрузка следующей страницы у конца списка
    LaunchedEffect(listState, viewModel) {
        snapshotFlow {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - LOAD_MORE_AHEAD
        }.distinctUntilChanged().filter { it }.collect { viewModel.loadMore() }
    }
    if (!editing && armed != null) armed = null

    GlassScope(shareParent = true) {
        Box(Modifier.fillMaxSize().background(colors.background)) {
            LazyColumn(
                Modifier.fillMaxSize().glassSource(),
                state = listState,
                contentPadding = PaddingValues(
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + TopBarHeight + 8.dp,
                    bottom = bottom,
                ),
            ) {
                val current = groups
                if (!editing) item(key = "new-call") { NewCallRow { picking = true; viewModel.loadContacts() } }
                if (!current.isNullOrEmpty()) item(key = "recent-header") { RecentHeader() }
                when {
                    current == null -> if (skeleton) {
                        items(SkeletonUserRows, key = { "skeleton:$it" }, contentType = { "skeleton" }) { index ->
                            SkeletonUserRow(
                                index,
                                Modifier.animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = tween(SkeletonFadeMs)),
                                divider = index < SkeletonUserRows - 1,
                            )
                        }
                    }
                    current.isEmpty() -> item(key = "empty") { EmptyCalls(onlyMissed) }
                    else -> items(current, key = { it.key }) { group ->
                        CallRow(
                            group,
                            user = users[group.latest.userId],
                            editing = editing,
                            armed = armed == group.key,
                            onClick = {
                                when {
                                    armed != null -> armed = null
                                    editing -> Unit
                                    // Перезвон тем же видом: на видеозвонок — видео (#411)
                                    else -> (if (group.latest.isVideo) startVideoCall else startCall)(group.latest.userId)
                                }
                            },
                            onInfo = { onOpenProfile(group.latest.userId) },
                            onArm = { armed = if (armed == group.key) null else group.key },
                            onDelete = {
                                armed = null
                                viewModel.delete(group)
                            },
                            modifier = Modifier.animateItem(fadeInSpec = tween(SkeletonFadeMs), fadeOutSpec = tween(SkeletonFadeMs)),
                            divider = group != current.last(),
                        )
                    }
                }
            }
            // Градиент под шапкой — от общей шапки; «Изменить» и сегменты — строкой поверх.
            // Сегменты — компактная пилюля по центру оставшегося места, как в Telegram iOS 26
            ReachTopBar(title = null)
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(TopBarHeight)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // «Изменить» всегда на месте — пустой список её только выключает: иначе пилюля сегментов
                // сдвигается при переключении «Все / Пропущенные»
                PillTextButton(
                    stringResource(if (editing) R.string.calls_done else R.string.calls_edit),
                    onClick = { editing = !editing },
                    bold = editing,
                    enabled = editing || !groups.isNullOrEmpty(),
                )
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    PillTabs(
                        items = listOf(stringResource(R.string.calls_all), stringResource(R.string.calls_missed)),
                        selected = if (onlyMissed) 1 else 0,
                        onSelect = { viewModel.onlyMissed.value = it == 1 },
                        contentPadding = PaddingValues(0.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                PillIconButton(
                    painterResource(R.drawable.ic_call_add),
                    stringResource(R.string.calls_new),
                    onClick = { picking = true; viewModel.loadContacts() },
                )
            }
            MainTabBar(MainTab.Calls, onSelectTab, Modifier.align(Alignment.BottomCenter))
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = bottom))
        }
    }
    if (picking) {
        val contacts by viewModel.contacts.collectAsStateWithLifecycle()
        ContactPickerSheet(
            title = stringResource(R.string.calls_new),
            contacts = contacts.orEmpty(),
            selected = emptySet(),
            onToggle = { user ->
                picking = false
                startCall(user.id)
            },
            onDismiss = { picking = false },
        )
    }
}

/** «НЕДАВНИЕ ЗВОНКИ»: мелкий серый текст на фоне списка, без полосы — как в Telegram iOS. */
@Composable
private fun RecentHeader() {
    val colors = ReachTheme.colors
    Column {
        Text(
            stringResource(R.string.calls_recent).uppercase(),
            modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = colors.secondaryLabel,
        )
    }
}

/** «Начать новый звонок»: синяя трубка с плюсом и синий текст, как в Telegram iOS. */
@Composable
private fun NewCallRow(onClick: () -> Unit) {
    val colors = ReachTheme.colors
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_call_add), contentDescription = null, tint = colors.accent, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(14.dp))
            Text(stringResource(R.string.calls_new), style = MaterialTheme.typography.bodyLarge, color = colors.accent)
        }
        // Разделитель от текста, как в iOS
        HorizontalDivider(Modifier.padding(start = 16.dp + 26.dp + 14.dp), thickness = 0.5.dp, color = colors.separator)
    }
}

/**
 * Строка истории: значок исходящего, аватар, имя (красное у пропущенного) с числом звонков, вид звонка,
 * справа дата и «i». В режиме правки слева красный минус, а по нему справа выезжает «Удалить».
 */
@Composable
private fun CallRow(
    group: CallGroup,
    user: User?,
    editing: Boolean,
    armed: Boolean,
    onClick: () -> Unit,
    onInfo: () -> Unit,
    onArm: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    divider: Boolean,
) {
    val colors = ReachTheme.colors
    val call = group.latest
    val name = user?.fullName?.ifBlank { null } ?: stringResource(R.string.chat_deleted_account)
    Column(modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(end = 8.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(editing, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                Icon(
                    painterResource(R.drawable.ic_remove_circle),
                    contentDescription = stringResource(R.string.calls_delete_entry),
                    tint = colors.destructive,
                    modifier = Modifier
                        .padding(start = 12.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onArm)
                        .padding(4.dp)
                        .size(22.dp),
                )
            }
            // Перед аватаром, как в iOS: видео — камера, исходящий — трубка со стрелкой
            Box(Modifier.width(OUTGOING_SLOT), contentAlignment = Alignment.Center) {
                val icon = when {
                    call.isVideo -> R.drawable.ic_videocam
                    call.isOutgoing -> R.drawable.ic_call_outbound
                    else -> null
                }
                if (icon != null) {
                    Icon(painterResource(icon), contentDescription = null, tint = colors.tertiaryLabel, modifier = Modifier.size(16.dp))
                }
            }
            if (user != null) {
                Avatar(user.fullName, user.photo, user.accentColorId, size = UserRowAvatar)
            } else {
                Box(Modifier.size(UserRowAvatar).clip(CircleShape).background(colors.fill))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name,
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (call.missed) colors.destructive else colors.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (group.calls.size > 1) {
                        Text(
                            " (${group.calls.size})",
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (call.missed) colors.destructive else colors.label,
                        )
                    }
                }
                Text(
                    callSubtitle(group),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.secondaryLabel,
                    maxLines = 1,
                )
            }
            Text(
                Dates.chatListTime(call.date.toLong()),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondaryLabel,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            AnimatedVisibility(!editing, enter = fadeIn(), exit = fadeOut()) {
                Icon(
                    painterResource(R.drawable.ic_info),
                    contentDescription = stringResource(R.string.calls_info),
                    tint = colors.accent,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onInfo).padding(6.dp).size(22.dp),
                )
            }
            AnimatedVisibility(armed, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                Box(
                    Modifier
                        .padding(start = 4.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(colors.destructive)
                        .clickable(onClick = onDelete)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(stringResource(R.string.calls_delete), color = colors.onAccent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (divider) {
            HorizontalDivider(Modifier.padding(start = (if (editing) 42.dp else 0.dp) + OUTGOING_SLOT + UserRowAvatar + 12.dp), thickness = 0.5.dp, color = colors.separator)
        }
    }
}

/** Виды звонков строки по порядку, без повторов. */
private fun CallGroup.kinds(): List<Int> = calls.map { it.kindRes() }.distinct()

private fun CallRecord.kindRes(): Int = when {
    // В списке iOS исходящий — «Исходящий», даже без ответа
    isOutgoing -> R.string.calls_kind_outgoing
    duration > 0 -> R.string.calls_kind_incoming
    declined -> R.string.calls_kind_declined
    else -> R.string.calls_kind_missed
}

/** «Исходящий (15 с)» у одного звонка с разговором, «Исходящий, Входящий» у нескольких. */
@Composable
private fun callSubtitle(group: CallGroup): String {
    val kinds = group.kinds().map { stringResource(it) }
    val single = group.calls.singleOrNull()
    return if (single != null && single.duration > 0) {
        val duration = if (single.duration >= 60) stringResource(R.string.call_duration_min, single.duration / 60)
        else stringResource(R.string.call_duration_sec, single.duration)
        stringResource(R.string.calls_with_duration, kinds.first(), duration)
    } else {
        kinds.joinToString(", ")
    }
}

@Composable
private fun EmptyCalls(onlyMissed: Boolean) {
    val colors = ReachTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(painterResource(R.drawable.ic_tab_calls), contentDescription = null, tint = colors.tertiaryLabel, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(if (onlyMissed) R.string.calls_empty_missed else R.string.calls_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = colors.label,
            textAlign = TextAlign.Center,
        )
        if (!onlyMissed) {
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.calls_empty_text),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondaryLabel,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private val OUTGOING_SLOT = 28.dp

/** За сколько строк до конца подгружать следующую страницу. */
private const val LOAD_MORE_AHEAD = 10
