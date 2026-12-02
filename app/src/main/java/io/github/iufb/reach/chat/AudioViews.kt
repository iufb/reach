package io.github.iufb.reach.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.iufb.reach.R
import io.github.iufb.reach.chats.AudioInfo
import io.github.iufb.reach.chats.PhotoInfo
import io.github.iufb.reach.chats.formatDuration
import io.github.iufb.reach.media.AudioPlayer
import io.github.iufb.reach.media.AudioState
import io.github.iufb.reach.media.AudioTrack
import io.github.iufb.reach.media.rememberAudioPlayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import io.github.iufb.reach.ui.components.glass
import io.github.iufb.reach.ui.components.PlayPauseButton
import io.github.iufb.reach.ui.components.WavyProgressLine
import io.github.iufb.reach.ui.theme.ReachMotion
import io.github.iufb.reach.ui.theme.ReachTheme
import io.github.iufb.reach.ui.components.WavySeekBar

/** Трек в пузыре: обложка с ▶/⏸, название, исполнитель, прогресс и время. */
@Composable
internal fun AudioRow(
    audio: AudioInfo,
    /** Состояние плеера, если играет этот трек; иначе `null`. */
    playback: AudioState?,
    onToggle: () -> Unit,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val playing = playback?.isPlaying == true
    Row(modifier.padding(vertical = 2.dp).widthIn(max = 280.dp), verticalAlignment = Alignment.CenterVertically) {
        // Без обложки — круглая кнопка, как в Telegram iOS; с обложкой — скруглённый квадрат
        // Expressive (ADR-0016, #487): play/pause с морфингом; с обложкой — значок поверх затемнённой обложки
        if (audio.cover != null) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                Cover(audio.cover, 48.dp)
                Box(Modifier.fillMaxSize().background(bubbleStyle().accent.copy(alpha = 0.45f)))
                PlayPauseButton(playing, onToggle, size = 48.dp, iconSize = 24.dp, containerColor = Color.Transparent, iconColor = bubbleStyle().onAccent)
            }
        } else {
            PlayPauseButton(playing, onToggle, size = 48.dp, iconSize = 24.dp, containerColor = bubbleStyle().accent, iconColor = bubbleStyle().onAccent)
        }
        // Ширина и высота не зависят от того, играет ли трек: иначе при старте и остановке лента дёргается (#215)
        Column(Modifier.padding(start = 10.dp).width(AUDIO_INFO_WIDTH)) {
            Text(audio.displayTitle, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (audio.performer.isNotBlank()) {
                Text(
                    audio.performer,
                    style = MaterialTheme.typography.bodySmall,
                    color = bubbleStyle().secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Перемотка — волна, пока играет (как плашка в шапке, #487)
            WavySeekBar(
                value = playback?.progress ?: 0f,
                onValueChange = onSeek,
                waving = playing,
                color = bubbleStyle().accent,
                trackColor = bubbleStyle().accent.copy(alpha = if (playback != null) 0.25f else 0.2f),
                enabled = playback != null,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                if (playback != null) {
                    "${formatDuration(playback.positionMs / 1000)} / ${formatDuration(playback.durationMs / 1000)}"
                } else {
                    formatDuration(audio.duration.toLong())
                },
                style = MaterialTheme.typography.labelSmall,
                color = bubbleStyle().secondary,
            )
        }
    }
}

@Composable
private fun Cover(cover: PhotoInfo?, size: Dp) {
    if (cover == null) {
        Box(Modifier.size(size).background(bubbleStyle().accent))
        return
    }
    AsyncImage(cover.preview ?: cover.minithumbnail, null, Modifier.size(size), contentScale = ContentScale.Crop)
}

/**
 * Плашка «сейчас играет» под шапкой, пока что-то играет, как в Telegram iOS (#487): стеклянная, как
 * «Закреплённое». Тап — к сообщению, которое играет ([onOpen]); отдельного экрана плеера нет, как в iOS.
 * Появляется и уезжает на пружинах ADR-0016.
 */
@Composable
internal fun NowPlayingBar(onOpen: (chatId: Long, messageId: Long) -> Unit) {
    val player = rememberAudioPlayer()
    val state by player.state.collectAsState()
    // Последний трек держим, чтобы плашка уезжала анимированно, а не пропадала разом (#215)
    var lastTrack by remember { mutableStateOf(state.track) }
    SideEffect { state.track?.let { lastTrack = it } }
    AnimatedVisibility(
        visible = state.track != null,
        enter = expandVertically(ReachMotion.defaultSpatial()) + fadeIn(ReachMotion.defaultEffects()),
        exit = shrinkVertically(ReachMotion.defaultEffects()) + fadeOut(ReachMotion.fastEffects()),
    ) {
        val track = state.track ?: lastTrack
        if (track != null) NowPlayingContent(track, state, player, onOpen)
    }
}

@Composable
private fun NowPlayingContent(track: AudioTrack, state: AudioState, player: AudioPlayer, onOpen: (Long, Long) -> Unit) {
    val colors = ReachTheme.colors
    Box(Modifier.fillMaxWidth().glass(RectangleShape, elevated = false)) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(track.chatId, track.messageId) }
                    .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayPauseButton(
                    playing = state.isPlaying,
                    onClick = { if (state.isPlaying) player.pause() else player.resume() },
                    size = PLAY_SIZE,
                    iconSize = 20.dp,
                    containerColor = colors.accent.copy(alpha = PLAY_FILL_ALPHA),
                    iconColor = colors.accent,
                )
                Spacer(Modifier.width(10.dp))
                // Сменился трек — подписи уезжают вверх, новые приходят снизу на пружине
                AnimatedContent(
                    targetState = track,
                    modifier = Modifier.weight(1f),
                    contentKey = { it.key },
                    transitionSpec = {
                        (slideInVertically(ReachMotion.defaultSpatial()) { it / 2 } + fadeIn(ReachMotion.defaultEffects())) togetherWith
                            (slideOutVertically(ReachMotion.defaultEffects()) { -it / 2 } + fadeOut(ReachMotion.fastEffects()))
                    },
                    label = "nowPlayingTrack",
                ) { shown ->
                    // У голосового и кружка — имя отправителя и вид сообщения, у музыки — название и исполнитель
                    val voiceFrom = shown.isMessageMedia && shown.performer.isNotBlank()
                    Column {
                        Text(
                            if (voiceFrom) shown.performer else trackTitle(shown),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subtitle = if (voiceFrom) messageMediaLabel(shown) else shown.performer
                        if (subtitle.isNotBlank()) {
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.secondaryLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                // Скорость — у голосовых и кружков (#514); у музыки, как в iOS, её нет
                if (track.isMessageMedia) {
                    SpeedPill(
                        speed = state.speed,
                        onClick = player::cycleSpeed,
                        textColor = colors.accent,
                        containerColor = colors.accent.copy(alpha = PLAY_FILL_ALPHA),
                    )
                }
                Box(
                    Modifier.size(CLOSE_SIZE).clip(CircleShape).clickable(role = Role.Button, onClick = player::stop),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.player_close),
                        modifier = Modifier.size(18.dp),
                        tint = colors.secondaryLabel,
                    )
                }
            }
            // Прогресс — волна, пока играет; на паузе разглаживается (ADR-0016)
            WavyProgressLine(
                progress = { state.progress },
                waving = state.isPlaying,
                color = colors.accent,
                trackColor = colors.accent.copy(alpha = TRACK_ALPHA),
                modifier = Modifier.fillMaxWidth().height(PROGRESS_HEIGHT).padding(horizontal = 8.dp),
            )
            HorizontalDivider(thickness = 0.5.dp, color = colors.separator)
        }
    }
}

/** Пилюля скорости «1×», «1,5×», «2×»: тап — следующая скорость общей очереди воспроизведения. */
@Composable
internal fun SpeedPill(speed: Float, onClick: () -> Unit, textColor: Color, containerColor: Color, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.player_speed, formatSpeed(speed))
    Box(
        modifier
            .clip(RoundedCornerShape(SPEED_CORNER))
            .background(containerColor)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.player_speed_change), onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = textColor, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}

/** 1 → «1», 1,5 → «1,5» с десятичным разделителем языка. */
@Composable
private fun formatSpeed(speed: Float): String {
    val locale = LocalConfiguration.current.locales[0]
    return if (speed % 1f == 0f) speed.toInt().toString() else java.text.DecimalFormat("0.#", java.text.DecimalFormatSymbols(locale)).format(speed)
}

@Composable
private fun trackTitle(track: AudioTrack): String = when {
    track.title.isNotBlank() -> track.title
    track.isMessageMedia -> messageMediaLabel(track)
    else -> stringResource(R.string.content_audio)
}

@Composable
private fun messageMediaLabel(track: AudioTrack): String =
    stringResource(if (track.isVideoNote) R.string.content_video_note else R.string.content_voice_note)

private val AUDIO_INFO_WIDTH = 200.dp
private val PLAY_SIZE = 34.dp
private val CLOSE_SIZE = 36.dp
private val SPEED_CORNER = 8.dp
private val PROGRESS_HEIGHT = 8.dp
private const val PLAY_FILL_ALPHA = 0.12f
private const val TRACK_ALPHA = 0.2f

