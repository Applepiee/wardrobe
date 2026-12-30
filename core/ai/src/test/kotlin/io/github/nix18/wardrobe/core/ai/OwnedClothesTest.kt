package io.github.nix18.wardrobe.core.ai

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class OwnedClothesTest {
    private fun item(name: String, category: String = "", colors: List<String> = emptyList(), materials: List<String> = emptyList()) =
        ClosetStylistItem(name, name, "ACCESSORY", listOf(category).filter { it.isNotEmpty() }, colors, materials = materials)

    private val closet = listOf(
        item("Black leather belt with silver buckle", "Belts", listOf("Black", "Silver"), listOf("Leather")),
        item("Striped strap", "Belts", listOf("Navy", "White"), listOf("Canvas")),
        item("White Low-Top Trainers", "Footwear", listOf("White", "Green")),
        item("Black combat boots", "Footwear", listOf("Black"), listOf("Leather")),
        item("Red and black checked shirt", "Shirts", listOf("Red", "Black"), listOf("Cotton")),
        item("Charcoal tee", "Tops", listOf("Grey")),
        item("Woolen scarf", "Scarves", listOf("Camel"), listOf("Wool")),
    )

    private fun found(title: String) = OwnedClothes.find(title, closet)?.name

    @Test
    fun theSameThingIsRecognizedInOtherWords() {
        assertEquals("Black leather belt with silver buckle", found("Black leather belt"))
        assertEquals("Black leather belt with silver buckle", found("Slim black leather belt"))
        assertEquals("Black leather belt with silver buckle", found("Men's belts in genuine leather, black"))
        assertEquals("White Low-Top Trainers", found("White leather sneakers"))
        assertEquals("Black combat boots", found("Black boots"))
        assertEquals("Charcoal tee", found("Gray T-shirt"))
        assertEquals("Woolen scarf", found("Tan wool scarf"))
        assertEquals("Striped strap", found("Navy canvas belt"))
    }

    @Test
    fun somethingElseIsStillWorthBuying() {
        for (title in listOf(
            "Brown leather belt", "Black suede belt", "Black shirt", "Black Chelsea boots", "Black leather gloves", "White T-shirt", "Navy wool scarf", "Belt bag in black leather", "Black", "",
        )) assertEquals(null, found(title), title)
    }

    @Test
    fun oneBeltTakesThePlaceOfAnother() {
        assertTrue(OwnedClothes.sameKind("Brown suede belt", closet[1]))
        assertFalse(OwnedClothes.sameKind("Brown suede belt", closet[2]))
    }
}
