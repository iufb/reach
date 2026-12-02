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
) {
    private val _state = MutableStateFlow<RetellState?>(null)

    /** Открытая шторка Пересказа; `null` — закрыта. */
    val state: StateFlow<RetellState?> = _state.asStateFlow()

    private val _needModel = MutableStateFlow(false)

    /** Показать шторку скачивания модели. */
    val needModel: StateFlow<Boolean> = _needModel.asStateFlow()

    private var job: Job? = null
    private var waiting: Job? = null

    fun start(chatId: Long) {
        if (ai.status.value != ModelStatus.Ready) {
            _needModel.value = true
            waiting?.cancel()
            waiting = scope.launch {
                ai.status.first { it == ModelStatus.Ready }
                if (_needModel.value) {
                    _needModel.value = false
                    run(chatId)
                }
            }
            return
        }
        run(chatId)
    }

    private fun run(chatId: Long) {
        job?.cancel()
        job = scope.launch {
            retell.run(chatId).collect { _state.value = it }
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
