package io.github.memorebble.updater

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp

/** The room that the watch needs, in widths of its screen. With more, its strap gets longer. */
const val BODY_WIDTH = 1.525f
const val BODY_HEIGHT = 1.92f
private const val LONGEST_BODY = 2.3f

/** The drawing is made for a screen that is this wide. */
private const val SCREEN = 270f

private val case = Color(0xFF52534F)
private val strap = Color(0xFF262626)
private val rim = Color(0xFF8A8A88)

/** A button, its side of the watch, and where its middle is. */
private enum class Side(
    val button: WatchButton, val label: Int, val x: Float, val y: Float, shape: String,
) {
    Back(
        WatchButton.Back, R.string.button_back, -1f, -99f,
        "M-165-144H-187Q-194-144-195-136L-200-65Q-200-57-192-57H-165Z",
    ),
    Up(
        WatchButton.Up, R.string.button_up, 1f, -99f,
        "M165-144H187Q194-144 195-136L200-65Q200-57 192-57H165Z",
    ),
    Select(
        WatchButton.Select, R.string.button_select, 1f, 0f,
        "M165-43H194Q201-43 202-35Q205 0 202 35Q201 43 194 43H165Z",
    ),
    Down(
        WatchButton.Down, R.string.button_down, 1f, 99f,
        "M165 57H192Q200 57 200 65L195 136Q194 144 187 144H165Z",
    );

    val path = pathOf(shape)
}

/** A Pebble Time 2 around its [screen], which is [width] pixels wide. Its buttons are for [preview]. */
@Composable
fun WatchBody(width: Int, preview: LivePreview?, screen: @Composable () -> Unit) {
    val unit = with(LocalDensity.current) { width.toDp() }
    val pressed = remember { mutableStateListOf<Side>() }
    BoxWithConstraints(Modifier.width(unit * BODY_WIDTH), Alignment.Center) {
        // A page that scrolls has no height.
        val height = if (constraints.hasBoundedHeight) maxHeight else 0.dp
        Canvas(Modifier.fillMaxWidth().height(height.coerceIn(unit * BODY_HEIGHT, unit * LONGEST_BODY))) {
            val scale = width / SCREEN
            val end = size.height / 2 / scale - 1
            withTransform({
                translate(center.x, center.y)
                scale(scale, scale, Offset.Zero)
            }) {
                val strapAt = Offset(-118f, -end)
                val strapSize = Size(236f, end * 2)
                drawRoundRect(strap, strapAt, strapSize, CornerRadius(10f))
                drawRoundRect(Color.Black, strapAt, strapSize, CornerRadius(10f), outline)
                for (side in Side.entries) {
                    translate(if (side in pressed) side.x * -9 else 0f) { shape(side.path, case) }
                }
                shape(casePath, case)
                shape(rimPath, rim)
                shape(glassPath, Color.Black)
            }
        }
        screen()
        if (preview != null) for (side in Side.entries) {
            // From the edge of the case to past the button, as a finger is larger.
            val size = DpSize((unit * (62 / SCREEN)).coerceAtLeast(48.dp), unit * (99 / SCREEN))
            val x = (unit * (168 / SCREEN) + size.width / 2) * side.x
            Box(Modifier.offset(x, unit * (side.y / SCREEN)).requiredSize(size).button(side, preview, pressed))
        }
    }
}

@Composable
private fun Modifier.button(side: Side, preview: LivePreview, pressed: MutableList<Side>): Modifier {
    val name = stringResource(side.label)
    return semantics {
        contentDescription = name
        role = Role.Button
        onClick { preview.press(side.button); true }
    }.pointerInput(preview, side) {
        awaitEachGesture {
            val down = awaitFirstDown().also { it.consume() }
            pressed += side
            preview.buttonDown(side.button)
            try {
                do {
                    val finger = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    finger?.consume()
                } while (finger?.pressed == true)
            } finally {
                preview.buttonUp(side.button)
                pressed -= side
            }
        }
    }
}

private val outline = Stroke(2f, join = StrokeJoin.Round)

private fun DrawScope.shape(path: Path, color: Color) {
    drawPath(path, color)
    drawPath(path, Color.Black, style = outline)
}

private fun pathOf(shape: String) = PathParser().parsePathString(shape).toPath()

// These are around the middle of the screen.
private val casePath = pathOf(
    "M-118-222Q0-231 118-222V-245Q138-243 152-239Q155-238 156-235L171-195" +
        "C176-182 181-165 183-140C186-100 189-50 189 0C189 50 186 100 183 140" +
        "C181 165 176 182 171 195L156 235Q155 238 152 239Q138 243 118 245V212" +
        "Q0 221-118 212V245Q-138 243-152 239Q-155 238-156 235L-171 195" +
        "C-176 182-181 165-183 140C-186 100-189 50-189 0C-189-50-186-100-183-140" +
        "C-181-165-176-182-171-195L-156-235Q-155-238-152-239Q-138-243-118-245Z"
)
private val rimPath = pathOf(
    "M-112-192Q0-203 112-192C145-186 158-170 163-138Q175 0 163 138" +
        "C158 170 145 186 112 192Q0 203-112 192C-145 186-158 170-163 138Q-175 0-163-138" +
        "C-158-170-145-186-112-192Z"
)
private val glassPath = pathOf(
    "M-105-185Q0-192 105-185C137-181 150-165 154-133Q168 0 154 133" +
        "C150 165 137 181 105 185Q0 192-105 185C-137 181-150 165-154 133Q-168 0-154-133" +
        "C-150-165-137-181-105-185Z"
)
