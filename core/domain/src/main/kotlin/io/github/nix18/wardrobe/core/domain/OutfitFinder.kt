package io.github.nix18.wardrobe.core.domain

import io.github.nix18.wardrobe.core.model.Occasion
import io.github.nix18.wardrobe.core.model.Outfit
import io.github.nix18.wardrobe.core.model.Weather

/** Finds outfits by occasion, weather and free text */
object OutfitFinder {

    /** Every word of [query] has to appear somewhere: in the title, the description, the tags or the names of the pieces */
    fun find(outfits: List<Outfit>, query: String = "", occasion: Occasion? = null, weather: Weather? = null): List<Outfit> {
        val words = query.lowercase().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
        return outfits.filter { outfit ->
            (occasion == null || outfit.tags?.fits(occasion) == true) &&
                (weather == null || outfit.tags?.fits(weather) == true) &&
                (words.isEmpty() || textOf(outfit).let { text -> words.all { it in text } })
        }
    }

    private fun textOf(outfit: Outfit): String = buildList {
        add(outfit.name)
        add(outfit.note)
        outfit.tags?.let { add(it.searchText) }
        outfit.garmentSelection.forEach { worn -> worn.snapshot?.let { add(it.name); add(it.description) } }
    }.joinToString("\n").lowercase()
}
