package io.github.nix18.wardrobe.core.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OutfitImproverTest {
    private val slots = mapOf(
        "tee" to "TOP", "shirt" to "TOP", "jeans" to "BOTTOM", "sneakers" to "SHOES", "coat" to "OUTER", "dress" to "DRESS",
        "boots" to "SHOES", "chinos" to "BOTTOM", "gown" to "DRESS", "blazer" to "OUTER",
    )

    private fun swap(pieces: List<String>, new: String, vararg insteadOf: String) = OutfitImprover.swap(pieces, new, insteadOf.toSet(), slots::get)

    @Test
    fun `something new takes the place of what can't be worn with it`() {
        val look = listOf("tee", "coat", "jeans", "sneakers")
        assertEquals(listOf("tee", "coat", "jeans", "boots"), swap(look, "boots"), "also when the AI forgot to say so")
        assertEquals(listOf("tee", "coat", "chinos", "sneakers"), swap(look, "chinos"))
        assertEquals(listOf("tee", "blazer", "jeans", "sneakers"), swap(look, "blazer", "coat"))
        assertEquals(listOf("tee", "coat", "blazer", "jeans", "sneakers"), swap(look, "blazer"), "over what was there")
        assertEquals(listOf("tee", "shirt", "jeans"), swap(listOf("tee", "jeans"), "shirt"))
        assertEquals(listOf("gown", "coat", "sneakers"), swap(look, "gown"))
        assertEquals(listOf("tee", "jeans", "boots"), swap(listOf("tee", "jeans"), "boots"))
        assertNull(swap(listOf("tee", "jeans"), "gown"), "that would be another outfit")
        assertNull(swap(look, "ghost"))
    }

    @Test
    fun `answers that don't add up are left out`() {
        val looks = listOf(SavedLook("o1", listOf("tee", "jeans")), SavedLook("o2", listOf("shirt", "jeans", "boots")))
        val root = Json.parseToJsonElement(
            """{"upgrades": [
                {"outfit": "o1", "use": "boots", "instead_of": [], "reason": " Sharper. "},
                {"outfit": "o1", "use": "coat", "reason": "a second one for the same outfit"},
                {"outfit": "o2", "use": "boots", "reason": "has it already"},
                {"outfit": "o2", "use": "sneakers", "reason": "isn't new"},
                {"outfit": "o9", "use": "boots", "reason": "doesn't exist"}
            ]}""",
        ).jsonObject
        assertEquals(
            listOf(OutfitImprovement("o1", listOf("tee", "jeans", "boots"), listOf("boots"), "Sharper.")),
            OutfitImprover.parse(root, looks, setOf("boots", "coat"), slots::get),
        )
        assertEquals(emptyList(), OutfitImprover.parse(Json.parseToJsonElement("{}").jsonObject, looks, setOf("boots"), slots::get))
    }

    @Test
    fun `the ratings are put into words for the stylist`() {
        fun item(id: String, slot: String, color: String) = ClosetStylistItem(id, id, slot, colors = listOf(color))
        val closet = listOf(item("tee", "TOP", "White"), item("shirt", "TOP", "Pink"), item("jeans", "BOTTOM", "Navy"), item("chinos", "BOTTOM", "Beige"), item("coat", "OUTER", "Camel"))
        val rated = listOf(
            RatedLook(listOf("tee", "jeans"), true, "Home"),
            RatedLook(listOf("tee", "jeans", "coat"), true, "Work"),
            RatedLook(listOf("tee", "chinos"), true),
            RatedLook(listOf("shirt", "jeans"), false, "Work"),
            RatedLook(listOf("shirt", "chinos"), false),
            RatedLook(listOf("sold", "jeans"), true),
        )
        val block = OutfitTaste.promptBlock(rated, closet, "Chic Work")
        assertTrue(block.indexOf("- tee + jeans + coat (Work)") in 0..<block.indexOf("- tee + jeans (Home)"), "the same occasion first: $block")
        assertTrue("- shirt + jeans (Work)" in block.substringAfter("Disliked ("))
        assertTrue("sold" !in block)
        assertTrue("color white (3 of 3)" in block.substringAfter("likes: "), block)
        assertTrue("color pink (2 of 2)" in block.substringAfter("dislikes: "), block)
        assertEquals("", OutfitTaste.promptBlock(emptyList(), closet, ""))

        val looks = listOf(listOf("shirt", "jeans"), listOf("shirt", "jeans", "coat"), listOf("tee", "jeans")).map { AiOutfitProposal("", "", "", it) }
        assertEquals(listOf(looks[2]), OutfitInspirationStylist.withoutDisliked(looks, rated), "a coat over it doesn't make it another look")
    }
}
