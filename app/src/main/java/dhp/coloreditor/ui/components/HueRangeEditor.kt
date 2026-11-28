package dhp.coloreditor.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dhp.coloreditor.engine.ColorChannel
import dhp.coloreditor.engine.HueRange
import kotlin.math.roundToInt

/**
 * Photoshop-style Color Ramp visualizer + sliders for Core Range and Feathering.
 * Shows the 360-degree hue spectrum with the active 100% core band and soft falloff zones.
 */
@Composable
fun HueRangeEditor(
    channel: ColorChannel,
    range: HueRange,
    onRangeChange: (innerHalfWidth: Float, feather: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val spectrum = listOf(
        Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (channel == ColorChannel.MASTER) "Master affects all hues"
                else "${channel.label} Hue Target (${range.centerHue.roundToInt()}Â°)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (channel != ColorChannel.MASTER) {
                Text(
                    text = "Core Â±${range.innerHalfWidth.roundToInt()}Â° â€¢ Feather ${range.feather.roundToInt()}Â°",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // 360-degree hue ramp with core + feather indicators
        val highlightColor = MaterialTheme.colorScheme.onSurface
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
        ) {
            val barTop = 6.dp.toPx()
            val barH = 14.dp.toPx()
            drawRoundRect(
                brush = Brush.horizontalGradient(spectrum),
                topLeft = Offset(0f, barTop),
                size = Size(size.width, barH),
                cornerRadius = CornerRadius(barH / 2f, barH / 2f)
            )

            if (channel != ColorChannel.MASTER) {
                val centerX = (range.centerHue / 360f) * size.width
                val innerW = (range.innerHalfWidth / 360f) * size.width
                val featherW = (range.feather / 360f) * size.width

                // Draw core + feather brackets (wrapping around 0/360 if near Red)
                listOf(-size.width, 0f, size.width).forEach { shift ->
                    val cx = centerX + shift
                    val outerLeft = cx - innerW - featherW
                    val outerRight = cx + innerW + featherW
                    if (outerRight >= 0f && outerLeft <= size.width) {
                        // Feather zone
                        drawRect(
                            color = Color.White.copy(alpha = 0.25f),
                            topLeft = Offset(outerLeft.coerceIn(0f, size.width), barTop),
                            size = Size(
                                (outerRight.coerceIn(0f, size.width) - outerLeft.coerceIn(0f, size.width))
                                    .coerceAtLeast(0f),
                                barH
                            )
                        )
                        // Core 100% zone
                        val coreL = (cx - innerW).coerceIn(0f, size.width)
                        val coreR = (cx + innerW).coerceIn(0f, size.width)
                        drawRect(
                            color = highlightColor.copy(alpha = 0.55f),
                            topLeft = Offset(coreL, barTop - 3.dp.toPx()),
                            size = Size((coreR - coreL).coerceAtLeast(0f), barH + 6.dp.toPx())
                        )
                    }
                }
            }
        }

        if (channel != ColorChannel.MASTER) {
            Spacer(Modifier.height(10.dp))
            GradientSlider(
                label = "Core Range Width",
                value = range.innerHalfWidth,
                valueRange = 5f..55f,
                gradientColors = listOf(Color(0xFF3E4054), channel.swatchColor),
                valueFormatter = { "Â±${it.roundToInt()}Â°" },
                onValueChange = { onRangeChange(it, range.feather) }
            )
            Spacer(Modifier.height(6.dp))
            GradientSlider(
                label = "Feather (Softness)",
                value = range.feather,
                valueRange = 5f..60f,
                gradientColors = listOf(Color(0xFF3E4054), MaterialTheme.colorScheme.primary),
                valueFormatter = { "${it.roundToInt()}Â°" },
                onValueChange = { onRangeChange(range.innerHalfWidth, it) }
            )
        }
    }
}
