package dhp.coloreditor.engine

import androidx.compose.ui.graphics.Color

/**
 * Photoshop-inspired color channels.
 * [MASTER] affects all hues globally; the 6 chromatic channels target specific 60-degree sectors.
 */
enum class ColorChannel(
    val label: String,
    val centerHue: Float,
    val swatchColor: Color
) {
    MASTER("Master", -1f, Color(0xFF9E9E9E)),
    REDS("Reds", 0f, Color(0xFFE53935)),
    YELLOWS("Yellows", 60f, Color(0xFFFDD835)),
    GREENS("Greens", 120f, Color(0xFF43A047)),
    CYANS("Cyans", 180f, Color(0xFF00ACC1)),
    BLUES("Blues", 240f, Color(0xFF1E88E5)),
    MAGENTAS("Magentas", 300f, Color(0xFFD81B60));

    companion object {
        val chromatic: List<ColorChannel> = entries.filter { it != MASTER }

        /** Returns the chromatic channel whose center hue is closest to [hueDegrees] (0..360). */
        fun nearestChromatic(hueDegrees: Float): ColorChannel {
            val h = ((hueDegrees % 360f) + 360f) % 360f
            return chromatic.minBy { ch ->
                val diff = kotlin.math.abs(h - ch.centerHue)
                minOf(diff, 360f - diff)
            }
        }
    }
}
