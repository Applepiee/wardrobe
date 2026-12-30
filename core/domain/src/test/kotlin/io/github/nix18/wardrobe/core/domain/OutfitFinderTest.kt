package io.github.nix18.wardrobe.core.domain

import io.github.nix18.wardrobe.core.model.GarmentType
import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.OutfitTags
import io.github.nix18.wardrobe.core.model.TryOnPart
import io.github.nix18.wardrobe.core.model.Weather
import io.github.nix18.wardrobe.core.model.WornGarment
import kotlin.test.Test
import kotlin.test.assertEquals

class OutfitFinderTest {
    private fun outfit(id: String, tags: OutfitTags?, vararg pieces: String) = Outfit(
        id, pieces.joinToString(" + "), createdAt = 0, updatedAt = 0, tags = tags,
        garmentSelection = pieces.map { WornGarment(it, snapshot = TryOnPart(GarmentType.TOP, name = it)) },
    )

    private val office = outfit("office", OutfitTags("Sharp navy look", "Tailored and calm.", listOf("work", "formal"), listOf("cool", "cold"), listOf("minimalist")), "Navy blazer", "White shirt")
    private val beach = outfit("beach", OutfitTags("Beach day", "Light linen.", listOf("vacation", "everyday"), listOf("hot"), listOf("casual")), "Linen shirt", "Shorts")
    private val unseen = outfit("unseen", null, "Grey hoodie")
    private val all = listOf(office, beach, unseen)

    private fun ids(query: String = "", occasion: Occasion? = null, weather: Weather? = null) = OutfitFinder.find(all, query, occasion, weather).map { it.id }

    @Test
    fun occasionAndWeatherNarrowTheListTogether() {
        assertEquals(listOf("office", "beach", "unseen"), ids())
        assertEquals(listOf("office"), ids(occasion = Occasion.WORK))
        assertEquals(listOf("beach"), ids(weather = Weather.HOT))
        assertEquals(emptyList(), ids(occasion = Occasion.WORK, weather = Weather.HOT))
    }

    @Test
    fun wordsAreLookedForEverywhere() {
        assertEquals(listOf("office", "beach"), ids("shirt"))
        assertEquals(listOf("beach"), ids("SHIRT, linen"))
        assertEquals(listOf("office"), ids("minimalist cold"))
        assertEquals(listOf("unseen"), ids("hoodie"), "outfits nobody described yet are found by their pieces")
        assertEquals(emptyList(), ids("shirt", occasion = Occasion.PARTY))
    }

    @Test
    fun aTapAddsOrRemovesATag() {
        val tags = OutfitTags(occasions = listOf("work"))
        assertEquals(listOf("everyday", "work"), tags.toggle(Occasion.EVERYDAY).occasions)
        assertEquals(emptyList(), tags.toggle(Occasion.WORK).occasions)
        assertEquals(listOf("rain"), tags.toggle(Weather.RAIN).weather)
    }
}
