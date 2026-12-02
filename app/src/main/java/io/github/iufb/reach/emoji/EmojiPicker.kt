package io.github.iufb.reach.emoji

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import io.github.iufb.reach.ui.components.SearchField
import io.github.iufb.reach.ui.format.AppLocale
import io.github.iufb.reach.ui.theme.ReachTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iufb.reach.R
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import io.github.iufb.reach.chat.LocalPanelBottomInset
import io.github.iufb.reach.ui.components.PanelHeader
import io.github.iufb.reach.ui.components.TrackPanelGrid
import io.github.iufb.reach.ui.components.rememberPanelStripScroll
import io.github.iufb.reach.ui.components.panelStrip
import io.github.iufb.reach.ui.components.panelSearch

@HiltViewModel
class EmojiPickerViewModel @Inject constructor(private val repository: EmojiRepository) : ViewModel() {

    private val _categories = MutableStateFlow<List<EmojiCategory>>(emptyList())
    val categories: StateFlow<List<EmojiCategory>> = _categories.asStateFlow()

    val recent: StateFlow<List<String>> = repository.recent

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** Результаты поиска; `null` — поиска нет, показываем категории. */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val results: StateFlow<List<String>?> = _query
        .debounce(SEARCH_DEBOUNCE_MS)
        .mapLatest { if (it.isBlank()) null else repository.search(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    init {
        viewModelScope.launch { _categories.value = repository.categories() }
    }

    fun onQueryChange(value: String) {
        _query.value = value
    }

    fun onPicked(emoji: String) {
        repository.addRecent(emoji)
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 300L
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** Значок вкладки: первый эмодзи категории; у недавних — часы. */
private const val RECENT_ICON = "🕘"

/**
 * Панель эмодзи вместо клавиатуры, устроена как панель стикеров (Telegram iOS, #456): сверху ряд категорий,
 * под ним поиск, дальше сетка ([PanelHeader]). Прокрутка вниз прячет ряд, вверх — возвращает; поиск — только у
 * самого верха. Значок категории прокручивает сетку к ней. Высоту задаёт вызывающий: панель занимает место
 * клавиатуры. [onSearchFocusChange] — фокус в поиске: открывается клавиатура, и панель сжимается до строки результатов.
 */
@Composable
fun EmojiPanel(
    onPick: (String) -> Unit,
    /** Стереть символ перед курсором — кнопка справа от поиска. */
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
    onSearchFocusChange: (Boolean) -> Unit = {},
    viewModel: EmojiPickerViewModel = hiltViewModel(),
) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    // Недавние — снимок на момент открытия панели: выбранный эмодзи не прыгает в начало прямо под пальцем,
    // новый порядок виден при следующем открытии (как в Telegram)
    val recent = remember { viewModel.recent.value }
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val pick = { emoji: String ->
        viewModel.onPicked(emoji)
        onPick(emoji)
    }
    val colors = ReachTheme.colors
    val density = LocalDensity.current
    val bottomInset = LocalPanelBottomInset.current

    // Секции сетки: недавние (если есть) и категории; индекс заголовка секции в сетке — для значков категорий
    val sections = remember(categories, recent) {
        buildList {
            if (recent.isNotEmpty()) add(RECENT_ICON to recent)
            categories.forEach { add((it.emojis.firstOrNull() ?: "?") to it.emojis) }
        }
    }
    val headerIndex = remember(sections) {
        sections.runningFold(0) { acc, (_, emojis) -> acc + 1 + emojis.size }.dropLast(1)
    }
    val header = remember { PanelHeader() }
    var focused by remember { mutableStateOf(false) }
    val searching = focused || query.isNotBlank()
    val stripPx = with(density) { STRIP_HEIGHT.roundToPx() }
    val searchTop = with(density) { header.searchHeight.toDp() }

    Box(modifier.fillMaxSize().clipToBounds()) {
        val found = results
        if (found != null) {
            if (found.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(top = searchTop, bottom = bottomInset), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.emoji_nothing_found), color = colors.secondaryLabel)
                }
            } else {
                LazyVerticalGrid(
                    GridCells.Adaptive(CELL),
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = searchTop, bottom = bottomInset),
                ) {
                    items(found) { EmojiCell(it, pick) }
                }
            }
        } else if (sections.isNotEmpty()) {
            EmojiBrowse(sections, headerIndex, recent.isNotEmpty(), header, searching, pick)
        }
        // Одно поле на все режимы — фокус и клавиатура не теряются при переходе к результатам
        // Справа от поиска — «Стереть»: удалять, не возвращаясь к клавиатуре. В поиске она не нужна —
        // там своя клавиатура, и поле занимает всю ширину
        Row(
            Modifier
                .zIndex(1f)
                .panelSearch(header, stripPx, searching)
                .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchField(
                query = query,
                onQueryChange = viewModel::onQueryChange,
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged {
                        focused = it.isFocused
                        onSearchFocusChange(it.isFocused)
                    },
                placeholder = stringResource(R.string.emoji_search),
            )
            if (!searching) BackspaceButton(onBackspace)
        }
    }
}

/** Ряд категорий сверху и сетка эмодзи под ним (шапка — [PanelHeader]). */
@Composable
private fun EmojiBrowse(
    sections: List<Pair<String, List<String>>>,
    headerIndex: List<Int>,
    hasRecent: Boolean,
    header: PanelHeader,
    searching: Boolean,
    pick: (String) -> Unit,
) {
    val colors = ReachTheme.colors
    val density = LocalDensity.current
    val grid = rememberLazyGridState()
    TrackPanelGrid(header, grid)
    val stripScroll = rememberPanelStripScroll(header, STRIP_HEIGHT, searching)
    val scope = rememberCoroutineScope()
    // Выбранный тапом значок держится, пока сетку не потянут: короткую последнюю категорию не докрутить до верха
    var tapped by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(grid) {
        grid.interactionSource.interactions.collect { if (it is DragInteraction.Start) tapped = null }
    }
    val scrolled by remember(headerIndex) {
        derivedStateOf { headerIndex.indexOfLast { it <= grid.firstVisibleItemIndex }.coerceAtLeast(0) }
    }
    val selected = tapped?.takeIf { it < sections.size } ?: scrolled
    val bottomInset = LocalPanelBottomInset.current

    // Все категории разом, как на iOS: значки делят ширину поровну, прокрутки нет
    Row(
        Modifier
            .zIndex(2f)
            .panelStrip(header, searching)
            .fillMaxWidth()
            .height(STRIP_HEIGHT)
            .background(colors.cell)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        sections.forEachIndexed { i, (icon, _) ->
            Box(
                Modifier
                    .weight(1f)
                    .aspectRatio(1f, matchHeightConstraintsFirst = true)
                    .padding(3.dp)
                    .clip(CircleShape)
                    .background(if (i == selected) colors.fill else Color.Transparent)
                    .clickable {
                        tapped = i
                        // Под рядом категорий, без пустого места от ушедшего поиска; первая — к самому верху
                        scope.launch { grid.scrollToItem(headerIndex[i], if (i == 0) 0 else header.searchHeight) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(icon, fontSize = 18.sp)
            }
        }
    }
    LazyVerticalGrid(
        GridCells.Adaptive(CELL),
        Modifier.fillMaxSize().nestedScroll(stripScroll),
        state = grid,
        contentPadding = PaddingValues(
            start = 6.dp,
            end = 6.dp,
            top = STRIP_HEIGHT + with(density) { header.searchHeight.toDp() },
            bottom = 8.dp + bottomInset,
        ),
    ) {
        sections.forEachIndexed { i, (_, emojis) ->
            item(key = "header-$i", span = { GridItemSpan(maxLineSpan) }) {
                val title = if (i == 0 && hasRecent) stringResource(R.string.emoji_recent) else null
                if (title != null) {
                    Text(
                        title.uppercase(AppLocale),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = colors.secondaryLabel,
                    )
                } else {
                    Box(Modifier.height(4.dp))
                }
            }
            items(emojis, key = { "$i-$it" }) { EmojiCell(it, pick) }
        }
    }
}

@Composable
private fun EmojiCell(emoji: String, onPick: (String) -> Unit) {
    Box(
        Modifier.aspectRatio(1f).clip(RoundedCornerShape(8.dp)).clickable { onPick(emoji) },
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji, fontSize = 28.sp)
    }
}

private val CELL = 44.dp
/** Ряд категорий — той же высоты, что ряд паков у стикеров. */
private val STRIP_HEIGHT = 44.dp
