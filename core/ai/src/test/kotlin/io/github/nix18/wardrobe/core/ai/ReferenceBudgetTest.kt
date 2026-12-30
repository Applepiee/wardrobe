package io.github.nix18.wardrobe.core.ai

import io.github.nix18.wardrobe.core.ai.image.ReferenceBudget
import io.github.nix18.wardrobe.core.ai.image.TryOnAiService
import org.junit.Test
import kotlin.test.*

class ReferenceBudgetTest {
    @Test fun keepsPoseAndSceneInsteadOfSilentlyDroppingThem() {
        assertNull(ReferenceBudget.plan(3, 1, true, true, 1, true))
        val plan = assertNotNull(ReferenceBudget.plan(5, 1, true, true, 8, true))
        assertEquals(2, plan.garmentImages)
        assertFalse(plan.identity)
        val groups = TryOnAiService.groupGarments(8, plan.garmentImages)
        assertEquals((0 until 8).toList(), groups.flatten())
    }
    @Test fun imageSetBudgetIncludesAllBasesAndLeavesIdentityWhenPossible() {
        assertNull(ReferenceBudget.plan(5, 3, true, true, 1, false))
        val plan = assertNotNull(ReferenceBudget.plan(10, 3, true, true, 3, true))
        assertEquals(3, plan.garmentImages); assertTrue(plan.identity)
    }
    @Test fun fabricCloseUpsGetAPlaceWhenThereIsRoom() {
        // Plenty of room, as with OpenAI: everything goes along
        assertEquals(ReferenceBudget.Plan(3, true, 2), ReferenceBudget.plan(10, 1, true, true, 3, true, closeUps = 2))
        // Many garments share a collage rather than push the close-ups out
        assertEquals(ReferenceBudget.Plan(6, false, 1), ReferenceBudget.plan(10, 1, true, true, 9, true, closeUps = 2))
        // The face and the close-ups share what is left
        assertEquals(ReferenceBudget.Plan(2, true, 2), ReferenceBudget.plan(6, 1, false, false, 2, true, closeUps = 4))
        // Few places: the garments come first
        assertEquals(ReferenceBudget.Plan(2, false, 0), ReferenceBudget.plan(3, 1, false, false, 2, true, closeUps = 2))
        for (limit in 2..12) for (garments in 1..9) for (closeUps in 0..5) for (identity in listOf(true, false)) {
            val plan = ReferenceBudget.plan(limit, 1, false, false, garments, identity, closeUps) ?: continue
            assertTrue(1 + plan.garmentImages + plan.closeUpImages + (if (plan.identity) 1 else 0) <= limit)
            assertTrue(plan.garmentImages >= 1)
        }
    }
}
