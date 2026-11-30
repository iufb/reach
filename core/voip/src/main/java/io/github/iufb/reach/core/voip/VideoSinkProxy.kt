package io.github.iufb.reach.core.voip

import org.webrtc.VideoFrame
import org.webrtc.VideoSink

/**
 * Приёмник кадров, к которому экран подключает и отключает свой рендер: натив получает его один раз
 * при старте звонка, а рендеры появляются и исчезают вместе с экраном.
 */
class VideoSinkProxy : VideoSink {
    @Volatile var target: VideoSink? = null

    override fun onFrame(frame: VideoFrame) {
        target?.onFrame(frame)
    }
}
