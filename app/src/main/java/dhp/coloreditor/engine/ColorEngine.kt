package dhp.coloreditor.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import dhp.coloreditor.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Dual-path color grading engine:
 * - GPU real-time path via AGSL [RuntimeShader] on Android 13+ (API 33+)
 * - CPU coroutine pixel-processing path for API < 33 and full-resolution gallery export
 */
class ColorEngine(context: Context) {

    private val agslSource: String by lazy {
        context.resources.openRawResource(R.raw.hsl_grading)
            .bufferedReader()
            .use { it.readText() }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun createRuntimeShader(): RuntimeShader = RuntimeShader(agslSource)

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun configureShaderAndCreateEffect(
        shader: RuntimeShader,
        adjustments: Map<ColorChannel, HslAdjustment>,
        ranges: Map<ColorChannel, HueRange>,
        maskBitmap: Bitmap?,
        canvasWidth: Float,
        canvasHeight: Float
    ): RenderEffect {
        val master = adjustments[ColorChannel.MASTER] ?: HslAdjustment()
        shader.setFloatUniform("masterHue", master.hueShift)
        shader.setFloatUniform("masterSat", master.saturation)
        shader.setFloatUniform("masterLum", master.luminance)

        val channels = ColorChannel.chromatic
        val hues = FloatArray(6)
        val sats = FloatArray(6)
        val lums = FloatArray(6)
        val centers = FloatArray(6)
        val inners = FloatArray(6)
        val feathers = FloatArray(6)

        for (i in channels.indices) {
            val ch = channels[i]
            val adj = adjustments[ch] ?: HslAdjustment()
            val rng = ranges[ch] ?: HueRange.defaultFor(ch)
            hues[i] = adj.hueShift
            sats[i] = adj.saturation
            lums[i] = adj.luminance
            centers[i] = rng.centerHue
            inners[i] = rng.innerHalfWidth
            feathers[i] = rng.feather
        }

        shader.setFloatUniform("chHue", hues)
        shader.setFloatUniform("chSat", sats)
        shader.setFloatUniform("chLum", lums)
        shader.setFloatUniform("chCenter", centers)
        shader.setFloatUniform("chInner", inners)
        shader.setFloatUniform("chFeather", feathers)

        if (maskBitmap != null && canvasWidth > 0f && canvasHeight > 0f) {
            val bitmapShader = BitmapShader(
                maskBitmap,
                Shader.TileMode.CLAMP,
                Shader.TileMode.CLAMP
            )
            val matrix = Matrix().apply {
                setScale(
                    canvasWidth / maskBitmap.width.toFloat(),
                    canvasHeight / maskBitmap.height.toFloat()
                )
            }
            bitmapShader.setLocalMatrix(matrix)
            shader.setInputShader("maskInput", bitmapShader)
            shader.setFloatUniform("hasMask", 1f)
        } else {
            // Bind a 1x1 white fallback so AGSL never has an unbound shader uniform
            val dummy = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
                setPixel(0, 0, android.graphics.Color.WHITE)
            }
            shader.setInputShader(
                "maskInput",
                BitmapShader(dummy, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            )
            shader.setFloatUniform("hasMask", 0f)
        }

        return RenderEffect.createRuntimeShaderEffect(shader, "imageInput")
    }

    /**
     * CPU pixel-processing path matching the AGSL shader math.
     * Used on Android < 13 for preview and on all API levels for full-resolution export.
     */
    suspend fun processBitmap(
        source: Bitmap,
        adjustments: Map<ColorChannel, HslAdjustment>,
        ranges: Map<ColorChannel, HueRange>,
        maskBitmap: Bitmap?
    ): Bitmap = withContext(Dispatchers.Default) {
        val hasAnyEdit = adjustments.values.any { !it.isIdentity }
        if (!hasAnyEdit) {
            return@withContext source.copy(Bitmap.Config.ARGB_8888, false)
        }

        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        val scaledMaskPixels: IntArray? = if (maskBitmap != null) {
            val scaled = if (maskBitmap.width == width && maskBitmap.height == height) {
                maskBitmap
            } else {
                Bitmap.createScaledBitmap(maskBitmap, width, height, true)
            }
            IntArray(width * height).also {
                scaled.getPixels(it, 0, width, 0, 0, width, height)
            }
        } else null

        val master = adjustments[ColorChannel.MASTER] ?: HslAdjustment()
        val channels = ColorChannel.chromatic
        val chHue = FloatArray(6)
        val chSat = FloatArray(6)
        val chLum = FloatArray(6)
        val chCenter = FloatArray(6)
        val chInner = FloatArray(6)
        val chFeather = FloatArray(6)
        val chActive = BooleanArray(6)

        for (i in 0 until 6) {
            val ch = channels[i]
            val adj = adjustments[ch] ?: HslAdjustment()
            val rng = ranges[ch] ?: HueRange.defaultFor(ch)
            chHue[i] = adj.hueShift
            chSat[i] = adj.saturation
            chLum[i] = adj.luminance
            chCenter[i] = rng.centerHue
            chInner[i] = rng.innerHalfWidth
            chFeather[i] = max(rng.feather, 0.5f)
            chActive[i] = !adj.isIdentity
        }

        val hsl = FloatArray(3)
        for (idx in pixels.indices) {
            val maskWeight = if (scaledMaskPixels != null) {
                ((scaledMaskPixels[idx] ushr 16) and 0xFF) / 255f
            } else 1f

            if (maskWeight <= 0.001f) continue

            val argb = pixels[idx]
            val a = (argb ushr 24) and 0xFF
            val r = ((argb ushr 16) and 0xFF) / 255f
            val g = ((argb ushr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f

            rgbToHsl(r, g, b, hsl)

            var totalHue = master.hueShift
            var totalSat = master.saturation
            var totalLum = master.luminance

            val chromaGate = smoothstep(0.02f, 0.10f, hsl[1])
            if (chromaGate > 0f) {
                for (i in 0 until 6) {
                    if (!chActive[i]) continue
                    val dist = angularDistance(hsl[0], chCenter[i])
                    val inner = chInner[i]
                    val outer = inner + chFeather[i]
                    val w = (1f - smoothstep(inner, outer, dist)) * chromaGate
                    if (w > 0f) {
                        totalHue += chHue[i] * w
                        totalSat += chSat[i] * w
                        totalLum += chLum[i] * w
                    }
                }
            }

            hsl[0] = ((hsl[0] + totalHue * maskWeight) % 360f + 360f) % 360f

            val satDelta = totalSat * maskWeight
            hsl[1] = if (satDelta >= 0f) {
                (hsl[1] + (1f - hsl[1]) * satDelta).coerceIn(0f, 1f)
            } else {
                (hsl[1] * (1f + satDelta)).coerceIn(0f, 1f)
            }

            val lumDelta = totalLum * maskWeight
            hsl[2] = if (lumDelta >= 0f) {
                (hsl[2] + (1f - hsl[2]) * lumDelta * 0.65f).coerceIn(0f, 1f)
            } else {
                (hsl[2] * (1f + lumDelta * 0.65f)).coerceIn(0f, 1f)
            }

            pixels[idx] = hslToRgb(hsl[0], hsl[1], hsl[2], a)
        }

        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }

    companion object {
        fun rgbToHsl(r: Float, g: Float, b: Float, out: FloatArray) {
            val cMax = max(r, max(g, b))
            val cMin = min(r, min(g, b))
            val delta = cMax - cMin
            val l = (cMax + cMin) * 0.5f
            var h = 0f
            var s = 0f

            if (delta > 0.0001f) {
                s = if (l < 0.5f) delta / (cMax + cMin) else delta / (2f - cMax - cMin)
                h = when (cMax) {
                    r -> (g - b) / delta + (if (g < b) 6f else 0f)
                    g -> (b - r) / delta + 2f
                    else -> (r - g) / delta + 4f
                } * 60f
            }
            out[0] = h
            out[1] = s
            out[2] = l
        }

        private fun hue2rgb(p: Float, q: Float, tIn: Float): Float {
            var t = tIn
            if (t < 0f) t += 1f
            if (t > 1f) t -= 1f
            return when {
                t < 1f / 6f -> p + (q - p) * 6f * t
                t < 0.5f -> q
                t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
                else -> p
            }
        }

        private fun hslToRgb(hDeg: Float, s: Float, l: Float, alpha: Int): Int {
            val h = ((hDeg % 360f) + 360f) % 360f / 360f
            val r: Float
            val g: Float
            val b: Float
            if (s <= 0.0001f) {
                r = l; g = l; b = l
            } else {
                val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
                val p = 2f * l - q
                r = hue2rgb(p, q, h + 1f / 3f)
                g = hue2rgb(p, q, h)
                b = hue2rgb(p, q, h - 1f / 3f)
            }
            val ri = (r * 255f + 0.5f).toInt().coerceIn(0, 255)
            val gi = (g * 255f + 0.5f).toInt().coerceIn(0, 255)
            val bi = (b * 255f + 0.5f).toInt().coerceIn(0, 255)
            return (alpha shl 24) or (ri shl 16) or (gi shl 8) or bi
        }

        private fun angularDistance(a: Float, b: Float): Float {
            val d = abs(a - b)
            return if (d > 180f) 360f - d else d
        }

        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
    }
}
