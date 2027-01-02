package io.github.memorebble.updater

import android.animation.ValueAnimator
import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Whether the demo starts by itself, which it doesn't when the user turned animations off. */
fun previewsMove() = ValueAnimator.areAnimatorsEnabled()

/**
 * How many pixels wide the watch's screen is when the watch has this much room: as on a real one,
 * or larger where there is a lot of room. A whole number for each of its own pixels if that is
 * close, as it stays sharp then.
 */
fun screenWidthFor(width: Int, height: Int, density: Float): Int {
    val fits = minOf(width / BODY_WIDTH, height / BODY_HEIGHT)
    val best = (fits * .8f).coerceIn(160 * density, 240 * density).coerceAtMost(fits)
    val sharp = (best / Watch.WIDTH).roundToInt() * Watch.WIDTH
    val close = sharp > 0 && sharp <= fits && abs(sharp - best) < best * .17f
    return if (close) sharp else best.toInt().coerceAtLeast(Watch.WIDTH / 2)
}

/** The watch's screen, which the user can touch like a real one. It is dark when the app is. */
@Composable
fun WatchPreview(preview: LivePreview, state: PreviewState, width: Int) {
    val dark = isSystemInDarkTheme()
    SideEffect { preview.setDark(dark) }
    LifecycleStartEffect(preview) {
        preview.show()
        onStopOrDispose { preview.hide() }
    }
    if (state.phase == PreviewState.Phase.Unavailable) return RecordedWatch(state.memorebble, dark, width)

    val name = stringResource(R.string.live_preview, versionName(state.memorebble))
    WatchScreen(
        state.frame, state.frame, width,
        Modifier
            .semantics { contentDescription = name }
            .pointerInput(preview, width) {
                val zoom = width.toFloat() / Watch.WIDTH
                awaitEachGesture {
                    val down = awaitFirstDown().also { it.consume() }
                    var at = down.position / zoom
                    preview.fingerDown(at.x, at.y)
                    try {
                        while (true) {
                            val finger = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                            if (finger == null || !finger.pressed) break
                            at = finger.position / zoom
                            finger.consume()
                            preview.fingerMoved(at.x, at.y)
                        }
                    } finally {
                        preview.fingerUp(at.x, at.y)
                    }
                }
            },
        preview,
    ) {
        if (state.frame == null) WaitingLogo()
    }
}

/** The logo with a quick turn and then a rest, again and again. */
@Composable
internal fun WaitingLogo() {
    val turn by rememberInfiniteTransition().animateFloat(
        0f, 2f,
        infiniteRepeatable(
            keyframes {
                durationMillis = 1_800
                0f at 0 using FastOutSlowInEasing
                2f at 600
            }
        ),
    )
    LoadingLogo { turn }
}

/**
 * The logo turns like a card of the menu that opens an app: the top goes first and the bottom
 * follows. These are the corners in the steps of the firmware: top left, top right, bottom right,
 * bottom left. The logo is the last one.
 */
private val foldSteps = listOf(
    listOf(Offset(35f, 23f), Offset(190f, 8f), Offset(190f, 194f), Offset(31f, 187f)),
    listOf(Offset(36f, 27f), Offset(185f, 4f), Offset(185f, 194f), Offset(31f, 185f)),
    listOf(Offset(79f, 35f), Offset(181f, -5f), Offset(183f, 198f), Offset(36f, 182f)),
    listOf(Offset(181f, 22f), Offset(32f, -12f), Offset(181f, 204f), Offset(67f, 175f)),
)
private val foldCenter = Offset(106.5f, 96f)

/** The corners at a step, which goes on after the last with the back of the card. */
private fun foldStep(step: Int): List<Offset> {
    val corners = foldSteps[step.mod(foldSteps.size)]
    if (step.floorDiv(foldSteps.size) % 2 == 0) return corners
    val (topLeft, topRight, bottomRight, bottomLeft) = corners
    return listOf(topRight, topLeft, bottomLeft, bottomRight)
}

/** Each [turn] is half of one, from the logo to its back, which looks the same. */
@Composable
internal fun LoadingLogo(turn: () -> Float) = Canvas(Modifier.size(90.dp)) {
    val at = foldSteps.size - 1 + turn() * foldSteps.size
    val step = at.toInt()
    val near = List(4) { foldStep(step - 1 + it) }
    val scale = size.height / 230
    val path = Path()
    for (corner in 0 until 4) {
        val (before, from, to, after) = near.map { it[corner] }
        val point = center + (curve(before, from, to, after, at - step) - foldCenter) * scale
        if (corner == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
    }
    path.close()
    drawPath(path, Color.White)
    drawPath(path, Color.Black, style = Stroke(16 * scale, join = StrokeJoin.Round))
}

/** A smooth way from one point to the next (Catmull-Rom). */
private fun curve(before: Offset, from: Offset, to: Offset, after: Offset, t: Float) =
    (from * 2f + (to - before) * t + (before * 2f - from * 5f + to * 4f - after) * (t * t) +
        (from * 3f - before - to * 3f + after) * (t * t * t)) / 2f

private const val MENU_OPEN_MS = 3_000

@Composable
private fun RecordedWatch(memorebble: Boolean, dark: Boolean, width: Int) {
    val assets = LocalContext.current.assets
    val bitmap = remember { createBitmap(Watch.WIDTH, Watch.HEIGHT) }
    var drawn by remember { mutableIntStateOf(0) }
    LaunchedEffect(memorebble, dark) {
        val colors = IntArray(Watch.PIXELS)
        while (true) {
            val clip = withContext(Dispatchers.IO) { Clip(assets.open(Clip.file(memorebble, dark))) }
            clip.use {
                var time = 0L
                while (true) {
                    val duration = withContext(Dispatchers.IO) { clip.next(colors) } ?: break
                    bitmap.setPixels(colors, 0, Watch.WIDTH, 0, 0, Watch.WIDTH, Watch.HEIGHT)
                    drawn++
                    time += duration
                    when {
                        previewsMove() -> delay(duration)
                        // Without animations, only show the menu.
                        time > MENU_OPEN_MS -> delay(Long.MAX_VALUE)
                    }
                }
            }
        }
    }
    val name = stringResource(R.string.recorded_preview, versionName(memorebble))
    WatchScreen(bitmap, drawn, width, Modifier.semantics { contentDescription = name })
}

/** [version] changes when [bitmap] has to be drawn again. */
@Composable
private fun WatchScreen(
    bitmap: Bitmap?,
    version: Any?,
    width: Int,
    modifier: Modifier,
    buttons: LivePreview? = null,
    content: @Composable () -> Unit = {},
) = WatchBody(width, buttons) {
    val height = width * Watch.HEIGHT / Watch.WIDTH
    val sharp = width % Watch.WIDTH == 0
    val size = with(LocalDensity.current) { DpSize(width.toDp(), height.toDp()) }
    val smoother = remember { Smoother() }
    Box(modifier.size(size).clip(RoundedCornerShape(size.width / 100)), Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            if (bitmap != null && version != 0) {
                drawImage(
                    (if (sharp) bitmap else smoother.smooth(bitmap)).asImageBitmap(),
                    dstSize = IntSize(width, height),
                    filterQuality = if (sharp) FilterQuality.None else FilterQuality.Low,
                )
            }
        }
        content()
    }
}

private class Smoother {
    private val small = IntArray(Watch.PIXELS)
    private val large = IntArray(Watch.PIXELS * 4)
    private val smooth = createBitmap(Watch.WIDTH * 2, Watch.HEIGHT * 2)

    fun smooth(bitmap: Bitmap): Bitmap {
        bitmap.getPixels(small, 0, Watch.WIDTH, 0, 0, Watch.WIDTH, Watch.HEIGHT)
        smooth(small, large)
        smooth.setPixels(large, 0, smooth.width, 0, 0, smooth.width, smooth.height)
        return smooth
    }
}

@Composable
private fun versionName(memorebble: Boolean) =
    stringResource(if (memorebble) R.string.memorebble else R.string.pebbleos)
