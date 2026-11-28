package dhp.coloreditor.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dhp.coloreditor.engine.ColorChannel
import dhp.coloreditor.engine.HslAdjustment

/**
 * Material 3 Expressive pill-chip row with Photoshop-inspired split color swatches:
 * the left half shows the original channel color, and the right half previews the shifted color.
 */
@Composable
fun ColorChannelChips(
    selectedChannel: ColorChannel,
    adjustments: Map<ColorChannel, HslAdjustment>,
    onSelectChannel: (ColorChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ColorChannel.entries.forEach { channel ->
            val selected = channel == selectedChannel
            val adj = adjustments[channel] ?: HslAdjustment()
            val isEdited = !adj.isIdentity

            val scale by animateFloatAsState(
                targetValue = if (selected) 1.05f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "chipScale"
            )
            val containerColor by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                },
                label = "chipBg"
            )

            Surface(
                onClick = { onSelectChannel(channel) },
                shape = CircleShape,
                color = containerColor,
                border = if (selected) {
                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                } else if (isEdited) {
                    BorderStroke(1.dp, channel.swatchColor.copy(alpha = 0.7f))
                } else null,
                modifier = Modifier.scale(scale)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SplitSwatchDot(channel = channel, adjustment = adj)
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = channel.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SplitSwatchDot(channel: ColorChannel, adjustment: HslAdjustment) {
    val rainbowColors = listOf(
        Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
    )
    Canvas(modifier = Modifier.size(16.dp)) {
        if (channel == ColorChannel.MASTER) {
            drawCircle(brush = Brush.sweepGradient(rainbowColors))
        } else {
            val baseHue = channel.centerHue
            val shiftedHue = ((baseHue + adjustment.hueShift) % 360f + 360f) % 360f
            val shiftedSat = (0.78f + adjustment.saturation * 0.22f).coerceIn(0f, 1f)
            val shiftedLight = (0.52f + adjustment.luminance * 0.28f).coerceIn(0.15f, 0.9f)
            val editedColor = Color.hsl(shiftedHue, shiftedSat, shiftedLight)

            // Left half: original channel color
            drawArc(
                color = channel.swatchColor,
                startAngle = 90f,
                sweepAngle = 180f,
                useCenter = true
            )
            // Right half: edited preview color
            drawArc(
                color = editedColor,
                startAngle = 270f,
                sweepAngle = 180f,
                useCenter = true
            )
        }
    }
}
