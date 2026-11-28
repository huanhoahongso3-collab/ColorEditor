package dhp.coloreditor.engine

/**
 * Per-channel HSL adjustment values.
 * @property hueShift Hue rotation in degrees (-180f..180f)
 * @property saturation Density / saturation delta (-1f..1f)
 * @property luminance Lightness delta (-1f..1f)
 */
data class HslAdjustment(
    val hueShift: Float = 0f,
    val saturation: Float = 0f,
    val luminance: Float = 0f
) {
    val isIdentity: Boolean
        get() = hueShift == 0f && saturation == 0f && luminance == 0f
}

/**
 * Defines a Photoshop-style 4-handle hue range centered around [centerHue] (0..360):
 * - Outer falloff zone: [centerHue - innerHalfWidth - feather, centerHue - innerHalfWidth]
 * - Inner 100% core zone: [centerHue - innerHalfWidth, centerHue + innerHalfWidth]
 * - Outer falloff zone: [centerHue + innerHalfWidth, centerHue + innerHalfWidth + feather]
 */
data class HueRange(
    val centerHue: Float,
    val innerHalfWidth: Float = 15f,
    val feather: Float = 25f
) {
    companion object {
        fun defaultFor(channel: ColorChannel): HueRange =
            HueRange(
                centerHue = if (channel == ColorChannel.MASTER) 0f else channel.centerHue,
                innerHalfWidth = 15f,
                feather = 25f
            )
    }
}
