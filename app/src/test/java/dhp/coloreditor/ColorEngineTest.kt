package dhp.coloreditor

import dhp.coloreditor.engine.ColorChannel
import dhp.coloreditor.engine.ColorEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class ColorEngineTest {

    @Test
    fun rgbToHsl_pureColors_matchExpectedHues() {
        val hsl = FloatArray(3)

        ColorEngine.rgbToHsl(1f, 0f, 0f, hsl)
        assertEquals(0f, hsl[0], 0.5f)
        assertEquals(1f, hsl[1], 0.01f)
        assertEquals(0.5f, hsl[2], 0.01f)

        ColorEngine.rgbToHsl(0f, 1f, 0f, hsl)
        assertEquals(120f, hsl[0], 0.5f)

        ColorEngine.rgbToHsl(0f, 0f, 1f, hsl)
        assertEquals(240f, hsl[0], 0.5f)
    }

    @Test
    fun nearestChromatic_mapsSkyBlueToBluesOrCyans() {
        assertEquals(ColorChannel.BLUES, ColorChannel.nearestChromatic(215f))
        assertEquals(ColorChannel.CYANS, ColorChannel.nearestChromatic(195f))
        assertEquals(ColorChannel.REDS, ColorChannel.nearestChromatic(355f))
    }
}
