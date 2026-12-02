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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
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
) {
    val rules = currentAutoDownloadRules()
    var requested by remember(note.file) { mutableStateOf(false) }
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
        val paused = playback != null && !playback.isPlaying && !playback.isBuffering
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
        if (playback != null) {
            val color = MaterialTheme.colorScheme.primary
            Canvas(Modifier.fillMaxSize()) {
                val stroke = RING_WIDTH.toPx()
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * playback.progress,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        if (!autoPlay && playback == null) {
            DownloadBadge(note.size, onClick = { requested = true })
        }
        // Длительность; во время просмотра — сколько осталось
        val shown = if (playback == null) {
            note.duration.toLong()
        } else {
            val total = playback.durationMs.takeIf { it > 0 } ?: (note.duration * 1000L)
            ((total - playback.positionMs).coerceAtLeast(0) + 999) / 1000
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

/** Картинка кружка из общего плеера: звук и видео — один плеер, поэтому они не расходятся. */
@Composable
private fun QueueNoteSurface() {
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
private val RING_WIDTH = 3.dp
