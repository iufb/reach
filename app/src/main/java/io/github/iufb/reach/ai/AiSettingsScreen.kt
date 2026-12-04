package io.github.iufb.reach.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iufb.reach.R
import io.github.iufb.reach.ui.components.ActionSheet
import io.github.iufb.reach.ui.components.BackPill
import io.github.iufb.reach.ui.components.SheetAction
import io.github.iufb.reach.ui.components.GlassScope
import io.github.iufb.reach.ui.components.GroupedCell
import io.github.iufb.reach.ui.components.GroupedSection
import io.github.iufb.reach.ui.components.ReachTopBar
import io.github.iufb.reach.ui.components.TopBarHeight
import io.github.iufb.reach.ui.components.glassSource
import io.github.iufb.reach.ui.theme.ReachTheme
import javax.inject.Inject

@HiltViewModel
class AiSettingsViewModel @Inject constructor(
    val ai: OnDeviceAi,
    val transcriber: Transcriber,
    private val settings: AiSettings,
) : ViewModel() {
    val prefs = settings.state

    fun update(block: (AiPrefs) -> AiPrefs) = settings.update(block)

    fun removeEditRequest(request: String) = settings.removeEditRequest(request)

    fun setWifiOnly(on: Boolean) {
        settings.update { it.copy(wifiOnly = on) }
        ai.onWifiOnlyChanged()
    }

    fun refresh() {
        ai.refresh()
        transcriber.refresh()
    }
}

/**
 * «Настройки → AI на устройстве» (D1, #563): общий выключатель, модель и её загрузка, функции. Без Gemini
 * Nano остаётся только Расшифровка (базовый режим, ADR-0018). Удалить модель нельзя: ею управляет AICore.
 */
@Composable
fun AiSettingsScreen(onBack: () -> Unit, viewModel: AiSettingsViewModel = hiltViewModel()) {
    val colors = ReachTheme.colors
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val nano by viewModel.ai.status.collectAsStateWithLifecycle()
    val speech by viewModel.transcriber.status.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    val hasNano = nano.supported
    var choosingSpeech by remember { mutableStateOf(false) }
    var choosingEditButton by remember { mutableStateOf(false) }
    if (choosingEditButton) {
        ActionSheet(
            title = stringResource(R.string.ai_settings_edit_button),
            actions = EditButtonMode.entries.map { mode ->
                SheetAction(stringResource(mode.title), bold = mode == prefs.editButton) {
                    viewModel.update { it.copy(editButton = mode) }
                }
            },
            onDismiss = { choosingEditButton = false },
        )
    }
    var deletingRequest by remember { mutableStateOf<String?>(null) }
    deletingRequest?.let { request ->
        ActionSheet(
            title = request,
            actions = listOf(SheetAction(stringResource(R.string.ai_request_delete), destructive = true) { viewModel.removeEditRequest(request) }),
            onDismiss = { deletingRequest = null },
        )
    }
    if (choosingSpeech) {
        ActionSheet(
            title = stringResource(R.string.ai_speech_language_title),
            actions = AiLanguage.entries.map { language ->
                SheetAction(language.title, bold = language == prefs.speech) {
                    viewModel.update { it.copy(speechLanguage = language) }
                }
            },
            onDismiss = { choosingSpeech = false },
        )
    }
    GlassScope {
        Box(Modifier.fillMaxSize().background(colors.groupedBackground)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .glassSource()
                    .verticalScroll(rememberScrollState())
                    .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + TopBarHeight)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AiBadge(64)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.ai_settings_intro),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.secondaryLabel,
                    )
                }
                GroupedSection(header = stringResource(R.string.ai_settings_model)) {
                    SwitchCell(stringResource(R.string.ai_settings_enabled), prefs.enabled) { on -> viewModel.update { it.copy(enabled = on) } }
                    if (hasNano) {
                        ModelCell(stringResource(R.string.ai_model_nano), nano, onDownload = viewModel.ai::download)
                    }
                    if (speech.supported) {
                        ModelCell(stringResource(R.string.ai_model_speech), speech, onDownload = viewModel.transcriber::download)
                    }
                    SwitchCell(stringResource(R.string.ai_settings_wifi_only), prefs.wifiOnly, divider = false, onChange = viewModel::setWifiOnly)
                }
                if (prefs.enabled) {
                    GroupedSection(header = stringResource(R.string.ai_settings_features), footer = stringResource(R.string.ai_settings_features_footer)) {
                        if (hasNano) {
                            SwitchCell(stringResource(R.string.ai_settings_retell), prefs.retell) { on -> viewModel.update { it.copy(retell = on) } }
                            SwitchCell(stringResource(R.string.ai_settings_edit), prefs.edit) { on -> viewModel.update { it.copy(edit = on) } }
                        }
                        SwitchCell(stringResource(R.string.ai_settings_transcribe), prefs.transcribe, divider = prefs.transcribe) { on ->
                            viewModel.update { it.copy(transcribe = on) }
                        }
                        if (prefs.transcribe) {
                            GroupedCell(
                                stringResource(R.string.ai_settings_speech_language),
                                onClick = { choosingSpeech = true },
                                value = prefs.speech.title,
                                chevron = true,
                            )
                            SwitchCell(stringResource(R.string.ai_settings_auto_transcribe), prefs.autoTranscribe, divider = false) { on ->
                                viewModel.update { it.copy(autoTranscribe = on) }
                            }
                        }
                    }
                    // Когда показывать ✦ в поле ввода (#585)
                    if (hasNano && prefs.edit) {
                        GroupedSection(header = stringResource(R.string.ai_settings_edit), footer = stringResource(R.string.ai_settings_edit_button_footer)) {
                            GroupedCell(
                                stringResource(R.string.ai_settings_edit_button),
                                onClick = { choosingEditButton = true },
                                value = stringResource(prefs.editButton.title),
                                chevron = true,
                                divider = false,
                            )
                        }
                    }
                    // Свои запросы Правки (#581, #585): запоминаются, когда их результат применили; здесь — удалить
                    if (hasNano && prefs.edit && prefs.editRequests.isNotEmpty()) {
                        GroupedSection(header = stringResource(R.string.ai_settings_requests), footer = stringResource(R.string.ai_settings_requests_footer)) {
                            prefs.editRequests.forEachIndexed { i, request ->
                                GroupedCell(request, onClick = { deletingRequest = request }, chevron = false, divider = i < prefs.editRequests.lastIndex)
                            }
                        }
                    }
                }
            }
            ReachTopBar(
                title = stringResource(R.string.ai_settings_title),
                navigation = { BackPill(onBack) },
                background = colors.groupedBackground,
            )
        }
    }
}

@Composable
private fun SwitchCell(title: String, checked: Boolean, divider: Boolean = true, onChange: (Boolean) -> Unit) {
    GroupedCell(
        title,
        onClick = { onChange(!checked) },
        chevron = false,
        divider = divider,
        trailing = { Switch(checked = checked, onCheckedChange = onChange) },
    )
}

/** Модель: статус справа; если можно скачать — строка-кнопка; пока качается — прогресс. */
@Composable
private fun ModelCell(title: String, status: ModelStatus, onDownload: () -> Unit) {
    val colors = ReachTheme.colors
    val value = when (status) {
        ModelStatus.Ready -> stringResource(R.string.ai_status_ready)
        ModelStatus.Downloadable -> stringResource(R.string.ai_status_downloadable)
        is ModelStatus.Downloading -> stringResource(R.string.ai_status_downloading)
        ModelStatus.WaitingWifi -> stringResource(R.string.ai_status_waiting_wifi)
        ModelStatus.Failed -> stringResource(R.string.ai_status_failed)
        else -> "—"
    }
    GroupedCell(title, value = value, chevron = false)
    when (status) {
        is ModelStatus.Downloading -> Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) { DownloadProgress(status) }
        ModelStatus.Downloadable, ModelStatus.Failed ->
            GroupedCell(stringResource(if (status == ModelStatus.Failed) R.string.ai_retry else R.string.ai_download), onClick = onDownload, accent = true, chevron = false)
        else -> Unit
    }
    if (status is ModelStatus.Downloading) {
        Text(
            stringResource(R.string.ai_download_background),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            style = MaterialTheme.typography.bodySmall,
            color = colors.secondaryLabel,
        )
    }
}

private val EditButtonMode.title: Int
    get() = when (this) {
        EditButtonMode.Always -> R.string.ai_edit_button_always
        EditButtonMode.Short -> R.string.ai_edit_button_short
        EditButtonMode.Long -> R.string.ai_edit_button_long
        EditButtonMode.Never -> R.string.ai_edit_button_never
    }
