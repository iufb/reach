package io.github.iufb.reach.core.voip

import org.webrtc.VideoSink

/**
 * Камера для видеозвонка (#411): кадры сразу идут в [localSink] (своё превью), а собеседнику — после
 * [CallInstance.setVideoCapture] или передачи в [CallInstance.start]. Живёт дольше звонка — превью можно
 * включить до ответа. Камеру открывает [VideoCapturerDevice]. После [release] объект не использовать.
 */
class VideoCapture private constructor(internal val ptr: Long) {
    private var released = false

    /** Переключить фронтальную / основную камеру. */
    fun switchCamera(front: Boolean) {
        if (!released) nativeSwitchCamera(ptr, front)
    }

    /** Остановить захват (камера гаснет), не разрывая связь со звонком; `true` — снова снимать. */
    fun setActive(active: Boolean) {
        if (!released) nativeSetState(ptr, if (active) STATE_ACTIVE else STATE_INACTIVE)
    }

    fun release() {
        if (!released) {
            released = true
            nativeDestroy(ptr)
        }
    }

    companion object {
        private const val STATE_INACTIVE = 0
        private const val STATE_ACTIVE = 2

        /** `null` — камеры нет или tgcalls не загрузился. Нужно разрешение CAMERA. */
        fun create(localSink: VideoSink, front: Boolean = true): VideoCapture? {
            TgCalls.requireLoaded()
            val ptr = nativeCreate(localSink, front)
            return if (ptr == 0L) null else VideoCapture(ptr)
        }

        @JvmStatic private external fun nativeCreate(localSink: VideoSink, front: Boolean): Long
        @JvmStatic private external fun nativeSwitchCamera(ptr: Long, front: Boolean)
        @JvmStatic private external fun nativeSetState(ptr: Long, state: Int)
        @JvmStatic private external fun nativeDestroy(ptr: Long)
    }
}
