package dhp.coloreditor.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class MaskMode(val label: String) {
    FULL("Full"),
    SEPARATOR("Separator"),
    AUTO_DETECT("Auto Sky"),
    BRUSH("Brush")
}

/**
 * Generates greyscale mask bitmaps where white (255) = color adjustment applied,
 * black (0) = original image preserved.
 */
class MaskEngine {

    /**
     * Creates a horizontal separator mask with optional [feather] softness.
     * When [invert] is false, the region ABOVE [splitY] is white (edited).
     */
    suspend fun createSeparatorMask(
        width: Int,
        height: Int,
        splitY: Float,
        feather: Float = 0.06f,
        invert: Boolean = false
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = max(width, 2)
        val h = max(height, 2)
        // 1px wide strip scaled up is super fast and smooth for a horizontal gradient
        val strip = IntArray(h)
        val halfFeather = max(feather * 0.5f, 0.002f)

        for (y in 0 until h) {
            val ny = y.toFloat() / (h - 1).toFloat()
            val t = ((ny - (splitY - halfFeather)) / (2f * halfFeather)).coerceIn(0f, 1f)
            val smooth = t * t * (3f - 2f * t)
            val weight = if (invert) smooth else (1f - smooth)
            val v = (weight * 255f).roundToInt().coerceIn(0, 255)
            strip[y] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }

        val stripBmp = Bitmap.createBitmap(1, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(strip, 0, 1, 0, 0, 1, h)
        }
        Bitmap.createScaledBitmap(stripBmp, w, h, true).also {
            if (it !== stripBmp) stripBmp.recycle()
        }
    }

    /**
     * Automatically detects sky or a target color region using HSL color matching
     * combined with top-edge connected-component flood-fill so lower-frame objects
     * (like water or blue clothing) are excluded when [topConnectedOnly] is true.
     */
    suspend fun autoDetectMask(
        source: Bitmap,
        targetChannel: ColorChannel,
        range: HueRange,
        tolerance: Float = 0.45f,
        topConnectedOnly: Boolean = true
    ): Bitmap = withContext(Dispatchers.Default) {
        val maxDim = 320
        val scale = min(1f, maxDim.toFloat() / max(source.width, source.height))
        val w = max(2, (source.width * scale).roundToInt())
        val h = max(2, (source.height * scale).roundToInt())

        val small = if (w == source.width && h == source.height) {
            source
        } else {
            Bitmap.createScaledBitmap(source, w, h, true)
        }

        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        if (small !== source) small.recycle()

        // If MASTER is active, sample the upper 20% of the image to infer the dominant sky hue
        val targetHue = if (targetChannel == ColorChannel.MASTER) {
            inferDominantUpperHue(pixels, w, h)
        } else {
            range.centerHue
        }

        val hueWindow = (range.innerHalfWidth + range.feather) * (0.6f + tolerance * 1.1f)
        val minSat = (0.18f - tolerance * 0.14f).coerceIn(0.02f, 0.25f)
        val minLum = (0.28f - tolerance * 0.20f).coerceIn(0.05f, 0.35f)

        val candidate = BooleanArray(w * h)
        val hsl = FloatArray(3)

        for (i in pixels.indices) {
            val c = pixels[i]
            val r = ((c ushr 16) and 0xFF) / 255f
            val g = ((c ushr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            ColorEngine.rgbToHsl(r, g, b, hsl)

            val d = abs(hsl[0] - targetHue)
            val hueDist = if (d > 180f) 360f - d else d

            // Also allow bright/overcast sky near the top if tolerance is high
            val isColorMatch = hueDist <= hueWindow && hsl[1] >= minSat && hsl[2] >= minLum
            val isBrightSky = tolerance > 0.55f && hsl[2] >= 0.72f && hsl[1] <= 0.25f
            candidate[i] = isColorMatch || isBrightSky
        }

        val selected = if (topConnectedOnly) {
            floodFillFromTopEdge(candidate, w, h)
        } else {
            candidate
        }

        // Convert to soft greyscale mask with a 3x3 box-blur feather
        val raw = IntArray(w * h) { i -> if (selected[i]) 255 else 0 }
        val blurred = boxBlur(raw, w, h, radius = 3)
        val maskPixels = IntArray(w * h) { i ->
            val v = blurred[i].coerceIn(0, 255)
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }

        val smallMask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(maskPixels, 0, w, 0, 0, w, h)
        }
        Bitmap.createScaledBitmap(smallMask, source.width, source.height, true).also {
            if (it !== smallMask) smallMask.recycle()
        }
    }

    fun createEmptyMask(width: Int, height: Int, filled: Boolean = false): Bitmap {
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(if (filled) Color.WHITE else Color.BLACK)
        }
    }

    /**
     * Paints a soft radial brush stroke onto [mask] in normalized (0..1) image coordinates.
     */
    fun applyBrushStroke(
        mask: Bitmap,
        normalizedPoints: List<Offset>,
        normalizedRadius: Float,
        erase: Boolean
    ): Bitmap {
        if (normalizedPoints.isEmpty()) return mask
        val out = mask.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val radiusPx = max(6f, normalizedRadius * min(out.width, out.height))
        val paintColor = if (erase) Color.BLACK else Color.WHITE
        val transparentColor = if (erase) Color.argb(0, 0, 0, 0) else Color.argb(0, 255, 255, 255)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (pt in normalizedPoints) {
            val cx = pt.x * out.width
            val cy = pt.y * out.height
            paint.shader = RadialGradient(
                cx, cy, radiusPx,
                intArrayOf(paintColor, paintColor, transparentColor),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radiusPx, paint)
        }
        return out
    }

    private fun inferDominantUpperHue(pixels: IntArray, w: Int, h: Int): Float {
        val bins = IntArray(36) // 10-degree buckets
        val hsl = FloatArray(3)
        val upperRows = max(1, (h * 0.25f).roundToInt())
        for (y in 0 until upperRows) {
            for (x in 0 until w) {
                val c = pixels[y * w + x]
                ColorEngine.rgbToHsl(
                    ((c ushr 16) and 0xFF) / 255f,
                    ((c ushr 8) and 0xFF) / 255f,
                    (c and 0xFF) / 255f,
                    hsl
                )
                if (hsl[1] > 0.12f) {
                    val bin = ((hsl[0] / 10f).toInt()).coerceIn(0, 35)
                    bins[bin]++
                }
            }
        }
        var bestBin = 21 // Default ~215Â° sky blue
        var bestCount = -1
        for (b in bins.indices) {
            if (bins[b] > bestCount) {
                bestCount = bins[b]
                bestBin = b
            }
        }
        return bestBin * 10f + 5f
    }

    private fun floodFillFromTopEdge(candidate: BooleanArray, w: Int, h: Int): BooleanArray {
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0

        // Seed along top 2 rows
        val seedRows = min(2, h)
        for (y in 0 until seedRows) {
            for (x in 0 until w) {
                val idx = y * w + x
                if (candidate[idx] && !visited[idx]) {
                    visited[idx] = true
                    queue[tail++] = idx
                }
            }
        }

        while (head < tail) {
            val curr = queue[head++]
            val cx = curr % w
            val cy = curr / w

            if (cx > 0) {
                val n = curr - 1
                if (candidate[n] && !visited[n]) { visited[n] = true; queue[tail++] = n }
            }
            if (cx < w - 1) {
                val n = curr + 1
                if (candidate[n] && !visited[n]) { visited[n] = true; queue[tail++] = n }
            }
            if (cy > 0) {
                val n = curr - w
                if (candidate[n] && !visited[n]) { visited[n] = true; queue[tail++] = n }
            }
            if (cy < h - 1) {
                val n = curr + w
                if (candidate[n] && !visited[n]) { visited[n] = true; queue[tail++] = n }
            }
        }
        return visited
    }

    private fun boxBlur(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val dst = IntArray(src.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sum = 0
                var count = 0
                val y0 = max(0, y - radius)
                val y1 = min(h - 1, y + radius)
                val x0 = max(0, x - radius)
                val x1 = min(w - 1, x + radius)
                for (ny in y0..y1) {
                    val rowOffset = ny * w
                    for (nx in x0..x1) {
                        sum += src[rowOffset + nx]
                        count++
                    }
                }
                dst[y * w + x] = sum / count
            }
        }
        return dst
    }
}
