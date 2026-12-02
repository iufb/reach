package io.github.iufb.reach.media

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.PowerManager
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iufb.reach.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Разговорный динамик по датчику приближения (#516), как в Telegram: пока на экране приложения
 * играет голосовое или кружок, у уха звук уходит в разговорный динамик, а экран гаснет. Опустил
 * телефон — пауза и снова основной динамик. Сам ничего не запускает; музыку не трогает; с
 * наушниками и во время звонка не включается.
 *
 * Датчик слушаем, только пока что-то играет и приложение на экране ([setForeground]): иначе он
 * зря тратит батарею, а у телефона в кармане гасил бы экран.
 */
@Singleton
class EarpieceRouting @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audio: AudioPlayer,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val proximity: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)

    private val foreground = MutableStateFlow(false)
    private var listening = false
    /** Звук сейчас в разговорном динамике — значит, телефон у уха. */
    private var atEar = false
    private var screenOff: PowerManager.WakeLock? = null

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val sensor = proximity ?: return
            // Большинство датчиков бинарные: «близко» — меньше максимума
            val near = event.values.firstOrNull()?.let { it < sensor.maximumRange && it < NEAR_CM } == true
            if (near) toEar() else fromEar()
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun start() {
        if (proximity == null) return
        scope.launch(Dispatchers.Main) {
            combine(audio.state, foreground) { state, shown ->
                shown && state.isPlaying && state.track?.isMessageMedia == true
            }
                .distinctUntilChanged()
                .collect { active -> if (active) listen() else if (!atEar) stopListening() }
        }
    }

    /** Экран приложения виден (onStart) или скрыт (onStop). */
    fun setForeground(shown: Boolean) {
        foreground.value = shown
        if (!shown) {
            fromEar(pause = false)
            stopListening()
        }
    }

    private fun listen() {
        if (listening) return
        listening = true
        sensors.registerListener(listener, proximity, SensorManager.SENSOR_DELAY_NORMAL)
        // Пока датчик слушаем, система сама гасит экран, когда к нему что-то близко
        screenOff = power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, WAKE_TAG).apply {
            setReferenceCounted(false)
            acquire(MAX_SCREEN_OFF_MS)
        }
    }

    private fun stopListening() {
        if (!listening) return
        listening = false
        sensors.unregisterListener(listener)
        screenOff?.takeIf { it.isHeld }?.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
        screenOff = null
    }

    private fun toEar() {
        if (atEar) return
        val state = audio.state.value
        if (!state.isPlaying || state.track?.isMessageMedia != true) return
        // Звонок или своя гарнитура: туда не вмешиваемся
        if (audioManager.mode != AudioManager.MODE_NORMAL || hasHeadset()) return
        val earpiece = audioManager.availableCommunicationDevices
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE } ?: return
        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager.setCommunicationDevice(earpiece)
            audio.setEarpiece(true)
            atEar = true
        }.onFailure { Log.w(TAG, "earpiece routing failed", it) }
    }

    /** Телефон убрали от уха: основной динамик; если [pause] — пауза, чтобы продолжение не услышали рядом. */
    private fun fromEar(pause: Boolean = true) {
        if (!atEar) return
        atEar = false
        if (pause) audio.pause()
        runCatching {
            audio.setEarpiece(false)
            audioManager.clearCommunicationDevice()
            audioManager.mode = AudioManager.MODE_NORMAL
        }.onFailure { Log.w(TAG, "speaker routing failed", it) }
        // Пауза снимает «играет» — датчик больше не нужен
        val state = audio.state.value
        if (!state.isPlaying) stopListening()
    }

    private fun hasHeadset(): Boolean = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
        it.type in HEADSETS
    }

    private companion object {
        const val TAG = "EarpieceRouting"
        const val WAKE_TAG = "reach:earpiece"
        /** Датчики с непрерывной шкалой: ближе этого — «у уха». */
        const val NEAR_CM = 5f
        /** Страховка: даже если забудем отпустить, экран не будет гаснуть дольше часа. */
        const val MAX_SCREEN_OFF_MS = 60 * 60 * 1000L
        val HEADSETS = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_HEARING_AID,
        )
    }
}
