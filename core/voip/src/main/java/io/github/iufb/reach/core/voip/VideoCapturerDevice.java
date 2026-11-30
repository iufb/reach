package io.github.iufb.reach.core.voip;

import android.content.Context;
import android.media.projection.MediaProjection;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import io.github.iufb.reach.core.voip.compat.ApplicationLoader;

import org.webrtc.Camera2Enumerator;
import org.webrtc.CameraVideoCapturer;
import org.webrtc.CapturerObserver;
import org.webrtc.EglBase;
import org.webrtc.SurfaceTextureHelper;

/**
 * Камера для звонка (#411). Платформенный код tgcalls ищет этот класс по имени (у Telegram —
 * org.telegram.messenger.voip.VideoCapturerDevice; имя и JNI-символ переписывает native/voip/CMakeLists.txt)
 * и зовёт его методы из натива:
 * <ul>
 *   <li>{@code <init>(Z)} — на каждый захват (AndroidContext);</li>
 *   <li>{@code init(JLjava/lang/String;)} — камера «front» / «back»; при смене камеры приходит снова с новым ptr;</li>
 *   <li>{@code onStateChanged(JI)} — 0 выключено, 1 пауза, 2 идёт;</li>
 *   <li>{@code onAspectRatioRequested(F)}, {@code onDestroy()};</li>
 *   <li>статические {@code getSharedEGLContext()} (кодеки, рендер) и {@code getMediaProjection()}.</li>
 * </ul>
 * Кадры камеры уходят в {@link CapturerObserver} нативного источника — его даёт {@link #nativeGetJavaVideoCapturerObserver}.
 * Вся работа с камерой — на своём потоке.
 */
public final class VideoCapturerDevice {
    private static final String TAG = "VideoCapturerDevice";
    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    private static final int FPS = 30;
    private static final int STATE_ACTIVE = 2;

    private static EglBase eglBase;

    private final boolean screencast;
    private HandlerThread thread;
    private Handler handler;
    private SurfaceTextureHelper textureHelper;
    private CameraVideoCapturer capturer;
    private long nativePtr;
    private boolean capturing;

    public VideoCapturerDevice(boolean screencast) {
        this.screencast = screencast;
    }

    /** Новый нативный источник [ptr] и камера [deviceName]: при смене камеры — заново с новым источником. */
    private void init(long ptr, String deviceName) {
        if (screencast) return;
        if (thread == null) {
            thread = new HandlerThread("reach-camera");
            thread.start();
            handler = new Handler(thread.getLooper());
        }
        handler.post(() -> {
            Context context = ApplicationLoader.applicationContext;
            if (context == null) return;
            releaseCapturer();
            nativePtr = ptr;
            Camera2Enumerator enumerator = new Camera2Enumerator(context);
            String camera = pickCamera(enumerator, !"back".equals(deviceName));
            if (camera == null) {
                Log.w(TAG, "no camera for " + deviceName);
                return;
            }
            if (textureHelper == null) {
                textureHelper = SurfaceTextureHelper.create("reach-camera-texture", getSharedEGLContext());
            }
            capturer = enumerator.createCapturer(camera, null);
            CapturerObserver observer = nativeGetJavaVideoCapturerObserver(ptr);
            capturer.initialize(textureHelper, context, observer);
            capturer.startCapture(WIDTH, HEIGHT, FPS);
            capturing = true;
        });
    }

    private void onStateChanged(long ptr, int state) {
        if (handler == null) return;
        handler.post(() -> {
            if (ptr != nativePtr || capturer == null) return;
            boolean active = state == STATE_ACTIVE;
            if (active && !capturing) {
                capturer.startCapture(WIDTH, HEIGHT, FPS);
                capturing = true;
            } else if (!active && capturing) {
                stopCapture();
            }
        });
    }

    /** Формат кадра выбирает сам WebRTC — просьбу о пропорциях не выполняем. */
    private void onAspectRatioRequested(float aspectRatio) {}

    public void onDestroy() {
        if (handler == null) return;
        handler.post(() -> {
            releaseCapturer();
            nativePtr = 0;
            if (textureHelper != null) {
                textureHelper.dispose();
                textureHelper = null;
            }
            thread.quitSafely();
        });
    }

    private void stopCapture() {
        try {
            capturer.stopCapture();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        capturing = false;
    }

    private void releaseCapturer() {
        if (capturer == null) return;
        if (capturing) stopCapture();
        capturer.dispose();
        capturer = null;
    }

    private static String pickCamera(Camera2Enumerator enumerator, boolean front) {
        String fallback = null;
        for (String name : enumerator.getDeviceNames()) {
            if (enumerator.isFrontFacing(name) == front) return name;
            if (fallback == null) fallback = name;
        }
        return fallback;
    }

    /** Общий EGL-контекст для аппаратных кодеков, камеры и рендера. Зовёт и натив (AndroidInterface). */
    public static synchronized EglBase.Context getSharedEGLContext() {
        if (eglBase == null) {
            eglBase = EglBase.create(null, EglBase.CONFIG_PLAIN);
        }
        return eglBase != null ? eglBase.getEglBaseContext() : null;
    }

    /** Захват звука экрана (WebRtcAudioRecord) — не поддерживаем. */
    public static MediaProjection getMediaProjection() {
        return null;
    }

    private static native CapturerObserver nativeGetJavaVideoCapturerObserver(long ptr);
}
