package io.github.iufb.reach.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.Player
import io.github.iufb.reach.R
import io.github.iufb.reach.chats.VideoNoteInfo
import io.github.iufb.reach.chats.formatDuration
import io.github.iufb.reach.media.AudioState
import io.github.iufb.reach.media.MediaKind
import io.github.iufb.reach.media.currentAutoDownloadRules
import io.github.iufb.reach.media.rememberAudioPlayer
import io.github.iufb.reach.media.rememberVideoPlayers
import io.github.iufb.reach.ui.components.ContainedLoadingIndicator
import io.github.iufb.reach.ui.components.rememberAnimationsEnabled
import io.github.iufb.reach.ui.theme.ReachMotion
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.first

/**
 * Видеокружок без пузыря (PRODUCT.md §4.4). Тапы обрабатывает вызывающий: так долгое нажатие и
 * выделение работают как у остальных сообщений.
 *
 * В ленте кружок беззвучно крутится по кругу. Со звуком он играет в общей очереди воспроизведения
 * ([io.github.iufb.reach.media.AudioPlayer], #511): [playback] не `null`, пока этот кружок в ней
 * текущий, и тогда картинка идёт из того же плеера, что и звук.
 * Текущий кружок увеличивается почти на всю ширину экрана, на паузе в центре ▶ (#512).
 * [isViewed] — у входящих непросмотренных рядом с длительностью точка.
 * [pressSource] — нажатия того же `combinedClickable`, что в [modifier]: кружок слегка сжимается.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VideoNoteView(
    note: VideoNoteInfo,
    playback: AudioState?,
    isViewed: Boolean,
    modifier: Modifier = Modifier,
    pressSource: InteractionSource? = null,
    /** Расшифровка на устройстве (#568); текст рисует вызывающий под кружком. */
    transcript: io.github.iufb.reach.ai.Transcript? = null,
    /** «→А» на кружке; `null` — Расшифровка недоступна. */
    onTranscribe: (() -> Unit)? = null,
) {
    val rules = currentAutoDownloadRules()
    val player = rememberAudioPlayer()
    var requested by remember(note.file) { mutableStateOf(false) }
    /** Доля, к которой ведут ползунок; `null` — не перематывают. */
    var scrub by remember(note.file) { mutableStateOf<Float?>(null) }
    val autoPlay = requested || rules.allows(MediaKind.Video, note.size)
    val animate = rememberAnimationsEnabled()
    val screenWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val expandedSize = (screenWidth - NOTE_EXPANDED_INSET).coerceIn(NOTE_SIZE, NOTE_EXPANDED_MAX)
    val target = if (playback != null) expandedSize else NOTE_SIZE
    val noteSize by if (animate) {
        animateDpAsState(target, ReachMotion.slowSpatial(), label = "noteSize")
    } else {
        remember(target) { mutableStateOf(target) }
    }
    val pressed = pressSource?.collectIsPressedAsState()?.value == true
    val pressScale by animateFloatAsState(
        if (pressed && animate) PRESSED_SCALE else 1f,
        ReachMotion.fastSpatial(),
        label = "notePress",
    )
    // Лента прижата к низу, и кружок растёт вверх, под шапку: увеличившись, докручиваем его в видимую часть
    val requester = remember { BringIntoViewRequester() }
    val density = LocalDensity.current
    val topInset = with(density) { (LocalListTopInset.current + NOW_PLAYING_ALLOWANCE).toPx() }
    val expandedPx = with(density) { expandedSize.toPx() }
    val current = playback != null
    LaunchedEffect(current) {
        if (!current) return@LaunchedEffect
        snapshotFlow { noteSize }.first { it == expandedSize }
        requester.bringIntoView(Rect(0f, -topInset, expandedPx, expandedPx))
    }
    // width + aspectRatio, а не size: в узкой колонке кружок уменьшается, но остаётся кругом
    Box(
        modifier
            .bringIntoViewRequester(requester)
            .width(noteSize)
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().clip(CircleShape)) {
            PhotoThumbnail(note.poster, Modifier.fillMaxSize(), square = true, autoDownload = false)
            if (playback != null) QueueNoteSurface()
            else if (autoPlay) InlineNotePlayer(note)
        }
        val paused = playback != null && !playback.isPlaying && !playback.isBuffering && scrub == null
        AnimatedVisibility(
            visible = paused,
            enter = fadeIn(ReachMotion.defaultEffects()) + scaleIn(ReachMotion.fastSpatial(), initialScale = 0.6f),
            exit = fadeOut(ReachMotion.fastEffects()) + scaleOut(ReachMotion.fastEffects(), targetScale = 0.6f),
        ) {
            Box(
                Modifier.size(PAUSED_BADGE).background(Color.Black.copy(alpha = SCRIM_ALPHA), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_play),
                    contentDescription = stringResource(R.string.video_play),
                    tint = Color.White,
                    modifier = Modifier.size(PAUSED_ICON),
                )
            }
        }
        if (playback?.isBuffering == true) {
            ContainedLoadingIndicator(color = Color.White, containerColor = Color.Black.copy(alpha = SCRIM_ALPHA))
        }
        // Кольцо прогресса с ползунком; ведёшь пальцем по краю — перемотка (#513)
        if (playback != null) {
            NoteRing(
                progress = scrub ?: playback.progress,
                onScrub = { scrub = it },
                onScrubEnd = { fraction, resume ->
                    player.seekTo(fraction)
                    if (resume) player.resume()
                    scrub = null
                },
                onScrubStart = { wasPlaying ->
                    if (wasPlaying) player.pause()
                },
                isPlaying = playback.isPlaying,
            )
        }
        if (playback != null) {
            // Поверх кольца: тап по пилюле не начинает перемотку
            SpeedPill(
                speed = playback.speed,
                onClick = player::cycleSpeed,
                textColor = Color.White,
                containerColor = Color.Black.copy(alpha = 0.5f),
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 8.dp),
            )
        }
        if (!autoPlay && playback == null) {
            DownloadBadge(note.size, onClick = { requested = true })
        }
        if (playback == null && onTranscribe != null) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 8.dp)) {
                TranscribeButton(transcript, onClick = onTranscribe, tint = Color.White, background = Color.Black.copy(alpha = 0.5f))
            }
        }
        // Длительность; во время просмотра — сколько осталось
        val shown = if (playback == null) {
            note.duration.toLong()
        } else {
            val total = playback.durationMs.takeIf { it > 0 } ?: (note.duration * 1000L)
            val position = scrub?.let { (it * total).toLong() } ?: playback.positionMs
            ((total - position).coerceAtLeast(0) + 999) / 1000
        }
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, bottom = 8.dp)
                .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                .padding(horizontal = 6.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(formatDuration(shown), color = Color.White, style = MaterialTheme.typography.labelSmall)
            if (!isViewed) {
                Box(
                    Modifier
                        .padding(start = 4.dp)
                        .size(6.dp)
                        .background(Color.White, CircleShape),
                )
            }
        }
    }
}

/** Беззвучно по кругу, пока в ленте и есть место в [io.github.iufb.reach.media.PlaybackSlots]. */
@Composable
private fun InlineNotePlayer(note: VideoNoteInfo) {
    val players = rememberVideoPlayers()
    val slots = players.inlineSlots
    val owner = remember { Any() }
    LaunchedEffect(owner) {
        snapshotFlow { slots.taken }.collect { slots.tryAcquire(owner) }
    }
    DisposableEffect(owner) { onDispose { slots.release(owner) } }
    if (!slots.holds(owner)) return
    val player = remember(note.file) { players.create(note.file, muted = true, loop = true) }
    DisposableEffect(player) { onDispose { player.release() } }
    LifecycleStartEffect(player) {
        player.play()
        onStopOrDispose { player.pause() }
    }
    PlayerSurface(player)
}

/**
 * Кольцо прогресса как в Telegram iOS: полупрозрачная дорожка по краю, белая заливка и точка-ползунок.
 * Касание у края (полоса [RING_TOUCH]) — перемотка: ползунок следует за углом пальца, на время
 * перемотки видео на паузе ([onScrubStart] получает, играло ли оно), по отпусканию — [onScrubEnd].
 * Касание ближе к центру кольцо не трогает: его получает тап по кружку (пауза, меню).
 */
@Composable
private fun NoteRing(
    progress: Float,
    isPlaying: Boolean,
    onScrubStart: (wasPlaying: Boolean) -> Unit,
    onScrub: (Float) -> Unit,
    onScrubEnd: (fraction: Float, resume: Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val playing by rememberUpdatedState(isPlaying)
    val start by rememberUpdatedState(onScrubStart)
    val scrub by rememberUpdatedState(onScrub)
    val end by rememberUpdatedState(onScrubEnd)
    var dragging by remember { mutableStateOf(false) }
    val knobGrow by animateFloatAsState(if (dragging) 1f else 0f, ReachMotion.fastSpatial(), label = "ringKnob")
    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = size.width / 2f
                    if ((down.position - center).getDistance() < radius - RING_TOUCH.toPx()) return@awaitEachGesture
                    down.consume()
                    dragging = true
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    val resume = playing
                    start(resume)
                    var fraction = angleFraction(down.position - center)
                    scrub(fraction)
                    drag(down.id) {
                        it.consume()
                        val next = angleFraction(it.position - center)
                        // Через верх кольца не перескакиваем: у конца держим 1, у начала — 0
                        fraction = when {
                            fraction > WRAP_GUARD_HIGH && next < WRAP_GUARD_LOW -> 1f
                            fraction < WRAP_GUARD_LOW && next > WRAP_GUARD_HIGH -> 0f
                            else -> next
                        }
                        scrub(fraction)
                    }
                    dragging = false
                    end(fraction, resume)
                }
            },
    ) {
        val stroke = RING_WIDTH.toPx()
        val inset = stroke / 2 + RING_INSET.toPx()
        val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
        val topLeft = Offset(inset, inset)
        drawArc(Color.White.copy(alpha = RING_TRACK_ALPHA), 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
        val sweep = 360f * progress.coerceIn(0f, 1f)
        drawArc(Color.White, -90f, sweep, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        val angle = Math.toRadians((sweep - 90f).toDouble())
        val r = arcSize.width / 2
        val knob = Offset(center.x + r * cos(angle).toFloat(), center.y + r * sin(angle).toFloat())
        drawCircle(Color.White, RING_KNOB.toPx() + RING_KNOB_GROW.toPx() * knobGrow, knob)
    }
}

/** Доля круга по часовой стрелке от верхней точки (0..1) для смещения [v] от центра. */
private fun angleFraction(v: Offset): Float {
    val turn = atan2(v.x, -v.y) / (2 * PI).toFloat()
    return if (turn < 0) turn + 1f else turn
}

/** Картинка кружка из общего плеера: звук и видео — один плеер, поэтому они не расходятся. */
@Composable
internal fun QueueNoteSurface() {
    val player = rememberAudioPlayer().player
    PlayerSurface(player)
}

/** Поверхность прозрачна до первого кадра — под ней виден постер. */
@Composable
private fun PlayerSurface(player: Player) {
    var firstFrame by remember(player) { mutableStateOf(false) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrame = true
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    VideoSurface(player, Modifier.fillMaxSize().graphicsLayer { alpha = if (firstFrame) 1f else 0f })
}

private val NOTE_SIZE = 220.dp
/** Увеличенный кружок: ширина экрана без этого отступа, но не больше [NOTE_EXPANDED_MAX] (планшеты). */
private val NOTE_EXPANDED_INSET = 48.dp
private val NOTE_EXPANDED_MAX = 420.dp
/** Плашка «сейчас играет» появляется под шапкой вместе с кружком и в отступ ленты не входит. */
private val NOW_PLAYING_ALLOWANCE = 64.dp

/** Верхний отступ ленты сообщений (шапка поверх неё): докручивая кружок, не прячем его под шапку. */
internal val LocalListTopInset = compositionLocalOf { 0.dp }
private const val PRESSED_SCALE = 0.96f
private val PAUSED_BADGE = 56.dp
private val PAUSED_ICON = 28.dp
private const val SCRIM_ALPHA = 0.45f
private val RING_WIDTH = 4.dp
/** Отступ кольца от края видео, чтобы ползунок не обрезался. */
private val RING_INSET = 6.dp
private val RING_KNOB = 6.dp
private val RING_KNOB_GROW = 3.dp
/** Ширина полосы у края, касание в которой начинает перемотку. */
private val RING_TOUCH = 40.dp
private const val RING_TRACK_ALPHA = 0.35f
private const val WRAP_GUARD_LOW = 0.25f
private const val WRAP_GUARD_HIGH = 0.75f
