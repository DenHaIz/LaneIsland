package com.laneisland.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.laneisland.bridge.NowPlaying
import com.laneisland.ui.components.bouncyClickable
import com.laneisland.ui.i18n.tr
import com.laneisland.ui.theme.LaneIcons
import com.laneisland.ui.theme.LaneTheme
import com.laneisland.ui.theme.Motion
import com.laneisland.ui.theme.Shapes

enum class Command { PlayPause, Next, Prev }

/**
 * Живая копия острова: чёрная пилюля с обложкой и эквалайзером; по тапу пружиной раскрывается
 * в мини-плеер с прогрессом и кнопками, которые управляют настоящим плеером.
 */
@Composable
fun IslandPreview(now: NowPlaying?, onCommand: (Command) -> Unit, modifier: Modifier = Modifier) {
    val colors = LaneTheme.colors
    var expandedWanted by rememberSaveable { mutableStateOf(false) }
    val expanded = expandedWanted && now != null
    val corner by animateDpAsState(if (expanded) 34.dp else 22.dp, Motion.island(), label = "corner")
    val shape = RoundedCornerShape(corner)
    val label = tr("Остров", "Island")

    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        AnimatedContent(
            targetState = expanded,
            transitionSpec = {
                (fadeIn(Motion.snappy()) + scaleIn(Motion.island(), initialScale = 0.92f)) togetherWith
                    (fadeOut(Motion.snappy()) + scaleOut(Motion.island(), targetScale = 0.92f)) using
                    SizeTransform(clip = true) { _, _ -> Motion.island() }
            },
            contentAlignment = Alignment.TopCenter,
            label = "island",
            modifier = Modifier
                .bouncyClickable(pressedScale = 0.97f, enabled = now != null) { expandedWanted = !expandedWanted }
                .semantics { contentDescription = label }
                .clip(shape)
                .background(colors.island)
                .border(1.dp, colors.islandRim, shape),
        ) { open ->
            if (open && now != null) ExpandedIsland(now, onCommand) else CollapsedIsland(now)
        }
    }
}

@Composable
private fun CollapsedIsland(now: NowPlaying?) {
    Row(
        Modifier
            .height(44.dp)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(now?.art, size = 28.dp, shape = CircleShape)
        Spacer(Modifier.width(if (now != null) 92.dp else 76.dp))
        if (now != null) {
            Equalizer(playing = now.playing, color = Color.White, modifier = Modifier.padding(end = 6.dp))
        } else {
            Box(Modifier.padding(end = 9.dp).size(8.dp).background(Color.White.copy(alpha = 0.25f), CircleShape))
        }
    }
}

@Composable
private fun ExpandedIsland(now: NowPlaying, onCommand: (Command) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(now.art, size = 56.dp, shape = RoundedCornerShape(16.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = now.title to now.artist,
                    transitionSpec = { fadeIn(Motion.soft()) togetherWith fadeOut(Motion.snappy()) },
                    label = "track",
                ) { (title, artist) ->
                    Column {
                        // Длинное название плавно прокручивается, как в системном плеере.
                        Text(
                            title.ifBlank { tr("Без названия", "Untitled") },
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier
                                .fillMaxWidth()
                                .fadeEdges()
                                .basicMarquee(initialDelayMillis = 1_500, repeatDelayMillis = 2_000),
                        )
                        Text(
                            artist.ifBlank { now.appLabel },
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Equalizer(playing = now.playing, color = colors().accent)
        }
        Spacer(Modifier.height(16.dp))
        Progress(now)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlButton(LaneIcons.Prev, tr("Назад", "Previous"), size = 44.dp) { onCommand(Command.Prev) }
            PlayButton(now.playing) { onCommand(Command.PlayPause) }
            ControlButton(LaneIcons.Next, tr("Дальше", "Next"), size = 44.dp) { onCommand(Command.Next) }
        }
    }
}

@Composable
private fun colors() = LaneTheme.colors

/** Обложка с мягкой сменой; без обложки — нота на тёмном круге. */
@Composable
private fun Cover(art: ImageBitmap?, size: androidx.compose.ui.unit.Dp, shape: androidx.compose.ui.graphics.Shape) {
    Crossfade(art, animationSpec = Motion.soft(), label = "cover") { image ->
        Box(
            Modifier
                .size(size)
                .clip(shape)
                .background(Color.White.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center,
        ) {
            if (image != null) {
                Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
            } else {
                Icon(LaneIcons.Note, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(size * 0.5f))
            }
        }
    }
}

/**
 * Прогресс трека. Полоса обновляется каждый кадр, но только в фазе отрисовки — без рекомпозиции;
 * время под ней пересчитывается раз в секунду.
 */
@Composable
private fun Progress(now: NowPlaying) {
    val position = rememberLivePosition(now)
    val duration = now.durationMs
    val seconds by remember(position) { derivedStateOf { position.value / 1000 } }
    Canvas(Modifier.fillMaxWidth().height(4.dp)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(Color.White.copy(alpha = 0.16f), cornerRadius = r)
        val fraction = if (duration > 0) (position.value.toFloat() / duration).coerceIn(0f, 1f) else 0f
        if (fraction > 0f) drawRoundRect(Color.White, size = Size(size.width * fraction, size.height), cornerRadius = r, topLeft = Offset.Zero)
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth()) {
        Text(formatTime(seconds), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.55f))
        Spacer(Modifier.weight(1f))
        Text(
            if (duration > 0) formatTime(duration / 1000) else "—",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.55f),
        )
    }
}

/** Позиция, которая сама «бежит», пока трек играет: по кадрам, без опроса плеера. */
@Composable
private fun rememberLivePosition(now: NowPlaying): State<Long> {
    val state = remember { mutableLongStateOf(now.positionNow()) }
    LaunchedEffect(now) {
        state.longValue = now.positionNow()
        if (!now.playing) return@LaunchedEffect
        while (true) {
            withFrameMillis { state.longValue = now.positionNow() }
        }
    }
    return state
}

private fun formatTime(totalSeconds: Long): String {
    val s = totalSeconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

@Composable
private fun PlayButton(playing: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(56.dp)
            .bouncyClickable(pressedScale = 0.9f, glowColor = Color.Black, glowShape = CircleShape, onClick = onClick)
            .background(Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = playing,
            transitionSpec = {
                (fadeIn(Motion.snappy()) + scaleIn(Motion.bouncy(), initialScale = 0.6f)) togetherWith
                    (fadeOut(Motion.snappy()) + scaleOut(Motion.snappy(), targetScale = 0.6f))
            },
            label = "play",
        ) { isPlaying ->
            Icon(
                if (isPlaying) LaneIcons.Pause else LaneIcons.Play,
                contentDescription = if (isPlaying) tr("Пауза", "Pause") else tr("Играть", "Play"),
                tint = Color.Black,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
private fun ControlButton(icon: ImageVector, description: String, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size)
            .bouncyClickable(pressedScale = 0.85f, glowColor = Color.White, glowShape = CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(26.dp))
    }
}

/**
 * Три полоски-эквалайзер. Пока музыка играет — пляшут; на паузе пружиной оседают.
 * Бесконечная анимация существует только во время игры: в покое кадры не рисуются.
 */
@Composable
fun Equalizer(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    val amp by animateFloatAsState(if (playing) 1f else 0f, Motion.soft(), label = "amp")
    // Значения читаются только при отрисовке: полоски перерисовываются, но экран не рекомпозируется.
    val phases: List<State<Float>> = if (playing || amp > 0.01f) {
        val t = rememberInfiniteTransition(label = "eq")
        listOf(460, 620, 380).mapIndexed { i, ms ->
            t.animateFloat(
                initialValue = 0.2f + i * 0.15f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(ms, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "bar$i",
            )
        }
    } else {
        Resting
    }
    Canvas(modifier.size(width = 18.dp, height = 16.dp)) {
        val barW = size.width / 5f
        phases.forEachIndexed { i, p ->
            val h = size.height * (0.22f + 0.78f * p.value * amp)
            drawRoundRect(
                color = color,
                topLeft = Offset(i * barW * 2f, (size.height - h) / 2f),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f),
            )
        }
    }
}

private val Resting: List<State<Float>> = List(3) { mutableFloatStateOf(0f) }

/** Края бегущей строки мягко тают, а не обрезаются. */
private fun Modifier.fadeEdges(width: androidx.compose.ui.unit.Dp = 10.dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val w = width.toPx().coerceAtMost(size.width / 2)
            drawRect(
                brush = Brush.horizontalGradient(0f to Color.Transparent, w / size.width to Color.Black, 1f - w / size.width to Color.Black, 1f to Color.Transparent),
                blendMode = BlendMode.DstIn,
            )
        }
