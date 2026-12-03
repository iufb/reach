package io.github.iufb.reach.ai

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.audio.AudioSource
import com.google.mlkit.genai.speechrecognition.SpeechRecognition
import com.google.mlkit.genai.speechrecognition.SpeechRecognizer
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerOptions
import com.google.mlkit.genai.speechrecognition.SpeechRecognizerResponse
import com.google.mlkit.genai.speechrecognition.speechRecognizerOptions
import com.google.mlkit.genai.speechrecognition.speechRecognizerRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iufb.reach.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Расшифровка одного голосового или кружка (#568). */
data class Transcript(
    val text: String = "",
    val running: Boolean = false,
    val failed: Boolean = false,
    /** Текст раскрыт в пузыре. */
    val expanded: Boolean = true,
)

/**
 * Расшифровка голосовых и кружков на устройстве: ML Kit Speech Recognition (ADR-0018). Продвинутый режим
 * (Gemini Nano), где он есть, иначе базовый (Android 12+). Язык речи — из настроек. Расшифровки живут в памяти, пока открыто
 * приложение — своей базы нет (#568). Одна расшифровка за раз: распознаватель общий.
 */
@Singleton
class Transcriber @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val settings: AiSettings,
) {
    private val _status = MutableStateFlow<ModelStatus>(ModelStatus.Checking)
    val status: StateFlow<ModelStatus> = _status.asStateFlow()

    /** Какой режим выбран: [SpeechRecognizerOptions.Mode]; `null` — ещё не знаем или не поддерживается. */
    var mode: Int? = null
        private set

    private var recognizer: SpeechRecognizer? = null
    private val busy = Mutex()
    private var download: Job? = null

    /** По id файла голосового или кружка. */
    private val _transcripts = MutableStateFlow<Map<Int, Transcript>>(emptyMap())
    val transcripts: StateFlow<Map<Int, Transcript>> = _transcripts.asStateFlow()

    init {
        scope.launch { check() }
        // Язык речи сменили в настройках: распознаватель под новый язык, старые расшифровки сбрасываем —
        // скорее всего, они были на чужом языке и кривые
        scope.launch {
            settings.state.map { it.speech }.distinctUntilChanged().drop(1).collect {
                busy.withLock {
                    recognizer?.close()
                    recognizer = null
                    mode = null
                    download?.cancel()
                    _status.value = ModelStatus.Checking
                    _transcripts.value = emptyMap()
                    check()
                }
            }
        }
    }

    fun refresh() {
        scope.launch { check() }
    }

    private fun locale(): Locale = settings.state.value.speech.locale

    private suspend fun check() {
        val current = recognizer
        if (current != null) {
            _status.value = map(runCatching { current.checkStatus() }.getOrDefault(FeatureStatus.UNAVAILABLE))
            return
        }
        for (candidate in listOf(SpeechRecognizerOptions.Mode.MODE_ADVANCED, SpeechRecognizerOptions.Mode.MODE_BASIC)) {
            val client = runCatching {
                SpeechRecognition.getClient(speechRecognizerOptions {
                    locale = locale()
                    preferredMode = candidate
                })
            }.getOrNull() ?: continue
            val status = runCatching { client.checkStatus() }
                .onFailure { Log.w(TAG, "checkStatus mode $candidate failed", it) }
                .getOrDefault(FeatureStatus.UNAVAILABLE)
            if (status != FeatureStatus.UNAVAILABLE) {
                recognizer = client
                mode = candidate
                _status.value = map(status)
                Log.i(TAG, "mode $candidate status $status")
                return
            }
            client.close()
        }
        _status.value = ModelStatus.Unsupported
    }

    private fun map(status: Int): ModelStatus = when (status) {
        FeatureStatus.AVAILABLE -> ModelStatus.Ready
        FeatureStatus.DOWNLOADABLE -> ModelStatus.Downloadable
        FeatureStatus.DOWNLOADING -> ModelStatus.Downloading(0, 0)
        else -> ModelStatus.Unsupported
    }

    fun download() {
        val client = recognizer ?: return
        if (download?.isActive == true) return
        _status.value = ModelStatus.Downloading(0, 0)
        download = scope.launch {
            var total = 0L
            try {
                client.download().collect { event ->
                    when (event) {
                        is DownloadStatus.DownloadStarted -> {
                            total = event.bytesToDownload
                            _status.value = ModelStatus.Downloading(0, total)
                        }
                        is DownloadStatus.DownloadProgress -> _status.value = ModelStatus.Downloading(event.totalBytesDownloaded, total)
                        is DownloadStatus.DownloadFailed -> _status.value = ModelStatus.Failed
                        is DownloadStatus.DownloadCompleted -> check()
                        else -> Unit
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "download failed", e)
                _status.value = ModelStatus.Failed
            }
        }
    }

    /** Свернуть или раскрыть уже готовый текст. */
    fun toggle(fileId: Int) = _transcripts.update { map ->
        val t = map[fileId] ?: return@update map
        map + (fileId to t.copy(expanded = !t.expanded))
    }

    /**
     * Расшифровать файл; [path] скачивает его и отдаёт путь. [video] — кружок: сначала вынимаем звуковую дорожку в .m4a, распознаватель
     * понимает аудиофайлы (MP3, WAV, FLAC, M4A, OGG). Повторный вызов для готового текста ничего не делает.
     */
    fun transcribe(fileId: Int, video: Boolean, path: suspend () -> String) {
        val existing = _transcripts.value[fileId]
        if (existing != null && (existing.running || (!existing.failed && existing.text.isNotEmpty()))) return
        if (recognizer == null) return
        set(fileId) { Transcript(running = true) }
        scope.launch {
            val local = runCatching { path() }.onFailure { Log.w(TAG, "download $fileId failed", it) }.getOrNull()
            if (local == null) {
                set(fileId) { it.copy(running = false, failed = true) }
                return@launch
            }
            busy.withLock {
                // Берём под замком: пока ждали, язык могли сменить и распознаватель пересоздать
                val client = recognizer
                if (client == null) {
                    set(fileId) { it.copy(running = false, failed = true) }
                    return@withLock
                }
                val audio = if (video) withContext(Dispatchers.IO) { extractAudio(File(local)) } else File(local)
                if (audio == null) {
                    set(fileId) { it.copy(running = false, failed = true) }
                    return@withLock
                }
                var source: AudioSource? = null
                try {
                    val src = AudioSource.fromFile(audio)
                    source = src
                    val finals = StringBuilder()
                    client.startRecognition(speechRecognizerRequest { audioSource = src }).collect { response ->
                        when (response) {
                            is SpeechRecognizerResponse.PartialTextResponse ->
                                set(fileId) { it.copy(text = join(finals, response.text)) }
                            is SpeechRecognizerResponse.FinalTextResponse -> {
                                finals.append(response.text.trim()).append(' ')
                                set(fileId) { it.copy(text = finals.toString().trim()) }
                            }
                            is SpeechRecognizerResponse.ErrorResponse -> {
                                Log.w(TAG, "recognition error: ${OnDeviceAi.describe(response.e)}")
                                set(fileId) { it.copy(failed = true) }
                            }
                            else -> Unit
                        }
                    }
                    set(fileId) { it.copy(running = false, failed = it.failed && it.text.isEmpty()) }
                } catch (e: Throwable) {
                    Log.w(TAG, "transcribe $fileId failed", e)
                    set(fileId) { it.copy(running = false, failed = true) }
                } finally {
                    runCatching { source?.close() }
                    if (video) audio.delete()
                }
            }
        }
    }

    private fun join(finals: StringBuilder, partial: String) = (finals.toString() + partial).trim()

    private fun set(fileId: Int, block: (Transcript) -> Transcript) =
        _transcripts.update { it + (fileId to block(it[fileId] ?: Transcript())) }

    /** Звуковая дорожка видео в отдельный .m4a без перекодирования; `null` — дорожки нет. */
    private fun extractAudio(video: File): File? {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            extractor.setDataSource(video.path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val out = File(context.cacheDir, "transcribe-${video.nameWithoutExtension}.m4a")
            muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outTrack = muxer.addTrack(format)
            muxer.start()
            val size = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 1 shl 20
            val buffer = ByteBuffer.allocate(size)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val read = extractor.readSampleData(buffer, 0)
                if (read < 0) break
                val key = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                info.set(0, read, extractor.sampleTime, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                muxer.writeSampleData(outTrack, buffer, info)
                extractor.advance()
            }
            muxer.stop()
            out
        } catch (e: Throwable) {
            Log.w(TAG, "extract audio failed", e)
            null
        } finally {
            runCatching { muxer?.release() }
            extractor.release()
        }
    }

    private companion object {
        const val TAG = "Transcriber"
    }
}
