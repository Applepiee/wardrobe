package io.github.nix18.wardrobe.core.domain

import io.github.nix18.wardrobe.core.model.*
import org.junit.Test
import kotlin.test.*

class LayeredGeometryTest {
    @Test fun cropMoveRetainsSizeAndResizeNeverCrossesOrLeavesPhoto() {
        val box = NormalizedRect(0.2f, 0.2f, 0.8f, 0.7f)
        val moved = GarmentCrop.move(box, -3f, 4f)
        assertEquals(box.width, moved.width, 0.0001f)
        assertEquals(box.height, moved.height, 0.0001f)
        for (corner in 0..3) for (x in listOf(-3f, 0.5f, 4f)) for (y in listOf(-2f, 0.6f, 3f)) {
            assertTrue(GarmentCrop.corner(box, corner, x, y).isValid())
        }
    }
}
