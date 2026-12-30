package io.github.nix18.wardrobe.core.domain

import io.github.nix18.wardrobe.core.model.ColorAdjust
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoColorsTest {
    private fun apply(adjust: ColorAdjust, r: Int, g: Int, b: Int): List<Int> {
        val m = PhotoColors.matrix(adjust)
        return (0..2).map { row -> (m[row * 5] * r + m[row * 5 + 1] * g + m[row * 5 + 2] * b + m[row * 5 + 4]).roundToInt().coerceIn(0, 255) }
    }

    private fun rgb(r: Int, g: Int, b: Int) = 0xFF shl 24 or (r shl 16) or (g shl 8) or b

    private fun assertGrey(color: List<Int>, tolerance: Int = 2) =
        assertTrue(color.max() - color.min() <= tolerance, "not grey: $color")

    @Test
    fun nothingChangesAtZero() {
        assertEquals(listOf(200, 120, 40), apply(ColorAdjust(), 200, 120, 40))
        assertTrue(ColorAdjust().isNeutral)
    }

    @Test
    fun aTappedWhiteThingBecomesGreyAndKeepsItsBrightness() {
        // A white wall under a yellow lamp, a greenish tube light and a blue evening sky
        listOf(Triple(235, 214, 170), Triple(190, 214, 188), Triple(160, 180, 215)).forEach { (r, g, b) ->
            val fixed = apply(assertNotNull(PhotoColors.neutralize(r, g, b)), r, g, b)
            assertGrey(fixed)
            assertTrue(abs(fixed[1] - g) <= 16, "brightness of $r,$g,$b became $fixed")
        }
    }

    @Test
    fun aSpotThatTellsNothingIsRefused() {
        assertNull(PhotoColors.neutralize(20, 18, 15), "too dark")
        assertNull(PhotoColors.neutralize(255, 255, 255), "burnt out")
        assertNull(PhotoColors.neutralize(220, 40, 40), "a red shirt is not grey")
    }

    @Test
    fun slidersGoTheWayTheyAreLabelled() {
        val (warmR, _, warmB) = apply(ColorAdjust(warmth = 0.5f), 128, 128, 128)
        assertTrue(warmR > warmB + 20)
        val (coolR, _, coolB) = apply(ColorAdjust(warmth = -0.5f), 128, 128, 128)
        assertTrue(coolB > coolR + 20)
        val (pinkR, pinkG, pinkB) = apply(ColorAdjust(tint = 0.5f), 128, 128, 128)
        assertTrue(pinkR > pinkG + 10 && pinkB > pinkG + 10)
        val (greenR, greenG, _) = apply(ColorAdjust(tint = -0.5f), 128, 128, 128)
        assertTrue(greenG > greenR + 10)
    }

    @Test
    fun hueTurnsColorsButLeavesGreyAlone() {
        assertGrey(apply(ColorAdjust(hue = 0.7f), 150, 150, 150))
        val blue = Triple(60, 90, 190)
        val (r, g, b) = apply(ColorAdjust(hue = 0.5f), blue.first, blue.second, blue.third)
        assertTrue(r > g && b > g, "blue turns towards purple: $r,$g,$b")
        val (r2, g2, b2) = apply(ColorAdjust(hue = -0.5f), blue.first, blue.second, blue.third)
        assertTrue(g2 > r2 && b2 > r2, "and the other way towards teal: $r2,$g2,$b2")
    }

    @Test
    fun saturationMakesColorsStrongerOrGreyAndLeavesGreyAlone() {
        val (r, g, b) = apply(ColorAdjust(saturation = 0.5f), 150, 100, 90)
        assertTrue(r - b > 80, "stronger than the 60 before: $r,$g,$b")
        assertGrey(apply(ColorAdjust(saturation = -1f), 150, 100, 90))
        listOf(-1f, -0.4f, 0.6f, 1f).forEach { s ->
            assertGrey(apply(ColorAdjust(saturation = s), 150, 150, 150))
            assertTrue(abs(apply(ColorAdjust(saturation = s), 150, 150, 150)[0] - 150) <= 1, "and as bright as before")
        }
    }

    @Test
    fun brightnessWorksLikeTheExposureOfACamera() {
        val before = listOf(120, 80, 40)
        val lighter = apply(ColorAdjust(brightness = 0.5f), 120, 80, 40)
        val darker = apply(ColorAdjust(brightness = -0.5f), 120, 80, 40)
        for (i in 0..2) assertTrue(lighter[i] > before[i] && darker[i] < before[i])
        assertTrue(abs(lighter[0] / lighter[1].toFloat() - 1.5f) < 0.05f, "the color itself stays: $lighter")
        assertEquals(listOf(0, 0, 0), apply(ColorAdjust(brightness = 1f), 0, 0, 0))
        assertGrey(apply(ColorAdjust(brightness = 1f), 100, 100, 100))
    }

    @Test
    fun everythingTogetherStillTurnsTheTappedWhiteIntoGrey() {
        val white = assertNotNull(PhotoColors.neutralize(200, 180, 140))
        assertGrey(apply(white.copy(hue = 0.3f, saturation = 0.5f, brightness = 0.2f), 200, 180, 140), tolerance = 3)
        assertTrue(!ColorAdjust(saturation = 0.1f).isNeutral && !ColorAdjust(brightness = 0.1f).isNeutral)
    }

    @Test
    fun autoFindsTheColorOfTheLight() {
        // A red shirt on a grey floor, everything under a yellow lamp
        val floor = List(4000) { i -> (110 + i % 90).let { rgb((it * 1.18f).roundToInt(), it, (it * 0.76f).roundToInt()) } }
        val shirt = List(6000) { i -> rgb(190 + i % 20, 40, 30) }
        val found = assertNotNull(PhotoColors.auto((floor + shirt).toIntArray()))
        assertGrey(apply(found, (150 * 1.18f).roundToInt(), 150, (150 * 0.76f).roundToInt()), tolerance = 6)
        val (r, g, b) = apply(found, 200, 40, 30)
        assertTrue(r > g * 2 && r > b * 2, "the shirt stays red: $r,$g,$b")
    }

    @Test
    fun autoLeavesAGoodPhotoAlmostAlone() {
        val photo = IntArray(5000) { i -> if (i % 2 == 0) rgb(180, 181, 179) else rgb(40, 70, 160) }
        val found = assertNotNull(PhotoColors.auto(photo))
        assertTrue(abs(found.warmth) < 0.03f && abs(found.tint) < 0.03f, "$found")
    }

    @Test
    fun autoGivesUpWithoutAnythingGrey() {
        assertNull(PhotoColors.auto(IntArray(5000) { rgb(200, 30, 40) }))
        assertNull(PhotoColors.auto(IntArray(5000) { rgb(10, 10, 10) }))
    }
}
