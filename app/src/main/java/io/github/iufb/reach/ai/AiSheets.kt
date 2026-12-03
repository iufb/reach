package io.github.iufb.reach.ai

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.iufb.reach.R
import io.github.iufb.reach.ui.components.ActionSheet
import io.github.iufb.reach.ui.components.SheetAction
import io.github.iufb.reach.ui.format.AppLocale
import io.github.iufb.reach.ui.theme.ReachTheme
import java.text.SimpleDateFormat
import java.util.Date

/**
 * Шторка снизу для AI-функций (#563): затемнение, скруглённый верх, выезжает и уезжает. [content]
 * получает `close` — закрыть с анимацией и потом вызвать действие.
 */
@Composable
internal fun AiSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.(close: (then: (() -> Unit)?) -> Unit) -> Unit) {
    val colors = ReachTheme.colors
    val shown = remember { MutableTransitionState(false) }
    LaunchedEffect(Unit) { shown.targetState = true }
    var after by remember { mutableStateOf<(() -> Unit)?>(null) }
    var closing by remember { mutableStateOf(false) }
    val close: (then: (() -> Unit)?) -> Unit = { then ->
        after = then
        closing = true
        shown.targetState = false
    }
    LaunchedEffect(shown.isIdle, shown.currentState) {
        if (closing && shown.isIdle && !shown.currentState) {
            onDismiss()
            after?.invoke()
        }
    }
    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.85f
    Dialog(
        onDismissRequest = { close(null) },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize()) {
            AnimatedVisibility(shown, enter = fadeIn(), exit = fadeOut()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f))
                        .clickable(remember { MutableInteractionSource() }, indication = null) { close(null) },
                )
            }
            AnimatedVisibility(
                shown,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxHeight)
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(colors.groupedBackground)
                        .clickable(remember { MutableInteractionSource() }, indication = null) {}
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                ) {
                    Box(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(width = 36.dp, height = 5.dp)
                            .clip(CircleShape)
                            .background(colors.separator),
                    )
                    Spacer(Modifier.height(12.dp))
                    content(close)
                }
            }
        }
    }
}

/** Знак AI-функций: четырёхлучевая звезда в скруглённом квадрате. */
@Composable
internal fun AiBadge(size: Int = 64) {
    Box(
        Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size / 4).dp))
            .background(Color(0xFF5856D6)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_sparkle), contentDescription = null, tint = Color.White, modifier = Modifier.size((size * 0.55f).dp))
    }
}

/** Крупная кнопка шторки. */
@Composable
internal fun SheetButton(text: String, onClick: () -> Unit, primary: Boolean = true) {
    val colors = ReachTheme.colors
    Box(
        Modifier
            .fillMaxWidth()
            .height(if (primary) 50.dp else 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (primary) colors.accent else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (primary) colors.onAccent else colors.accent,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

/**
 * Шторка «нужна модель» (D2, #563): первое нажатие на AI-кнопку, пока модель не готова. Три вида:
 * скачать / качается / не получилось. [title] — название функции («Пересказ на телефоне»).
 */
@Composable
internal fun ModelSheet(@StringRes title: Int, status: ModelStatus, onDownload: () -> Unit, onDismiss: () -> Unit) {
    val colors = ReachTheme.colors
    AiSheet(onDismiss) { close ->
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(10.dp))
            AiBadge(72)
            Text(
                stringResource(title),
                modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colors.label,
            )
            Text(
                stringResource(R.string.ai_model_sheet_subtitle),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.secondaryLabel,
            )
        }
        Spacer(Modifier.height(20.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.cell).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SheetPoint(R.string.ai_point_private_title, R.string.ai_point_private)
            SheetPoint(R.string.ai_point_download_title, R.string.ai_point_download)
            SheetPoint(R.string.ai_point_mistakes_title, R.string.ai_point_mistakes)
        }
        Spacer(Modifier.height(20.dp))
        when (status) {
            is ModelStatus.Downloading -> {
                DownloadProgress(status)
                Spacer(Modifier.height(8.dp))
                SheetButton(stringResource(R.string.ai_close), onClick = { close(null) }, primary = false)
            }
            ModelStatus.WaitingWifi -> {
                Text(stringResource(R.string.ai_waiting_wifi), color = colors.secondaryLabel, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                SheetButton(stringResource(R.string.ai_close), onClick = { close(null) }, primary = false)
            }
            ModelStatus.Ready -> SheetButton(stringResource(R.string.ai_close), onClick = { close(null) })
            else -> {
                if (status == ModelStatus.Failed) {
                    Text(stringResource(R.string.ai_download_failed), color = colors.destructive, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                }
                SheetButton(
                    stringResource(if (status == ModelStatus.Failed) R.string.ai_retry else R.string.ai_download),
                    onClick = onDownload,
                )
                SheetButton(stringResource(R.string.ai_not_now), onClick = { close(null) }, primary = false)
            }
        }
    }
}

@Composable
private fun SheetPoint(@StringRes title: Int, @StringRes text: Int) {
    val colors = ReachTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(colors.accent))
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.label)
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = colors.secondaryLabel)
        }
    }
}

/** Полоса и подпись «620 из 1 480 МБ» (или «Ждём начала загрузки…», пока AICore молчит). */
@Composable
internal fun DownloadProgress(status: ModelStatus.Downloading) {
    val colors = ReachTheme.colors
    Column(Modifier.fillMaxWidth()) {
        if (status.total > 0) {
            LinearProgressIndicator(
                progress = { (status.done.toFloat() / status.total).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                color = colors.accent,
                trackColor = colors.fill,
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                color = colors.accent,
                trackColor = colors.fill,
            )
        }
        Text(
            if (status.total > 0) {
                stringResource(R.string.ai_downloading_of, megabytes(status.done), megabytes(status.total))
            } else {
                stringResource(R.string.ai_downloading_queued)
            },
            modifier = Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = colors.secondaryLabel,
        )
    }
}

internal fun megabytes(bytes: Long): String = "%,d".format(AppLocale, bytes / 1_048_576)

/**
 * Шторка Пересказа (B1, #564): тезисы появляются по мере генерации, внизу «К первому непрочитанному»
 * и «Отметить всё прочитанным».
 */
@Composable
internal fun RetellSheet(
    state: RetellState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onJump: (messageId: Long) -> Unit,
    onMarkRead: () -> Unit,
    onLanguage: (AiLanguage) -> Unit,
) {
    val colors = ReachTheme.colors
    var choosingLanguage by remember { mutableStateOf(false) }
    AiSheet(onDismiss) { close ->
        Text(
            stringResource(R.string.ai_retell_title),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.label,
        )
        if (state.used > 0) {
            val time = SimpleDateFormat("HH:mm", AppLocale).format(Date(state.since * 1000L))
            Text(
                if (state.used < state.total) {
                    stringResource(R.string.ai_retell_subtitle_partial, state.used, state.total, time)
                } else {
                    stringResource(R.string.ai_retell_subtitle, state.used, time)
                },
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryLabel,
            )
        }
        Spacer(Modifier.height(10.dp))
        LanguageChip(state.language, onClick = { choosingLanguage = true }, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.cell)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                state.failed -> Text(stringResource(R.string.ai_failed), color = colors.secondaryLabel, style = MaterialTheme.typography.bodyLarge)
                state.points.isEmpty() -> {
                    repeat(3) { i ->
                        Box(
                            Modifier
                                .fillMaxWidth(if (i == 2) 0.6f else 0.9f)
                                .height(14.dp)
                                .clip(CircleShape)
                                .background(colors.fill),
                        )
                    }
                }
                else -> state.points.forEach { point ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.padding(top = 8.dp).size(6.dp).clip(CircleShape).background(colors.accent))
                        Text(point, style = MaterialTheme.typography.bodyLarge, color = colors.label)
                    }
                }
            }
        }
        Text(
            stringResource(R.string.ai_on_device_note),
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp),
            style = MaterialTheme.typography.bodySmall,
            color = colors.secondaryLabel,
        )
        Spacer(Modifier.height(16.dp))
        if (state.failed) {
            SheetButton(stringResource(R.string.ai_retry), onClick = onRetry)
        } else if (state.firstUnreadId != 0L) {
            SheetButton(stringResource(R.string.ai_retell_jump), onClick = { close { onJump(state.firstUnreadId) } })
        }
        if (!state.failed && state.lastMessageId != 0L) {
            SheetButton(stringResource(R.string.ai_retell_mark_read), onClick = { close(onMarkRead) }, primary = false)
        }
        Spacer(Modifier.width(1.dp))
    }
    if (choosingLanguage) {
        ActionSheet(
            title = stringResource(R.string.ai_retell_language),
            actions = AiLanguage.entries.map { language ->
                SheetAction(language.title, bold = language == state.language) {
                    if (language != state.language) onLanguage(language)
                }
            },
            onDismiss = { choosingLanguage = false },
        )
    }
}

/** «Русский ⌄» под заголовком шторки Пересказа: на каком языке тезисы. */
@Composable
private fun LanguageChip(language: AiLanguage, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = ReachTheme.colors
    Row(
        modifier
            .clip(CircleShape)
            .background(colors.fill)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(language.title, style = MaterialTheme.typography.bodyMedium, color = colors.label)
        Icon(painterResource(R.drawable.ic_chevron_down), contentDescription = null, tint = colors.secondaryLabel, modifier = Modifier.size(14.dp))
    }
}
