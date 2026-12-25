package dev.connie.sudoku.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.connie.sudoku.draw.sideMargins
import dev.connie.sudoku.engine.LoadedPuzzle
import dev.connie.sudoku.model.OutsideFeature
import dev.connie.sudoku.replay.BuildReplay
import dev.connie.sudoku.replay.ReplayFrame
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

internal val ReplayConsidered = Color(0xFF7BA3C9)
internal val ReplayTarget = Color(0xFFE07A5F)
internal val ReplayAdded = Color(0xFFD4A017)
internal val ReplayAha = Color(0xFFC9A227)
internal val ReplayArrow = Color(0xFF2F5D50)

internal val ReplayFrameIdle = dev.connie.sudoku.replay.ReplayFrame(
    index = -1,
    beat = 0,
    step = 0,
    caption = "",
    puzzle = dev.connie.sudoku.samples.SamplePuzzles.byId("classic-4"),
    play = dev.connie.sudoku.state.PlayState.start(dev.connie.sudoku.samples.SamplePuzzles.byId("classic-4")),
    considered = emptySet(),
    target = null,
    addedCells = emptySet(),
    arrows = emptyList(),
    aha = false,
    placedCell = null,
    placedDigit = null,
    reveal = false,
)

@Composable
internal fun BuildReplayControls(
    replay: BuildReplay,
    index: Int,
    playing: Boolean,
    speed: Float,
    onIndex: (Int) -> Unit,
    onPlaying: (Boolean) -> Unit,
    onSpeed: (Float) -> Unit,
    onExit: () -> Unit,
) {
    val frame = replay.frame(index)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF24312C), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            frame.caption,
            color = Color(0xFFF4EFE4),
            fontSize = 13.sp,
            lineHeight = 17.sp,
        )
        Text(
            "Beat ${frame.beat}  ·  step ${frame.step}  ·  ${index + 1}/${replay.frames.size}",
            color = Color(0xFFD5DDD6),
            fontSize = 12.sp,
        )
        Slider(
            value = index.toFloat(),
            onValueChange = { onIndex(it.toInt().coerceIn(0, replay.lastIndex)); onPlaying(false) },
            valueRange = 0f..replay.lastIndex.toFloat().coerceAtLeast(1f),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { onIndex(replay.previous(index)); onPlaying(false) }) { Text("Back", color = Color(0xFFF4EFE4)) }
            TextButton(onClick = { onPlaying(!playing) }) { Text(if (playing) "Pause" else "Play", color = Color(0xFFF4EFE4)) }
            TextButton(onClick = { onIndex(replay.next(index)); onPlaying(false) }) { Text("Next", color = Color(0xFFF4EFE4)) }
            TextButton(onClick = {
                onSpeed(
                    when (speed) {
                        0.5f -> 1f
                        1f -> 2f
                        else -> 0.5f
                    },
                )
            }) { Text(if (speed == 1f) "1×" else if (speed == 2f) "2×" else "0.5×", color = Color(0xFFF4EFE4)) }
            TextButton(onClick = onExit) { Text("Exit", color = Color(0xFFF4EFE4)) }
        }
    }
}

@Composable
internal fun rememberReplayPulse(frame: ReplayFrame, speed: Float): Float {
    var pulse by remember(frame.index) { mutableFloatStateOf(0f) }
    LaunchedEffect(frame.index, speed) {
        val start = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val t = ((now - start) / 1_000_000_000f) * speed
            pulse = t
            if (t > 1.4f) break
        }
        pulse = 1.4f
    }
    return pulse
}

@Composable
internal fun ReplayAdvance(
    playing: Boolean,
    speed: Float,
    index: Int,
    last: Int,
    onIndex: (Int) -> Unit,
    onPlaying: (Boolean) -> Unit,
) {
    LaunchedEffect(playing, speed, index) {
        if (!playing) return@LaunchedEffect
        if (index >= last) {
            onPlaying(false)
            return@LaunchedEffect
        }
        delay((900L / speed).toLong().coerceAtLeast(220L))
        onIndex(index + 1)
    }
}

@Composable
internal fun ReplayOverlay(
    loaded: LoadedPuzzle,
    frame: ReplayFrame,
    pulse: Float,
    modifier: Modifier = Modifier,
) {
    val grid = loaded.grid
    val margins = sideMargins(
        loaded.puzzle.features.filterIsInstance<OutsideFeature>().map { it.side }.toSet(),
        loaded.puzzle.features.filterIsInstance<OutsideFeature>().filter { it.kind == "little-killer" }.map { it.side }.toSet(),
    )
    val glow = (0.35f + 0.35f * kotlin.math.sin(pulse * 6f)).coerceIn(0.2f, 0.75f)
    Canvas(modifier.fillMaxSize()) {
        val metrics = metrics(size.width, size.height, grid.rows, grid.cols, margins)
        val cell = metrics.cell
        val origin = metrics.origin
        fun center(index: Int): Offset {
            val at = grid.cellOf(index)
            return Offset(origin.x + (at.col + 0.5f) * cell, origin.y + (at.row + 0.5f) * cell)
        }
        fun topLeft(index: Int) = Offset(origin.x + grid.cellOf(index).col * cell, origin.y + grid.cellOf(index).row * cell)
        fun wash(index: Int, color: Color, alpha: Float) {
            drawRect(color.copy(alpha = alpha), topLeft(index), androidx.compose.ui.geometry.Size(cell, cell))
        }
        for (index in frame.considered) {
            if (index == frame.target) continue
            wash(index, ReplayConsidered, 0.28f + glow * 0.2f)
        }
        for (index in frame.addedCells) {
            wash(index, ReplayAdded, 0.30f + glow * 0.25f)
            drawRect(
                ReplayAdded.copy(alpha = 0.9f),
                topLeft(index),
                androidx.compose.ui.geometry.Size(cell, cell),
                style = Stroke(width = (cell * 0.06f).coerceAtLeast(2f)),
            )
        }
        frame.target?.let { target ->
            val color = if (frame.aha) ReplayAha else ReplayTarget
            wash(target, color, 0.32f + glow * 0.3f)
            drawRect(
                color,
                topLeft(target),
                androidx.compose.ui.geometry.Size(cell, cell),
                style = Stroke(width = (cell * 0.08f).coerceAtLeast(2.5f)),
            )
        }
        val drawn = pulse.coerceIn(0f, 1f)
        for ((from, to) in frame.arrows) {
            val a = center(from)
            val b = center(to)
            val tip = Offset(a.x + (b.x - a.x) * drawn, a.y + (b.y - a.y) * drawn)
            drawLine(ReplayArrow.copy(alpha = 0.9f), a, tip, strokeWidth = (cell * 0.045f).coerceAtLeast(2f), cap = StrokeCap.Round)
            if (drawn > 0.85f) drawArrowHead(tip, a, cell * 0.16f, ReplayArrow)
        }
        if (frame.aha) {
            frame.target?.let { target ->
                drawCircle(ReplayAha.copy(alpha = glow), radius = cell * (0.42f + 0.08f * glow), center = center(target), style = Stroke(width = 3f))
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawArrowHead(tip: Offset, from: Offset, size: Float, color: Color) {
    val angle = atan2((tip.y - from.y).toDouble(), (tip.x - from.x).toDouble())
    val path = Path()
    path.moveTo(tip.x, tip.y)
    path.lineTo(
        (tip.x - size * cos(angle - 0.4)).toFloat(),
        (tip.y - size * sin(angle - 0.4)).toFloat(),
    )
    path.lineTo(
        (tip.x - size * cos(angle + 0.4)).toFloat(),
        (tip.y - size * sin(angle + 0.4)).toFloat(),
    )
    path.close()
    drawPath(path, color)
}

@Composable
internal fun rememberReplaySession(replay: BuildReplay): ReplaySession {
    var index by remember(replay) { mutableIntStateOf(0) }
    var playing by remember(replay) { mutableStateOf(true) }
    var speed by remember(replay) { mutableFloatStateOf(1f) }
    return ReplaySession(index, playing, speed, { index = it }, { playing = it }, { speed = it })
}

internal class ReplaySession(
    val index: Int,
    val playing: Boolean,
    val speed: Float,
    val setIndex: (Int) -> Unit,
    val setPlaying: (Boolean) -> Unit,
    val setSpeed: (Float) -> Unit,
)
