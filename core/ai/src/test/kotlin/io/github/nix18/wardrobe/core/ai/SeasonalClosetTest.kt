package io.github.nix18.wardrobe.core.ai

import io.github.nix18.wardrobe.core.model.Season
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SeasonalClosetTest {
    private fun item(id: String, slot: String, vararg seasons: String) = ClosetStylistItem(id, id, slot, seasons = seasons.toList())

    private val closet = listOf(
        item("linen blazer", "OUTER", "spring", "summer"), item("wool coat", "OUTER", "winter"), item("shirt", "TOP"), item("tank top", "TOP", "summer"),
        item("chinos", "BOTTOM", "spring", "autumn"), item("shorts", "BOTTOM", "summer"), item("boots", "SHOES", "autumn", "winter"),
    )

    private fun ids(seasons: Set<Season>, keep: List<String> = emptyList()) = SeasonalCloset.of(closet, seasons, keep).map { it.id }

    @Test
    fun clothesOfAnotherSeasonStayInTheCloset() {
        assertEquals(listOf("wool coat", "shirt", "chinos", "boots"), ids(setOf(Season.WINTER)), "the chinos come closest to trousers for the winter")
        assertEquals(listOf("linen blazer", "shirt", "tank top", "shorts", "boots"), ids(setOf(Season.SUMMER)))
        assertTrue("linen blazer" in ids(setOf(Season.WINTER), listOf("linen blazer")), "what the user asks for always takes part")
        assertEquals(closet.size, ids(emptySet()).size)
    }

    @Test
    fun theStylistHearsTheSeasonAndTheWeather() {
        val prompt = OutfitInspirationStylist.buildUserPrompt(closet, "Work", emptyList(), time = Time(setOf(Season.WINTER), "1 to 4 °C today"))
        assertTrue("\nSeason: winter\nWeather: 1 to 4 °C today" in prompt, prompt)
        assertTrue("Season:" !in OutfitInspirationStylist.buildUserPrompt(closet, "Work", emptyList()))
    }
}
