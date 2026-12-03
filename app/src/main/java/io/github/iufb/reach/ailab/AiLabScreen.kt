package io.github.iufb.reach.ailab

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iufb.reach.ui.components.BackPill
import io.github.iufb.reach.ui.components.GlassScope
import io.github.iufb.reach.ui.components.GroupedCell
import io.github.iufb.reach.ui.components.GroupedSection
import io.github.iufb.reach.ui.components.GroupedTextField
import io.github.iufb.reach.ui.components.ReachTopBar
import io.github.iufb.reach.ui.components.TopBarHeight
import io.github.iufb.reach.ui.components.glassSource
import io.github.iufb.reach.ui.theme.ReachTheme

/**
 * «AI-лаборатория» (#558): статус Gemini Nano, вход из чата и прогоны задач с временем ответа. Только debug,
 * поэтому строки прямо в коде, без ресурсов.
 */
@Composable
fun AiLabScreen(onBack: () -> Unit, viewModel: AiLabViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = ReachTheme.colors
    GlassScope {
        Box(Modifier.fillMaxSize().background(colors.groupedBackground)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .glassSource()
                    .verticalScroll(rememberScrollState())
                    .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + TopBarHeight)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = 16.dp),
            ) {
                ModelSection(state, onRefresh = viewModel::refresh, onDownload = viewModel::download)
                SpeechSection()
                LogSection(state.log)
                InputSection(state, viewModel::onInputChange, viewModel::countInputTokens)
                AiTask.entries.forEach { task ->
                    TaskSection(
                        task = task,
                        run = state.runs[task],
                        // До скачивания тоже можно: первый запрос сам запускает загрузку (#560)
                        enabled = state.model != ModelState.Unavailable && state.model != ModelState.Checking,
                        customPrompt = state.customPrompt,
                        onCustomPromptChange = viewModel::onCustomPromptChange,
                        onRun = { viewModel.run(task) },
                    )
                }
            }
            ReachTopBar(
                title = "AI-лаборатория",
                navigation = { BackPill(onBack) },
                background = colors.groupedBackground,
            )
        }
    }
}

@Composable
private fun ModelSection(state: AiLabState, onRefresh: () -> Unit, onDownload: () -> Unit) {
    val status = when (val model = state.model) {
        ModelState.Checking -> "проверяем…"
        ModelState.Unavailable -> "недоступна"
        ModelState.Downloadable -> "можно скачать"
        is ModelState.Downloading -> if (model.total > 0) {
            "качается: ${model.downloaded * 100 / model.total}% (${AiLabViewModel.mb(model.downloaded)} из ${AiLabViewModel.mb(model.total)})"
        } else if (model.downloaded > 0) {
            "качается: ${AiLabViewModel.mb(model.downloaded)}"
        } else {
            "запрос отправлен…"
        }
        ModelState.Available -> "готова"
    }
    GroupedSection(header = "Gemini Nano", footer = state.modelError) {
        GroupedCell("Статус", value = status)
        GroupedCell("Модель", value = state.modelName ?: "—")
        GroupedCell("Лимит токенов", value = state.tokenLimit?.toString() ?: "—")
        GroupedCell("AICore", value = state.aiCore ?: "—")
        if (state.model == ModelState.Downloadable || state.model is ModelState.Downloading) {
            GroupedCell("Скачать модель", onClick = onDownload, accent = true, chevron = false)
        }
        GroupedCell("Проверить снова", onClick = onRefresh, accent = true, chevron = false, divider = false)
    }
}

/** Журнал статуса и скачивания (#560): что ответил AICore и когда. */
@Composable
private fun LogSection(log: List<String>) {
    if (log.isEmpty()) return
    val colors = ReachTheme.colors
    GroupedSection(header = "Журнал") {
        SelectionContainer {
            Text(
                log.joinToString("\n"),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryLabel,
            )
        }
    }
}

@Composable
private fun InputSection(state: AiLabState, onInputChange: (String) -> Unit, onCountTokens: () -> Unit) {
    val footer = buildList {
        if (state.loadingInput) add("загружаем историю…")
        if (state.inputMessages > 0) add("сообщений: ${state.inputMessages}")
        add("символов: ${state.input.length}")
        state.inputTokens?.let { add("токенов: $it") }
    }.joinToString(" · ")
    GroupedSection(header = "Вход", footer = footer) {
        GroupedTextField(
            value = state.input,
            onValueChange = onInputChange,
            placeholder = "Вставьте текст или откройте лабораторию из меню сообщения",
            singleLine = false,
            maxLines = 12,
        )
        GroupedCell("Посчитать токены", onClick = onCountTokens, accent = true, chevron = false, divider = false)
    }
}

@Composable
private fun TaskSection(
    task: AiTask,
    run: AiRun?,
    enabled: Boolean,
    customPrompt: String,
    onCustomPromptChange: (String) -> Unit,
    onRun: () -> Unit,
) {
    val colors = ReachTheme.colors
    val footer = run?.let {
        listOfNotNull(
            it.promptTokens?.let { t -> "промпт: $t ток." },
            it.firstChunkMs?.let { ms -> "первый кусок: $ms мс" },
            it.totalMs?.let { ms -> "всего: $ms мс" },
        ).joinToString(" · ").ifEmpty { null }
    }
    GroupedSection(header = task.title, footer = footer) {
        if (task == AiTask.Custom) {
            GroupedTextField(
                value = customPrompt,
                onValueChange = onCustomPromptChange,
                placeholder = "Промпт; текст из «Входа» добавится после него",
                singleLine = false,
            )
        }
        if (run != null && (run.text.isNotEmpty() || run.error != null)) {
            SelectionContainer {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (run.text.isNotEmpty()) {
                        Text(run.text, style = MaterialTheme.typography.bodyLarge, color = colors.label)
                    }
                    run.error?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = colors.destructive)
                    }
                }
            }
        }
        GroupedCell(
            title = when {
                run?.running == true -> "Думает…"
                run != null -> "Запустить ещё раз"
                else -> "Запустить"
            },
            onClick = if (enabled && run?.running != true) onRun else null,
            accent = enabled,
            chevron = false,
            divider = false,
        )
    }
}

/** Расшифровка (#567): какой режим ML Kit выбран на устройстве и его статус. Проверять — кнопкой «→А» в чате. */
@Composable
private fun SpeechSection() {
    val transcriber = io.github.iufb.reach.ai.rememberAiEntryPoint().transcriber()
    val status by transcriber.status.collectAsStateWithLifecycle()
    val mode = when (transcriber.mode) {
        com.google.mlkit.genai.speechrecognition.SpeechRecognizerOptions.Mode.MODE_ADVANCED -> "продвинутый (Nano)"
        com.google.mlkit.genai.speechrecognition.SpeechRecognizerOptions.Mode.MODE_BASIC -> "базовый"
        else -> "—"
    }
    GroupedSection(header = "Расшифровка", footer = "Проверка: «→А» на голосовом или кружке в чате") {
        GroupedCell("Режим", value = mode)
        GroupedCell("Статус", value = status.toString())
        if (status == io.github.iufb.reach.ai.ModelStatus.Downloadable || status == io.github.iufb.reach.ai.ModelStatus.Failed) {
            GroupedCell("Скачать модель распознавания", onClick = transcriber::download, accent = true, chevron = false)
        }
        GroupedCell("Проверить снова", onClick = transcriber::refresh, accent = true, chevron = false, divider = false)
    }
}
