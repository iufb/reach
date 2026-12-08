package io.github.iufb.reach.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.iufb.reach.R
import io.github.iufb.reach.chats.bodySummary
import io.github.iufb.reach.search.ROW_AVATAR
import io.github.iufb.reach.search.ResultRow
import io.github.iufb.reach.search.highlighted
import io.github.iufb.reach.search.snippet
import io.github.iufb.reach.ui.components.Avatar
import io.github.iufb.reach.ui.components.GLASS_TINT_DENSE
import io.github.iufb.reach.ui.components.PillHeight
import io.github.iufb.reach.ui.components.PillIconButton
import io.github.iufb.reach.ui.components.PillTextButton
import io.github.iufb.reach.ui.components.SearchField
import io.github.iufb.reach.ui.components.TopBarHeight
import io.github.iufb.reach.ui.components.glass
import io.github.iufb.reach.ui.format.Dates
import io.github.iufb.reach.ui.theme.ReachTheme

/** Запрос поиска по чату: его вхождения в тексте сообщений подсвечены (#589); `null` — поиска нет. */
internal val LocalSearchHighlight = compositionLocalOf<String?> { null }

/** Шапка поиска по чату: поле «Поиск в чате» в стекле и крестик, как в Telegram iOS. */
@Composable
internal fun ChatSearchTopBar(query: String, onQueryChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(TopBarHeight)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f)
                .height(PillHeight)
                .glass(RoundedCornerShape(percent = 50), tintAlpha = GLASS_TINT_DENSE)
                .padding(2.dp),
            contentAlignment = Alignment.Center,
        ) {
            SearchField(
                query = query,
                onQueryChange = onQueryChange,
                modifier = Modifier.focusRequester(focus),
                placeholder = stringResource(R.string.chat_search_hint),
            )
        }
        Spacer(Modifier.width(8.dp))
        PillIconButton(painterResource(R.drawable.ic_close), stringResource(R.string.chat_search_close), onClose)
    }
}

/**
 * Низ поиска вместо поля ввода: слева «N из M» (в списке — «N сообщений»), справа стрелки к более
 * старому и новому совпадению и «Списком» / «В чате».
 */
@Composable
internal fun ChatSearchBottomBar(
    state: ChatSearchState,
    onOlder: () -> Unit,
    onNewer: () -> Unit,
    onToggleList: () -> Unit,
) {
    val colors = ReachTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        val counter = when {
            state.query.isBlank() || state.loading -> null
            state.results.isEmpty() -> stringResource(R.string.chat_search_none)
            state.asList -> pluralStringResource(R.plurals.chat_search_found, state.total, state.total)
            else -> stringResource(R.string.chat_search_counter, state.position, state.total)
        }
        if (counter != null) {
            Box(
                Modifier
                    .height(PillHeight)
                    .glass(RoundedCornerShape(percent = 50), tintAlpha = GLASS_TINT_DENSE)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(counter, style = MaterialTheme.typography.bodyLarge, color = colors.secondaryLabel, maxLines = 1)
            }
        }
        Spacer(Modifier.weight(1f))
        if (state.results.isNotEmpty()) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!state.asList) {
                    PillIconButton(
                        painterResource(R.drawable.ic_chevron_down),
                        stringResource(R.string.chat_search_older),
                        onClick = { if (state.canOlder) onOlder() },
                        modifier = Modifier.rotate(180f),
                        tint = if (state.canOlder) colors.accent else colors.tertiaryLabel,
                    )
                    PillIconButton(
                        painterResource(R.drawable.ic_chevron_down),
                        stringResource(R.string.chat_search_newer),
                        onClick = { if (state.canNewer) onNewer() },
                        tint = if (state.canNewer) colors.accent else colors.tertiaryLabel,
                    )
                }
                PillTextButton(
                    stringResource(if (state.asList) R.string.chat_search_as_chat else R.string.chat_search_as_list),
                    onClick = onToggleList,
                )
            }
        }
    }
}

/** Найденное списком: автор, дата и фрагмент с подсвеченным запросом; тап — к сообщению в ленте. */
@Composable
internal fun ChatSearchResults(
    state: ChatSearchState,
    senders: Map<Sender, SenderInfo>,
    contentPadding: PaddingValues,
    onSelect: (index: Int) -> Unit,
    onLoadMore: () -> Unit,
) {
    val colors = ReachTheme.colors
    LazyColumn(
        Modifier.fillMaxSize().background(colors.background),
        contentPadding = contentPadding,
    ) {
        itemsIndexed(state.results, key = { _, m -> m.id }) { i, message ->
            if (i >= state.results.size - LOAD_MORE_THRESHOLD && state.results.size < state.total) {
                LaunchedEffect(state.results.size) { onLoadMore() }
            }
            val info = senders[message.sender]
            val text = bodySummary(message.content).replace('\n', ' ')
            ResultRow(
                avatar = { Avatar(info?.name.orEmpty(), info?.photo, info?.accentColorId ?: 0, size = ROW_AVATAR) },
                title = info?.name.orEmpty(),
                trailing = Dates.chatListTime(message.date.toLong()),
                subtitle = highlighted(snippet(text, state.query.trim()), state.query.trim(), colors.label),
                subtitleLines = 2,
                divider = i != state.results.lastIndex,
                onClick = { onSelect(i) },
            )
        }
    }
}

private const val LOAD_MORE_THRESHOLD = 5
