package io.github.iufb.reach.ai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Пересказ для одного экрана (#564, #565): открыть шторку, а если модели ещё нет — шторку скачивания;
 * когда модель скачалась, пересказ начинается сам. Живёт в scope вьюмодели.
 */
class RetellController(
    private val scope: CoroutineScope,
    private val retell: Retell,
    private val ai: OnDeviceAi,
    private val settings: AiSettings,
) {
    private val _state = MutableStateFlow<RetellState?>(null)

    /** Открытая шторка Пересказа; `null` — закрыта. */
    val state: StateFlow<RetellState?> = _state.asStateFlow()

    private val _needModel = MutableStateFlow(false)

    /** Показать шторку скачивания модели. */
    val needModel: StateFlow<Boolean> = _needModel.asStateFlow()

    private var job: Job? = null
    private var waiting: Job? = null

    /** [language] — выбранный в шторке; запоминаем его для следующих Пересказов. */
    fun start(chatId: Long, language: AiLanguage = settings.state.value.retellIn) {
        if (language != settings.state.value.retellIn) settings.update { it.copy(retellLanguage = language) }
        if (ai.status.value != ModelStatus.Ready) {
            _needModel.value = true
            waiting?.cancel()
            waiting = scope.launch {
                ai.status.first { it == ModelStatus.Ready }
                if (_needModel.value) {
                    _needModel.value = false
                    run(chatId, language)
                }
            }
            return
        }
        run(chatId, language)
    }

    private fun run(chatId: Long, language: AiLanguage) {
        job?.cancel()
        job = scope.launch {
            retell.run(chatId, language).collect { _state.value = it }
        }
    }

    fun close() {
        job?.cancel()
        _state.value = null
    }

    fun closeModelSheet() {
        _needModel.value = false
        waiting?.cancel()
    }
}
