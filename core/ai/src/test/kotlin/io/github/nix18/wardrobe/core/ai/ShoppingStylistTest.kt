package io.github.nix18.wardrobe.core.ai

import kotlinx.serialization.json.jsonObject
import org.junit.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ShoppingStylistTest {
    private fun parse(json: String, ids: Set<String>) = ShoppingStylist.parse(LenientJson.parseToJsonElement(json).jsonObject, ids)

    @Test
    fun keepsOnlyOwnedItemsAndDropsRepeats() {
        val result = parse(
            """{"suggestions":[
                {"title":"Camel blazer","type":"Blazer","colors":["camel"],"details":"Relaxed","reason":"Ties it together","search":"camel blazer","pairs_with":["a","invented","b","a"]},
                {"title":"camel BLAZER","pairs_with":["a"]},
                {"type":"White sneakers","colors":"white, cream"},
                {"reason":"nothing to buy here"}
            ]}""",
            setOf("a", "b"),
        )
        assertEquals(listOf("Camel blazer", "White sneakers"), result.map { it.title })
        assertEquals(listOf("a", "b"), result[0].pairsWith)
        assertEquals("camel blazer", result[0].search)
        assertEquals("White sneakers", result[1].search)
        assertEquals(listOf("white", "cream"), result[1].colors)
    }

    @Test
    fun anAnswerWithoutSuggestionsIsEmpty() = assertEquals(emptyList(), parse("""{"note":"no idea"}""", setOf("a")))

    @Test
    fun promptCarriesTheWishAndWhatToAvoid() {
        val prompt = ShoppingStylist.buildUserPrompt(emptyList(), " for the office ", avoid = listOf("Camel blazer"))
        assertContains(prompt, "Wish: for the office\n")
        assertContains(prompt, "suggest something else: Camel blazer")
        assertFalse(ShoppingStylist.buildUserPrompt(emptyList(), "").contains("Already suggested"))
    }
}
