package dhp.coloreditor.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Renders a Photoshop-style Quick Mask overlay (semi-transparent ruby/magenta tint
 * over protected/unselected pixels, leaving editable pixels clear).
 */
@Composable
fun QuickMaskOverlay(
    maskBitmap: Bitmap?,
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    if (!visible || maskBitmap == null) return

    val imageBitmap = remember(maskBitmap) { maskBitmap.asImageBitmap() }
    // ColorMatrix maps white (edited) -> alpha 0, black (protected) -> ruby tint at ~45% alpha
    val rubyMaskFilter = remember {
        ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    0f, 0f, 0f, 0f, 235f,
                    0f, 0f, 0f, 0f, 45f,
                    0f, 0f, 0f, 0f, 110f,
                    -0.45f, 0f, 0f, 0f, 115f
                )
            )
        )
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawImage(
            image = imageBitmap,
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            colorFilter = rubyMaskFilter
        )
    }
}

/**
 * Draggable horizontal separator line with a pill handle so the user can cleanly split
 * the sky from the ground (or any upper/lower region).
 */
@Composable
fun SeparatorOverlay(
    splitYFraction: Float,
    inverted: Boolean,
    onSplitYChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    val newFraction = (change.position.y / size.height.toFloat()).coerceIn(0.05f, 0.95f)
                    onSplitYChange(newFraction)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val y = splitYFraction * size.height
            drawLine(
                color = Color(0xFFFFD54F),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 2.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f)
            )
        }

        // Pill handle centered on the line
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, (splitYFraction * 0).roundToInt()) }
                .align(Alignment.TopCenter)
        )

        val labelText = if (inverted) "â–¼ Editing Below" else "â–² Editing Above"
        Box(
            modifier = Modifier
                .align { size, space, _ ->
                    IntOffset(
                        x = (space.width - size.width) / 2,
                        y = (splitYFraction * space.height - size.height / 2f).roundToInt()
                    )
                }
                .clip(CircleShape)
                .background(Color(0xFFFFD54F))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(
                text = "â‡… $labelText",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF1F1A00)
            )
        }
    }
}
