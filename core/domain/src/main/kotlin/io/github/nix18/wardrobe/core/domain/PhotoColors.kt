package io.github.nix18.wardrobe.core.domain

import io.github.nix18.wardrobe.core.model.ColorAdjust
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin

/**
 * White balance, brightness, saturation and hue of a photo as one color matrix, so the live preview and the saved picture are exactly the same.
 *
 * White balance multiplies the red, green and blue light. The gains are set up so that a grey keeps its brightness.
 * Pictures store light with a power curve ([GAMMA]), under which a gain on the light is again a gain on the stored value.
 */
object PhotoColors {

    /** A hue of ±1 turns the colors by this many degrees */
    const val HUE_DEGREES = 60f

    private const val GAMMA = 2.2f

    /** Strength of the sliders at ±1, as the logarithm of a gain on the light */
    private const val WARMTH = 0.7f
    private const val TINT = 0.35f

    /** One and a half stops, like the exposure of a camera: black stays black and colors keep their hue */
    private const val BRIGHTNESS = 1.04f

    private const val RED = 0.2126f
    private const val GREEN = 0.7152f
    private const val BLUE = 0.0722f

    /** 4×5 matrix in the layout of Android's ColorMatrix */
    fun matrix(adjust: ColorAdjust): FloatArray {
        val gains = gains(adjust).map { exp((it + BRIGHTNESS * adjust.brightness) / GAMMA) }
        val colors = saturate(hueMatrix(adjust.hue * HUE_DEGREES), 1f + adjust.saturation)
        return FloatArray(20).also { m ->
            for (row in 0..2) for (column in 0..2) m[row * 5 + column] = colors[row * 3 + column] * gains[column]
            m[18] = 1f
        }
    }

    /**
     * The white balance that turns this color (0..255 per channel) into a neutral grey.
     * Null when it can't be a white or grey thing: too dark or too bright to tell, or too colorful.
     */
    fun neutralize(red: Int, green: Int, blue: Int): ColorAdjust? {
        val brightest = maxOf(red, green, blue)
        if (minOf(red, green, blue) < 8 || brightest < DARK || minOf(red, green, blue) > CLIPPED) return null
        return balance(light(red), light(green), light(blue)).takeIf { abs(it.warmth) <= 1f && abs(it.tint) <= 1f }
    }

    /**
     * Finds the white balance by itself: looks for the pixels that are nearly grey, assumes they really are grey, and
     * repeats this with the corrected colors. Null when the picture has too few of them, for example when a
     * bright red shirt fills it.
     */
    fun auto(pixels: IntArray): ColorAdjust? {
        var count = 0
        val reds = FloatArray(pixels.size)
        val greens = FloatArray(pixels.size)
        val blues = FloatArray(pixels.size)
        for (pixel in pixels) {
            val r = pixel shr 16 and 0xFF
            val g = pixel shr 8 and 0xFF
            val b = pixel and 0xFF
            if (maxOf(r, g, b) !in DARK..CLIPPED || minOf(r, g, b) < 8) continue
            reds[count] = light(r)
            greens[count] = light(g)
            blues[count] = light(b)
            count++
        }
        if (count < pixels.size * MIN_SHARE) return null
        var found = ColorAdjust()
        for (radius in SEARCH) {
            val (gr, gg, gb) = gains(found)
            var n = 0
            var r = 0.0
            var g = 0.0
            var b = 0.0
            for (i in 0 until count) {
                val green = greens[i] + gg
                if (hypot(reds[i] + gr - green, blues[i] + gb - green) > radius) continue
                r += reds[i]; g += greens[i]; b += blues[i]
                n++
            }
            if (n < pixels.size * MIN_SHARE) return null
            found = balance((r / n).toFloat(), (g / n).toFloat(), (b / n).toFloat())
        }
        return ColorAdjust(found.warmth.coerceIn(-1f, 1f), found.tint.coerceIn(-1f, 1f))
    }

    /** Logarithm of the light behind a stored value */
    private fun light(value: Int): Float = GAMMA * ln(value.coerceAtLeast(1) / 255f)

    /** The adjustment that makes these three equal */
    private fun balance(red: Float, green: Float, blue: Float) = ColorAdjust(
        warmth = (blue - red) / (2 * WARMTH),
        tint = (green - (red + blue) / 2) / (2 * TINT),
    )

    /** Logarithm of the gains on red, green and blue light */
    private fun gains(adjust: ColorAdjust): List<Float> {
        val raw = listOf(
            WARMTH * adjust.warmth + TINT * adjust.tint,
            -TINT * adjust.tint,
            -WARMTH * adjust.warmth + TINT * adjust.tint,
        )
        val brightness = ln(RED * exp(raw[0]) + GREEN * exp(raw[1]) + BLUE * exp(raw[2]))
        return raw.map { it - brightness }
    }

    /** Turns the color wheel; greys stay grey and the brightness stays about the same (the hue-rotate of SVG and CSS) */
    private fun hueMatrix(degrees: Float): FloatArray {
        val c = cos(degrees * PI / 180).toFloat()
        val s = sin(degrees * PI / 180).toFloat()
        return floatArrayOf(
            0.213f + c * 0.787f - s * 0.213f, 0.715f - c * 0.715f - s * 0.715f, 0.072f - c * 0.072f + s * 0.928f,
            0.213f - c * 0.213f + s * 0.143f, 0.715f + c * 0.285f + s * 0.140f, 0.072f - c * 0.072f - s * 0.283f,
            0.213f - c * 0.213f - s * 0.787f, 0.715f - c * 0.715f + s * 0.715f, 0.072f + c * 0.928f + s * 0.072f,
        )
    }

    /** Moves the result of a 3×3 matrix away from its own grey ([strength] above 1) or towards it (below 1) */
    private fun saturate(m: FloatArray, strength: Float): FloatArray {
        val grey = FloatArray(3) { column -> 0.213f * m[column] + 0.715f * m[3 + column] + 0.072f * m[6 + column] }
        return FloatArray(9) { i -> grey[i % 3] + strength * (m[i] - grey[i % 3]) }
    }

    private const val DARK = 40
    private const val CLIPPED = 250

    /** Share of the picture that has to be nearly grey */
    private const val MIN_SHARE = 0.03f

    /** How far from grey a pixel may be in each round */
    private val SEARCH = floatArrayOf(0.7f, 0.5f, 0.4f, 0.3f, 0.3f, 0.3f)
}
